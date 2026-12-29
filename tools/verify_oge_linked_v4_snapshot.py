#!/usr/bin/env python3
"""Independent exact append proof for six OGE practice bundles (2–3/10–12)."""
from collections import Counter
from pathlib import Path
import hashlib
import re
import sys
from verify_oge4_matching_snapshot import read_snapshot, totals, norm, unique_questions

OLD_SHA = "8b13873ff6923ebb33debca3ab5729f822c843e83443c88ea6dc0cca0293834c"
NUMBERS = (2,3,10,11,12)
REVIEWED = {
    "courtyard-sketch": ("124","134","135","24","набросок"),
    "bread-delivery": ("135","234","235","15","этикетками"),
    "quiet-boat": ("234","123","145","14","течению"),
    "choir-voices": ("134","245","134","23","темп"),
    "night-observatory": ("124","135","234","35","окуляру"),
    "silent-gesture": ("135","125","135","13","павильон"),
}
FIGURES = {"courtyard-sketch":"эпитет","bread-delivery":"фразеологизм","quiet-boat":"олицетворение","choir-voices":"метафора","night-observatory":"гипербола","silent-gesture":"сравнение"}
LEX_RANGES = {"courtyard-sketch":(7,8),"bread-delivery":(7,7),"quiet-boat":(8,8),"choir-voices":(8,8),"night-observatory":(8,8),"silent-gesture":(8,8)}

def main(old_path, new_path, unkeyed=None, key_file=None):
    assert hashlib.sha256(Path(old_path).read_bytes()).hexdigest() == OLD_SHA
    old, new = read_snapshot(old_path), read_snapshot(new_path)
    assert len(old) == 3132 and len(new) == 3162
    assert list(new.items())[:3132] == list(old.items()), "one or more original records/order changed"
    assert totals(new) - totals(old) == Counter({("OGE", n):6 for n in NUMBERS})
    assert sum(value >= 100 for value in totals(new).values()) == 25
    unique_questions(new)
    expected = [f"oge-v4-{slug}-{number}" for slug in REVIEWED for number in NUMBERS]
    assert list(new)[3132:] == expected
    previous_bodies = {norm(q[2].split("\n\n", 1)[-1]) for q in old.values() if q[0] == "OGE" and q[1] in NUMBERS}
    bodies = set()
    printed, keys = [], []
    for slug, answers in REVIEWED.items():
        rows = [new[f"oge-v4-{slug}-{n}"] for n in NUMBERS]
        syntax = rows[0][2].split("\n\n",1)[1]
        reading = rows[2][2].split("\n\n",1)[1]
        assert rows[1][2].split("\n\n",1)[1] == syntax
        assert rows[3][2].split("\n\n",1)[1] == rows[4][2].split("\n\n",1)[1] == reading
        assert len(syntax.splitlines()) == 5 and len(reading.splitlines()) == 12
        assert [x.split(' ',1)[0] for x in syntax.splitlines()] == [f'({i})' for i in range(1,6)]
        assert [x.split(' ',1)[0] for x in reading.splitlines()] == [f'({i})' for i in range(1,13)]
        for body in (syntax,reading):
            assert norm(body) not in previous_bodies and norm(body) not in bodies
            bodies.add(norm(body))
        assert set(rows[3][3]).issubset(set(reading.splitlines())) and FIGURES[slug] in rows[3][2].split("\n\n",1)[0]
        lo, hi = LEX_RANGES[slug]
        selected = " ".join(reading.splitlines()[lo-1:hi]).lower()
        assert len(re.findall(r"(?<![а-яё])" + re.escape(rows[4][4]) + r"(?![а-яё])", selected)) == 1
        for n, (row, answer) in zip(NUMBERS, zip(rows, answers)):
            exam, number, prompt, opts, key, note, multi, alternatives, ordered, passage = row
            assert (exam,number,key,multi,alternatives,ordered,passage) == ("OGE",n,answer,n!=12,(),False,f"oge-v4-{slug}")
            assert note not in prompt and len(note)>30
            if n==12: assert not opts
            else:
                assert len(opts)==5 and len(set(opts))==5 and len(note.splitlines())==5
                for pos, line in enumerate(note.splitlines(),1):
                    assert line.startswith(f"{pos}) {'Верно' if str(pos) in answer else 'Неверно'}.")
            printed.extend([f"[{slug} №{n}]",prompt,*[f"{i}) {opt}" for i,opt in enumerate(opts,1)],"Ответ: __________",""])
            keys.extend([f"[{slug} №{n}] {answer}",note,""])
    if unkeyed:Path(unkeyed).write_text("\n".join(printed),encoding="utf-8")
    if key_file:Path(key_file).write_text("\n".join(keys),encoding="utf-8")
    assert len(bodies)==12
    assert Counter({exam:sum(v[0]==exam for v in new.values()) for exam in ("EGE","OGE")})==Counter({"EGE":2412,"OGE":750})
    print("OGE LINKED APPEND PASS: every one of 3132 prior decoded records and order unchanged; exactly 30 new records, 12 distinct linked syntax/reading passages, fixed reviewed keys; 3162 total, OGE2/3/10/11/12=30 each, OGE4=100, 25/37 topics >=100. Separate exposition and legacy writing mapping verified by Kotlin host.")
    print("Snapshot SHA256:",hashlib.sha256(Path(new_path).read_bytes()).hexdigest())

if __name__ == "__main__":
    if len(sys.argv) not in (3,4,5):
        sys.exit("Usage: verify_oge_linked_snapshot.py OLD_3132_SNAPSHOT NEW_SNAPSHOT [UNKEYED] [KEYS]")
    main(*sys.argv[1:])
