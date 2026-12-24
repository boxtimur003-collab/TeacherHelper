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
    dark='true' in line
    name=(line.split('"')[1],dark)
    assert name not in names
    names.add(name)
    bg,surface,text,muted,primary,on,secondary,a,b=map(rgb,re.findall(r'0x([0-9A-F]{6})',line))
    strength=.20 if dark else .38
    worst=mix(mix(bg,a,strength),b,strength*.8)
    # Decorative particles are bounded by alpha .11 and drawn at page edges.
    particle_worst=[mix(worst, c, .11) for c in (primary, secondary)]
    pairs=[(fg, layer) for fg in (text,muted) for layer in particle_worst]+[(text,bg),(text,surface),(muted,surface),(muted,worst),(text,worst),(primary,worst),(primary,on),(secondary,on),(primary,surface),(text,mix(surface, primary,.17 if dark else .10)),(text,mix(surface,secondary,.18 if dark else .12))]
    ratios=[contrast(x,y) for x,y in pairs]
    assert min(ratios)>=4.5, (name,ratios)
    print(f'{name}: minimum contrast {min(ratios):.2f}:1')
assert names=={(name,dark) for name in ("classic","neon","glass","cyber","autumn","matrix","winter","anime","minimal","gradient") for dark in (True,False)}, names
migrated={}
for line in source.splitlines():
    if '-> "live:' not in line: continue
    old,new=line.split('->')
    target=re.search(r'"live:([a-z]+)"',new).group(1)
    for key in re.findall(r'"live:([a-z]+)"',old): migrated[key]=target
assert set(migrated)=={"graphite","snow","paper","pine","ocean","lavender","sand","dusk","mint"}, migrated
assert all((target,True) in names and (target,False) in names for target in migrated.values())
print('10 launcher presets × 2 palettes pass contrast checks; all 9 legacy IDs migrate.')
