#!/usr/bin/env python3
"""Verify four deliberate correction-only record deltas on QA3202."""
import hashlib
import sys
from pathlib import Path
from verify_oge4_matching_snapshot import read_snapshot

BASE_SHA="8234283ce277a7ccdeb3435ccc8a29d45adaced7b6ab93ca3bdb0fbfd83f5b84"
CHANGES={
 "head-v2-map-scale-1":[(2,None,"Подберите противительный союз, который в конструкции","Подберите однобуквенный противительный союз, который в конструкции")],
 "head-v2-library-club-1":[(2,None,"Подберите усилительную частицу, которая употребляется после вопросительного наречия «почему» и усиливает вопрос к читателю. Запишите эту частицу.","Подберите усилительную частицу из двух букв, оканчивающуюся на е, которая употребляется после вопросительного наречия «почему» и усиливает вопрос к читателю. Запишите эту частицу.")],
 "head-v2-exhibition-registration-3":[(3,4,"Точное указание календарного срока и требуемых сведений обеспечивает однозначность организационных условий.","Точное указание календарного срока устанавливает единую границу подачи заявок для всех групп.")],
 "head-v2-station-morning-3":[(3,1,"Выражения «вокзал казался ещё сонным» и «поползли длинные полосы света» придают неодушевлённому черты живого.","Выражение «вокзал казался ещё сонным» придаёт неодушевлённому объекту черты живого, а «поползли длинные полосы света» образно передаёт перемещение света."),
                          (5,None,"Эти олицетворения создают художественную образность.","Олицетворение вокзала и образное описание движения света создают художественную образность.")]
}
KEYS={"map-scale":["а","135","134"],"exhibition-registration":["оно","234","235"],"library-club":["же","235","124"],"station-morning":["ничего","1234","235"],"water-filtration":["но","14","135"],"excursion-letter":["кто","235","134"]}
def main(old,new):
 assert hashlib.sha256(Path(old).read_bytes()).hexdigest()==BASE_SHA
 before,after=read_snapshot(old),read_snapshot(new)
 assert len(before)==len(after)==3202 and list(before)==list(after)
 assert {k for k in before if before[k]!=after[k]}==set(CHANGES)
 for k,row in before.items():
  expected=list(row)
  if k in CHANGES:
   for field,index,oldtext,newtext in CHANGES[k]:
    if index is None:
     assert expected[field].count(oldtext)==1;expected[field]=expected[field].replace(oldtext,newtext)
    else:
     opts=list(expected[field]);assert opts[index]==oldtext;opts[index]=newtext;expected[field]=tuple(opts)
   print(k,"changed fields",[i for i,(a,b) in enumerate(zip(row,expected)) if a!=b],"key",row[4])
  assert tuple(expected)==after[k],k
  assert row[4]==after[k][4],k
 for slug,keys in KEYS.items():
  rows=[after[f"head-v2-{slug}-{i}"] for i in [1,2,3]]
  assert [r[4] for r in rows]==keys
  a,b,c=[r[2].split("\n\n",1)[1] for r in rows]
  assert a==c and a.casefold()==b.casefold() and a.count("<...>")==1
 print("PASS exactly four corrected record IDs; all 3198 other records and order unchanged; all 3202 keys unchanged; six original linked bodies preserved.")
 print("Snapshot SHA256:",hashlib.sha256(Path(new).read_bytes()).hexdigest())
if __name__=="__main__":
 if len(sys.argv)!=3:sys.exit("Usage: verify_ege_intro_text_editorial_snapshot.py OLD_3202 NEW_3202")
 main(*sys.argv[1:])
