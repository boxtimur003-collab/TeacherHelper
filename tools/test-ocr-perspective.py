#!/usr/bin/env python3
"""Synthetic perspective QA: actual Russian OCR, exact measured Kotlin corners and selector.
PIL approximates Android Bitmap scale/rotate/projective Canvas transform. No expected text selection.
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
        chosen=call('binary',f1,conf,f2,ac,str(uneven).lower())
        if chosen==alt and chosen!=text: conf=ac
        text=chosen
    return text,conf


# Eight-equation projective mapping; pure Python keeps the host suite's dependencies unchanged.
def coefficients(dst,src):
    m=[]
    for (x,y),(u,v) in zip(dst,src):
        m += [[x,y,1,0,0,0,-u*x,-u*y,u],[0,0,0,x,y,1,-v*x,-v*y,v]]
    for i in range(8):
        pivot=max(range(i,8),key=lambda j:abs(m[j][i]));m[i],m[pivot]=m[pivot],m[i]
        v=m[i][i];assert abs(v)>1e-10
        m[i]=[x/v for x in m[i]]
        for j in range(8):
            if j==i:continue
            v=m[j][i];m[j]=[x-v*y for x,y in zip(m[j],m[i])]
    return tuple(row[-1] for row in m)

source=[(0,0),(1000,0),(1000,340),(0,340)]
quads={"mild":[(180,80),(1000,110),(1060,460),(100,450)],"stronger":[(280,80),(900,120),(1100,500),(60,460)],"side-angle":[(100,60),(1030,170),(900,530),(120,380)],"opposite":[(65,70),(1090,60),(910,430),(250,500)]}
def scaled(im):
    ln=max(im.size);s=2200/ln if ln<1800 else 3000/ln if ln>3000 else 1
    s=min(s,(8_000_000/(im.width*im.height))**0.5)
    return im.resize((round(im.width*s),round(im.height*s)),Image.Resampling.BILINEAR) if abs(s-1)>.02 else im

def outline(im):
    raw.write_bytes(im.tobytes());out=call('outline',im.width,im.height,raw)
    if out=='none':return None
    w,h,*v=map(float,out.split());assert w*h<=8_000_000
    return int(w),int(h),list(zip(v[::2],v[1::2]))

def clean(text):
    f1.write_text(text);return ' '.join(call('clean',f1).split())

def select(first,other):
    f1.write_text(first[0]);f2.write_text(other[0]);mode=int(call('mode',f1,first[1],f2,other[1]))
    return first if mode==3 else other

def perspective(im):
    original=scaled(im)
    q=outline(original) # only measured pixels, never fixture corner coordinates
    g,uneven,old,new=prepare(original);first=recognize(g,uneven,new)
    result=first;retried=False
    if first[1]<86 and q is not None:
        w,h,c=q;dest=[(0,0),(w,0),(w,h),(0,h)]
        fixed=original.transform((w,h),Image.Transform.PERSPECTIVE,coefficients(dest,c),Image.Resampling.BICUBIC,fillcolor=255)
        g,uneven,old,new=prepare(fixed);result=select(first,recognize(g,uneven,new));retried=True
    return clean(first[0]),clean(result[0]),first[1],result[1],retried,q

for name,quad in quads.items():
    im=base.transform((1200,570),Image.Transform.PERSPECTIVE,coefficients(quad,source),Image.Resampling.BICUBIC,fillcolor=50)
    old,new,oc,nc,retry,q=perspective(im)
    print(f'perspective {name}: outline={q is not None}, retry={retry}, confidence {oc}->{nc}; old={old!r}; new={new!r}',flush=True)
    if name in ('stronger','opposite'): assert old!=expected and new==expected and retry,(name,old,new)
    elif name=='mild':assert old==new==expected and not retry
    else:assert not retry and new==old # uncertain/high-confidence side-angle is untouched

# Negative geometry: sheet cropped by image boundary, two separated sheets, ordinary
# or tilted white backgrounds, blurred/uneven-lit text, bright outside annotation,
# black-border rectangle without perspective, dark noise and a line/shape.
neg={"ordinary":base,"tilted":base.rotate(-12,Image.Resampling.BICUBIC,expand=True,fillcolor=255),"blur":base.filter(ImageFilter.GaussianBlur(2)),"mirror-restored":ImageOps.mirror(ImageOps.mirror(base)),"frame":ImageOps.expand(base,border=100,fill=30)}
neg['cropped']=base.transform((900,400),Image.Transform.PERSPECTIVE,coefficients([(-20,20),(850,40),(880,390),(-40,380)],source),Image.Resampling.BICUBIC,fillcolor=50)
two=Image.new('L',(1200,570),50);two.paste(base.resize((490,230)),(50,90));two.paste(base.resize((490,230)),(660,200));neg['two-sheets']=two
strong=base.transform((1200,570),Image.Transform.PERSPECTIVE,coefficients(quads['stronger'],source),Image.Resampling.BICUBIC,fillcolor=50)
annotated=strong.copy();ImageDraw.Draw(annotated).rectangle((30,30,95,85),fill=240);neg['outside-annotation']=annotated
shape=Image.new('L',(1200,570),50);ImageDraw.Draw(shape).ellipse((100,80,1100,490),fill=240);neg['ellipse']=shape
shadow=base.copy();w,h=shadow.size;shadow.putdata([int(.45*v+30+105*((i%w)/(w-1))) for i,v in enumerate(base.getdata())]);neg['shadow']=shadow
for name,im in neg.items():
    assert outline(scaled(im)) is None,name
    print('outline rejected',name,flush=True)
for name in ('small_islands','worksheet','one_letter','ordinary','transparent','one_letter_scaled','columns'):
    assert outline(scaled(Image.open(a.work/(name+'.png')).convert('L'))) is None,name
print('REAL OCR PERSPECTIVE PASS: two measured strong outlines recover exact Russian, uncertain/mild cases unchanged; prior and adversarial no-page fixtures rejected')
