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
adb shell am start -n ru.teacher.helper.qa/ru.teacher.helper.MainActivity
function dump_ui() {
  for attempt in 1 2 3; do
    adb shell rm -f /sdcard/teacher-ui.xml >/dev/null
    adb shell uiautomator dump /sdcard/teacher-ui.xml >/dev/null || continue
    if adb exec-out cat /sdcard/teacher-ui.xml > ui-smoke/current.xml && grep -q '<hierarchy' ui-smoke/current.xml; then return 0; fi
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
  for n in 1 2 3 4; do
    if tap_label "$1"; then return 0; fi
    adb shell input swipe 500 1200 500 600 350
  done
  echo "Control not found after scrolling: $1" >&2
  return 1
}
function screenshot() { adb exec-out screencap -p > "ui-smoke/$1.png"; }
trap 'adb logcat -d -t 2000 > ui-smoke/logcat.txt || true' EXIT
wait_text TeacherHelper
wait_text 'Мультитул'
screenshot home
for tuple in 'Фото|Фото / PDF|multitool' 'Тесты|Вариант целиком|practice' 'Учитель|Новая работа|builder' 'ИИ|ИИ-агент|ai' 'Главная|TeacherHelper|home-return'; do
  IFS='|' read -r label check img <<< "$tuple"
  tap_label "$label";wait_text "$check";screenshot "$img"
  if [[ "$label" == 'Тесты' ]]; then
    tap_label 'Вариант целиком'; wait_text 'Тренировочный вариант'; screenshot exam-question
    adb shell input keyevent 4;wait_text 'Выйти из тренировки?';tap_label 'Выйти';wait_text 'Вариант целиком'
  elif [[ "$label" == 'Учитель' ]]; then
    tap_scrolling 'Все типы × 1';wait_text 'Составить 1 вар.';tap_label 'Составить 1 вар.';wait_text 'Вариант 1 из 1';screenshot teacher-preview
    tap_label 'Ключи';wait_text 'Поделиться ключами';screenshot teacher-keys
    adb shell input keyevent 4;wait_text 'Новая работа'
  elif [[ "$label" == 'ИИ' ]]; then
    tap_scrolling 'Составить тест';wait_text 'Отправить';tap_label Отправить;wait_text 'Проверенный банк заданий';screenshot ai-bank-answer
  fi
done
tap_label Настройки
wait_text 'Внешний вид'
screenshot settings
tap_label Тёмная
wait_text 'Внешний вид'
screenshot settings-dark
adb shell input keyevent 4
wait_text TeacherHelper
screenshot home-dark
if adb logcat -d -t 2000 | grep -q 'Process: ru.teacher.helper.qa,'; then
  adb logcat -d -t 2000 | tail -250
  exit 1
fi
echo 'Navigation, sections and theme smoke passed.'
