#!/usr/bin/env python3
"""Verify exactly three intentional text-only edits on the frozen final 3186."""
import hashlib
import sys
from pathlib import Path
from verify_oge4_matching_snapshot import read_snapshot

BASE_SHA="9e15ec3efe6d3f354af7114737eb6334e4a80095e34fd97fa9601b7c4205c3d7"
CHANGES={
    "grammar-ege-21-practice-52": (3,3,"Позднее поднялось солнце, и на снегу заискрились мелкие кристаллы.","Солнце поднялось над лесом, и на снегу заискрились мелкие кристаллы.","245"),
    "grammar-ege-21-practice-54": (5,None,"Однородные распространённые согласованные определения после слова «растения» обособлены.","Однородные согласованные определения после слова «растения» обособлены.","135"),
    "grammar-ege-21-practice-57": (3,2,"В полдень, ровно в двенадцать часов, началась демонстрация.","Днём, ровно в двенадцать часов, началась демонстрация.","13")
}

def main(old,new):
    assert hashlib.sha256(Path(old).read_bytes()).hexdigest()==BASE_SHA
    before,after=read_snapshot(old),read_snapshot(new)
    assert len(before)==len(after)==3186 and list(before)==list(after)
    assert {k for k in before if before[k]!=after[k]}==set(CHANGES)
    for k,row in before.items():
        expected=list(row)
        if k in CHANGES:
            field,index,oldtext,newtext,key=CHANGES[k]
            assert row[4]==key
            if index is None:
                assert row[field].count(oldtext)==1
                expected[field]=row[field].replace(oldtext,newtext)
            else:
                opts=list(row[field]);assert opts[index]==oldtext
                opts[index]=newtext;expected[field]=tuple(opts)
            print(k,"note" if field==5 else f"option{index+1}","key",key)
        assert tuple(expected)==after[k],k
        assert row[4]==after[k][4],k
    print("PASS exactly 3 corrected record IDs; all 3183 other records and order unchanged; all 3186 keys unchanged.")
    print("Snapshot SHA256:",hashlib.sha256(Path(new).read_bytes()).hexdigest())

if __name__=="__main__":
    if len(sys.argv)!=3:sys.exit("Usage: verify_ege21_editorial_snapshot.py OLD_3186 NEW_3186")
    main(*sys.argv[1:])
