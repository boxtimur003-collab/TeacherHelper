#!/usr/bin/env python3
"""Check exact3222 prefix and independent EGE main v5 editorial keys."""
from pathlib import Path
import hashlib,re,sys
from verify_oge4_matching_snapshot import read_snapshot,totals,norm,unique_questions
BASE_SHA="d5bd48b9679632158db8df5b76fbcb7a6ccea14790f60e17b8eef3bf051fb23b"
KEYS={
 "chess-score":("135","134","ничью","12"),
 "parcel-paper":("235","125","наполнителем","11"),
 "radio-pause":("124","234","монтажу","13"),
 "recipe-reason":("234","135","ингредиентов","12"),
}
def main(old,new):
 assert hashlib.sha256(Path(old).read_bytes()).hexdigest()==BASE_SHA
 before,after=read_snapshot(old),read_snapshot(new)
 assert len(before)==3222 and len(after)==3238
 assert list(after)[:3222]==list(before)
 assert all(after[k]==v for k,v in before.items())
 unique_questions(after)
 ids=[f"ege-main-v5-{slug}-{n}" for slug in KEYS for n in range(23,27)]
 assert list(after)[3222:]==ids
 old_sentences=set()
 for v in before.values():
  old_sentences|={norm(s) for s in re.findall(r"^\(\d+\) (.+)$",v[2],flags=re.M)}
 new_sentences=set()
 for slug,keys in KEYS.items():
  records=[after[f"ege-main-v5-{slug}-{i}"] for i in range(23,27)]
  assert tuple(r[4] for r in records)==keys
  body=records[0][2].split("\n\n",1)[1]
  assert all(r[2].split("\n\n",1)[1]==body for r in records)
  assert all(r[9]==f"ege-main-v5-{slug}" for r in records)
  sentences=re.findall(r"^\((\d+)\) (.+)$",body,flags=re.M)
  assert [int(n) for n,_ in sentences]==list(range(1,16))
  for _,s in sentences:
   n=norm(s); assert n not in old_sentences and n not in new_sentences;new_sentences.add(n)
  assert len(re.findall(r"[А-Яа-яЁё]+",body))>=180
  lex=records[2];n=int(re.search(r"Из предложения (\d+)",lex[2])[1])
  assert re.findall(r"[А-Яа-яЁё]+",sentences[n-1][1].lower()).count(lex[4])==1
  lo,hi=map(int,re.search(r"Среди предложений (\d+)–(\d+)",records[3][2]).groups())
  assert lo<int(keys[3])<=hi
  print(slug,keys,"words",len(re.findall(r"[А-Яа-яЁё]+",body)),"link range",lo,hi)
 for n in range(23,27):
  assert totals(before)["EGE",n]==30 and totals(after)["EGE",n]==34
 assert len(new_sentences)==60
 assert after["ege-main-v5-chess-score-24"][3][3]=="Предложение 11 передаёт оценку тренером честной партии и победы, обусловленной технической случайностью."
 print("PASS exact 3222 prefix; 16 appended records, 60 distinct source sentences, four independently reviewed groups; all pools 30→34.")
 print("Snapshot SHA256:",hashlib.sha256(Path(new).read_bytes()).hexdigest())
if __name__=="__main__":
 if len(sys.argv)!=3:sys.exit("Usage: verify_ege_main_further_snapshot.py OLD NEW")
 main(*sys.argv[1:])
