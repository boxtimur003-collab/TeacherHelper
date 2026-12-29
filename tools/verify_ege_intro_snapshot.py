#!/usr/bin/env python3
"""Independent exact append proof for six linked EGE introductory text sets."""
from collections import Counter
from pathlib import Path
import hashlib
import re
import sys
from verify_oge4_matching_snapshot import read_snapshot, totals, norm, unique_questions

OLD_SHA = "e4873d70348c55ecbe81d0c65dea849748a5601eab93a1d4120a8e82e7c251d7"
REVIEWED = {
    "map-scale": ("а", "135", "134"),
    "exhibition-registration": ("оно", "234", "235"),
    "library-club": ("же", "235", "124"),
    "station-morning": ("ничего", "1234", "235"),
    "water-filtration": ("но", "14", "135"),
    "excursion-letter": ("кто", "235", "134"),
}
MARKED = {
    "map-scale": ["МАСШТАБ", "ЛИСТЕ", "СНИМКЕ", "ПОЛОСА", "ЛИНИЯ"],
    "exhibition-registration": ["ПОРЯДОК", "ЗАЯВКА", "СРОК", "ПОДТВЕРЖДЕНИЕ", "НОМЕР"],
    "library-club": ["ЦЕННОСТЬ", "ВСТРЕЧАЮТСЯ", "ОБЪЯВЛЕНИЙ", "ЧАС", "ПЛОЩАДКОЙ"],
    "station-morning": ["СКАМЬЕ", "РЕЛЬСОВ", "СИГНАЛ", "ПЕРРОН", "СТЕКЛУ"],
    "water-filtration": ["ФИЛЬТР", "СЛОЙ", "РАЗМЕР", "МАТЕРИАЛОМ", "ЧИСТОТУ"],
    "excursion-letter": ["ЛИСТА", "СОСТАВА", "ВЕДОМОСТЬ", "ПРОПУСКОВ", "ВРЕМЕНИ"],
}

def main(old_path, new_path, unkeyed=None, key_file=None):
    assert hashlib.sha256(Path(old_path).read_bytes()).hexdigest() == OLD_SHA
    old, new = read_snapshot(old_path), read_snapshot(new_path)
    assert len(old) == 2924 and len(new) == 2942
    assert list(new.items())[:2924] == list(old.items()), "one or more original records/order changed"
    assert totals(new) - totals(old) == Counter({("EGE", 1): 6, ("EGE", 2): 6, ("EGE", 3): 6})
    assert sum(value >= 100 for value in totals(new).values()) == 24
    unique_questions(new)
    expected = [f"head-v2-{slug}-{number}" for slug in REVIEWED for number in range(1,4)]
    assert list(new)[2924:] == expected
    previous_bodies = {norm(q[2].split("\n\n", 1)[-1]) for q in old.values() if q[0] == "EGE" and q[1] == 1}
    bodies = set()
    printed, keys = [], []
    for slug, answers in REVIEWED.items():
        rows = [new[f"head-v2-{slug}-{n}"] for n in range(1,4)]
        plain = rows[0][2].split("\n\n",1)[1]
        marked = rows[1][2].split("\n\n",1)[1]
        assert len(plain) > 200 and plain.count("<...>") == 1
        assert norm(plain) not in previous_bodies and norm(plain) not in bodies
        bodies.add(norm(plain))
        assert marked.lower() == plain.lower() and rows[2][2].split("\n\n",1)[1] == plain
        assert re.findall(r"[А-ЯЁ]{2,}", marked) == MARKED[slug]
        for n, (row, answer) in enumerate(zip(rows, answers), 1):
            exam, number, prompt, opts, key, note, multi, alternatives, ordered, passage = row
            assert (exam,number,key,multi,alternatives,ordered,passage) == ("EGE",n,answer,n>1,(),False,f"head-v2-{slug}")
            assert prompt.count("<...>") == 1 and "[[" not in prompt and "]]" not in prompt
            assert note not in prompt and len(note)>30
            if n==1: assert not opts
            else:
                assert len(opts)==5 and len(set(opts))==5 and len(note.splitlines())==5
                for pos, line in enumerate(note.splitlines(),1):
                    assert line.startswith(f"{pos}) {'Верно' if str(pos) in answer else 'Неверно'}.")
            printed.extend([f"[{slug} №{n}]",prompt,*[f"{i}) {opt}" for i,opt in enumerate(opts,1)],"Ответ: __________",""])
            keys.extend([f"[{slug} №{n}] {answer}",note,""])
    if unkeyed:Path(unkeyed).write_text("\n".join(printed),encoding="utf-8")
    if key_file:Path(key_file).write_text("\n".join(keys),encoding="utf-8")
    assert len(bodies)==6
    assert Counter({exam:sum(v[0]==exam for v in new.values()) for exam in ("EGE","OGE")})==Counter({"EGE":2282,"OGE":660})
    print("EGE INTRO APPEND PASS: every one of 2924 prior decoded records and order unchanged; exactly 18 new records, 6 distinct linked passages, 5 marked words each, fixed reviewed keys; 2942 total, EGE1–3=18 each, OGE4=100, 24/37 topics >=100.")
    print("Snapshot SHA256:",hashlib.sha256(Path(new_path).read_bytes()).hexdigest())

if __name__ == "__main__":
    if len(sys.argv) not in (3,4,5):
        sys.exit("Usage: verify_ege_intro_snapshot.py OLD_2924_SNAPSHOT NEW_SNAPSHOT [UNKEYED] [KEYS]")
    main(*sys.argv[1:])
