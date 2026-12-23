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
adb shell "run-as $PKG mkdir -p shared_prefs cache files/local-ai"
printf '%s' '<?xml version="1.0" encoding="utf-8" standalone="yes"?><map><string name="repo">boxtimur003-collab/TeacherHelper</string><boolean name="auto" value="false"/></map>' | adb shell "run-as $PKG sh -c 'cat > shared_prefs/p.xml'"
adb shell "run-as $PKG sh -c 'printf stale > cache/update.apk; printf incomplete > cache/update.apk.part; printf keep > cache/keep-me.txt; printf old > files/local-ai/qwen-05b-74a4da8c9fdb.gguf; printf user > files/keep-me.txt'"
adb shell am start -n "$PKG/ru.teacher.helper.MainActivity" --ez teacher_open_updates true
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
  for n in 1 2 3 4 5; do
    if tap_label "$1"; then return 0; fi
    adb shell input swipe 500 1200 500 600 350
  done
  echo "Control not found after scrolling: $1" >&2
  return 1
}
function screenshot() { adb exec-out screencap -p > "ui-smoke/$1.png"; }
trap 'adb logcat -d -t 2000 > ui-smoke/logcat.txt || true' EXIT
wait_text Настройки
tap_scrolling 'Удалить лишнее';wait_text Освобождено
adb shell "run-as $PKG sh -c 'test ! -e cache/update.apk && test ! -e cache/update.apk.part && test ! -e files/local-ai/qwen-05b-74a4da8c9fdb.gguf && test -e cache/keep-me.txt && test -e files/keep-me.txt'"
echo 'Selective cleanup passed.'
screenshot cleanup
adb shell input swipe 500 600 500 1500 350
adb shell input swipe 500 600 500 1500 350
tap_scrolling Проверить
wait_text 'Обновление'
tap_scrolling Обновить
wait_text 'Скачивание'
# Change orientation from portrait to landscape and send the app into the background. The process-level foreground service must remain alive.
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1
sleep 2
adb shell dumpsys activity services "$PKG" > ui-smoke/services.txt
grep -q 'UpdateDownloadService' ui-smoke/services.txt
adb shell input keyevent HOME
# Verify persistent metadata and the real released file, not just a progress animation.
for attempt in $(seq 1 150); do
    if adb shell "run-as $PKG cat shared_prefs/update_download.xml" 2>/dev/null | grep -q 'ready_target'; then break; fi
    sleep 3
done
adb shell "run-as $PKG cat shared_prefs/update_download.xml" | grep -q 'e3283ccee5973708b839aafc3513bcad9b2f2ae6'
adb shell "run-as $PKG sha256sum cache/update.apk" | grep -q 'c0ff6ae4ca5519211c556eb2af3d8064c84662efc61f547ea6b0a9a67d5a9f65'
adb shell dumpsys notification --noredact > ui-smoke/notifications.txt
grep -q 'Обновление TeacherHelper скачано' ui-smoke/notifications.txt
echo 'Verified complete APK after rotation and backgrounding, notification posted.'
adb shell settings put system user_rotation 0
adb shell am start -n "$PKG/ru.teacher.helper.MainActivity" --ez teacher_open_updates true
sleep 2
tap_scrolling 'Удалить лишнее'
adb shell "run-as $PKG test -f cache/update.apk"
echo 'Ready APK survives cleanup.'
screenshot ready-update
