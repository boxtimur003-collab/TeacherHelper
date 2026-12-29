#!/usr/bin/env python3
"""Seven deliberate OGE editorial corrections, every other 3156 record/order exact."""
from pathlib import Path
import hashlib
import sys
from verify_oge4_matching_snapshot import read_snapshot

BASE_SHA="9d2598b73d75263e11b128cb7d4aeab0a14947c0669c86724fa7b7ec15aeaf0f"
PROMPT=2; OPTIONS=3; KEY=4; NOTE=5

def one(text,old,new):
    assert text.count(old)==1,(old,text)
    return text.replace(old,new)

def corrected(row, replacements):
    v=list(row)
    for field,old,new in replacements:
        if field==OPTIONS:
            opts=list(v[field])
            assert opts.count(old)==1
            opts[opts.index(old)]=new
            v[field]=tuple(opts)
        else:
            v[field]=one(v[field],old,new)
    return tuple(v)

STATION_BODY=(PROMPT,"К вечеру работу закончили.","О новых маршрутах сообщили по радио.")
CHANGES={
    "oge-v3-station-map-2": [
        STATION_BODY,
        (OPTIONS,"закончили (предложение 5)","сообщили (предложение 5)"),
        (NOTE,"В неопределённо-личном предложении действие выражено глаголом множественного числа прошедшего времени.","Деятель не назван; главный член — сообщили."),
    ],
    "oge-v3-station-map-3": [STATION_BODY],
    "oge-v2-quiet-support-2": [
        (NOTE,"Главный член безличного предложения включает модальное слово и инфинитив.","Главный член безличного предложения состоит из безличного глагола «хотелось» и инфинитива «дождаться»."),
    ],
    "oge-v2-new-classmate-10": [
        (OPTIONS,"До перехода в этот класс Артём занимался в художественном кружке.","Артём рассказал, что раньше посещал художественный кружок."),
    ],
    "oge-v3-clear-poster-10": [
        (OPTIONS,"Первая посетительница не смогла прочитать издали мелкие надписи.","Девочка из младшего класса не смогла прочитать издали мелкие надписи."),
    ],
    "oge-v3-rain-observation-10": [
        (OPTIONS,"Рассказчик сразу заметил различие в скорости исчезновения луж.","Рассказчик заметил, что одна лужа исчезала быстрее других."),
    ],
    "oge-v3-skating-rink-10": [
        (NOTE,"Это была первая совместная тренировка после летних каникул (1).","В тексте не говорится о совместных тренировках летом; речь о первом совместном занятии после каникул (1)."),
    ],
}

def main(old_path,new_path):
    assert hashlib.sha256(Path(old_path).read_bytes()).hexdigest()==BASE_SHA
    old,new=read_snapshot(old_path),read_snapshot(new_path)
    assert len(old)==len(new)==3156
    assert list(old)==list(new)
    changed={k for k in old if old[k]!=new[k]}
    assert changed==set(CHANGES), changed
    for k,row in old.items():
        expected=corrected(row,CHANGES[k]) if k in CHANGES else row
        assert new[k]==expected,k
        assert row[KEY]==new[k][KEY]
    assert new["oge-v3-station-map-2"][PROMPT].split("\n\n",1)[1]==new["oge-v3-station-map-3"][PROMPT].split("\n\n",1)[1]
    for k in sorted(changed):
        print(k, [i for i,(before,after) in enumerate(zip(old[k],new[k])) if before!=after], 'key', new[k][KEY])
    print("PASS 7 exact deliberate changed record IDs and fields; all other 3149 records and order unchanged; all 3156 answer keys unchanged.")
    print("Snapshot SHA256:",hashlib.sha256(Path(new_path).read_bytes()).hexdigest())

if __name__=="__main__":
    if len(sys.argv)!=3:sys.exit("Usage: verify_oge_editorial_review_snapshot.py OLD_3156 NEW_3156")
    main(*sys.argv[1:])
