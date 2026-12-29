#!/usr/bin/env python3
"""Reproducibly repackage exact OpenCorpora entries, never run downloaded Python code.
Input is the public pinned data wheel documented in MORPHOLOGY.md. Runtime has no dependency.
"""
import argparse
import hashlib
import json
from pathlib import Path
import struct
import zipfile

# Hash and archive shape checks are required before reading/extracting a wheel.
if not __debug__:
    raise SystemExit("Python optimization unsupported: checks required")

INPUT_SHA = "718bac64c73c10c16073a199402657283d9b64c04188b694f6d3e9b0d85440f4"
BASE = "pymorphy3_dicts_ru/data/"

def sha(data): return hashlib.sha256(data).hexdigest()

def table(rows):
    blob = bytearray()
    offsets = [0]
    for row in rows:
        blob.extend(row)
        offsets.append(len(blob))
    return struct.pack(f"<{len(offsets)}I", *offsets), bytes(blob)

def prepare(source, target):
    assert sha(source.read_bytes()) == INPUT_SHA, "Unrecognized dictionary wheel"
    with zipfile.ZipFile(source) as archive:
        def raw(name): return archive.read(BASE + name)
        def data(name): return json.loads(raw(name))
        meta = dict(data("meta.json"))
        assert meta["source"] == "opencorpora.org" and meta["source_revision"] == "417150"
        assert meta["format_version"] == "2.4" and meta["compile_options"]["paradigm_prefixes"] == ["", "по", "наи"]
        dawg = raw("words.dawg")
        n, = struct.unpack_from("<I", dawg, 0)
        assert n == 1226752 and len(dawg) == 8 + n * 6 and struct.unpack_from("<I", dawg, 4+n*4)[0] == n
        units = dawg[4:4+n*4]  # exact double-array; completion guide is not needed for bounded payload traversal
        suffixes = data("suffixes.json")
        tags = data("gramtab-opencorpora-int.json")
        grammemes = {key: (parent, description) for key,parent,_,description in data("grammemes.json")}
        pos_set = {key for key,(parent,_) in grammemes.items() if parent == "POST"}
        def label(code): return grammemes[code][1]
        tag_rows = []
        for tag in tags:
            const, _, variable = tag.partition(" ")
            cs = const.split(","); vs = variable.split(",") if variable else []
            # POS must be grounded in the dictionary's own grammeme metadata.
            assert cs[0] in pos_set, tag
            fields = [tag, label(cs[0]), "\x1f".join(map(label, cs[1:])), "\x1f".join(map(label, vs))]
            assert all("\t" not in f and "\n" not in f for f in fields)
            tag_rows.append("\t".join(fields).encode("utf-8"))
        p = raw("paradigms.array")
        pc, = struct.unpack_from("<H", p, 0); cursor = 2
        paradigms=[]
        for _ in range(pc):
            length, = struct.unpack_from("<H", p, cursor); cursor += 2
            assert length > 0 and length % 3 == 0
            row = p[cursor:cursor+length*2]; assert len(row) == length*2
            cursor += length*2
            fields=struct.unpack(f"<{length}H", row); forms=length//3
            assert max(fields[:forms]) < len(suffixes)
            assert max(fields[forms:2*forms]) < len(tags)
            assert max(fields[2*forms:]) < 3
            paradigms.append(row)
        assert cursor == len(p)
        assert len(suffixes) == meta["suffixes_length"] and len(tags) == meta["gramtab_length"] and pc == meta["paradigms_length"]
        so,sb=table([s.encode("utf-8") for s in suffixes]); to,tb=table(tag_rows); po,pb=table(paradigms)
        header = b"THM1" + struct.pack("<7I", n,len(suffixes),len(tags),pc,len(sb),len(tb),len(pb))
        result=header+units+so+to+po+sb+tb+pb
        target.write_bytes(result)
        print(f"OpenCorpora {meta['source_revision']}: {meta['words_dawg_length']} word-analysis records; {len(result)} bytes, SHA-256 {sha(result)}")

if __name__ == "__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("wheel", type=Path); parser.add_argument("output", type=Path)
    a=parser.parse_args(); prepare(a.wheel,a.output)
