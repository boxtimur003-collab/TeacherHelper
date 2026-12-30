#!/usr/bin/env python3
"""Verify exact 2850-record prefix and independently reviewed original EGE21 keys."""
import collections
import hashlib
import re
import sys
import textwrap
from pathlib import Path
from verify_oge4_matching_snapshot import read_snapshot, totals, norm, unique_questions

OLD_SHA = "c0b3e84506a028ecbf20581086dc3d1f7f68a58fce251aca1da2624d1004a55b"
DATA_SHA = "749e2ca985ad223c178a862b27bbefb97a93f78ec652b8981db5cca744a08f3c"
KEYS = "25 146 36 245 13 26 15 34 16 25 356 14 13 246 25 46 15 136 25 14 36 245 16 35".split()
# Classification independently reread from unkeyed final printed texts, in final option order.
REVIEW = """
P H A I H N
P S G P H P
I A S H N S
P A G A A H
G P G A I N
H I P AP N I
AP S G H AP P
H P U U I N
BC A S H N BC
P O G A O N
I A H P H H
A G BC A U N
L C L Q N N
L C Q C N C
C Q L N Q N
N Q C L N L
C L N Q C N
Q L Q C N Q
E D B F D N
E D T E V N
D B T F E T
D B T B B N
F D V B T F
E D V T V B
""".strip().splitlines()


def expected_records(source):
    text = Path(source).read_text(encoding="utf-8")
    rules = {code: (sign, label) for code, sign, label in
             re.findall(r'^        "([A-Z]+)" to Rule\(\'(.)\', "([^"]+)"\)', text, flags=re.M)}
    assert len(rules) == 19
    assert {rule[0] for rule in rules.values()} == {",", ":", "—"}
    data = textwrap.dedent(text.split('private val texts = """\n', 1)[1]
                           .split('    """.trimIndent()', 1)[0]).strip()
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
        assert len(rows) == 6 and all(len(r) == 3 and all(r) for r in rows)
        codes = [row[0] for row in rows]
        assert codes == REVIEW[i].split(), i
        repeats = [c for c, count in collections.Counter(codes).items() if c != "N" and count > 1]
        assert len(repeats) == 1, (i, codes)
        repeated = repeats[0]
        answer = "".join(str(j+1) for j, code in enumerate(codes) if code == repeated)
        assert answer == KEYS[i]
        printed.append(f"{i+1:02} [{sign}]")
        for j, (code, sentence, explanation) in enumerate(rows, 1):
            assert norm(sentence) not in sentences and len(explanation) > 24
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
        expected[f"grammar-ege-21-extra-{i+1}"] = ("EGE", 21, prompt, tuple(r[1] for r in rows),
                                                    answer, note, True, (), False, None)
    assert len(expected) == 24 and len(sentences) == 144
    assert seen_codes == set(rules)
    assert signs == {",": 12, ":": 6, "—": 6}
    assert collections.Counter("".join(KEYS)) == dict(zip("123456", (10,8,8,8,10,10)))
    return expected, sentences, "\n".join(printed)


def main(old_path, new_path, source, printed_path=None):
    old = read_snapshot(old_path)
    assert hashlib.sha256(Path(old_path).read_bytes()).hexdigest() == OLD_SHA
    assert len(old) == 2850 and totals(old)[("EGE",21)] == 26
    unique_questions(old)
    expected, sentences, printed = expected_records(source)
    if printed_path:
        assert Path(printed_path).read_text(encoding="utf-8") == printed
    old_text = "\n".join(norm(" ".join([v[2], *v[3], v[4], v[5], *v[7]])) for v in old.values())
    assert all(s not in old_text for s in sentences)
    assert not old.keys() & expected.keys()
    new = read_snapshot(new_path)
    unique_questions(new)
    assert list(new.items())[:2850] == list(old.items())
    assert list(new.items())[2850:] == list(expected.items())
    assert totals(new) - totals(old) == collections.Counter({("EGE", 21): 24})
    assert len(new) == 2874 and totals(new)[("EGE",21)] == 50
    assert sum(v >= 100 for v in totals(new).values()) == 23
    print("PASS exact 2850-record unchanged prefix/order, 24 new EGE21, 144 unique option sentences absent from old bank, "
          "19 syntactic rules, 12/6/6 sign distribution, answer positions balanced 10/8/8/8/10/10; 2874 total, EGE21=50.")


if __name__ == "__main__":
    if len(sys.argv) not in (3, 4, 5):
        sys.exit("Usage: verify_ege21_matching_snapshot.py OLD_SNAPSHOT NEW_SNAPSHOT [CORPUS_SOURCE] [UNKEYED_TEXT]")
    source = sys.argv[3] if len(sys.argv) >= 4 else (Path(__file__).resolve().parents[1]
        / "app/src/main/java/ru/teacher/helper/ExamEgePunctuationMatchingCorpus.kt")
    main(sys.argv[1], sys.argv[2], source, sys.argv[4] if len(sys.argv) == 5 else None)
