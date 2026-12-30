#!/usr/bin/env python3
"""Verify the separate eight-record EGE21 correction; no new records or reorder."""
import collections
import hashlib
import sys
from pathlib import Path
from verify_oge4_matching_snapshot import read_snapshot, totals, unique_questions

OLD_SHA = "c0b3e84506a028ecbf20581086dc3d1f7f68a58fce251aca1da2624d1004a55b"
NEW_SHA = "2a4ba73b8b149019e5110d763ac01f9443a12984c4dda980931a3d0297a5e52a"
OLD_KEYS = "15 15 15 15 14 14 15 14".split()
NEW_KEYS = "15 145 145 15 14 134 145 14".split()
# Independent classification from printed final options. C includes *all* BSP,
# per FIPI. L = list after generalizing word, Q = direct speech, N = no colon.
BEFORE = ["L C Q C L", "C Q L C C", "C L Q C C", "Q C C L Q",
          "L C Q L C", "C L C C Q", "C Q L C C", "Q L C Q C"]
AFTER = ["L C Q N L", "C Q L C C", "C L Q C C", "Q C N L Q",
         "L C Q L N", "C L C C Q", "C Q L C C", "Q L C Q N"]
CHANGES = {
    13: (4, "Маршрут изменится из-за ремонта моста.", "Простое предложение с обстоятельством причины; двоеточия нет."),
    16: (3, "Подъём на верхний этаж был закрыт из-за ремонтных работ.",
         "Одна грамматическая основа и обстоятельство причины; двоеточия нет."),
    17: (5, "Опыт перенесли на завтра из-за отсутствия раствора.",
         "Простое неопределённо-личное предложение; нет двоеточия."),
    20: (5, "Двери открыли раньше из-за очереди у входа.",
         "Простое неопределённо-личное предложение с обстоятельством причины; двоеточия нет.")
}
LABELS = {
    "L": "обобщающее слово перед перечислением",
    "C": "двоеточие между частями бессоюзного сложного предложения",
    "Q": "прямая речь после слов автора"
}
PROMPT = "Укажите номера предложений, в которых двоеточие ставится по одному и тому же пунктуационному правилу."

def repeated(codes):
    return [c for c,n in collections.Counter(codes).items() if c!="N" and n>1]

def main(old_path,new_path,printed_path=None):
    old=read_snapshot(old_path);new=read_snapshot(new_path)
    assert hashlib.sha256(Path(old_path).read_bytes()).hexdigest()==OLD_SHA
    assert hashlib.sha256(Path(new_path).read_bytes()).hexdigest()==NEW_SHA
    assert len(old)==len(new)==2850 and totals(old)==totals(new)
    assert list(old)==list(new)
    expected_ids = [f"grammar-ege-21-{i}" for i in range(13,21)]
    assert [k for k in old if old[k]!=new[k]]==expected_ids
    unique_questions(new)
    printed=[]
    for i,ident in enumerate(expected_ids):
        n=13+i; old_q=old[ident];new_q=new[ident]
        before=BEFORE[i].split();after=AFTER[i].split()
        rep=repeated(after)
        assert len(rep)==1
        key="".join(str(j+1) for j,c in enumerate(after) if c==rep[0])
        assert key==NEW_KEYS[i] and old_q[4]==OLD_KEYS[i]
        if n in CHANGES:
            assert len(repeated(before))==2
        else:
            assert repeated(before)==["C"]
            assert key!=old_q[4]
        options=list(old_q[3]);note=old_q[5].splitlines()
        assert len(note)==6
        note[0]=f"Одинаковое правило: {LABELS[rep[0]]}."
        if n in CHANGES:
            pos,sentence,explanation=CHANGES[n]
            options[pos-1]=sentence
            note[pos]=f"{pos}) {explanation}"
        expected=("EGE",21,PROMPT,tuple(options),key,"\n".join(note),True,(),False,None)
        assert new_q==expected,(ident,new_q,expected)
        for c,s in zip(after,options):
            assert s.count(":")==0 if c=="N" else s.count(":")==1
            assert ("«" in s)==(c=="Q")
        printed.append(ident)
        printed.extend(f"{j}) {s}" for j,s in enumerate(options,1))
        printed.append("")
    if printed_path:
        assert Path(printed_path).read_text(encoding="utf-8")=="\n".join(printed)
    print("PASS 2850 stable IDs/order, exactly 8 corrected records, all other 2842 byte-equivalent decoded records; "
          "four ambiguous distractors removed, four incomplete keys expanded to full BSP groups.")

if __name__=="__main__":
    if len(sys.argv) not in (3,4):
        sys.exit("Usage: verify_ege21_legacy_snapshot.py OLD_SNAPSHOT NEW_SNAPSHOT [UNKEYED_TEXT]")
    main(sys.argv[1],sys.argv[2],sys.argv[3] if len(sys.argv)==4 else None)
