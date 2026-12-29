#!/usr/bin/env python3
"""Verify deliberate introductory EGE wording corrections against exact 3202 snapshot."""
from pathlib import Path
import hashlib
import re
import sys
from verify_oge4_matching_snapshot import read_snapshot

BASE_SHA="8234283ce277a7ccdeb3435ccc8a29d45adaced7b6ab93ca3bdb0fbfd83f5b84"
PROMPT=2; OPTIONS=3; KEY=4; NOTE=5
FIELD_NAMES={PROMPT:"prompt",OPTIONS:"options",NOTE:"note"}
CHANGES={}

def add(slug,number,field,old,new):
    CHANGES.setdefault(f"head-v3-{slug}-{number}",[]).append((field,old,new))

def body(slug,old,new):
    for number in (1,2,3):
        def render(text):
            return re.sub(r"\[\[([^]]+)\]\]",lambda m:m[1].upper() if number==2 else m[1],text)
        add(slug,number,PROMPT,render(old),render(new))

add("late-ferry",1,PROMPT,"и запишите одно слово после запятой.","и запишите его полную пятибуквенную форму.")
add("late-ferry",1,NOTE,"«Чтобы» завершает составной союз цели «для того чтобы»; расчленение союза запятой в данной конструкции подчёркивает целевое значение.","«Чтобы» завершает составной союз цели «для того чтобы». Запятая здесь разделяет части составного союза; придаточное обозначает цель подхода к причалу.")
add("late-ferry",2,OPTIONS,"РИСУНОК. Узор, образованный сочетанием линий, пятен или цветов на поверхности материала.","РИСУНОК. Повторяющийся декоративный узор на ткани.")
add("late-ferry",2,NOTE,"Здесь имеется в виду воображаемое нарисованное изображение, с которого можно стирать детали.","Здесь имеется в виду воображаемое нарисованное изображение, а не орнамент ткани.")
add("theater-mirror",3,OPTIONS,"Детали освещения и звука передают перемену настроения сцены от уединения к ожиданию действия.","Детали освещения и звука передают обстановку за кулисами и смену тишины звуковым сигналом.")
add("seed-germination",1,NOTE,"Сочетание «таким образом» связывает предшествующее описание опыта с выводом о сравнении результатов.","Сочетание «таким образом» означает «таким способом» и является обстоятельством, поэтому после него нет запятой.")
add("seed-germination",3,OPTIONS,"Союз «однако» вводит ограничение перед обобщением результата.","Союз «однако» вводит уточнение, ограничивающее надёжность вывода.")
add("city-paving",2,NOTE,"Мемориальная плита встроена в тротуар и содержит надпись.","На мемориальной плите, расположенной на тротуаре, можно прочитать несколько строк.")

KEYS={
    "pendulum":("так","134","135"),"museum-loan":("которой","235","235"),
    "public-bench":("обе","125","124"),"late-ferry":("чтобы","123","145"),
    "catalog-receipt":("ни","135","234"),"theater-mirror":("себя","235","125"),
    "seed-germination":("таким","125","135"),"city-paving":("тот","1235","134"),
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
    assert len(before)==len(after)==3202 and list(before)==list(after)
    changed={k for k in before if before[k]!=after[k]}
    assert len(CHANGES)==6 and changed==set(CHANGES),changed
    for k,row in before.items():
        expected=corrected(row,CHANGES[k]) if k in CHANGES else row
        assert after[k]==expected,k
        assert row[KEY]==after[k][KEY]
    for slug,keys in KEYS.items():
        ids=[f"head-v3-{slug}-{number}" for number in (1,2,3)]
        old=[before[id] for id in ids];new=[after[id] for id in ids]
        assert tuple(x[KEY] for x in new)==keys
        for group in (old,new):
            plain,marked,style=[x[PROMPT].split("\n\n",1)[1] for x in group]
            assert plain==style and plain.casefold()==marked.casefold()
            assert all(body.count("<...>")==1 for body in (plain,marked,style))
        assert all(a[PROMPT].split("\n\n",1)[1]==b[PROMPT].split("\n\n",1)[1] for a,b in zip(old,new))
        old_marks=re.findall(r"[А-ЯЁ]{2,}",old[1][PROMPT].split("\n\n",1)[1])
        new_marks=re.findall(r"[А-ЯЁ]{2,}",new[1][PROMPT].split("\n\n",1)[1])
        assert len(old_marks)==5 and old_marks==new_marks and len(set(new_marks))==5
    for k in sorted(changed):
        print(k,[FIELD_NAMES[i] for i,(old,new) in enumerate(zip(before[k],after[k])) if old!=new],"key",after[k][KEY])
    print("PASS 6 exact changed record IDs and fields; all other 3196 rows and order unchanged; all 3202 answer keys unchanged; all 8 shared texts and 40 marked forms exact/consistent.")
    print("Snapshot SHA256:",hashlib.sha256(Path(new_path).read_bytes()).hexdigest())

if __name__=="__main__":
    if len(sys.argv)!=3:sys.exit("Usage: verify_ege_intro_v3_editorial_snapshot.py OLD_3202 NEW_3202")
    main(*sys.argv[1:])
