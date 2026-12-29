#!/usr/bin/env python3
"""Independent THB1 content parity checker for the twelve-question numeric patch."""
import collections, gzip, hashlib, io, re, struct, sys
from pathlib import Path
EXPECTED = {
    'speech-ege-5-098': ('EGE',5,'артистической','артистичной уборной за сценой'),
    'speech-ege-5-099': ('EGE',5,'жилищный','жилой кодекс российской федерации'),
    'speech-ege-5-100': ('EGE',5,'дипломантом','дипломатом литературного конкурса'),
    'speech-ege-6-097': ('EGE',6,'глаз','не в бровь'),
    'speech-ege-6-098': ('EGE',6,'снег','на голову'),
    'speech-ege-6-099': ('EGE',6,'небо','пальцем в'),
    'speech-ege-6-100': ('EGE',6,'маслу','как по маргарину'),
    'OGE-9-phrase-95': ('OGE',9,'бюст из бронзы','бронзовый бюст'),
    'OGE-9-phrase-96': ('OGE',9,'слепок из гипса','гипсовый слепок'),
    'OGE-9-phrase-97': ('OGE',9,'книга папы','папина книга'),
    'OGE-9-phrase-98': ('OGE',9,'перо сокола','соколиное перо'),
    'OGE-9-phrase-99': ('OGE',9,'лапа тигра','тигриная лапа'),
}
OLD_SHA='91f3334973450d780fa5793eeb39a6eb47ff18348af37a0525ef3a9038117562'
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

def check_baseline(old, words):
    assert hashlib.sha256(Path(old).read_bytes()).hexdigest()==OLD_SHA
    a=read_snapshot(old); assert len(a)==2790; uniqueness(a)
    corpus='\n'.join(norm(' '.join([v[2],*v[3],v[4],v[5],*v[7]])) for v in a.values())
    bank_words={norm(w) for w in gzip.open(words,'rt',encoding='utf8')}
    for key,(e,n,answer,marker) in EXPECTED.items():
        assert key not in a,key
        assert norm(marker) not in corpus, marker
        assert all(w in bank_words for w in norm(answer).split()),answer
    for k,n in [(('EGE',5),97),(('EGE',6),96),(('OGE',9),95)]: assert totals(a)[k]==n
    print('Baseline: 2790 unique; 12 new IDs and primary context markers absent; all 12 answer words found in bundled dictionary')
    return a

if __name__=='__main__':
    if len(sys.argv) not in (3,4):sys.exit('Usage: verify_numeric_snapshot.py OLD_SNAPSHOT WORDS_GZ [NEW_SNAPSHOT]')
    old=check_baseline(sys.argv[1],sys.argv[2])
    if len(sys.argv)==4:
        new=read_snapshot(sys.argv[3]); assert len(new)==2802; uniqueness(new)
        assert set(new)-set(old)==set(EXPECTED)
        assert set(old)<=set(new)
        assert all(new[k]==v for k,v in old.items()),'Old question field changed'
        for k,(exam,n,answer,marker) in EXPECTED.items():
            v=new[k];assert v[:2]==(exam,n);assert v[4]==answer;assert norm(marker) in norm(v[2]);assert v[5].strip();assert not v[3] and not v[6] and not v[8]
        assert 'книга отца' in new['OGE-9-phrase-97'][7]
        assert totals(new)-totals(old)==collections.Counter({('EGE',5):3,('EGE',6):4,('OGE',9):5})
        assert sum(v>=100 for v in totals(new).values())==22
        print('Candidate: 2802 unique; 2790 old questions exact all fields; precisely 12 original keys; 22/37 categories >=100')
