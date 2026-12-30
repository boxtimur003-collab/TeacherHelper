#!/usr/bin/env python3
"""Verify exact append to 3070 and every new reading record against source and reviewed keys."""
from collections import Counter
from pathlib import Path
import hashlib
import re
import sys
from verify_oge4_matching_snapshot import read_snapshot, totals, norm, unique_questions

OLD_SHA = "a796cfc49564c60510666b7a7536db6eabfc077b8c575a2722bf2769242bc527"
REVIEWED = {
    'news-check': ('145', '135', 'правдоподобными', '11'),
    'help-with-choice': ('234', '235', 'набор', '12'),
    'tram-history': ('124', '134', 'смене', '11'),
    'quiet-rehearsal': ('245', '145', 'ансамбль', '12'),
    'shared-water': ('135', '235', 'отметок', '12'),
    'lost-route': ('124', '125', 'авторитета', '11'),
    'festival-poster': ('235', '134', 'пробном', '12'),
    'unseen-shift': ('135', '235', 'записавшихся', '12'),
}
PROBLEMS = {
    'news-check': 'Почему необходимо проверять достоверность сведений перед их распространением?',
    'help-with-choice': 'Чем уважительная помощь отличается от навязывания человеку своих решений?',
    'tram-history': 'Как внимание к повседневному труду людей помогает понять историю места?',
    'quiet-rehearsal': 'Как внимание к другим участникам помогает совместному творчеству?',
    'shared-water': 'Почему при совместном использовании ресурсов важно согласовывать действия?',
    'lost-route': 'Почему человеку иногда необходимо признавать, что он не знает правильного решения?',
    'festival-poster': 'Почему в творчестве полезно учитывать назначение создаваемой вещи?',
    'unseen-shift': 'Почему при оценке общего труда важно замечать подготовительную работу?',
}

def expected_records(source):
    text = Path(source).read_text(encoding="utf-8")
    groups = re.findall(r'Passage\("([^"]+)",listOf\(\n(.*?)\n        \),"([^"]+)",\n            listOf\(\n(.*?)\n            \),\n            listOf\(\n(.*?)\n            \),\n            "([^"]+)","([^"]+)","([^"]+)",\n            "([^"]+)","([^"]+)","([^"]+)"\n        \)', text, re.S)
    assert len(groups) == 8 and [g[0] for g in groups] == list(REVIEWED)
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
        pid = f"ege-main-v3-{slug}"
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
    assert len(expected)==32 and len(sentences_seen)==120
    return expected, bodies, sentences_seen, "\n\n".join(printed)+"\n","\n\n".join(answers)+"\n"

def main(old_path,new_path,source,unkeyed=None,key_path=None):
    assert hashlib.sha256(Path(old_path).read_bytes()).hexdigest()==OLD_SHA
    old,new=read_snapshot(old_path),read_snapshot(new_path)
    assert len(old)==3070 and len(new)==3102
    assert list(new.items())[:3070]==list(old.items())
    expected,bodies,sentences,printed,answers=expected_records(source)
    assert list(new.items())[3070:]==list(expected.items())
    assert totals(new)-totals(old)==Counter({("EGE",n):8 for n in range(23,27)})
    assert all(totals(new)[("EGE",n)]==26 for n in range(23,27))
    assert sum(v>=100 for v in totals(new).values())==25
    assert sum(v[0]=="EGE" for v in new.values())==2412 and sum(v[0]=="OGE" for v in new.values())==690
    unique_questions(new)
    old_text="\n".join(norm(" ".join([v[2],*v[3],v[4],v[5],*v[7]])) for v in old.values())
    assert all(s not in old_text for s in sentences)
    if unkeyed:Path(unkeyed).write_text(printed,encoding="utf-8")
    if key_path:Path(key_path).write_text(answers,encoding="utf-8")
    print("PASS exact 3070 unchanged records/order; 32 exact appended, 8 distinct 15-sentence passages, 120 new sentences, 32 independent keys, EGE23–26=26 each, 3102 total.")
    print("Snapshot SHA256:",hashlib.sha256(Path(new_path).read_bytes()).hexdigest())

if __name__=="__main__":
    if len(sys.argv) not in (4,5,6):
        sys.exit("Usage: verify_ege_main_extended_snapshot.py OLD_3070 NEW_SNAPSHOT CORPUS [UNKEYED] [KEYS]")
    main(*sys.argv[1:])
