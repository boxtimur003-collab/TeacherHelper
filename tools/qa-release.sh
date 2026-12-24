#!/usr/bin/env bash
set -euo pipefail
# CI-only emulator smoke, never executes on a user's phone.
mkdir -p ui-smoke
adb wait-for-device
for i in $(seq 1 120); do
  if [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; then break; fi
  sleep 3
done
[[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" == 1 ]]
adb shell input keyevent 82
adb shell wm size 1080x2340
adb shell wm density 440
adb install -g TeacherHelper.apk
adb logcat -c
PKG=ru.teacher.helper.qa
adb shell am force-stop "$PKG"
adb shell "run-as $PKG mkdir -p shared_prefs"
printf '%s' '<map><boolean name="auto" value="false"/><boolean name="ai_background" value="true"/><string name="theme">dark</string><string name="wallpaper">plain</string></map>' | adb shell "run-as $PKG sh -c 'cat > shared_prefs/p.xml'"
adb shell am start -n "$PKG/ru.teacher.helper.MainActivity"
function dump_ui() {
  for attempt in 1 2 3; do
    adb shell rm -f /sdcard/teacher-ui.xml >/dev/null
    adb shell uiautomator dump /sdcard/teacher-ui.xml >/dev/null || continue
    if adb exec-out cat /sdcard/teacher-ui.xml > ui-smoke/current.xml && grep -q '<hierarchy' ui-smoke/current.xml; then
      if grep -Fq "System UI isn't responding" ui-smoke/current.xml; then
        cp ui-smoke/current.xml ui-smoke/system-ui-anr.xml
        read -r sx sy < <(python3 - <<'PYANR'
import re,xml.etree.ElementTree as ET
for n in ET.parse('ui-smoke/current.xml').getroot().iter('node'):
    if n.get('text')=='Wait':
        a,b,c,d=map(int,re.findall(r'\d+',n.get('bounds','')));print((a+c)//2,(b+d)//2);break
PYANR
        ) || continue
        adb shell input tap "$sx" "$sy";sleep 4;continue
      fi
      return 0
    fi
    sleep 1
  done
  return 1
}
function wait_text() {
  local query="$1"; local success=0
  for n in $(seq 1 12); do
    if dump_ui && python3 - "$query" <<'PY'
import sys,xml.etree.ElementTree as ET
q=" ".join(sys.argv[1].split());r=ET.parse('ui-smoke/current.xml').getroot()
sys.exit(0 if any(q in ' '.join((n.get('text','')+' '+n.get('content-desc','')).split()) for n in r.iter('node')) else 1)
PY
    then success=1;break;fi
    sleep 2
  done
  [[ "$success" == 1 ]] || { cat ui-smoke/current.xml; echo "Missing UI text: $query" >&2; return 1; }
}
function tap_label() {
  dump_ui || return 1
  read -r x y < <(python3 - "$1" <<'PY'
import sys,xml.etree.ElementTree as ET,re
r=ET.parse('ui-smoke/current.xml').getroot();q=" ".join(sys.argv[1].split())
# Prefer exact semantics and displayed bounds; bottom-most matching label is the nav item.
ns=[n for n in r.iter('node') if q in (' '.join(n.get('text','').split()),' '.join(n.get('content-desc','').split())) and len(re.findall(r'\d+',n.get('bounds','')))==4]
if not ns: ns=[n for n in r.iter('node') if q in ' '.join((n.get('text','')+' '+n.get('content-desc','')).split()) and len(re.findall(r'\d+',n.get('bounds','')))==4]
if not ns: raise SystemExit('Missing control '+q+'; visible labels: '+repr([n.get('text') or n.get('content-desc') for n in r.iter('node') if n.get('text') or n.get('content-desc')])[:1800])
def box(n):return list(map(int,re.findall(r'\d+',n.get('bounds'))))
a,b,c,d=box(max(ns,key=lambda n:box(n)[1]));print((a+c)//2,(b+d)//2)
PY
  ) || return 1
  echo "Tap: $1 ($x,$y)"
  adb shell input tap "$x" "$y"
}
function tap_scrolling() {
  for n in $(seq 1 8); do
    if tap_label "$1"; then return 0; fi
    adb shell input swipe 500 1200 500 600 350
  done
  echo "Control not found after scrolling: $1" >&2
  return 1
}
function screenshot() { adb exec-out screencap -p > "ui-smoke/$1.png"; }
trap 'adb logcat -d -t 2000 > ui-smoke/logcat.txt || true' EXIT
wait_text TeacherHelper
screenshot home-dark
tap_scrolling Настройки;wait_text 'Войти через Google';screenshot account-guest
wait_text 'Внешний вид'
wait_text 'Готовые темы';screenshot live-theme-picker
tap_scrolling 'Зимний'
sleep 1
adb shell "run-as $PKG cat shared_prefs/p.xml" | grep -q 'live:winter'
# The entire labeled row is a switch so tapping text and thumb both work.
tap_scrolling 'Живые градиенты'
for attempt in $(seq 1 10); do
  if adb shell "run-as $PKG cat shared_prefs/p.xml" | grep -q 'name="live_motion" value="false"'; then break; fi
  sleep 1
done
if ! adb shell "run-as $PKG cat shared_prefs/p.xml" | grep -q 'name="live_motion" value="false"'; then
  dump_ui
  cat ui-smoke/current.xml
  echo 'Live gradient preference did not turn off' >&2
  exit 1
fi
screenshot live-theme-static
adb shell input keyevent 4;wait_text TeacherHelper;screenshot winter-home
adb shell am force-stop "$PKG";adb shell am start -n "$PKG/ru.teacher.helper.MainActivity"
wait_text TeacherHelper
adb shell "run-as $PKG cat shared_prefs/p.xml" | grep -q 'live:winter'
tap_scrolling Настройки;wait_text 'Готовые темы'
tap_scrolling 'Светлая';sleep 1
adb shell "run-as $PKG cat shared_prefs/p.xml" | grep -q '>light<'
adb shell "run-as $PKG cat shared_prefs/p.xml" | grep -q 'live:winter'
screenshot winter-light
tap_scrolling 'Свой стиль'
sleep 1
adb shell "run-as $PKG cat shared_prefs/p.xml" | grep -q '>plain<'
tap_scrolling 'Размер шрифта';screenshot theme
adb shell input keyevent 4;wait_text TeacherHelper
tap_label Тесты;wait_text 'Поиск по всем темам';screenshot exam-catalog
# The separate exam smoke uses the same helpers and the current catalog.
if [[ -f tools/qa-exam.sh ]]; then bash tools/qa-exam.sh; else echo 'Exam smoke missing';exit 1;fi
# Independently verify the bank route is usable without a neural-model file.
adb shell am start -n "$PKG/ru.teacher.helper.MainActivity" --ez teacher_open_ai true -f 0x24000000
wait_text 'ИИ-агент';wait_text 'Установить модель';screenshot ai-no-model
tap_scrolling 'Составить тест';wait_text Отправить;tap_label Отправить
wait_text 'Проверенный банк приложения';screenshot ai-bank-answer
adb shell "run-as $PKG sh -c 'test ! -f files/local-ai/qwen-15b-6a1a2eb6d156.gguf'"
if adb logcat -d -t 2000 | grep -q 'Process: ru.teacher.helper.qa,'; then
  adb logcat -d -t 2000 | tail -250
  exit 1
fi
echo 'TeacherHelper release UI smoke passed.'
