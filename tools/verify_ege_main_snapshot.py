#!/usr/bin/env python3
"""Verify exact append to 3046 and every new reading record against source and reviewed keys."""
from collections import Counter
from pathlib import Path
import hashlib
import re
import sys
from verify_oge4_matching_snapshot import read_snapshot, totals, norm, unique_questions

OLD_SHA = "20cbdaeaa3f521006bcba6a0e8750ec7e19403a2ce0b4ab29f7be4d7c702a1e4"
REVIEWED = {
    "clock-repair": ("135", "134", "приспособили", "11"),
    "tactile-exhibition": ("235", "245", "демонстрацию", "13"),
    "river-observations": ("124", "135", "гладь", "12"),
    "debate-listening": ("245", "125", "довод", "11"),
    "credit-for-idea": ("145", "134", "машинально", "12"),
    "learning-pottery": ("134", "135", "отмахнуться", "11"),
}
PROBLEMS = {
    "clock-repair": "Почему важно прислушиваться к опыту других людей?",
    "tactile-exhibition": "Почему важно учитывать опыт людей, которые воспринимают мир иначе?",
    "river-observations": "Что помогает человеку глубже понимать окружающую природу?",
    "debate-listening": "Как умение слышать собеседника помогает разрешать разногласия?",
    "credit-for-idea": "Почему в совместной работе важно признавать вклад другого человека?",
    "learning-pottery": "Почему овладение мастерством требует терпеливой работы над основами?",
}

def expected_records(source):
    text = Path(source).read_text(encoding="utf-8")
    groups = re.findall(r'Passage\("([^"]+)",listOf\(\n(.*?)\n        \),"([^"]+)",\n            listOf\(\n(.*?)\n            \),\n            listOf\(\n(.*?)\n            \),\n            "([^"]+)","([^"]+)","([^"]+)",\n            "([^"]+)","([^"]+)","([^"]+)"\n        \)', text, re.S)
    assert len(groups) == 6 and [g[0] for g in groups] == list(REVIEWED)
    expected, bodies = {}, {}
    printed, answers, sentences_seen = [], [], set()
    for i, (slug, lines, problem, content, types, lex, lexk, lexn, linked, linkedk, linkedn) in enumerate(groups, 1):
        assert problem == PROBLEMS[slug]
        sentences = re.findall(r'"([^"]+)"', lines)
        assert len(sentences) == 15
        assert all(norm(s) not in sentences_seen for s in sentences)
        sentences_seen.update(map(norm, sentences))
        body = "\n".join(f"({j}) {s}" for j, s in enumerate(sentences, 1))
        assert len(re.findall(r"[А-Яа-яЁё]+", body)) >= 180
        pid = f"ege-main-v2-{slug}"
        assert body not in bodies.values()
        bodies[slug] = body
        printed.append(f"{i}. {slug}\n"+body)
        for n, prompt, source_rows in [
            (23, "Укажите номера утверждений, соответствующих содержанию текста.", content),
            (24, "Укажите номера верных характеристик фрагментов текста и их смысловых отношений.", types),
        ]:
            rows = re.findall(r'(y|n)\("([^"]+)","([^"]+)"\)', source_rows)
            assert len(rows) == 5 and len(set(row[1] for row in rows))==5
            key = "".join(str(j) for j, row in enumerate(rows,1) if row[0]=="y")
            assert key == REVIEWED[slug][n-23]
            note = "\n".join(f"{j}) {'Верно' if row[0]=='y' else 'Неверно'}. {row[2]}" for j,row in enumerate(rows,1))
            options = tuple(row[1] for row in rows)
            expected[f"{pid}-{n}"] = ("EGE", n, prompt+"\n\n"+body, options, key, note, True, (), False, pid)
            printed.append(f"{n}. {prompt}\n"+"\n".join(f"{j}) {opt}" for j,opt in enumerate(options,1)))
            answers.append(f"{slug} №{n}: {key}\n"+note)
        for n, prompt, key, note in [(25,lex,lexk,lexn),(26,linked,linkedk,linkedn)]:
            assert key == REVIEWED[slug][n-23] and len(note)>30
            expected[f"{pid}-{n}"] = ("EGE",n,prompt+"\n\n"+body,(),key,note,False,(),False,pid)
            printed.append(f"{n}. {prompt}")
            answers.append(f"{slug} №{n}: {key}\n"+note)
        lexline=int(re.search(r"Из предложения (\d+)",lex)[1])
        assert re.findall(r"[А-Яа-яЁё]+",sentences[lexline-1].lower()).count(lexk)==1
        start,end=map(int,re.search(r"Среди предложений (\d+)–(\d+)",linked).groups())
        assert start<int(linkedk)<=end<=len(sentences)
        printed.append(f"27. {problem}")
        answers.append(f"{slug} №27: {problem}\nПроверяет учитель.")
    assert len(expected)==24 and len(sentences_seen)==90
    return expected, bodies, sentences_seen, "\n\n".join(printed)+"\n","\n\n".join(answers)+"\n"

def main(old_path,new_path,source,unkeyed=None,key_path=None):
    assert hashlib.sha256(Path(old_path).read_bytes()).hexdigest()==OLD_SHA
    old,new=read_snapshot(old_path),read_snapshot(new_path)
    assert len(old)==3046 and len(new)==3070
    assert list(new.items())[:3046]==list(old.items())
    expected,bodies,sentences,printed,answers=expected_records(source)
    assert list(new.items())[3046:]==list(expected.items())
    assert totals(new)-totals(old)==Counter({("EGE",n):6 for n in range(23,27)})
    assert all(totals(new)[("EGE",n)]==18 for n in range(23,27))
    assert sum(v>=100 for v in totals(new).values())==25
    assert sum(v[0]=="EGE" for v in new.values())==2380 and sum(v[0]=="OGE" for v in new.values())==690
    unique_questions(new)
    old_text="\n".join(norm(" ".join([v[2],*v[3],v[4],v[5],*v[7]])) for v in old.values())
    assert all(s not in old_text for s in sentences)
    if unkeyed:Path(unkeyed).write_text(printed,encoding="utf-8")
    if key_path:Path(key_path).write_text(answers,encoding="utf-8")
    print("PASS exact 3046 unchanged records/order; 24 exact appended, 6 distinct 15-sentence passages, 90 new sentences, 24 independent keys, EGE23–26=18 each, 3070 total.")
    print("Snapshot SHA256:",hashlib.sha256(Path(new_path).read_bytes()).hexdigest())

if __name__=="__main__":
    if len(sys.argv) not in (4,5,6):
        sys.exit("Usage: verify_ege_main_snapshot.py OLD_3046 NEW_SNAPSHOT CORPUS [UNKEYED] [KEYS]")
    main(*sys.argv[1:])
