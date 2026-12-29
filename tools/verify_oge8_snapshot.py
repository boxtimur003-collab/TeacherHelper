#!/usr/bin/env python3
"""Independent exact append-only THB1 snapshot parity for 28 OGE grammar forms."""
import collections, gzip, hashlib, io, re, struct, sys
from pathlib import Path
OLD_SHA='ee1dd150df0882a8ff533c2da6dcd3cacd2bc3cd1aaa51a5a38a7a3ce6a43485'
EXPECTED_ROWS = [('В пустом зале не было ШТОРОВ на окнах.', 'штор', 'Родительный падеж множественного числа от штора — штор.'), ('На ёлке не хватало светящихся ГИРЛЯНДОВ.', 'гирлянд', 'Родительный падеж множественного числа от гирлянда имеет нулевое окончание: гирлянд.'), ('Садовник обработал пять ГРЯДКОВ с морковью.', 'грядок', 'Пять требует родительного падежа множественного числа; грядка — грядок.'), ('На даче понадобилась коробка СПИЧКОВ.', 'спичек', 'Родительный падеж множественного числа от спичка — спичек.'), ('В архивном шкафу не осталось пустых ПАПКОВ.', 'папок', 'Родительный падеж множественного числа от папка — папок.'), ('Художник принёс пять ЭСКИЗА будущей афиши.', 'эскизов', 'После пять необходим родительный падеж множественного числа: эскизов.'), ('Организаторы приготовили несколько СКАТЕРТЕВ для праздничного стола.', 'скатертей', 'Скатерть — существительное третьего склонения; родительный падеж множественного числа — скатертей.'), ('Издали доносился звон нескольких КОЛОКОЛЕЙ.', 'колоколов', 'Родительный падеж множественного числа от колокол — колоколов.'), ('Мастер показал коллекцию серебряных БРАСЛЕТ.', 'браслетов', 'Слово браслет в родительном падеже множественного числа имеет окончание -ов.'), ('Для хранения образцов поступили новые КОНТЕЙНЕРА.', 'контейнеры', 'Именительный падеж множественного числа от контейнер — контейнеры.'), ('На полке стояли питательные КРЕМА для рук.', 'кремы', 'В литературном именительном падеже множественного числа употребляется кремы.'), ('В медпункт доставили информационные БЮЛЛЕТЕНЯ.', 'бюллетени', 'Именительный и винительный падежи множественного числа от неодушевлённого бюллетень — бюллетени.'), ('Для ремонта моста не хватило ДЕВЯТЬСОТ креплений.', 'девятисот', 'Не хватило требует родительного падежа; девятьсот — девятисот.'), ('Курьер приехал с СЕМЬЮСТА конвертами.', 'семьюстами', 'Предлог с здесь требует творительного падежа; семьсот — семьюстами.'), ('Сарай находился в ДВУХСТА метрах от колодца.', 'двухстах', 'В обозначении расстояния в метрах числительное стоит в предложном падеже: двухстах.'), ('Метеоролог рассказал о ШЕСТИСТАМ наблюдениях за год.', 'шестистах', 'После предлога о требуется предложный падеж: шестистах.'), ('В ПЯТИСТАМ метрах от причала установили буй.', 'пятистах', 'В этом сочетании в обозначает расстояние; числительное имеет форму предложного падежа пятистах.'), ('В отчёте упомянули о ВОСЬМИСТАМ обработанных заявках.', 'восьмистах', 'Предложный падеж числительного восемьсот — восьмистах.'), ('Осторожно, ты ОПРОКИНИШЬ стакан с водой.', 'опрокинешь', 'Второе лицо единственного числа простого будущего времени от опрокинуть — опрокинешь.'), ('На ветру ребёнок быстро МЁРЗЁТ.', 'мёрзнет', 'Третье лицо единственного числа настоящего времени от мёрзнуть — мёрзнет.'), ('Пожалуйста, ВЫЙДЬТЕ из кабинета после звонка.', 'выйдите', 'Повелительное наклонение глагола выйти во множественном числе — выйдите.'), ('Аккуратно ВЫТЕРИ влажной салфеткой стол.', 'вытри', 'Повелительная форма от вытереть — вытри.'), ('Почему ты ШЕПЧИШЬ, если в комнате никого нет?', 'шепчешь', 'Второе лицо единственного числа настоящего времени от шептать — шепчешь.'), ('На старинных станках мастерицы ТКАЮТ льняное полотно.', 'ткут', 'Третье лицо множественного числа от ткать — ткут.'), ('ЗАЖГЬ настольную лампу, когда стемнеет.', 'зажги', 'Повелительная форма единственного числа от зажечь — зажги.'), ('СОТРЬ мел с доски перед следующим уроком.', 'сотри', 'Повелительная форма от стереть — сотри.'), ('Мельники МЕЛЯТ зерно в муку.', 'мелют', 'От молоть в третьем лице множественного числа образуется мелют; мелят относится к глаголу мелить, натирать мелом.'), ('Весной фермеры ПАШАТ землю перед посевом.', 'пашут', 'Третье лицо множественного числа от пахать — пашут.')]
def read_snapshot(path):
    inp=io.BytesIO(gzip.open(path,'rb').read())
    def u32(): return struct.unpack('>I',inp.read(4))[0]
    def utf():
        n=struct.unpack('>H',inp.read(2))[0]
        # Java modified UTF-8 represents null as c080 and supplementary text as two surrogate codepoints.
        text=inp.read(n).replace(b'\xc0\x80',b'\0').decode('utf8','surrogatepass')
        return text.encode('utf-16-le','surrogatepass').decode('utf-16-le','surrogatepass')
    def strs():return tuple(utf() for _ in range(u32()))
    def flag():
        b=inp.read(1); assert b in (b'\0',b'\1'); return b==b'\1'
    assert u32()==0x54484231
    n=u32(); out={}
    for _ in range(n):
        key= utf(); assert key not in out, key
        out[key]=(utf(),u32(),utf(),strs(),utf(),utf(),flag(),strs(),flag(),utf() if flag() else None)
    assert inp.read()==b'';return out

def norm(s):return ' '.join(s.lower().replace('ё','е').split())
def totals(d):return collections.Counter((v[0],v[1]) for v in d.values())
def uniqueness(d):
    keys=[(v[0],v[1],norm(v[2]),tuple(sorted(map(norm,v[3])))) for v in d.values()];assert len(set(keys))==len(keys)


def check_baseline(path, dictionary):
    assert hashlib.sha256(Path(path).read_bytes()).hexdigest()==OLD_SHA
    old=read_snapshot(path); assert len(old)==2802; uniqueness(old)
    assert totals(old)[('OGE',8)]==72
    assert sum(v>=100 for v in totals(old).values())==22
    corpus='\n'.join(norm(' '.join([v[2],*v[3],v[4],v[5],*v[7]])) for v in old.values())
    words={norm(w) for w in gzip.open(dictionary,'rt',encoding='utf8')}
    answers={norm(v[4]) for v in old.values()}
    assert len(EXPECTED_ROWS)==28 and len({norm(r[1]) for r in EXPECTED_ROWS})==28
    for i,(prompt,answer,note) in enumerate(EXPECTED_ROWS,72):
        assert f'OGE-8-morph-{i}' not in old
        assert norm(prompt) not in corpus,prompt
        assert norm(answer) in words and norm(answer) not in answers,answer
        markers=re.findall(r'(?<![А-ЯЁ])[А-ЯЁ]{2,}(?![А-ЯЁ])',prompt)
        assert len(markers)==1 and norm(markers[0])!=norm(answer),prompt
    print('Baseline PASS: 2802 unique; 28 new keys and primary contexts absent; all 28 target words present in bundled dictionary')
    return old
if __name__=='__main__':
    if len(sys.argv) not in (3,4):sys.exit('Usage: verify_oge8_snapshot.py OLD_SNAPSHOT WORDS_GZ [NEW_SNAPSHOT]')
    old=check_baseline(sys.argv[1],sys.argv[2])
    if len(sys.argv)==4:
        new=read_snapshot(sys.argv[3]); assert len(new)==2830; uniqueness(new)
        # Full old list including every field and exact order is an identical prefix.
        assert list(new.items())[:2802]==list(old.items())
        ids=[f'OGE-8-morph-{i}' for i in range(72,100)]
        assert list(new)[2802:]==ids
        for key,(prompt,answer,note) in zip(ids,EXPECTED_ROWS):
            v=new[key]
            assert v==('OGE',8,'Исправьте неверную форму слова и запишите исправленный вариант.\n\n'+prompt,(),answer,note,False,(),False,None),(key,v)
        assert totals(new)-totals(old)==collections.Counter({('OGE',8):28})
        assert totals(new)[('OGE',8)]==100
        assert sum(v>=100 for v in totals(new).values())==23
        print('Candidate PASS: 2830 unique; exact old 2802-record prefix and order; exactly 28 new keys/contexts/explanations; OGE8=100; 23/37 categories >=100')
