#!/usr/bin/env python3
"""Synthetic JPEG EXIF regression, using product coefficients and packaged Russian OCR model.
Run from anywhere: python3 run.py --kotlinc /path/to/kotlinc --stdlib /path/to/kotlin-stdlib.jar
Requires Python Pillow, DejaVu Sans, Java and Tesseract. No network or personal photos.
"""
import argparse
from pathlib import Path
import subprocess
import tempfile
from PIL import Image,ImageDraw,ImageFont

p=argparse.ArgumentParser()
p.add_argument('--kotlinc',required=True,type=Path)
p.add_argument('--stdlib',required=True,type=Path)
p.add_argument('--font',default='/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf')
args=p.parse_args()
root=Path(__file__).resolve().parents[2]
product=root/'app/src/main/java/ru/teacher/helper/OcrPhotoOrientation.kt'
host=Path(__file__).with_name('OcrPhotoOrientationHost.kt')
model=root/'app/src/main/assets/tessdata'
lines=['Задание №10. Прочитайте текст.','На берегу реки растёт высокая сосна.','Подберите проверочное слово.']
expected=' '.join(lines)
T=Image.Transpose
ops={1: None,2:T.FLIP_LEFT_RIGHT,3:T.ROTATE_180,4:T.FLIP_TOP_BOTTOM,5:T.TRANSPOSE,6:T.ROTATE_90,7:T.TRANSVERSE,8:T.ROTATE_270}
with tempfile.TemporaryDirectory(prefix='teacher-ocr-orient-') as name:
    tmp=Path(name)
    im=Image.new('L',(1200,440),255); d=ImageDraw.Draw(im); font=ImageFont.truetype(args.font,44)
    for i,line in enumerate(lines): d.text((70,65+i*100),line,font=font,fill=0)
    for tag,op in ops.items():
        x=im if op is None else im.transpose(op)
        exif=Image.Exif();exif[274]=tag
        jpg=tmp/f'exif{tag}.jpg';x.save(jpg,quality=95,exif=exif)
        with Image.open(jpg) as raw:
            assert raw.getexif()[274]==tag
            raw.save(tmp/f'exif{tag}-raw.png')
    jar=tmp/'orientation.jar'
    subprocess.run([str(args.kotlinc.resolve()),'-no-stdlib','-no-reflect','-classpath',str(args.stdlib.resolve()),str(product),str(host),'-d',str(jar)],check=True)
    subprocess.run(['java','-cp',f'{jar}:{args.stdlib.resolve()}','ru.teacher.helper.OcrPhotoOrientationHostKt',str(tmp)],check=True)
    def ocr(path,psm):
        result=subprocess.run(['tesseract',str(path),'stdout','--tessdata-dir',str(model),'-l','rus','--psm',str(psm)],check=True,text=True,capture_output=True)
        return ' '.join(result.stdout.split())
    for tag in ops:
        raw=ocr(tmp/f'exif{tag}-raw.png',6)
        for psm in (3,6):
            corrected=ocr(tmp/f'exif{tag}-corrected.png',psm)
            assert corrected==expected,(tag,psm,corrected)
        if tag in (2,4,5,7): assert raw!=expected,(tag,raw)
        print(f'PASS EXIF {tag} exact tokens+punctuation in AUTO & SINGLE_BLOCK; raw exact={raw==expected}')
