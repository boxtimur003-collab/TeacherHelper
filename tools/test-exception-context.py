#!/usr/bin/env python3
"""Offline audit of the 33 new exception contexts (not an Android/Kotlin test)."""
import gzip
import hashlib
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "app/src/main/java/ru/teacher/helper/StudyCorpus.kt"
source = SRC.read_text(encoding="utf-8")
gap = re.compile(r"\[([^]]+)\]")
token = re.compile(r"[А-Яа-яЁё]*\[[^]]+\][А-Яа-яЁё]*")

# Reproduce the old exceptions parser, including its explicit exclusions.
# The old 67-entry sequence hash is independently anchored to build-37.
old_text = re.search(r'private val exceptions=rows\("""\n(.*?)\n    """', source, re.S).group(1).replace("свящe", "свяще")
raw = []
for part in old_text.split():
    if part.startswith("("):
        raw[-1] += " " + part
    else:
        raw.append(part)
old = list(dict.fromkeys(q for q in raw if q not in {"ш[ю]т", "р[а]внение", "с[о]четание", "сочет[а]ть", "п[о]ровну"}))
assert len(old) == 67
assert hashlib.sha256("\n".join(old).encode()).hexdigest() == "e5a8d8a19ca2950a6c2be7217f7b37ec9bd0e123cebfd86e7f0e3b7405c5895d"
assert '"exceptions"->exceptions+exceptionContexts.map{it.first}' in source

# Reviewed expected inflected words and the exact missing letters, kept
# independently of the prompt text. A dictionary check cannot by itself
# disambiguate e.g. конченый/конченный, so the contextual notes are required.
expected = list(zip(
    "видишь зависим терпят смотрим вертишь ненавидят обидим слышишь дышит держим гонят бреешь стелют "
    "контригры дезинфекция гиперинфляция постинфарктный постимпрессионизм суперинфекция межигровой "
    "ростовщичестве росточек пловцов утвари скачкообразный цыганкой цыплёнка цыплячий цыкнул "
    "прощёное конченым ветреность парашютный".split(),
    "и и я и и я и и и и я е ю и и и и и и и о о о а а ы ы ы ы н н н ю".split(),
))
rows = re.search(r'private val exceptionContexts="""\n(.*?)\n    """', source, re.S).group(1).strip().splitlines()
assert len(rows) == len(expected) == 33
with gzip.open(ROOT / "app/src/main/assets/words.txt.gz", "rt", encoding="utf-8") as f:
    dictionary = {x.rstrip("\n").lower().replace("ё", "е") for x in f}
new = []
for line, (word, answer) in zip(rows, expected):
    q, explanation = line.strip().split("|", 1)
    assert gap.findall(q) == [answer], q
    assert len(token.findall(q)) == 1, q
    spelled = token.search(q).group().replace("[", "").replace("]", "").lower()
    assert spelled == word and spelled.replace("ё", "е") in dictionary, spelled
    assert len(explanation) > 40 and "[" not in explanation and "…" not in explanation
    new.append(q)
assert len({word for word, _ in expected}) == 33
normalize = lambda s: re.sub(r"\s+", " ", gap.sub("…", s).strip().lower()).replace("ё", "е")
assert len({normalize(q) for q in old + new}) == 100
assert '(if(spec.id=="exceptions")exceptionContextNotes[q.id] else null)' in source
print("PASS: 67 unchanged original IDs/order, 33 distinct new contexts/target words/keys, 33/33 dictionary spellings, 100 unique prompts, nonblank rule explanations.")
