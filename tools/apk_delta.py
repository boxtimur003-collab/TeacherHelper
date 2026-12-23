#!/usr/bin/env python3
"""Create a streaming exact-binary APK delta from one signed release to another.

THDELTA1 is a big-endian header with original/new lengths and SHA-256 digests,
followed by COPY(from old file offset/length), DATA(length/raw bytes), and END.
We copy unchanged ZIP *payload bytes* rather than recompressing entries, and
store all changed bytes (including new local headers, signing block, and central
directory) verbatim. APK signatures therefore remain byte-for-byte identical.
"""
import argparse
import hashlib
import pathlib
import struct
import zipfile

MAGIC = b"THDELTA1"
HEADER = struct.Struct(">8sQQ32s32s")
BUF = 1024 * 1024
COPY, DATA, END = 1, 2, 0
MAX_SIZE = 2 * 1024**3  # GitHub release asset limit


def sha(path):
    digest = hashlib.sha256()
    with open(path, "rb") as source:
        for chunk in iter(lambda: source.read(BUF), b""):
            digest.update(chunk)
    return digest.digest()


def payload_offset(file, info):
    file.seek(info.header_offset)
    head = file.read(30)
    if len(head) != 30 or head[:4] != b"PK\x03\x04":
        raise ValueError(f"Bad local ZIP header: {info.filename}")
    name_len, extra_len = struct.unpack_from("<HH", head, 26)
    return info.header_offset + 30 + name_len + extra_len


def same_range(old, old_pos, new, new_pos, length):
    old.seek(old_pos)
    new.seek(new_pos)
    while length:
        n = min(length, BUF)
        a, b = old.read(n), new.read(n)
        if len(a) != n or len(b) != n or a != b:
            return False
        length -= n
    return True


def reusable_ranges(base, target):
    """Match named ZIP entries by exact on-disk bytes, regardless of ZIP alignment."""
    ranges = []
    with zipfile.ZipFile(base) as old_zip, zipfile.ZipFile(target) as new_zip, \
            open(base, "rb") as old, open(target, "rb") as new:
        old_entries = {i.filename: i for i in old_zip.infolist()}
        target_size, base_size = target.stat().st_size, base.stat().st_size
        for now in new_zip.infolist():
            was = old_entries.get(now.filename)
            if (was is None or now.compress_size < 32 or now.compress_type != was.compress_type
                    or now.file_size != was.file_size or now.CRC != was.CRC
                    or now.compress_size != was.compress_size):
                continue
            n = now.compress_size
            a, b = payload_offset(old, was), payload_offset(new, now)
            if a + n > base_size or b + n > target_size:
                raise ValueError("ZIP entry is outside file")
            if same_range(old, a, new, b, n):
                ranges.append((b, a, n))
    ranges.sort()
    merged = []
    for pos, old_pos, size in ranges:
        if merged:
            b, a, n = merged[-1]
            if pos < b + n:
                raise ValueError("Overlapping ZIP entries")
            if pos == b + n and old_pos == a + n:
                merged[-1] = (b, a, n + size)
                continue
        merged.append((pos, old_pos, size))
    return merged


def write_range(source, output, pos, size):
    source.seek(pos)
    while size:
        b = source.read(min(size, BUF))
        if not b:
            raise ValueError("Unexpected EOF")
        output.write(b)
        size -= len(b)


def create(base, target, outdir, max_ratio=0.90):
    base, target, outdir = map(pathlib.Path, (base, target, outdir))
    base_size, target_size = base.stat().st_size, target.stat().st_size
    if not (0 < base_size <= MAX_SIZE and 0 < target_size <= MAX_SIZE):
        raise ValueError("APK size exceeds supported range")
    base_sha, target_sha = sha(base), sha(target)
    if base_sha == target_sha:
        print("APK unchanged; no delta needed")
        return None
    ranges = reusable_ranges(base, target)
    reused = sum(n for _, _, n in ranges)
    # Use an estimate before writing a potentially enormous patch.
    estimate = target_size - reused + HEADER.size + 1 + len(ranges) * 26 + 9
    if estimate >= target_size * max_ratio:
        print(f"No useful savings: {reused:,}/{target_size:,} bytes reusable")
        return None
    outdir.mkdir(parents=True, exist_ok=True)
    patch = outdir / f"TeacherHelper-{base_sha.hex()}.thdelta"
    tmp = patch.with_suffix(".tmp")
    try:
        with tmp.open("wb") as out, target.open("rb") as source:
            out.write(HEADER.pack(MAGIC, base_size, target_size, base_sha, target_sha))
            pos = 0
            for b, a, n in ranges:
                if b > pos:
                    out.write(struct.pack(">BQ", DATA, b - pos))
                    write_range(source, out, pos, b - pos)
                out.write(struct.pack(">BQQ", COPY, a, n))
                pos = b + n
            if pos < target_size:
                out.write(struct.pack(">BQ", DATA, target_size - pos))
                write_range(source, out, pos, target_size - pos)
            out.write(bytes([END]))
        if tmp.stat().st_size >= target_size * max_ratio:
            print("Delta too large; omit it")
            return None
        tmp.replace(patch)
    finally:
        tmp.unlink(missing_ok=True)
    print(f"Delta {patch.name}: {patch.stat().st_size:,} / {target_size:,} bytes, "
          f"{100 * (1 - patch.stat().st_size / target_size):.1f}% smaller; "
          f"reused {reused:,} unchanged bytes")
    return patch


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("base", type=pathlib.Path)
    p.add_argument("target", type=pathlib.Path)
    p.add_argument("--out-dir", default=".", type=pathlib.Path)
    p.add_argument("--max-ratio", default=0.90, type=float)
    a = p.parse_args()
    if not 0 < a.max_ratio < 1:
        p.error("--max-ratio should be between 0 and 1")
    create(a.base, a.target, a.out_dir, a.max_ratio)
