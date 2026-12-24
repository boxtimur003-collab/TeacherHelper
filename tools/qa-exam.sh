#!/usr/bin/env bash
# Run only on a disposable Android emulator with TeacherHelper QA installed.
set -euo pipefail
mkdir -p ui-smoke
PKG=ru.teacher.helper.qa
adb wait-for-device
adb shell am force-stop "$PKG"
adb shell am start -n "$PKG/ru.teacher.helper.MainActivity"
dump_ui(){
 for i in 1 2 3; do
  adb shell rm -f /sdcard/teacher-ui.xml >/dev/null
  adb shell uiautomator dump /sdcard/teacher-ui.xml >/dev/null || continue
  adb exec-out cat /sdcard/teacher-ui.xml > ui-smoke/exam-flow.xml
  if grep -q '<hierarchy' ui-smoke/exam-flow.xml; then return 0; fi
  sleep 2
 done
 return 1
}
coords(){
 python3 - "$1" <<'PY'
import re,sys,xml.etree.ElementTree as ET
q=sys.argv[1]
root=ET.parse('ui-smoke/exam-flow.xml')
nodes=[n for n in root.iter('node') if q in (n.get('text','')+' '+n.get('content-desc',''))]
for n in nodes:
 b=list(map(int,re.findall(r'\d+',n.get('bounds',''))))
 if len(b)==4 and b[2]>b[0] and b[3]>b[1]:
  print((b[0]+b[2])//2,(b[1]+b[3])//2);break
else: sys.exit(1)
PY
}
wait_text(){
 for i in $(seq 1 15);do
  if dump_ui && coords "$1" >/dev/null;then return 0;fi
  sleep 2
 done
 echo "Missing exam label: $1" >&2;return 1
}
tap(){
 wait_text "$1"
 read -r x y < <(coords "$1")
 adb shell input tap "$x" "$y"
}
# Use the actual UIAutomator scrollable rectangle (the essay dialog is shorter
# than the surrounding screen on some emulator densities). Never swipe outside it.
scroll_once(){
 local x y1 y2
 if read -r x y1 y2 < <(python3 - <<'PYSCROLL'
import re,xml.etree.ElementTree as ET
root=ET.parse('ui-smoke/exam-flow.xml').getroot()
boxes=[]
for n in root.iter('node'):
 if n.get('scrollable')!='true':continue
 b=list(map(int,re.findall(r'\d+',n.get('bounds',''))))
 if len(b)==4 and b[3]-b[1]>200 and b[2]-b[0]>100:boxes.append(b)
if not boxes:raise SystemExit(1)
a,b,c,d=max(boxes,key=lambda box:(box[2]-box[0])*(box[3]-box[1]))
h=d-b
print((a+c)//2,b+int(.82*h),b+int(.20*h))
PYSCROLL
 ); then adb shell input swipe "$x" "$y1" "$x" "$y2" 450
 else adb shell input swipe 500 1400 500 650 450
 fi
}
tap_scroll(){
 for i in $(seq 1 7);do
  if dump_ui && coords "$1" >/dev/null;then tap "$1";return 0;fi
  scroll_once;sleep 1
 done
 echo "Missing scrollable control: $1" >&2;return 1
}
find_scroll(){
 for i in $(seq 1 10);do
  if dump_ui && coords "$1" >/dev/null;then return 0;fi
  scroll_once;sleep 1
 done
 echo "Missing scrolled exam label: $1" >&2
 adb exec-out screencap -p > ui-smoke/exam-failed.png || true
 return 1
}
tap 'Тесты'
wait_text 'Поиск по всем темам'
tap_scroll 'Экзамен · 210 мин'
wait_text 'ЕГЭ · Экзамен'
wait_text 'До окончания'
tap 'Отметить'
wait_text 'Отмечено'
tap 'Бланк ответов'
wait_text 'Бланк ответов'
adb exec-out screencap -p > ui-smoke/exam-answer-sheet.png
tap 'Закрыть'
tap 'Письменная часть'
find_scroll 'Ваш письменный ответ'
find_scroll 'Помощь ИИ доступна после окончания экзамена'
adb exec-out screencap -p > ui-smoke/exam-writing-timed.png
tap 'Закрыть'
wait_text 'ЕГЭ · Экзамен'
# Use the actual top Back button once the modal is gone, rather than a key
# event that can be consumed by the outgoing writing dialog.
tap 'Назад'
wait_text 'Прервать экзамен?'
tap 'Выйти'
wait_text 'Вариант целиком'
tap_scroll 'Открыть работу по ссылке'
wait_text 'Ссылка TeacherHelper'
adb exec-out screencap -p > ui-smoke/exam-link-import.png
tap 'Отмена'
echo 'Timed exam, flags, answer sheet, writing assistance restriction, and link import form passed.'

# Exercise an actual created assignment through the app's inbound deep-link handler.
tap 'Учитель'
wait_text 'Новая работа'
tap_scroll 'Все типы × 1'
tap_scroll 'Составить 1 вар.'
wait_text 'Вариант 1 из 1'
tap_scroll 'Отправить вариант по ссылке'
wait_text 'Ссылка на вариант'
dump_ui
TOKEN=$(python3 - <<'PYLINK'
import re,xml.etree.ElementTree as ET
root=ET.parse('ui-smoke/exam-flow.xml')
for node in root.iter('node'):
 m=re.search(r'https://boxtimur003-collab.github.io/TeacherHelper/share/#v1/([A-Za-z0-9_-]+)',node.get('text',''))
 if m:
  print(m.group(1)); break
else: raise SystemExit('Assignment link missing')
PYLINK
)
test -n "$TOKEN"
adb exec-out screencap -p > ui-smoke/exam-link-share.png
# Close the dialog, then drive the preview's visible Back button. Hardware Back
# immediately after dismissal can be consumed by the outgoing Compose dialog.
tap 'Закрыть'
wait_text 'Вариант 1 из 1'
tap 'Назад'
wait_text 'Новая работа'
adb shell am start -a android.intent.action.VIEW -d "teacherhelper://assignment/v1/$TOKEN" -p "$PKG"
wait_text 'Ссылка TeacherHelper'
tap 'Проверить ссылку'
wait_text 'Работа учителя'
tap 'Начать'
wait_text 'Отвечено:'
echo 'Builder generated a real assignment, and its deep link reopened a student attempt.'
