#!/usr/bin/env python3
"""Generate synthetic APKs with a 64 MiB uncompressed model and shifted ZIP offsets."""
import os
import pathlib
import struct
import sys
import zipfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))
import apk_delta

out = pathlib.Path(sys.argv[1])
out.mkdir(parents=True, exist_ok=True)
model = out / "model.gguf"
base, target = out / "old.apk", out / "new.apk"
with model.open("wb") as w:
    for _ in range(64):
        w.write(os.urandom(1024 * 1024))

def zip_apk(path, dex, padding):
    with zipfile.ZipFile(path, "w") as archive:
        archive.writestr("classes.dex", dex, compress_type=zipfile.ZIP_DEFLATED)
        archive.writestr("AndroidManifest.xml", b"manifest" + b"x" * padding)
        info = zipfile.ZipInfo("assets/model.gguf")
        # Give the target a different local extra field, as zipalign can do.
        info.extra = struct.pack("<HH", 0xD935, padding) + b"\x00" * padding
        with archive.open(info, "w") as dest, model.open("rb") as src:
            while chunk := src.read(1048576):
                dest.write(chunk)
        archive.writestr("assets/words.txt", b"word dictionary\n" * 10000,
                         compress_type=zipfile.ZIP_DEFLATED)
        archive.comment = b"new signature/comment" if padding else b"old"
    # Synthetic opaque signing-block bytes before central directory, and update the
    # EOCD central directory offset. Not a real Android signature, but exact-byte test.
    raw = path.read_bytes()
    eocd = raw.rfind(b"PK\x05\x06")
    central = struct.unpack_from("<I", raw, eocd + 16)[0]
    signed = b"opaque signing block" + bytes([padding]) * 60
    newraw = bytearray(raw[:central] + signed + raw[central:])
    struct.pack_into("<I", newraw, eocd + len(signed) + 16, central + len(signed))
    path.write_bytes(newraw)

zip_apk(base, b"old dex" * 100, 0)
zip_apk(target, os.urandom(17 * 1024), 71)
delta = apk_delta.create(base, target, out)
assert delta is not None
assert delta.stat().st_size < target.stat().st_size / 1000
assert apk_delta.sha(base) != apk_delta.sha(target)
assert apk_delta.create(base, target, out / "too-small", max_ratio=0.00001) is None
assert apk_delta.create(base, base, out / "same") is None
bad = bytearray(delta.read_bytes())
bad[-2] ^= 0x80
(out / "bad.thdelta").write_bytes(bad)
(out / "truncated.thdelta").write_bytes(delta.read_bytes()[:-4])
(out / "trailing.thdelta").write_bytes(delta.read_bytes() + b"x")
model.unlink()
print(f"FIXTURE_APK_BYTES={target.stat().st_size}, PATCH_BYTES={delta.stat().st_size}")
