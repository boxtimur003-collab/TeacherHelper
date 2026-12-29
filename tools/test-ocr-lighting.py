#!/usr/bin/env python3
"""Real bundled Russian OCR with a synthetic unevenly lit worksheet.
Production Kotlin selection, production Kotlin contrast transform, and
the actual C++ adaptive threshold are used. The Android bitmap scale is
represented by a host PIL resize, not an Android capture or emulator run.
"""
import argparse
import csv
import os
import pathlib
import subprocess
from PIL import Image, ImageDraw, ImageFont, ImageFilter

parser = argparse.ArgumentParser()
parser.add_argument("--work", type=pathlib.Path, required=True)
parser.add_argument("--model", type=pathlib.Path, required=True)
parser.add_argument("--font", default="/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf")
parser.add_argument("runner", nargs=argparse.REMAINDER)
a = parser.parse_args()
runner = a.runner[1:] if a.runner and a.runner[0] == "--" else a.runner
assert runner
root = pathlib.Path(__file__).resolve().parent.parent
bridge = a.work / "ocr-binarize-host"
subprocess.run([os.environ.get("CXX", "c++"), "-std=c++17", "-O2",
                str(root / "tests/reference/OcrBinarizeHost.cpp"), "-o", str(bridge)], check=True)
env = dict(os.environ, OMP_THREAD_LIMIT="1")
lines = ["Задание № 10. Укажите все варианты.", "1) пр..бежать; 2) пр..красный.",
         "3) пр..града; 4) пр..готовить."]
expected = " ".join(lines)
plain = Image.new("L", (1050, 210), 255)
d = ImageDraw.Draw(plain)
for i, line in enumerate(lines):
    d.text((10, 6 + i * 60), line, font=ImageFont.truetype(a.font, 32), fill=0, anchor="lt")

def fixture_shadow(horizontal=True):
    # A monotonic realistic exposure gradient across a printed page. The
    # gray value remains in [30,250], no clipped channel or simulated OCR.
    w, h = plain.size
    shadow = Image.new("L", (w, h))
    src = list(plain.getdata())
    shadow.putdata([int(0.45 * p + 30 + 105 * ((i % w)/(w-1) if horizontal else (i//w)/(h-1)))
                    for i,p in enumerate(src)])
    return shadow.filter(ImageFilter.GaussianBlur(0.8))

def recognize(path, psm):
    cmd = ["tesseract", str(path), "stdout", "--tessdata-dir", str(a.model.resolve()),
           "-l", "rus", "--psm", str(psm), "-c", "user_defined_dpi=300",
           "-c", "preserve_interword_spaces=1"]
    text = subprocess.check_output(cmd, stderr=subprocess.DEVNULL, text=True, env=env)
    tsv = subprocess.check_output(cmd + ["-c", "tessedit_create_tsv=1"], stderr=subprocess.DEVNULL,
                                  text=True, env=env)
    vals = [float(row["conf"]) for row in csv.DictReader(tsv.splitlines(), delimiter="\t")
            if row.get("conf") and float(row["conf"]) >= 0]
    return text, round(sum(vals)/len(vals)) if vals else 0

def normalize(s):
    return " ".join(s.split())

def test(name, img, is_shadow, regression=False):
    # Match the production scale rule for these narrow worksheet captures.
    factor = 2200 / max(img.size)
    img = img.resize((round(img.width * factor), round(img.height * factor)), Image.Resampling.BILINEAR)
    w,h = img.size
    raw = a.work / (name + "-raw.gray")
    raw.write_bytes(img.tobytes())
    lighting = subprocess.check_output(runner + ["lighting", str(w), str(h), str(raw)], text=True)
    assert lighting == str(is_shadow).lower(), (name,lighting)
    gray = a.work / (name + "-stretch.gray")
    subprocess.run(runner + ["stretch", str(raw), str(gray)], check=True)
    gray_png = a.work / (name + "-gray.png")
    Image.frombytes("L", (w,h), gray.read_bytes()).save(gray_png)
    auto, ca = recognize(gray_png, 3)
    block, cb = recognize(gray_png, 6)
    p1,p2 = a.work / "first.txt", a.work / "second.txt"
    p1.write_text(auto, encoding="utf-8")
    p2.write_text(block, encoding="utf-8")
    first = subprocess.check_output(runner + ["choose", str(p1), str(ca), str(p2), str(cb)], text=True)
    assert first in (auto,block)
    conf, mode = (ca,3) if first == auto else (cb,6)
    binary = a.work / (name + "-binary.gray")
    subprocess.run([str(bridge), str(w), str(h), str(gray), str(binary)], check=True)
    bp = a.work / (name + "-binary.png")
    Image.frombytes("L",(w,h),binary.read_bytes()).save(bp)
    alt, ac = recognize(bp, mode)
    p1.write_text(first, encoding="utf-8")
    p2.write_text(alt, encoding="utf-8")
    old = first if conf >= 86 and first.strip() else subprocess.check_output(
        runner + ["choose",str(p1),str(conf),str(p2),str(ac)],text=True)
    new = first if conf >= 86 and first.strip() and not is_shadow else subprocess.check_output(
        runner + ["binary",str(p1),str(conf),str(p2),str(ac),lighting],text=True)
    assert new in (first,alt)
    print(f"{name}: uneven={lighting}, baseline={conf}, binary={ac}; old={normalize(old)!r}; new={normalize(new)!r}")
    if regression:
        assert conf >= 86, (name,conf)
        assert normalize(old) != expected, (name,old)
    assert normalize(new) == expected, (name,new)

test("clean_print", plain, False)
test("horizontal_shadow", fixture_shadow(), True, regression=True)
test("vertical_shadow", fixture_shadow(False), True)
print("Actual native binary and Russian OCR under uneven light: PASS")
