#!/usr/bin/env python3
"""Synthetic camera tilt: real model, exact Kotlin projection/selection and native threshold.
PIL substitutes for Android Bitmap scaling/white Canvas rotation in this host regression.
"""
import argparse
import csv
import os
import pathlib
import random
import subprocess
from PIL import Image, ImageDraw, ImageFont, ImageFilter, ImageOps

p=argparse.ArgumentParser()
p.add_argument('--work',type=pathlib.Path,required=True)
p.add_argument('--model',type=pathlib.Path,required=True)
p.add_argument('--font',default='/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf')
p.add_argument('runner',nargs=argparse.REMAINDER)
a=p.parse_args(); runner=a.runner[1:] if a.runner[0]=='--' else a.runner
root=pathlib.Path(__file__).resolve().parent.parent
bridge=a.work/'skew-binarize-host'
subprocess.run([os.environ.get('CXX','c++'),'-std=c++17','-O2',str(root/'tests/reference/OcrBinarizeHost.cpp'),'-o',str(bridge)],check=True)
env=dict(os.environ,OMP_THREAD_LIMIT='1')
lines=['Задание № 10. Укажите все варианты.','На берегу реки растёт высокая сосна.','Подберите проверочное слово к корню.','В тетради запишите подробное объяснение.']
expected=' '.join(lines)
base=Image.new('L',(1000,340),255); d=ImageDraw.Draw(base)
for i,t in enumerate(lines): d.text((24,22+i*66),t,font=ImageFont.truetype(a.font,35),fill=0,anchor='lt')
raw=a.work/'skew-raw.gray'; gray=a.work/'skew-stretch.gray'; binary=a.work/'skew-binary.gray'; png=a.work/'skew.png'; f1=a.work/'skew-first.txt'; f2=a.work/'skew-other.txt'

def call(*args): return subprocess.check_output(runner+list(map(str,args)),text=True)
def prepare(im):
    long_side=max(im.size)
    scale=2200/long_side if long_side<1800 else 3000/long_side if long_side>3000 else 1
    scale=min(scale,(8_000_000/(im.width*im.height))**0.5)
    if abs(scale-1)>0.02: im=im.resize((round(im.width*scale),round(im.height*scale)),Image.Resampling.BILINEAR)
    w,h=im.size; raw.write_bytes(im.tobytes())
    uneven=call('lighting',w,h,raw)=='true'
    call('stretch',raw,gray)
    subprocess.run([str(bridge),str(w),str(h),str(gray),str(binary)],check=True)
    old,new=map(float,call('skew',w,h,binary).split())
    return Image.frombytes('L',(w,h),gray.read_bytes()),uneven,old,new

def read(im,mode):
    im.save(png)
    cmd=['tesseract',str(png),'stdout','--tessdata-dir',str(a.model.resolve()),'-l','rus','--psm',str(mode),'-c','user_defined_dpi=300','-c','preserve_interword_spaces=1']
    text=subprocess.check_output(cmd,text=True,stderr=subprocess.DEVNULL,env=env)
    tsv=subprocess.check_output(cmd+['-c','tessedit_create_tsv=1'],text=True,stderr=subprocess.DEVNULL,env=env)
    vals=[float(r['conf']) for r in csv.DictReader(tsv.splitlines(),delimiter='\t') if r.get('conf') and float(r['conf'])>=0]
    return text,round(sum(vals)/len(vals)) if vals else 0

def recognize(im,uneven,angle):
    if abs(angle)>=0.4: im=im.rotate(angle,Image.Resampling.BILINEAR,expand=False,fillcolor=255)
    auto,ca=read(im,3); block,cb=read(im,6)
    f1.write_text(auto); f2.write_text(block)
    mode=int(call('mode',f1,ca,f2,cb)); text,conf=(auto,ca) if mode==3 else (block,cb)
    if uneven or not text.strip() or conf<86:
        w,h=im.size; gray.write_bytes(im.tobytes())
        subprocess.run([str(bridge),str(w),str(h),str(gray),str(binary)],check=True)
        alt,ac=read(Image.frombytes('L',(w,h),binary.read_bytes()),mode)
        f1.write_text(text);f2.write_text(alt)
        text=call('binary',f1,conf,f2,ac,str(uneven).lower())
    f1.write_text(text)
    return ' '.join(call('clean',f1).split())

# Same genuine source text, camera rotation in both directions. The original
# source image is not changed by selection. Do not select any expected text.
for angle in (0,4,-4,10,12,15,-12,-15):
    im=base.rotate(-angle,Image.Resampling.BICUBIC,expand=True,fillcolor=255)
    gray_im,uneven,old,new=prepare(im)
    atext=recognize(gray_im,uneven,old); btext=recognize(gray_im,uneven,new)
    print(f'tilt {angle:+}: baseline angle={old:+}, candidate={new:+}; old={atext!r}; new={btext!r}',flush=True)
    assert abs(new-angle)<=0.5,(angle,new)
    if abs(angle)>6: assert atext!=expected,(angle,atext)
    else: assert atext==btext,(angle,atext,btext)
    assert btext==expected,(angle,btext)

# A simple mirrored stored raster, corrected as per EXIF orientation 2 before
# projection, must remain upright and stable; the existing EXIF tests cover all 8 matrices.
restored=ImageOps.mirror(ImageOps.mirror(base)); _,_,old,new=prepare(restored)
assert old==new==0
g,uneven,_,new=prepare(restored); assert recognize(g,uneven,new)==expected
# Same horizontal lighting gradient as a printed photo, no geometric tilt.
shadow=base.copy(); w,h=shadow.size
shadow.putdata([int(0.45*v+30+105*((i%w)/(w-1))) for i,v in enumerate(base.getdata())]);shadow=shadow.filter(ImageFilter.GaussianBlur(0.8))
g,uneven,old,new=prepare(shadow);assert uneven and new==0,(uneven,old,new)
assert recognize(g,uneven,new)==recognize(g,uneven,old)
shadow=base.copy(); shadow.putdata([int(0.45*v+30+105*((i//w)/(h-1))) for i,v in enumerate(base.getdata())]);shadow=shadow.filter(ImageFilter.GaussianBlur(0.8))
g,uneven,old,new=prepare(shadow);assert uneven and new==0,(uneven,old,new)
assert recognize(g,uneven,new)==recognize(g,uneven,old)
# No text, no strong projection; reject the all-white or seeded sparse-noise image.
blank=Image.new('L',base.size,255);_,_,_,new=prepare(blank);assert new==0
noise=blank.copy(); rng=random.Random(9201); d=ImageDraw.Draw(noise)
for _ in range(600):d.point((rng.randrange(noise.width),rng.randrange(noise.height)),fill=0)
_,_,_,new=prepare(noise);assert new==0,new
# Single diagonal decoration is not multiple measured text lines; no broad correction.
stripe=blank.copy();d=ImageDraw.Draw(stripe);d.rectangle((20,150,950,155),fill=0)
stripe=stripe.rotate(-12,Image.Resampling.BICUBIC,expand=True,fillcolor=255);_,_,old,new=prepare(stripe); assert new==0,(old,new)
# Prior model fixtures are written by test-ocr-model.py, earlier in the suite.
# For ordinary geometry check that the new projection does not trigger a broad
# correction, and if a weak legacy angle is now rejected, verify actual OCR.
for name in ('small_islands','worksheet','one_letter','ordinary','transparent','one_letter_scaled','columns'):
    g,uneven,old,new=prepare(Image.open(a.work/(name+'.png')).convert('L'))
    assert abs(new)<=6,(name,old,new)
    if old!=new:
        assert recognize(g,uneven,new)==recognize(g,uneven,old),(name,old,new)
    print(f'prior skew guard {name}: old={old}, new={new}',flush=True)
print('REAL OCR SKEW PASS: bounded two-direction tilt, upright/mild/shadow/mirror preservation, blank/noise guard')
