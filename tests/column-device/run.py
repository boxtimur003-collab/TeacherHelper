#!/usr/bin/env python3
"""Actual offline numbered column preview UI QA on a disposable Android AVD."""
from pathlib import Path
import re, subprocess, sys, time, xml.etree.ElementTree as ET
PKG='ru.teacher.helper.qa'
HELPER='ru.teacher.qafixture.clipboard'
ACTIVITY=f'{PKG}/ru.teacher.helper.MainActivity'
OUT=Path('column-device-proof');OUT.mkdir(exist_ok=True)

def adb(*args, data=None, check=True, timeout=60):
    p=subprocess.run(['adb',*args],input=data,capture_output=True,timeout=timeout)
    if check and p.returncode:raise RuntimeError(f'adb {args!r}: {p.stderr.decode(errors="replace")} {p.stdout.decode(errors="replace")}')
    return p.stdout

def shell(*args, **kw):return adb('shell',*args,**kw).decode(errors='replace').strip()
def norm(t):return ' '.join(t.split())
def bounds(n):
    xs=[int(x) for x in re.findall(r'\d+',n.get('bounds',''))]
    return xs if len(xs)==4 and xs[2]>xs[0] and xs[3]>xs[1] else None

def nodes(t):return list(t.iter('node'))
def vals(n):return (norm(n.get('text','')),norm(n.get('content-desc','')))
def labels(t):return [norm(' '.join(vals(n))) for n in nodes(t) if any(vals(n))]
def find(t, target, package=PKG, exact=False):
    q=norm(target).casefold()
    v=[n for n in nodes(t) if bounds(n) and (not package or n.get('package')==package) and n.get('enabled')=='true' and any((x.casefold()==q if exact else q in x.casefold()) for x in vals(n))]
    return max(v,key=lambda n:bounds(n)[1]) if v else None

def tap(n):
    a,b,c,d=bounds(n);shell('input','tap',str((a+c)//2),str((b+d)//2));time.sleep(.6)
def dump():
    for _ in range(5):
        shell('rm','-f','/sdcard/teacher-column-ui.xml',check=False)
        try:
            shell('uiautomator','dump','/sdcard/teacher-column-ui.xml',timeout=25)
            raw=adb('exec-out','cat','/sdcard/teacher-column-ui.xml',timeout=10)
            tree=ET.fromstring(raw);(OUT/'current.xml').write_bytes(raw)
            if any("System UI isn't responding" in n.get('text','') for n in nodes(tree)):
                x=find(tree,'Wait',package=None,exact=True)
                if x is not None:tap(x);time.sleep(2);continue
            return tree
        except (RuntimeError,subprocess.TimeoutExpired,ET.ParseError):time.sleep(2)
    raise RuntimeError('No valid UI hierarchy after bounded retries')

def wait(predicate, desc, timeout=120):
    end=time.monotonic()+timeout;last=None
    while time.monotonic()<end:
        try:last=dump()
        except RuntimeError:time.sleep(2);continue
        result=predicate(last)
        if isinstance(result,ET.Element) or result:return result
        time.sleep(2)
    raise RuntimeError(f'Timed out waiting for {desc}; last labels={labels(last) if last is not None else []}')

def wait_text(q, package=PKG, exact=False, timeout=120):return wait(lambda t:find(t,q,package,exact),q,timeout)
def click(q, package=PKG, exact=False, timeout=120):tap(wait_text(q,package,exact,timeout))
def edit(t):
    fields=[n for n in nodes(t) if n.get('package')==PKG and n.get('class')=='android.widget.EditText' and bounds(n)]
    return fields[0] if len(fields)==1 else None

def query_visible(q):
    def match(t):
        n=edit(t)
        return n is not None and norm(n.get('text',''))==q
    return wait(match,'search field exactly '+q,25)

def preserve(name):
    dump();(OUT/f'{name}.xml').write_bytes((OUT/'current.xml').read_bytes())
    (OUT/f'{name}.png').write_bytes(adb('exec-out','screencap','-p'))

def scroll(t, up=False):
    boxes=[bounds(n) for n in nodes(t) if n.get('package')==PKG and n.get('scrollable')=='true' and bounds(n)]
    boxes=[b for b in boxes if b[3]-b[1]>200 and b[2]-b[0]>100]
    if boxes:
        a,b,c,d=max(boxes,key=lambda box:(box[2]-box[0])*(box[3]-box[1]));h=d-b
        x=a+int(.18*(c-a));y1=b+int(.80*h);y2=b+int(.25*h)
    else:x,y1,y2=500,1500,650
    if up:y1,y2=y2,y1
    shell('input','swipe',str(x),str(y1),str(x),str(y2),'500');time.sleep(.6)

def scroll_find(q,exact=False,steps=20,up=False):
    for _ in range(steps+1):
        t=dump();n=find(t,q,exact=exact)
        if n is not None:return n
        scroll(t,up)
    raise RuntimeError(f'Missing scrollable text {q!r}: {labels(dump())!r}')

RAW='1. Прочитайте текст.    2. Прочитайте фразу.\nНад рекой туман.    Солнце за облаками.\nВыпишите слово.    Определите число.'
PREVIEW='1. Прочитайте текст.\nНад рекой туман.\nВыпишите слово.\n\n2. Прочитайте фразу.\nСолнце за облаками.\nОпределите число.'
PLAIN='1. Прочитайте текст.\nНад рекой туман.\nВыпишите слово.'
TABLE='Имя    Признак\nДом    предмет\nСиний    цвет'
BUTTON='Просмотреть по двум колонкам'

def exact_editor(text):
    def predicate(t):
        node=edit(t)
        return node is not None and node.get('text','')==text
    wait(predicate,'exact draft '+repr(text),45)

def copy_fixture(choice,phrase):
    shell('am','start','-n',f'{HELPER}/.ClipboardFixtureActivity','--ei','fixture',str(choice))
    wait_text('QA clipboard ready: '+phrase,package=HELPER,exact=True)
    shell('input','keyevent','4')

def insert_fixture(choice,phrase):
    copy_fixture(choice,phrase)
    tap(scroll_find('Вставить',exact=True,steps=15))
    click('К тексту',exact=True)
    exact_editor(phrase)

def clear_draft():
    click('Очистить',exact=True);wait_text('Очистить черновик?')
    click('Очистить',exact=True);click('К тексту',exact=True)

def show_preview():
    tap(scroll_find(BUTTON,exact=True,steps=12))
    wait_text('Две колонки: предпросмотр',exact=True)
    wait_text('Только для двух отдельных заданий, не для таблиц и пар ответов.')
    wait_text(PREVIEW,exact=True)

def absent_preview():
    for _ in range(12):
        t=dump()
        assert find(t,BUTTON,exact=True) is None
        if find(t,'Способ проверки',exact=True) is not None:return
        scroll(t)
    raise RuntimeError('Did not inspect complete editor')

def main():
    apk=Path(sys.argv[1]).resolve();helper=Path(sys.argv[2]).resolve();assert apk.is_file() and helper.is_file()
    adb('wait-for-device',timeout=180)
    for _ in range(120):
        if shell('getprop','sys.boot_completed')=='1':break
        time.sleep(3)
    else:raise RuntimeError('Android did not boot')
    shell('input','keyevent','82');shell('wm','size','1080x2340');shell('wm','density','440')
    shell('cmd','connectivity','airplane-mode','enable');shell('svc','wifi','disable');shell('svc','data','disable')
    assert shell('settings','get','global','airplane_mode_on')=='1'
    assert 'Success' in adb('install','-g',str(apk),timeout=120).decode()
    assert 'Success' in adb('install',str(helper),timeout=100).decode()
    assert shell('pm','path',PKG).startswith('package:')
    adb('logcat','-c')
    shell('am','force-stop',PKG);shell('run-as',PKG,'mkdir','-p','shared_prefs')
    prefs=b'<map><boolean name="auto" value="false"/><boolean name="motion" value="false"/><boolean name="live_motion" value="false"/><string name="theme">dark</string><string name="wallpaper">plain</string></map>'
    adb('shell',f"run-as {PKG} sh -c 'cat > shared_prefs/p.xml'",data=prefs)
    shell('am','start','-n',ACTIVITY)
    click('Фото',exact=True,timeout=180)
    wait_text('Текст',exact=True)
    insert_fixture(1,RAW)
    preserve('original-draft')
    show_preview();preserve('preview-before-dismiss')
    click('Закрыть',exact=True);click('К тексту',exact=True)
    exact_editor(RAW);preserve('original-after-dismiss')
    show_preview();preserve('preview-before-copy')
    click('Скопировать',exact=True);click('К тексту',exact=True)
    exact_editor(RAW);preserve('original-after-copy')
    # Only the disposable lab clipboard, populated by the app's explicit synthetic copy action.
    clear_draft()
    tap(scroll_find('Вставить',exact=True,steps=15));click('К тексту',exact=True)
    exact_editor(PREVIEW);preserve('copied-preview-pasted')
    print('PASS exact original unchanged after dismiss and copy; copied alternate order independently pasted',flush=True)
    for choice,phrase,label in [(2,PLAIN,'plain'),(3,TABLE,'table')]:
        clear_draft();insert_fixture(choice,phrase);exact_editor(phrase)
        absent_preview();click('К тексту',exact=True);exact_editor(phrase)
        preserve(label+'-unchanged')
        print('PASS '+label+' no preview and exact draft unchanged',flush=True)
    log=adb('logcat','-d','-t','4000').decode(errors='replace')
    if re.search(r'Process: ru\\.teacher\\.helper\\.qa,',log):raise AssertionError('QA app crash in emulator logcat')
    assert shell('settings','get','global','airplane_mode_on')=='1'
    print('ANDROID NUMBERED COLUMN PREVIEW PASS: explicit preview, dismissal/copy preserve original, exact synthetic clipboard, ordinary drafts unchanged, offline.',flush=True)

try:main()
finally:
    try:(OUT/'logcat.txt').write_bytes(adb('logcat','-d','-t','4000',check=False))
    except Exception:pass
