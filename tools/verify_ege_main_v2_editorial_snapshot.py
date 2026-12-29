#!/usr/bin/env python3
"""Check exact single-question correction of ege-main-v2-debate-listening-23."""
from pathlib import Path
import sys,hashlib
# Existing decoder from exact reference source.
sys.path.insert(0,str(Path(sys.argv[1]).resolve()))
from verify_oge4_matching_snapshot import read_snapshot
old,new=map(Path,sys.argv[2:])
assert hashlib.sha256(old.read_bytes()).hexdigest()=="8234283ce277a7ccdeb3435ccc8a29d45adaced7b6ab93ca3bdb0fbfd83f5b84"
before,after=read_snapshot(old),read_snapshot(new)
assert len(before)==len(after)==3202 and list(before)==list(after)
key="ege-main-v2-debate-listening-23"
changed={k for k in before if before[k]!=after[k]}
assert changed=={key},changed
for id,row in before.items():
 expected=list(row)
 if id==key:
  opts=list(expected[3])
  assert opts[3]=="Рассказчик не смог пересказать довод одноклассницы после первого обсуждения."
  opts[3]="По просьбе руководителя рассказчик не смог пересказать довод одноклассницы."
  expected[3]=tuple(opts)
  a="В предложении 6 сказано, что он запомнил только название места."
  b="В предложении 6 сказано, что он смог воспроизвести только название места."
  assert expected[5].count(a)==1
  expected[5]=expected[5].replace(a,b)
  assert row[4]=="245"
 assert tuple(expected)==after[id],id
 assert row[4]==after[id][4],id
print("PASS exactly one changed record ege-main-v2-debate-listening-23; only option4 and note4. Key 245, all 3202 keys, order, 3201 other records and shared bodies unchanged.")
print("Snapshot SHA256:",hashlib.sha256(new.read_bytes()).hexdigest())
