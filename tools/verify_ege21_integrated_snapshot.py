#!/usr/bin/env python3
"""Integrated EGE21: exact old order, only eight deliberate corrections plus 24 append rows."""
import collections
import hashlib
import sys
from pathlib import Path
from verify_ege21_matching_snapshot import expected_records, OLD_SHA
from verify_ege21_legacy_snapshot import CHANGES, LABELS, BEFORE, AFTER, OLD_KEYS, NEW_KEYS, PROMPT, repeated
from verify_oge4_matching_snapshot import read_snapshot, totals, norm, unique_questions

def main(old_path,new_path,source,printed_path=None):
    assert hashlib.sha256(Path(old_path).read_bytes()).hexdigest()==OLD_SHA
    old=read_snapshot(old_path);new=read_snapshot(new_path)
    assert len(old)==2850 and len(new)==2874
    assert list(new)[:2850]==list(old)
    assert totals(new)-totals(old)==collections.Counter({("EGE",21):24})
    unique_questions(new)
    expected_ids = [f"grammar-ege-21-{i}" for i in range(13,21)]
    assert [k for k in old if old[k]!=new[k]]==expected_ids
    for i,ident in enumerate(expected_ids):
        n=13+i;old_q=old[ident];new_q=new[ident]
        before=BEFORE[i].split();after=AFTER[i].split()
        rep=repeated(after)
        assert len(rep)==1
        key="".join(str(j+1) for j,c in enumerate(after) if c==rep[0])
        assert key==NEW_KEYS[i] and old_q[4]==OLD_KEYS[i]
        if n in CHANGES:
            assert len(repeated(before))==2
        else:
            assert repeated(before)==["C"] and key!=old_q[4]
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
    additional,sentences,printed=expected_records(source)
    if printed_path:
        assert Path(printed_path).read_text(encoding="utf-8")==printed
    assert list(new.items())[2850:]==list(additional.items())
    old_text="\n".join(norm(" ".join([v[2],*v[3],v[4],v[5],*v[7]])) for v in list(new.values())[:2850])
    assert all(s not in old_text for s in sentences)
    assert totals(new)[("EGE",21)]==50 and sum(v>=100 for v in totals(new).values())==23
    print("INTEGRATED PASS: 2850 original ID/order, exactly eight validated old corrections, 2842 unchanged decoded records, "
          "24 exact append rows (144 unique sentences, 19 rules); 2874 total, EGE21=50.")
    print("Snapshot SHA256:",hashlib.sha256(Path(new_path).read_bytes()).hexdigest())

if __name__=="__main__":
    if len(sys.argv) not in (3,4,5):
        sys.exit("Usage: verify_ege21_integrated_snapshot.py OLD_SNAPSHOT NEW_SNAPSHOT [CORPUS_SOURCE] [UNKEYED_TEXT]")
    source=sys.argv[3] if len(sys.argv)>=4 else Path(__file__).resolve().parents[1]/"app/src/main/java/ru/teacher/helper/ExamEgePunctuationMatchingCorpus.kt"
    main(sys.argv[1],sys.argv[2],source,sys.argv[4] if len(sys.argv)==5 else None)
