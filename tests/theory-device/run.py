#!/usr/bin/env python3
"""Read-only theory navigation on a disposable offline hosted Android AVD."""
from pathlib import Path
import re, subprocess, sys, time, xml.etree.ElementTree as ET
PKG='ru.teacher.helper.qa'
HELPER='ru.teacher.qafixture.clipboard'
ACTIVITY=f'{PKG}/ru.teacher.helper.MainActivity'
OUT=Path('theory-device-proof');OUT.mkdir(exist_ok=True)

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
        shell('rm','-f','/sdcard/teacher-theory-ui.xml',check=False)
        try:
            shell('uiautomator','dump','/sdcard/teacher-theory-ui.xml',timeout=25)
            raw=adb('exec-out','cat','/sdcard/teacher-theory-ui.xml',timeout=10)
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
        x=(a+c)//2;y1=b+int(.80*h);y2=b+int(.25*h)
    else:x,y1,y2=500,1500,650
    if up:y1,y2=y2,y1
    shell('input','swipe',str(x),str(y1),str(x),str(y2),'500');time.sleep(.6)

def scroll_find(q,exact=False,steps=20,up=False):
    for _ in range(steps+1):
        t=dump();n=find(t,q,exact=exact)
        if n is not None:return n
        scroll(t,up)
    raise RuntimeError(f'Missing scrollable text {q!r}: {labels(dump())!r}')

def set_query(choice,phrase):
    shell('am','start','-n',f'{HELPER}/.ClipboardFixtureActivity','--ei','fixture',str(choice))
    wait_text('QA clipboard ready: '+phrase,package=HELPER,exact=True)
    shell('input','keyevent','4');wait_text('Номер или тема задания')
    n=wait(edit,'unique theory search field');tap(n)
    shell('input','keyevent','279');time.sleep(1.2)
    t=dump();n=edit(t)
    if n is None or norm(n.get('text',''))!=phrase:
        # Bounded visible context-menu fallback for stock Android/Compose paste.
        if n is None:raise RuntimeError('No editable search field after paste')
        previous=norm(n.get('text',''))
        if phrase in previous:raise RuntimeError('Unexpected pasted value '+repr(previous))
        a,b,c,d=bounds(n);x=(a+c)//2;y=(b+d)//2
        shell('input','swipe',str(x),str(y),str(x),str(y),'900')
        tap(wait_text('Paste',package=None,exact=True,timeout=15))
    query_visible(phrase)
    t=dump()
    if any(n.get('package','').endswith('inputmethod.latin') for n in nodes(t)) or 'mInputShown=true' in shell('dumpsys','input_method'):
        shell('input','keyevent','4')
    query_visible(phrase)

NE=[('rule','С глаголами и деепричастиями НЕ обычно раздельно'),
    ('exception-section','Исключения и частые ошибки'),
    ('exception','Отдельно запомните традиционные раздельные написания: не преминуть, не поздоровиться, не обессудьте, не терпится.'),
    ('distinction','Производный предлог «несмотря на» означает «вопреки»'),
    ('example-section','Примеры с объяснениями'),
    ('example','Мне не терпится раскрыть посылку; я негодую из-за задержки.')]
PREP=[('rule','В производных предлогах «несмотря на» и «невзирая на» НЕ пишется слитно'),
      ('exception-section','Исключения и частые ошибки'),
      ('exception','Не решайте по одному наличию «на»'),
      ('example-section','Примеры с объяснениями'),
      ('example','Несмотря на сильный ветер, мы закончили пробежку. — Он набрал код, не смотря на клавиатуру.')]

def verify_points(prefix,points):
    for suffix,phrase in points:
        scroll_find(phrase);preserve(prefix+'-'+suffix);print(f'PASS {prefix}-{suffix}: visible {phrase}',flush=True)

def open_lesson(exam,number,prefix,phrase,points,subtopic=None):
    label=f'{exam} №{number}'
    tap(scroll_find(label+' ·'))
    wait_text(label,exact=True)
    scroll_find('Основные правила');preserve(prefix+'-top')
    if subtopic:
        scroll_find('Подробные правила по подтемам')
        tap(scroll_find(subtopic,exact=True));preserve(prefix+'-subtopic')
        scroll_find('Правила',exact=True)
    verify_points(prefix,points)
    shell('input','keyevent','4');scroll_find('Номер или тема задания',up=True)
    query_visible(phrase);preserve(prefix+'-back-search');scroll_find(label+' ·')
    print(f'PASS {prefix} full lesson and preserved real search on Back',flush=True)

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
    assert 'Success' in adb('install',str(helper),timeout=120).decode()
    assert shell('pm','path',PKG).startswith('package:')
    adb('logcat','-c');shell('am','force-stop',PKG);shell('run-as',PKG,'mkdir','-p','shared_prefs')
    prefs=b'<map><boolean name="auto" value="false"/><boolean name="motion" value="false"/><boolean name="live_motion" value="false"/><string name="theme">dark</string><string name="wallpaper">plain</string></map>'
    adb('shell',f"run-as {PKG} sh -c 'cat > shared_prefs/p.xml'",data=prefs)
    shell('am','start','-n',ACTIVITY);click('Тесты',exact=True)
    wait_text('Поиск по всем темам',timeout=200);click('ЕГЭ',exact=True);click('Теория',exact=True)
    wait_text('Номер или тема задания')
    set_query(1,'преминуть');preserve('ege-search-reminut')
    open_lesson('ЕГЭ',13,'ege13','преминуть',NE)
    tap(scroll_find('ОГЭ',exact=True,up=True));set_query(1,'преминуть');preserve('oge-search-reminut')
    open_lesson('ОГЭ',6,'oge6-ne','преминуть',NE,'НЕ и НИ')
    open_lesson('ОГЭ',7,'oge7-ne','преминуть',NE,'НЕ и НИ')
    tap(scroll_find('ЕГЭ',exact=True,up=True));set_query(2,'несмотря на');preserve('ege-search-despite')
    open_lesson('ЕГЭ',14,'ege14','несмотря на',PREP)
    tap(scroll_find('ОГЭ',exact=True,up=True));set_query(2,'несмотря на');preserve('oge-search-despite')
    open_lesson('ОГЭ',6,'oge6-prep','несмотря на',PREP,'Слитно, раздельно, через дефис')
    open_lesson('ОГЭ',7,'oge7-prep','несмотря на',PREP,'Слитно, раздельно, через дефис')
    log=adb('logcat','-d','-t','4000').decode(errors='replace')
    if re.search(r'Process: ru\.teacher\.helper\.qa,',log):raise AssertionError('QA app crash in emulator logcat')
    print('ANDROID THEORY UI PASS: two real Russian queries, six lesson/subtopic opens and Back/search retention, all original rule/exception/example proofs offline.',flush=True)

try:main()
finally:
    try:(OUT/'logcat.txt').write_bytes(adb('logcat','-d','-t','4000',check=False))
    except Exception:pass
