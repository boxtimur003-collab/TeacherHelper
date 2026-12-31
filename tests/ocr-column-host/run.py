import ctypes as C, subprocess, pathlib, argparse, hashlib
from PIL import Image,ImageDraw,ImageFont
parser=argparse.ArgumentParser(description='Offline exact-model numbered two-column preview test; never sends or changes original text.')
parser.add_argument('--model',type=pathlib.Path,required=True,help='Directory containing bundled rus.traineddata')
parser.add_argument('--work',type=pathlib.Path,required=True)
parser.add_argument('--policy-jar',type=pathlib.Path,required=True)
parser.add_argument('--column-jar',type=pathlib.Path,required=True)
args=parser.parse_args()
p=args.work.resolve();p.mkdir(parents=True,exist_ok=True)
raw_model=(args.model/'rus.traineddata').read_bytes()
assert hashlib.sha1(f'blob {len(raw_model)}\0'.encode()+raw_model).hexdigest()=='702e3c43c863cf3325002c9d2cc38045e01314a9', 'exact shipped model required'
policy_jar=str(args.policy_jar.resolve());column_jar=str(args.column_jar.resolve())
lib=C.CDLL('libtesseract.so.5')
def fn(name,types,ret):
    f=getattr(lib,name);f.argtypes=types;f.restype=ret;return f
ptr=C.c_void_p; st=C.c_char_p; i=C.c_int
new=fn("TessBaseAPICreate",[],ptr); init=fn("TessBaseAPIInit3",[ptr,st,st],i)
setv=fn("TessBaseAPISetVariable",[ptr,st,st],C.c_bool); mode=fn("TessBaseAPISetPageSegMode",[ptr,i],None)
setim=fn("TessBaseAPISetImage",[ptr,ptr,i,i,i,i],None); get=fn("TessBaseAPIGetUTF8Text",[ptr],ptr); conf=fn("TessBaseAPIMeanTextConf",[ptr],i)
delt=fn("TessDeleteText",[ptr],None); end=fn("TessBaseAPIDelete",[ptr],None)
model=str(args.model.resolve()).encode()
left=["1. Прочитайте предложение.","Над рекой поднимался туман.","Выпишите имя существительное.","Объясните выбор окончания."]
right=["2. Прочитайте следующий текст.","Солнце скрывалось за облаками.","Выпишите имя прилагательное.","Определите его род и число."]
def norm(t):return ' '.join(t.split())
def read(t,im,m):
    mode(t,m); raw=C.create_string_buffer(im.tobytes());setim(t,raw,im.width,im.height,1,im.width)
    val=get(t); s=C.string_at(val).decode();delt(val);return s,conf(t)
def select(a,b):
    (p/'auto.txt').write_text(a[0]);(p/'block.txt').write_text(b[0])
    return subprocess.check_output(['java','-jar',policy_jar,'choose',str(p/'auto.txt'),str(a[1]),str(p/'block.txt'),str(b[1])],text=True)
for fontname in ['DejaVuSans','DejaVuSerif']:
    font=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/'+fontname+'.ttf',30)
    for gap in [55,130,260]:
        for spacing in [43,90]:
            w=int(max(font.getlength(x) for x in left));x2=60+w+gap
            im=Image.new('L',(x2+int(max(font.getlength(x) for x in right))+60,spacing*5+100),255)
            d=ImageDraw.Draw(im)
            for n,(l,r) in enumerate(zip(left,right)):
                d.text((60,44+n*spacing),l,font=font,fill=0);d.text((x2,44+n*spacing),r,font=font,fill=0)
            t=new();assert init(t,model,b'rus')==0;assert setv(t,b'preserve_interword_spaces',b'1');assert setv(t,b'user_defined_dpi',b'300')
            a=read(t,im,3);b=read(t,im,6);s=select(a,b);end(t)
            exp=norm(' '.join(left+right));ok=norm(s)==exp
            (p/'raw.txt').write_text(s); s=subprocess.check_output(['java','-jar',policy_jar,'clean',str(p/'raw.txt')],text=True); (p/'original.txt').write_text(s); fixed=subprocess.check_output(['java','-jar',column_jar,str(p/'original.txt')],text=True); assert norm(fixed)==exp; assert sorted(s.split())==sorted(fixed.split()); assert (p/'original.txt').read_text()==s; print(fontname,gap,spacing,'AUTO',a[1],norm(a[0])==exp,'BLOCK',b[1],norm(b[0])==exp,'SELECTED',ok,'PREVIEW exact=True original unchanged',flush=True)


# Actual single-column and ordinary two-column table; no automatic layout change.
for label,rows in [
 ("plain",[(60,30,"1. Прочитайте текст."),(60,85,"Над рекой поднимался туман."),(60,140,"Выпишите существительное.")]),
 ("table",[(60,30,"Имя"),(600,30,"Признак"),(60,85,"Дом"),(600,85,"предмет"),(60,140,"Синий"),(600,140,"цвет")])]:
    im=Image.new("L",(1100,240),255);draw=ImageDraw.Draw(im);font=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf',30)
    for x,y,tx in rows: draw.text((x,y),tx,font=font,fill=0)
    t=new();assert init(t,model,b'rus')==0;assert setv(t,b'preserve_interword_spaces',b'1');assert setv(t,b'user_defined_dpi',b'300')
    a=read(t,im,3);b=read(t,im,6);s=select(a,b);end(t)
    (p/'original.txt').write_text(s);fixed=subprocess.check_output(['java','-jar',column_jar,str(p/'original.txt')],text=True)
    assert fixed=='';assert (p/'original.txt').read_text()==s
    print(label,'preview unavailable, original unchanged',repr(s),flush=True)
