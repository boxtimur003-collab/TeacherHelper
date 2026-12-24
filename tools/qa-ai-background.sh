#!/usr/bin/env bash
# Run only against the debug QA app and disposable emulator (not a user's phone).
set -euo pipefail
PKG=ru.teacher.helper.qa
MODEL_SHA=6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e
MODEL_SIZE=1117320736
MODEL_PATH="${1:-${RUNNER_TEMP:-/tmp}/teacher-qa-model.gguf}"
REMOTE=files/local-ai/qwen-15b-6a1a2eb6d156.gguf
mkdir -p ui-smoke
trap 'adb logcat -d -t 3000 > ui-smoke/ai-logcat.txt || true; adb shell "run-as $PKG cat shared_prefs/offline_ai_conversations.xml" > ui-smoke/ai-history.xml || true' EXIT
if [[ ! -f "$MODEL_PATH" ]] || ! echo "$MODEL_SHA  $MODEL_PATH" | sha256sum -c --status; then
    curl -fL --retry 3 --connect-timeout 20 --max-time 1200 \
      'https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/91cad51170dc346986eccefdc2dd33a9da36ead9/qwen2.5-1.5b-instruct-q4_k_m.gguf?download=true' -o "$MODEL_PATH"
fi
[[ "$(stat -c %s "$MODEL_PATH")" == "$MODEL_SIZE" ]]
echo "$MODEL_SHA  $MODEL_PATH" | sha256sum -c
adb wait-for-device
adb shell pm path "$PKG" | grep -q '^package:'
adb shell am force-stop "$PKG"
adb shell "run-as $PKG mkdir -p files/local-ai shared_prefs"
# Stream directly into app-private files, avoiding another 1.12GB temporary copy.
existing_size=$(adb shell "run-as $PKG stat -c %s $REMOTE 2>/dev/null" | tr -d '\r' || true)
if [[ "$existing_size" != "$MODEL_SIZE" ]] || ! adb shell "run-as $PKG sha256sum $REMOTE" | grep -q "$MODEL_SHA"; then
    adb shell -T "run-as $PKG sh -c 'cat > $REMOTE'" < "$MODEL_PATH"
fi
actual_size=$(adb shell "run-as $PKG stat -c %s $REMOTE" | tr -d '\r')
[[ "$actual_size" == "$MODEL_SIZE" ]]
adb shell "run-as $PKG sha256sum $REMOTE" | tee ui-smoke/ai-model-sha.txt | grep "$MODEL_SHA"
adb shell "run-as $PKG rm -f files/local-ai/qwen-15b-6a1a2eb6d156.verified"
printf '%s' '<map><boolean name="auto" value="false"/><boolean name="ai_background" value="true"/></map>' | adb shell -T "run-as $PKG sh -c 'cat > shared_prefs/p.xml'"
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS || true
adb logcat -c
adb shell am start -n "$PKG/ru.teacher.helper.MainActivity" --ez teacher_open_ai true -f 0x24000000
function dump_ui(){
    adb shell rm -f /sdcard/teacher-ai-qa.xml >/dev/null
    adb shell uiautomator dump /sdcard/teacher-ai-qa.xml >/dev/null || return 1
    adb exec-out cat /sdcard/teacher-ai-qa.xml > ui-smoke/ai-background.xml
    grep -q '<hierarchy' ui-smoke/ai-background.xml
}
function tap_label(){
    local query="$1"
    for attempt in $(seq 1 16);do
      if dump_ui && read -r x y < <(python3 - "$query" <<'PY'
import sys,xml.etree.ElementTree as ET,re
q=sys.argv[1]
r=ET.parse('ui-smoke/ai-background.xml').getroot()
ns=[n for n in r.iter('node') if q in (n.get('text',''),n.get('content-desc',''))]
if not ns:ns=[n for n in r.iter('node') if q in n.get('text','')+' '+n.get('content-desc','')]
for n in reversed(ns):
    b=list(map(int,re.findall(r'\d+',n.get('bounds',''))))
    if n.get('enabled')!='false' and len(b)==4 and b[2]>b[0] and b[3]>b[1]:
        print((b[0]+b[2])//2,(b[1]+b[3])//2);break
else:sys.exit(1)
PY
      );then adb shell input tap "$x" "$y";return 0;fi
      sleep 1
    done
    echo "Missing AI control: $query" >&2; adb exec-out screencap -p > ui-smoke/ai-background-failed.png || true; adb logcat -d -t 2000 > ui-smoke/ai-logcat.txt || true; return 1
}
tap_label '+'
tap_label 'Напишите вопрос'
QUESTION=Hi
adb shell input text "$QUESTION"
sleep 2
adb exec-out screencap -p > ui-smoke/ai-composer-keyboard.png
tap_label 'Отправить'
adb shell input keyevent 3
working=0;tokens=0;ready=0
for i in $(seq 1 "${TEACHER_AI_QA_POLLS:-150}");do
    adb shell dumpsys notification --noredact > ui-smoke/ai-notifications.txt
    if grep -F 'ИИ работает' ui-smoke/ai-notifications.txt >/dev/null;then working=1;cp ui-smoke/ai-notifications.txt ui-smoke/ai-working-notification.txt;fi
    if grep -F 'Ответ · ' ui-smoke/ai-notifications.txt >/dev/null;then tokens=1;fi
    if grep -F 'ИИ ответил' ui-smoke/ai-notifications.txt >/dev/null;then ready=1;break;fi
    if grep -F 'ИИ завершил работу' ui-smoke/ai-notifications.txt >/dev/null;then break;fi
    sleep 2
done
[[ "$working" == 1 ]] || { echo "Working notification missing";exit 1; }
[[ "$ready" == 1 ]] || { echo "Ready notification missing";exit 1; }
adb shell "run-as $PKG cat shared_prefs/offline_ai_conversations.xml" > ui-smoke/ai-history.xml
python3 - "$QUESTION" <<'PY'
import sys,json,xml.etree.ElementTree as ET
root=ET.parse('ui-smoke/ai-history.xml').getroot()
data=next(x.text for x in root if x.attrib.get('name')=='chat_list_v1')
turns=[t for c in json.loads(data) for t in c['turns']]
matching=[t for t in turns if t.get('question')==sys.argv[1]]
assert matching and matching[-1].get('answer') and not matching[-1].get('error'),matching
assert 'Локальный ИИ' in matching[-1]['label'],matching[-1]
print('Real neural answer persisted while Activity backgrounded:',len(matching[-1]['answer']),'characters')
PY
echo "Real background answer, working and completion notifications passed; output progress notification observed: $tokens"
