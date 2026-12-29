#!/usr/bin/env python3
"""Independent PyMorphy3/DAWG-Python exact dictionary fixture. No network.
Only run trusted pinned wheels, verify each immutable hash before extracting.
"""
import collections
import gzip
import hashlib
from pathlib import Path
import random
import re
import sys
import tempfile
import zipfile

# Hash and archive shape checks are required before reading/extracting a wheel.
if not __debug__:
    raise SystemExit("Python optimization unsupported: checks required")

if len(sys.argv)!=6:
    raise SystemExit('usage: reference-fixture.py dict.whl pymorphy3.whl dawg.whl words.txt.gz output.tsv')
files=[(sys.argv[1], '718bac64c73c10c16073a199402657283d9b64c04188b694f6d3e9b0d85440f4'),
       (sys.argv[2], '431d3b30449d282b84272a41419ffec54039065bcd08d54c1b0cf26ef61fa38b'),
       (sys.argv[3], '4941d5df081b8d6fcb4597e073a9f60d5c1ccc9d17cd733e8744d7ecfec94ef3')]
with tempfile.TemporaryDirectory() as temp:
    for path, digest in files:
        assert hashlib.sha256(Path(path).read_bytes()).hexdigest()==digest
        with zipfile.ZipFile(path) as z:
            assert all(not Path(name).is_absolute() and '..' not in Path(name).parts for name in z.namelist())
            z.extractall(temp)
    sys.path.insert(0,temp)
    import pymorphy3_dicts_ru
    from pymorphy3.opencorpora_dict.wrapper import Dictionary
    d=Dictionary(pymorphy3_dicts_ru.get_path())
    words=set('корова стали стекло печь пила косой мой три бегу бегите прочитав прочитанный читавший читая веселее белый бела обоих обоими в на или ах пять одиннадцать кто никто сороковой выше самый пошёл ёлка еж ёж все всё сверхъестественный по-новому кто-то наиболее наивкуснейший посильнее дочерьми конфетами любви дышать мёрзнет'.split())
    rng=random.Random(5417)
    reservoir=collections.defaultdict(list); seen=collections.Counter(); pattern=re.compile(r'[а-яё]+(?:-[а-яё]+)*\Z')
    with gzip.open(sys.argv[4],'rt',encoding='utf-8') as f:
        for line in f:
            x=line.strip().split('\t')[0]
            if len(x)>64 or not pattern.fullmatch(x):continue
            k=x[0]; seen[k]+=1; a=reservoir[k]
            if len(a)<200:a.append(x)
            else:
                i=rng.randrange(seen[k])
                if i<200:a[i]=x
    for group in reservoir.values():words.update(group)
    rows=[]; pos=collections.Counter()
    for x in sorted(words):
        parses=d.words.get(x)
        if not parses:continue
        result=sorted(set((d.build_normal_form(p,i,x),str(d.build_tag_info(p,i))) for p,i in parses))
        rows.extend((x,lemma,tag) for lemma,tag in result)
        pos.update(tag.split(',')[0].split()[0] for _,tag in result)
    count=len(set(x[0] for x in rows))
    assert count>=5000 and len(rows)>=9000 and len(pos)==16
    Path(sys.argv[5]).write_text(''.join('\t'.join(r)+'\n' for r in rows),encoding='utf-8')
    print('Reference:',count,'exact words,',len(rows),'lemma+tags,',len(pos),'POS categories')
