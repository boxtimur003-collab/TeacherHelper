#!/usr/bin/env python3
"""Real host Tesseract, packaged Russian model, original generated worksheet pixels.
Not an Android/emulator run: the production selection policy is called via Kotlin host.
Requires Tesseract 5, Pillow and a locally installed DejaVu Sans font.
"""
import argparse
import pathlib
import subprocess
import csv
from PIL import Image, ImageDraw, ImageFont

parser = argparse.ArgumentParser()
parser.add_argument("--work", type=pathlib.Path, required=True)
parser.add_argument("--model", type=pathlib.Path, required=True)
parser.add_argument("--font", default="/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf")
parser.add_argument("runner", nargs=argparse.REMAINDER)
a = parser.parse_args()
runner = a.runner[1:] if a.runner and a.runner[0] == "--" else a.runner
assert runner, "Kotlin host runner required"

fixtures = [
    ("small_islands", (1080, 1920), [(20, 50, 12, "Задание № 10"),
        (25, 650, 12, "Укажите верный ответ."), (50, 1000, 12, "1) пр..бежать"),
        (50, 1300, 12, "2) пр..красный")], "Задание № 10"),
    ("worksheet", (1000, 1600), [(90,45,20,"Задание № 10"),(80,165,32,"Укажите варианты ответов."),
        (80,250,26,"1) пр..бежать"),(80,315,26,"2) пр..красный"),(80,380,26,"3) пр..града"),
        (80,445,26,"4) пр..готовить"),(700,1400,12,"Страница 1")], "Страница 1"),
    ("one_letter", (500,500), [(50,100,30,"Я")], "Я"),
    ("ordinary", (850,260), [(25,15,28,"Задание № 10. Укажите верные варианты."),
        (25,75,28,"1) пр..бежать  2) пр..красный"),(25,135,28,"3) пр..града  4) пр..готовить")], "4) пр..готовить"),
]

def get_ocr(path, psm):
    cmd = ["tesseract", str(path), "stdout", "--tessdata-dir", str(a.model.resolve()),
           "-l", "rus", "--psm", str(psm), "-c", "user_defined_dpi=300"]
    text = subprocess.check_output(cmd, stderr=subprocess.DEVNULL, text=True)
    tsv = subprocess.check_output(cmd+["-c", "tessedit_create_tsv=1"], stderr=subprocess.DEVNULL, text=True)
    confidences = [float(row["conf"]) for row in csv.DictReader(tsv.splitlines(), delimiter="\t")
                   if row.get("conf") and float(row["conf"]) >= 0]
    conf = round(sum(confidences) / len(confidences)) if confidences else 0
    return text, conf

def normalize(s):
    return " ".join(s.split())

def test(path, expected, label):
    auto, ca = get_ocr(path, 3)
    block, cb = get_ocr(path, 6)
    p1, p2 = (a.work/"auto.txt"), (a.work/"block.txt")
    p1.write_text(auto, encoding="utf-8")
    p2.write_text(block, encoding="utf-8")
    chosen = subprocess.check_output(runner+["choose",str(p1),str(ca),str(p2),str(cb)], text=True)
    assert chosen in (auto,block), "selection must not invent or combine text"
    assert normalize(expected) in normalize(chosen), (label, chosen)
    print(f"{label}: AUTO={ca} complete={normalize(expected) in normalize(auto)}, BLOCK={cb}, selected={normalize(chosen)}")
    return normalize(expected) in normalize(auto)

missing = 0
for name, size, rows, expected in fixtures:
    im = Image.new("RGB",size,"white")
    draw=ImageDraw.Draw(im)
    for x,y,fs,text in rows:
        draw.text((x,y),text,font=ImageFont.truetype(a.font,fs),fill="black")
    path=a.work/(name+".png")
    im.save(path)
    if not test(path,expected,name):
        missing+=1

# Transparent black lettering: old RGB-only path gives solid black, new composite retains ink.
im=Image.new("RGBA",(540,100),(0,0,0,0))
ImageDraw.Draw(im).text((12,20),"Ответ: проверяемый",font=ImageFont.truetype(a.font,30),fill=(0,0,0,255))
old=im.convert("RGB")
assert old.getextrema() == ((0,0),(0,0),(0,0))
white=Image.new("RGBA",im.size,"white")
white.alpha_composite(im)
path=a.work/"transparent.png"
white.convert("RGB").save(path)
test(path,"Ответ: проверяемый","transparent-composite")
# Photo path scales small captures before OCR; include the cropped-letter size used by app.
resized=Image.open(a.work/"one_letter.png").resize((2200,2200),Image.Resampling.BILINEAR)
path=a.work/"one_letter_scaled.png"; resized.save(path)
test(path,"Я","photo-scaled-letter")
# Distinct columns: an alternate page segmentation may mix reading order.
# Do not choose an alternate merely because it has the same words in a different order.
columns=Image.new("RGB",(1250,520),"white")
draw=ImageDraw.Draw(columns)
font=ImageFont.truetype(a.font,27)
for y,l,r in [(30,"Первое задание","Второе задание"),(115,"Левый вариант один","Правый вариант один"),
              (200,"Левый вариант два","Правый вариант два")]:
    draw.text((40,y),l,font=font,fill="black")
    draw.text((690,y),r,font=font,fill="black")
path=a.work/"columns.png"; columns.save(path)
test(path,"Первое задание","two-columns")
print(f"Real offline OCR fixtures: PASS; AUTO missed target in {missing}/{len(fixtures)} originals on this host")
