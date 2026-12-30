#!/usr/bin/env python3
"""Independent exact append proof for six OGE practice bundles (2–3/10–12)."""
from collections import Counter
from pathlib import Path
import hashlib
import re
import sys
from verify_oge4_matching_snapshot import read_snapshot, totals, norm, unique_questions

OLD_SHA = "a796cfc49564c60510666b7a7536db6eabfc077b8c575a2722bf2769242bc527"
NUMBERS = (2,3,10,11,12)
REVIEWED = {
    "station-map": ("135","245","125","24","указатель"),
    "clear-poster": ("134","234","245","14","отзыв"),
    "rain-observation": ("245","135","134","25","блокнотом"),
    "skating-rink": ("134","345","235","24","пометку"),
    "voice-recording": ("124","245","134","24","расшифровку"),
    "seed-exchange": ("235","135","134","34","черенок"),
}
FIGURES = {"station-map":"сравнение","clear-poster":"фразеологизм","rain-observation":"олицетворение","skating-rink":"гипербола","voice-recording":"сравнение","seed-exchange":"метафора"}
LEX_RANGES = {"station-map":(4,6),"clear-poster":(8,9),"rain-observation":(1,3),"skating-rink":(8,8),"voice-recording":(5,6),"seed-exchange":(4,6)}

def main(old_path, new_path, unkeyed=None, key_file=None):
    assert hashlib.sha256(Path(old_path).read_bytes()).hexdigest() == OLD_SHA
    old, new = read_snapshot(old_path), read_snapshot(new_path)
    assert len(old) == 3070 and len(new) == 3100
    assert list(new.items())[:3070] == list(old.items()), "one or more original records/order changed"
    assert totals(new) - totals(old) == Counter({("OGE", n):6 for n in NUMBERS})
    assert sum(value >= 100 for value in totals(new).values()) == 25
    unique_questions(new)
    expected = [f"oge-v3-{slug}-{number}" for slug in REVIEWED for number in NUMBERS]
    assert list(new)[3070:] == expected
    previous_bodies = {norm(q[2].split("\n\n", 1)[-1]) for q in old.values() if q[0] == "OGE" and q[1] in NUMBERS}
    bodies = set()
    printed, keys = [], []
    for slug, answers in REVIEWED.items():
        rows = [new[f"oge-v3-{slug}-{n}"] for n in NUMBERS]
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
            assert (exam,number,key,multi,alternatives,ordered,passage) == ("OGE",n,answer,n!=12,(),False,f"oge-v3-{slug}")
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
    assert Counter({exam:sum(v[0]==exam for v in new.values()) for exam in ("EGE","OGE")})==Counter({"EGE":2380,"OGE":720})
    print("OGE LINKED APPEND PASS: every one of 3070 prior decoded records and order unchanged; exactly 30 new records, 12 distinct linked syntax/reading passages, fixed reviewed keys; 3100 total, OGE2/3/10/11/12=24 each, OGE4=100, 25/37 topics >=100. Separate exposition and legacy writing mapping verified by Kotlin host.")
    print("Snapshot SHA256:",hashlib.sha256(Path(new_path).read_bytes()).hexdigest())

if __name__ == "__main__":
    if len(sys.argv) not in (3,4,5):
        sys.exit("Usage: verify_oge_linked_snapshot.py OLD_3070_SNAPSHOT NEW_SNAPSHOT [UNKEYED] [KEYS]")
    main(*sys.argv[1:])
