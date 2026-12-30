#!/usr/bin/env python3
"""Verify frozen3202 exact prefix and four independently reviewed OGE v5 bundles."""
import hashlib
import re
import sys
from pathlib import Path
from verify_oge4_matching_snapshot import read_snapshot,totals,norm,unique_questions
BASE_SHA="8234283ce277a7ccdeb3435ccc8a29d45adaced7b6ab93ca3bdb0fbfd83f5b84"
KEYS={
 "concert-curtain":("134","234","135","24","реквизит"),
 "rain-coat":("235","124","134","14","навесом"),
 "clay-cup":("135","234","125","24","обжига"),
 "quiet-guide":("135","124","245","34","плеск"),
}
NUMBERS=(2,3,10,11,12)
def main(old,new):
 assert hashlib.sha256(Path(old).read_bytes()).hexdigest()==BASE_SHA
 before,after=read_snapshot(old),read_snapshot(new)
 assert len(before)==3202 and len(after)==3222
 assert list(after)[:3202]==list(before)
 assert all(after[k]==v for k,v in before.items())
 unique_questions(after)
 ids=[f"oge-v5-{slug}-{n}" for slug in KEYS for n in NUMBERS]
 assert list(after)[3202:]==ids
 old_sentences=set()
 for v in before.values():
  old_sentences|={norm(s) for s in re.findall(r"^\(\d+\) (.+)$",v[2],flags=re.M)}
 new_sentences=set()
 for slug,keys in KEYS.items():
  records=[after[f"oge-v5-{slug}-{i}"] for i in NUMBERS]
  assert tuple(r[4] for r in records)==keys
  syntax=records[0][2].split("\n\n",1)[1]
  reading=records[2][2].split("\n\n",1)[1]
  assert records[1][2].split("\n\n",1)[1]==syntax
  assert all(r[2].split("\n\n",1)[1]==reading for r in records[3:])
  assert all(r[9]==f"oge-v5-{slug}" for r in records)
  for body,n in [(syntax,5),(reading,12)]:
   sentences=re.findall(r"^\((\d+)\) (.+)$",body,flags=re.M)
   assert [int(k) for k,_ in sentences]==list(range(1,n+1))
   for _,s in sentences:
    x=norm(s); assert x not in old_sentences and x not in new_sentences;new_sentences.add(x)
  assert len(set(records[3][3]))==5 and all(q in reading.splitlines() for q in records[3][3])
  lex=records[4];n=int(re.search(r"В предложении (\d+)",lex[2])[1])
  assert re.findall(r"[А-Яа-яЁё]+",reading.splitlines()[n-1].lower()).count(lex[4])==1
  print(slug,keys,"5 exact quotations, 17 original sentences")
 for n in NUMBERS:
  assert totals(before)["OGE",n]==30 and totals(after)["OGE",n]==34
 assert len(new_sentences)==68
 q=after["oge-v5-quiet-guide-10"]
 assert q[3][1]=="Сестра остановилась у пруда и предложила посмотреть на водные растения."
 assert q[3][4]=="К концу прогулки рассказчик мог подробно рассказать дома об увиденном в саду."
 assert "Это описано в предложении 4." in q[5]
 print("PASS exact 3202 prefix, 20 appended records, 68 distinct original sentences, 20 exact quote options, five OGE pools 30→34.")
 print("Snapshot SHA256:",hashlib.sha256(Path(new).read_bytes()).hexdigest())
if __name__=="__main__":
 if len(sys.argv)!=3:sys.exit("Usage: verify_oge_linked_v5_snapshot.py OLD NEW")
 main(*sys.argv[1:])
