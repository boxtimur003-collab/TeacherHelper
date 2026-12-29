#!/usr/bin/env python3
"""Check exact THB1 append, new matching keys, context identity and distribution."""
import collections
import gzip
import hashlib
import io
import re
import struct
import sys
import textwrap
from pathlib import Path

OLD_SHA = "fb9a963622c97a44b2e5ccfb5a721bdbe9d8c23155c693ba6fa3c4e782036b99"
DATA_SHA = "1511bf322759544320ec7f2f2b13edecaf7c9bec1b2807d5431f95688298525d"
KEYS = "243 314 234 531 415 354 142 132 123 542 214 153 431 521 325 345 512 253 451 425".split()
PREFIX = ("Соотнесите пунктуационные правила и предложения, которые их иллюстрируют. "
          "Запишите три цифры в порядке букв А, Б, В. Два предложения лишние.\n\n")

def norm(s):
    return " ".join(s.lower().replace("ё", "е").split())

def read_snapshot(path):
    stream = io.BytesIO(gzip.open(path, "rb").read())
    def u32():
        return struct.unpack(">I", stream.read(4))[0]
    def utf():
        n = struct.unpack(">H", stream.read(2))[0]
        s = stream.read(n).replace(b"\xc0\x80", b"\0").decode("utf8", "surrogatepass")
        return s.encode("utf-16-le", "surrogatepass").decode("utf-16-le", "surrogatepass")
    def strs():
        return tuple(utf() for _ in range(u32()))
    def flag():
        b = stream.read(1)
        assert b in (b"\0", b"\1")
        return b == b"\1"
    assert u32() == 0x54484231
    records = {}
    for _ in range(u32()):
        key = utf()
        assert key not in records, key
        records[key] = (utf(), u32(), utf(), strs(), utf(), utf(),
                        flag(), strs(), flag(), utf() if flag() else None)
    assert stream.read() == b""
    return records

def totals(records):
    return collections.Counter((v[0], v[1]) for v in records.values())

def unique_questions(records):
    keys = [(v[0], v[1], norm(v[2]), tuple(sorted(map(norm, v[3]))))
            for v in records.values()]
    assert len(set(keys)) == len(keys)

def expected_rows(source):
    text = Path(source).read_text(encoding="utf-8")
    rules = dict(re.findall(r'^        "([A-Z])" to "([^"]+)"', text, flags=re.M))
    assert set(rules) == set("HSPIAGLRCQDTBO")
    data = textwrap.dedent(text.split('private val contexts = """\n', 1)[1]
                           .split('    """.trimIndent()', 1)[0]).strip()
    assert hashlib.sha256((data + "\n").encode()).hexdigest() == DATA_SHA
    blocks = data.split("\n\n")
    expected = {}
    sentences = set()
    seen_codes = set()
    for i, block in enumerate(blocks):
        lines = block.splitlines()
        codes = lines[0].split()
        rows = [line.split("|") for line in lines[1:]]
        assert len(rows) == 5 and all(len(r) == 3 and all(r) for r in rows)
        option_codes = [row[0] for row in rows]
        assert len(set(option_codes)) == 5 and len(set(codes)) == 3
        answer = "".join(str(option_codes.index(c) + 1) for c in codes)
        assert answer == KEYS[i] and len(set(answer)) == 3
        for code, sentence, explanation in rows:
            assert norm(sentence) not in sentences and len(explanation) > 24
            sentences.add(norm(sentence))
            seen_codes.add(code)
            # Punctuation shape checks supplement, not replace, editorial grammar review.
            assert sentence.endswith(('.', '!', '?', '»'))
            assert sentence.count(':') == (1 if code in "LRCQ" else 0)
            assert sentence.count('—') == (1 if code in "DTB" else 0)
            assert sentence.count(',') == (2 if code == 'A' else
                                           1 if code in "HSPIGO" else 0)
            assert ('«' in sentence and '»' in sentence) == (code == 'Q')
        prompt = PREFIX + "\n".join(f"{letter}) {rules[code]}" for letter, code in zip("АБВ", codes))
        note = "; ".join(f"{letter} — {option_codes.index(code)+1}"
                         for letter, code in zip("АБВ", codes)) + ".\n" + "\n".join(
                         f"{j}) {r[2]}" for j, r in enumerate(rows, 1))
        expected[f"grammar-oge-4-extra-{i+1}"] = (
            "OGE", 4, prompt, tuple(r[1] for r in rows), answer, note,
            False, (), True, None)
    assert len(expected) == 20 and len(sentences) == 100
    assert seen_codes == set(rules) and len(set(KEYS)) == 20
    for letter in range(3):
        assert collections.Counter(k[letter] for k in KEYS) == dict.fromkeys("12345", 4)
    return expected, sentences

def main(old_path, new_path, source):
    old = read_snapshot(old_path)
    assert hashlib.sha256(Path(old_path).read_bytes()).hexdigest() == OLD_SHA
    assert len(old) == 2830 and totals(old)[("OGE",4)] == 30
    assert len(totals(old)) == 37 and sum(v>=100 for v in totals(old).values()) == 23
    unique_questions(old)
    expected, sentences = expected_rows(source)
    old_text = "\n".join(norm(" ".join([v[2], *v[3], v[4], v[5], *v[7]])) for v in old.values())
    assert all(s not in old_text for s in sentences)
    assert not old.keys() & expected.keys()
    new = read_snapshot(new_path)
    unique_questions(new)
    assert list(new.items())[:2830] == list(old.items())
    assert list(new.items())[2830:] == list(expected.items())
    assert totals(new) - totals(old) == collections.Counter({("OGE", 4): 20})
    assert len(new) == 2850 and totals(new)[("OGE", 4)] == 50
    assert sum(v >= 100 for v in totals(new).values()) == 23
    print("PASS: exact 2830-record prefix/order, 20 distinct ordered keys, 100 original option sentences,"
          " 14 rules, 5 option positions balanced per letter; 2850 total, OGE4=50, 23/37 >=100.")

if __name__ == "__main__":
    if len(sys.argv) not in (3, 4):
        sys.exit("Usage: verify_oge4_matching_snapshot.py OLD_SNAPSHOT NEW_SNAPSHOT [CORPUS_SOURCE]")
    source = sys.argv[3] if len(sys.argv) == 4 else (Path(__file__).resolve().parents[1]
        / "app/src/main/java/ru/teacher/helper/ExamOgePunctuationMatchingCorpus.kt")
    main(sys.argv[1], sys.argv[2], source)
