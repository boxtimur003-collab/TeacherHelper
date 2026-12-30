#!/usr/bin/env python3
"""Independent exact append proof for eight linked EGE introductory text sets."""
from collections import Counter
from pathlib import Path
import hashlib
import re
import sys
from verify_oge4_matching_snapshot import read_snapshot, totals, norm, unique_questions

OLD_SHA = "31188789ca50af8c3d7ff22e7fb5322e205ba9409c52e188af21b5fccdde1569"
REVIEWED = {
    'data-compression': ('либо', '145', '135'),
    'lost-property': ('то', '235', '245'),
    'bus-quiet': ('хотя', '345', '124'),
    'cat-at-window': ('своему', '134', '145'),
    'friends-workshop': ('чьей', '135', '235'),
    'service-letter': ('ли', '245', '134'),
    'equipment-return': ('согласно', '2345', '235'),
    'paper-drying': ('чем', '135', '134'),
}
MARKED = {
    'data-compression': ['ИЗОБРАЖЕНИЯ', 'ДАННЫЕ', 'РАЗМЕР', 'МЕТОДА', 'СНИМКА'],
    'lost-property': ['ПОРЯДОК', 'МЕСТО', 'ОПИСАНИЕ', 'ОТМЕТКУ', 'ЯЧЕЙКУ'],
    'bus-quiet': ['СООБЩЕНИЯ', 'САЛОН', 'ПРОСТРАНСТВО', 'ГРОМКОСТЬ', 'ПОСТУПКОВ'],
    'cat-at-window': ['НАБЕРЕЖНОЙ', 'ОТБЛЕСКИ', 'КРЫЛЬЦУ', 'КОТ', 'КАРНИЗОМ'],
    'friends-workshop': ['СХЕМЕ', 'ПАПКИ', 'ДЕТАЛИ', 'УГОЛОК', 'РУЛЕТКУ'],
    'service-letter': ['СЛУЖБЫ', 'ЖУРНАЛ', 'ОТКЛОНЕНИЯ', 'СРОК', 'ОТЧЁТ'],
    'equipment-return': ['ГРАФИК', 'РАСПИСАНИЮ', 'КОМПЛЕКТНОСТЬ', 'ДЕФЕКТ', 'ВОЗВРАТ'],
    'paper-drying': ['ПОВЕРХНОСТИ', 'МАССЕ', 'ЛИСТ', 'СРАВНЕНИЯ', 'ДВИЖЕНИЕ'],
}

def main(old_path, new_path, unkeyed=None, key_file=None):
    assert hashlib.sha256(Path(old_path).read_bytes()).hexdigest() == OLD_SHA
    old, new = read_snapshot(old_path), read_snapshot(new_path)
    assert len(old) == 3102 and len(new) == 3126
    assert list(new.items())[:3102] == list(old.items()), "one or more original records/order changed"
    assert totals(new) - totals(old) == Counter({("EGE", 1): 8, ("EGE", 2): 8, ("EGE", 3): 8})
    assert sum(value >= 100 for value in totals(new).values()) == 25
    assert all(totals(new)[("EGE",n)]==34 for n in (1,2,3))
    unique_questions(new)
    previous_keys={v[4] for v in old.values() if v[0]=="EGE" and v[1]==1}
    assert len({v[0] for v in REVIEWED.values()})==8 and not previous_keys & {v[0] for v in REVIEWED.values()}
    expected = [f"head-v4-{slug}-{number}" for slug in REVIEWED for number in range(1,4)]
    assert list(new)[3102:] == expected
    previous_bodies = {norm(q[2].split("\n\n", 1)[-1]) for q in old.values() if q[0] == "EGE" and q[1] == 1}
    bodies = set()
    printed, keys = [], []
    for slug, answers in REVIEWED.items():
        rows = [new[f"head-v4-{slug}-{n}"] for n in range(1,4)]
        plain = rows[0][2].split("\n\n",1)[1]
        marked = rows[1][2].split("\n\n",1)[1]
        assert len(plain) > 200 and plain.count("<...>") == 1
        assert norm(plain) not in previous_bodies and norm(plain) not in bodies
        bodies.add(norm(plain))
        assert marked.lower() == plain.lower() and rows[2][2].split("\n\n",1)[1] == plain
        assert re.findall(r"[А-ЯЁ]{2,}", marked) == MARKED[slug]
        for n, (row, answer) in enumerate(zip(rows, answers), 1):
            exam, number, prompt, opts, key, note, multi, alternatives, ordered, passage = row
            assert (exam,number,key,multi,alternatives,ordered,passage) == ("EGE",n,answer,n>1,(),False,f"head-v4-{slug}")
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
    assert len(bodies)==8
    assert Counter({exam:sum(v[0]==exam for v in new.values()) for exam in ("EGE","OGE")})==Counter({"EGE":2436,"OGE":690})
    print("EGE INTRO APPEND PASS: every one of 3102 prior decoded records and order unchanged; exactly 24 new records, 8 distinct linked passages, 5 marked words each, fixed reviewed keys; 3126 total, EGE1–3=34 each, OGE4=100, EGE21=100, 25/37 topics >=100.")
    print("Snapshot SHA256:",hashlib.sha256(Path(new_path).read_bytes()).hexdigest())

if __name__ == "__main__":
    if len(sys.argv) not in (3,4,5):
        sys.exit("Usage: verify_ege_intro_supplement_snapshot.py OLD_3102_SNAPSHOT NEW_SNAPSHOT [UNKEYED] [KEYS]")
    main(*sys.argv[1:])
