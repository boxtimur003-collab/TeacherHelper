#!/usr/bin/env python3
"""Verify exact old bank preservation, reviewed new keys, and linked text identity."""
from collections import Counter
from pathlib import Path
import hashlib, re, sys
from verify_oge4_matching_snapshot import read_snapshot, totals, norm, unique_questions

OLD_SHA = 'b214776001cb894359f6f7195720283ec47caead2fcd84981d8d19c842ab9bf2'
REVIEWED = {
    'thermal-touch': ('поскольку', '135', '134'),
    'corridor-lights': ('при', '235', '135'),
    'promise-time': ('те', '135', '124'),
    'stairwell-echo': ('себе', '245', '235'),
}
MARKED = {
    'thermal-touch': ['ПРЕДМЕТА','ПОВЕРХНОСТЯМ','ТЕПЛА','ПОТОКЕ','ОЩУЩЕНИЕ'],
    'corridor-lights': ['РАБОТЫ','ВХОД','КОРИДОР','КАБИНЕТ','ЗАЯВКЕ'],
    'promise-time': ['ОБЕЩАНИЕ','ПЛАНЫ','СРОК','НАПРЯЖЕНИИ','ТРУДУ'],
    'stairwell-echo': ['ПЛОЩАДКЕ','КАБИНА','ПЛЕЧОМ','ГОЛОС','СТУПЕНЕЙ'],
}

def main(old_path, new_path):
    assert hashlib.sha256(Path(old_path).read_bytes()).hexdigest() == OLD_SHA
    old, new = read_snapshot(old_path), read_snapshot(new_path)
    assert len(old) == 3238 and len(new) == 3250
    assert list(new.items())[:3238] == list(old.items()), 'prior records/order changed'
    assert totals(new) - totals(old) == Counter({('EGE',n):4 for n in (1,2,3)})
    assert Counter(v[0] for v in new.values()) == Counter({'EGE':2480,'OGE':770})
    assert all(totals(new)[('EGE',n)] == 38 for n in (1,2,3))
    assert sum(value >= 100 for value in totals(new).values()) == 25
    unique_questions(new)
    old_bodies = {norm(v[2].split('\n\n',1)[-1]) for v in old.values() if v[:2] == ('EGE',1)}
    old_keys = {v[4] for v in old.values() if v[:2] == ('EGE',1)}
    assert list(new)[3238:] == [f'head-v5-{s}-{n}' for s in REVIEWED for n in (1,2,3)]
    assert not old_keys & {v[0] for v in REVIEWED.values()}
    for slug, answers in REVIEWED.items():
        rows = [new[f'head-v5-{slug}-{n}'] for n in (1,2,3)]
        assert tuple(row[4] for row in rows) == answers
        body=rows[0][2].split('\n\n',1)[1];marked=rows[1][2].split('\n\n',1)[1]
        assert norm(body) not in old_bodies; old_bodies.add(norm(body))
        assert len(body)>200 and marked.lower()==body.lower() and rows[2][2].split('\n\n',1)[1]==body
        assert re.findall(r'[А-ЯЁ]{2,}',marked)==MARKED[slug]
        for n,row in enumerate(rows,1):
            exam,number,prompt,opts,key,note,multi,alternatives,ordered,passage=row
            assert (exam,number,key,multi,alternatives,ordered,passage)==('EGE',n,answers[n-1],n>1,(),False,f'head-v5-{slug}')
            assert prompt.count('<...>') == 1 and '[[' not in prompt and ']]' not in prompt and note not in prompt
            if n==1: assert not opts
            else:
                assert len(opts)==5 and len(set(opts))==5 and len(note.splitlines())==5
                for pos,line in enumerate(note.splitlines(),1):
                    assert line.startswith(f"{pos}) {'Верно' if str(pos) in key else 'Неверно'}.")
        print(slug, answers, MARKED[slug])
    print('PASS exact previous 3238; unique 12 new rows, four linked texts; EGE 2480, OGE 770; 38 each 1–3, 25/37 categories >=100')
    print('SHA256:',hashlib.sha256(Path(new_path).read_bytes()).hexdigest())

if __name__ == '__main__':
    if len(sys.argv)!=3: sys.exit('Usage: verify_ege_intro_further_snapshot.py OLD_3238 NEW_3250')
    main(*sys.argv[1:])
