#!/usr/bin/env python3
"""Check all theme tokens against WCAG AA text contrast, including a conservative
bound where both translucent background glows overlap at peak intensity."""
from pathlib import Path
import re
def rgb(s): return tuple(int(s[i:i+2],16)/255 for i in (0,2,4))
def luminance(c):
    return sum(k*(v/12.92 if v<=.04045 else ((v+.055)/1.055)**2.4) for k,v in zip((.2126,.7152,.0722),c))
def contrast(a,b):
    low, high=sorted((luminance(a),luminance(b)))
    return (high+.05)/(low+.05)
def mix(a,b,f): return tuple(x*(1-f)+y*f for x,y in zip(a,b))
root=Path(__file__).resolve().parents[1]
source=(root/'app/src/main/java/ru/teacher/helper/LiveThemes.kt').read_text()
names=set()
for line in source.splitlines():
    if not line.strip().startswith('preset("'): continue
    name=line.split('"')[1]
    assert name not in names
    names.add(name)
    bg,surface,text,muted,primary,on,secondary,a,b=map(rgb,re.findall(r'0x([0-9A-F]{6})',line))
    dark='true' in line
    strength=.34 if dark else .46
    worst=mix(mix(bg,a,strength),b,strength*.8)
    pairs=[(text,bg),(text,surface),(muted,surface),(muted,worst),(text,worst),(primary,on),(secondary,on),(primary,surface),(text,mix(surface, primary,.17 if dark else .10)),(text,mix(surface,secondary,.18 if dark else .12))]
    ratios=[contrast(x,y) for x,y in pairs]
    assert min(ratios)>=4.5, (name,ratios)
    print(f'{name}: minimum contrast {min(ratios):.2f}:1')
assert len(names)==9, names
print('9 presets pass contrast checks')
