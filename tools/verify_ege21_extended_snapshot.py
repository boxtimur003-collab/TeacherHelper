#!/usr/bin/env python3
"""Verify exact 2942-record prefix and independently reviewed original EGE21 keys."""
import collections
import hashlib
import re
import sys
import textwrap
from pathlib import Path
from verify_oge4_matching_snapshot import read_snapshot, totals, norm, unique_questions

OLD_SHA = "9d24b83f0db51932097fbcec9d06eaf4a11ffda39c163ee194a5a414327f547d"
DATA_SHA = "868e91e85b875e38087bfed99dde45a826c28af810a5deb64effb578409d8398"
KEYS = "13 245 15 135 24 13 13 15 13 256 14 15 13 145 25 23 25 136 13 25 135 12 15 146 13 13 245 15 245 25 13 36 34 256 14 13 24 24 15 14 156 15 34 15 25 25 146 14 23 35".split()
def expected_records(source):
    text = Path(source).read_text(encoding="utf-8")
    rules = {code: (sign, label) for code, sign, label in
             re.findall(r'^        "([A-Z]+)" to Rule\(\'(.)\', "([^"]+)"\)', text, flags=re.M)}
    assert len(rules) == 19
    assert {rule[0] for rule in rules.values()} == {",", ":", "—"}
    parts = re.findall(r'"""\n(.*?)    """\.trimIndent\(\)', text, flags=re.S)
    assert len(parts)==2
    data = "\n\n".join(textwrap.dedent(part).strip() for part in parts)
    assert hashlib.sha256((data + "\n").encode()).hexdigest() == DATA_SHA
    blocks = data.split("\n\n")
    expected = {}
    printed = []
    sentences = set()
    seen_codes = set()
    signs = collections.Counter()
    for i, block in enumerate(blocks):
        lines = block.splitlines()
        sign = lines[0]
        signs[sign] += 1
        rows = [line.split("|") for line in lines[1:]]
        assert len(rows) in (5,6) and all(len(r) == 3 and all(r) for r in rows)
        codes = [row[0] for row in rows]
        repeats = [c for c, count in collections.Counter(codes).items() if c != "N" and count > 1]
        assert len(repeats) == 1, (i, codes)
        repeated = repeats[0]
        answer = "".join(str(j+1) for j, code in enumerate(codes) if code == repeated)
        assert answer == KEYS[i]
        printed.append(f"{i+1}. Знак {sign}")
        for j, (code, sentence, explanation) in enumerate(rows, 1):
            assert norm(sentence) not in sentences and len(explanation) > 20
            sentences.add(norm(sentence))
            printed.append(f"{j}) {sentence}")
            assert sentence.endswith(('.', '!', '?', '»'))
            assert sentence.count('«') == sentence.count('»')
            if code == "N":
                assert sign not in sentence
            else:
                seen_codes.add(code)
                assert rules[code][0] == sign and sign in sentence
            if sign == ":":
                assert sentence.count(':') == (0 if code == "N" else 1)
                assert ('«' in sentence) == (code == "Q")
            if sign == "—":
                assert sentence.count('—') == (0 if code == "N" else 2 if code == "V" else 1)
                assert ('«' in sentence) == (code == "F")
            if sign == ",":
                assert ":" not in sentence and "—" not in sentence and "«" not in sentence
        printed.append("")
        mark = {",": "запятая (запятые) ставится (ставятся)", ":": "двоеточие ставится", "—": "тире ставится"}[sign]
        prompt = f"Укажите номера предложений, в которых {mark} по одному и тому же пунктуационному правилу."
        note = f"Одинаковое правило: {rules[repeated][1]}.\n" + "\n".join(f"{j}) {r[2]}" for j, r in enumerate(rows, 1))
        expected[f"grammar-ege-21-practice-{i+51}"] = ("EGE", 21, prompt, tuple(r[1] for r in rows),
                                                    answer, note, True, (), False, None)
    assert len(expected) == 50 and len(sentences) == 268
    assert seen_codes == set(rules)
    assert signs == {",": 25, ":": 12, "—": 13}
    assert collections.Counter("".join(KEYS)) == dict(zip("123456", (30,17,19,15,24,7)))
    return expected, sentences, "\n".join(printed).rstrip()


def main(old_path, new_path, source, printed_path=None):
    old = read_snapshot(old_path)
    assert hashlib.sha256(Path(old_path).read_bytes()).hexdigest() == OLD_SHA
    assert len(old) == 2942 and totals(old)[("EGE",21)] == 50
    unique_questions(old)
    expected, sentences, printed = expected_records(source)
    if printed_path:
        assert Path(printed_path).read_text(encoding="utf-8") == printed
    old_text = "\n".join(norm(" ".join([v[2], *v[3], v[4], v[5], *v[7]])) for v in old.values())
    assert all(s not in old_text for s in sentences)
    assert not old.keys() & expected.keys()
    new = read_snapshot(new_path)
    unique_questions(new)
    assert list(new.items())[:2942] == list(old.items())
    assert list(new.items())[2942:] == list(expected.items())
    assert totals(new) - totals(old) == collections.Counter({("EGE", 21): 50})
    assert len(new) == 2992 and totals(new)[("EGE",21)] == 100
    assert sum(v >= 100 for v in totals(new).values()) == 25
    print("PASS exact 2942-record unchanged prefix/order, 50 new EGE21, 268 unique option sentences absent from old bank, "
          "19 syntactic rules, 25/12/13 sign distribution, answer positions 30/17/19/15/24/7; 2992 total, EGE21=100.")


if __name__ == "__main__":
    if len(sys.argv) not in (3, 4, 5):
        sys.exit("Usage: verify_ege21_extended_snapshot.py OLD_SNAPSHOT NEW_SNAPSHOT [CORPUS_SOURCE] [UNKEYED_TEXT]")
    source = sys.argv[3] if len(sys.argv) >= 4 else (Path(__file__).resolve().parents[1]
        / "app/src/main/java/ru/teacher/helper/ExamEge21ExtendedCorpus.kt")
    main(sys.argv[1], sys.argv[2], source, sys.argv[4] if len(sys.argv) == 5 else None)
