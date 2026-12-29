#!/usr/bin/env python3
"""Verify deliberate introductory EGE wording corrections against exact 3186 snapshot."""
from pathlib import Path
import hashlib
import re
import sys
from verify_oge4_matching_snapshot import read_snapshot

BASE_SHA="05a577f9f68361dd1b8ed502c1ad453acd634576d52bc4fe2b9db0040f5ea2e7"
PROMPT=2; OPTIONS=3; KEY=4; NOTE=5
FIELD_NAMES={PROMPT:"prompt",OPTIONS:"options",NOTE:"note"}
CHANGES={}

def add(slug,number,field,old,new):
    CHANGES.setdefault(f"head-v4-{slug}-{number}",[]).append((field,old,new))

def body(slug,old,new):
    for number in (1,2,3):
        def render(text):
            return re.sub(r"\[\[([^]]+)\]\]",lambda m:m[1].upper() if number==2 else m[1],text)
        add(slug,number,PROMPT,render(old),render(new))

body("data-compression","при дальнейшей обработке научного [[снимка]].","при дальнейшей обработке научного [[снимка]], сделанного цифровой камерой.")
add("lost-property",3,NOTE,"Инструкция изложена от лица учреждения; реплики дежурного и посетителя отсутствуют.","Инструкция содержит последовательность действий; реплик дежурного и посетителя нет.")
add("bus-quiet",1,PROMPT,"Подберите непроизводный подчинительный союз уступки из одного слова в полной литературной форме (не его разговорное сокращение «хоть»). Запишите этот союз.","Подберите простой подчинительный союз уступки, состоящий из одного слова и оканчивающийся буквой «я». Запишите союз.")
add("bus-quiet",2,NOTE,"Пассажиры читают полученные электронные сообщения, а не определяют транспортную связь.","Пассажиры перечитывают текстовые сообщения, а не сведения о транспортной связи.")
add("bus-quiet",3,OPTIONS,"Риторический вопрос побуждает задуматься о праве других пассажиров на спокойную поездку.","Риторический вопрос побуждает задуматься о необходимости учитывать комфорт других пассажиров.")
body("cat-at-window","Вода лениво ударялась о каменные ступени","Вода с тихим плеском ударялась о каменные ступени")
body("cat-at-window","под низким [[карнизом]] они просидели","под низким [[карнизом]] крыши они просидели")
add("cat-at-window",2,OPTIONS,"НАБЕРЕЖНАЯ. Устроенная вдоль берега водоёма часть городского пространства.","НАБЕРЕЖНАЯ. Благоустроенный участок берега водоёма или улица вдоль берега.")
add("cat-at-window",2,NOTE,"Это площадка перед входом в сторожку.","Здесь это наружная площадка у входа, к которой сторож вынес миску.")
add("cat-at-window",2,NOTE,"Здесь карниз — выступающая часть здания над крыльцом.","Здесь карниз — выступающая часть крыши, под которой сидели сторож и кот.")
add("cat-at-window",3,NOTE,"Названы шум воды, отражения фонарей и отсутствие людей.","Названы тихий плеск воды, отражения фонарей и отсутствие людей.")
body("friends-workshop","Она из старой [[папки]] достала рисунок.","Она из старой картонной [[папки]] достала бумажный рисунок.")
add("equipment-return",1,PROMPT,"Подберите производный предлог, управляющий дательным падежом и имеющий значение «в соответствии с». Требуется одно слово. Запишите предлог.","Подберите производный предлог, однокоренной слову «согласие», управляющий дательным падежом и имеющий значение «в соответствии с». Запишите одно слово.")
add("equipment-return",2,NOTE,"Сведения о неисправности записываются при обнаружении.","При обнаружении дефекта сведения о нём записываются.")
add("paper-drying",2,NOTE,"Здесь масса — физическая характеристика количества вещества.","Здесь масса — физическая величина, измеряемая в килограммах.")
add("paper-drying",2,NOTE,"Сравнивается один и тот же лист в расправленном и сложенном виде.","Сопоставляются расправленный и сложенный листы из одинакового материала.")

KEYS={
    "data-compression":("либо","145","135"),"lost-property":("то","235","245"),
    "bus-quiet":("хотя","345","124"),"cat-at-window":("своему","134","145"),
    "friends-workshop":("чьей","135","235"),"service-letter":("ли","245","134"),
    "equipment-return":("согласно","2345","235"),"paper-drying":("чем","135","134"),
}

def corrected(row,replacements):
    result=list(row)
    for field,old,new in replacements:
        if field==OPTIONS:
            opts=list(result[field]);assert opts.count(old)==1,old
            opts[opts.index(old)]=new;result[field]=tuple(opts)
        else:
            assert result[field].count(old)==1,old
            result[field]=result[field].replace(old,new)
    return tuple(result)

def main(old_path,new_path):
    assert hashlib.sha256(Path(old_path).read_bytes()).hexdigest()==BASE_SHA
    before,after=read_snapshot(old_path),read_snapshot(new_path)
    assert len(before)==len(after)==3186 and list(before)==list(after)
    changed={k for k in before if before[k]!=after[k]}
    assert len(CHANGES)==16 and changed==set(CHANGES),changed
    for k,row in before.items():
        expected=corrected(row,CHANGES[k]) if k in CHANGES else row
        assert after[k]==expected,k
        assert row[KEY]==after[k][KEY]
    for slug,keys in KEYS.items():
        ids=[f"head-v4-{slug}-{number}" for number in (1,2,3)]
        old=[before[id] for id in ids];new=[after[id] for id in ids]
        assert tuple(x[KEY] for x in new)==keys
        for group in (old,new):
            plain,marked,style=[x[PROMPT].split("\n\n",1)[1] for x in group]
            assert plain==style and plain.casefold()==marked.casefold()
            assert all(body.count("<...>")==1 for body in (plain,marked,style))
        old_marks=re.findall(r"[А-ЯЁ]{2,}",old[1][PROMPT].split("\n\n",1)[1])
        new_marks=re.findall(r"[А-ЯЁ]{2,}",new[1][PROMPT].split("\n\n",1)[1])
        assert len(old_marks)==5 and old_marks==new_marks and len(set(new_marks))==5
    for k in sorted(changed):
        print(k,[FIELD_NAMES[i] for i,(old,new) in enumerate(zip(before[k],after[k])) if old!=new],"key",after[k][KEY])
    print("PASS 16 exact changed record IDs and fields; all other 3170 rows and order unchanged; all 3186 answer keys unchanged; all 8 shared texts and 40 marked forms exact/consistent.")
    print("Snapshot SHA256:",hashlib.sha256(Path(new_path).read_bytes()).hexdigest())

if __name__=="__main__":
    if len(sys.argv)!=3:sys.exit("Usage: verify_ege_intro_editorial_snapshot.py OLD_3186 NEW_3186")
    main(*sys.argv[1:])
