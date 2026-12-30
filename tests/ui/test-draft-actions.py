#!/usr/bin/env python3
"""Source contract for fixed draft actions; packaged Android UI still requires QA."""
import pathlib
import sys
import re
import hashlib

path = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else pathlib.Path(__file__).resolve().parents[2] / "app/src/main/java/ru/teacher/helper/MultitoolScreen.kt"
s = path.read_text()
assert 'DraftActionBar(' in s, "draft actions must be outside scrolling content"
screen = s.split('private fun DraftActionBar(')[0]
bar = s.split('private fun DraftActionBar(')[1].split('/** Bounded sheet')[0]
assert screen.index('DraftActionBar(') < screen.index('LazyColumn(')
assert 'onJump = { scope.launch { list.animateScrollToItem(1) } }' in screen
assert 'list.animateScrollToItem(2)' in screen
assert 'list.scrollToItem(0)' in screen
assert re.search(r'item \{\s+Column[^\n]*\n\s+Text\("Текст задания"', screen)
assert 'clip.setText(AnnotatedString(field.text))' in screen
assert 'onClear = { confirmClear = true }' in screen
assert 'confirmButton = { TextButton(onClick = { replaceDraft(""); confirmClear = false })' in screen
assert 'dismissButton = { TextButton(onClick = { confirmClear = false })' in screen
assert screen.count('label = { Text("Очистить") }') == 0
for label, callback, enabled in [('К тексту', 'onJump', '!busy'), ('Копировать', 'onCopy', '!busy && hasText'), ('Очистить', 'onClear', '!busy && hasText')]:
    assert f'TextButton(onClick = {callback}, enabled = {enabled}' in bar
    assert bar.count(f'Text("{label}"') == 1
assert 'minLines = 4, maxLines = 12' in screen
assert 'if (next.text.length <= DRAFT_LIMIT)' in screen
assert 'insertAtSelection(it)' in screen and 'insertAtSelection("..")' in screen
assert 'if (value.isBlank()) return false' in screen
assert 'val next = DraftImport.append(field.text, value, DRAFT_LIMIT)' in screen
assert 'if (next == null)' in screen
assert 'replaceDraft(next)' in screen
assert 'return' not in bar
print("PASS: fixed toolbar, exact copy source, explicit clear, scroll indices, draft guards")
