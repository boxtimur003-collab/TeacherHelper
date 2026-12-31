#!/usr/bin/env python3
"""Actual offline reference and punctuation UI QA on a disposable Android AVD."""
from pathlib import Path
import re, subprocess, sys, time, xml.etree.ElementTree as ET
PKG='ru.teacher.helper.qa'
HELPER='ru.teacher.qafixture.clipboard'
ACTIVITY=f'{PKG}/ru.teacher.helper.MainActivity'
OUT=Path('reference-device-proof');OUT.mkdir(exist_ok=True)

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
        shell('rm','-f','/sdcard/teacher-reference-ui.xml',check=False)
        try:
            shell('uiautomator','dump','/sdcard/teacher-reference-ui.xml',timeout=25)
            raw=adb('exec-out','cat','/sdcard/teacher-reference-ui.xml',timeout=10)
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

QUERY_LABEL='Поиск по словам или правилам'

def search_field():
    for _ in range(13):
        t=dump()
        n=edit(t)
        if n is not None:
            return n
        scroll(t,up=True)
    raise RuntimeError('No unique visible reference search field: '+repr(labels(dump())))

def hide_ime():
    t=dump()
    if any(n.get('package','').endswith('inputmethod.latin') for n in nodes(t)) or 'mInputShown=true' in shell('dumpsys','input_method'):
        shell('input','keyevent','4')
        time.sleep(.8)
    wait(edit,'unique reference search field after hiding keyboard',30)

def empty_search():
    n=search_field()
    tap(n)
    shell('input','keyevent','123')
    shell('input','keyevent',*(['67']*16))
    def empty(t):
        n=edit(t)
        return n is not None and norm(n.get('text','')) in ('',QUERY_LABEL)
    wait(empty,'empty actual search field',25)
    hide_ime()
    wait_text('33 из 33 правил',exact=True)
    print('PASS cleared spelling search list: 33/33',flush=True)

def copy_fixture(choice,phrase):
    shell('am','start','-n',f'{HELPER}/.ClipboardFixtureActivity','--ei','fixture',str(choice))
    wait_text('QA clipboard ready: '+phrase,package=HELPER,exact=True)
    shell('input','keyevent','4')

def set_query(choice,phrase):
    empty_search()
    copy_fixture(choice,phrase)
    n=search_field()
    tap(n)
    shell('input','keyevent','279')
    time.sleep(1.2)
    t=dump()
    n=edit(t)
    if n is None or norm(n.get('text',''))!=phrase:
        if n is None:raise RuntimeError('No editable reference search field after paste')
        previous=norm(n.get('text',''))
        if previous not in ('',QUERY_LABEL):raise RuntimeError('Unexpected pasted value '+repr(previous))
        a,b,c,d=bounds(n);x=(a+c)//2;y=(b+d)//2
        shell('input','swipe',str(x),str(y),str(x),str(y),'900')
        tap(wait_text('Paste',package=None,exact=True,timeout=15))
    query_visible(phrase)
    hide_ime()
    query_visible(phrase)

def test_query(choice,phrase,count,titles):
    set_query(choice,phrase)
    wait_text(f'{count} из 33 правил',exact=True)
    preserve(f'query-{choice}-count')
    for i,title in enumerate(titles):
        scroll_find(title,exact=True,steps=12)
        preserve(f'query-{choice}-rule-{i+1}')
    print(f'PASS real search {phrase!r}: {count}/33, visible exact rules {titles!r}',flush=True)

def test_punctuation():
    empty_search()
    click('Пунктуация',exact=True)
    wait_text('18 из 18 правил',exact=True)
    scroll_find('Вводные слова',exact=True,steps=10)
    preserve('punctuation-filter')
    # The section chips are in the first lazy item; scroll upward before switching.
    tap(scroll_find('Орфография',exact=True,up=True,steps=12))
    wait_text('33 из 33 правил',exact=True)
    click('Текст',exact=True)
    sentence='Катало́г, по-моему, готов.'
    copy_fixture(7,sentence)
    wait_text('Текст',exact=True)
    tap(scroll_find('Вставить',exact=True,steps=15))
    for _ in range(10):
        t=dump()
        if edit(t) is not None:break
        scroll(t,up=True)
    else:raise RuntimeError('Draft editor not visible after paste')
    query_visible(sentence)
    preserve('draft-before')
    tap(scroll_find('Запятые',exact=True,steps=15))
    tap(scroll_find('Найти места для проверки',exact=True,steps=12))
    scroll_find('Найдено мест для проверки: 1. Это не список ошибок.',steps=12)
    scroll_find('по-моему · Вводные слова',exact=True,steps=12)
    # Require the text as result context, not merely the editable draft.
    for _ in range(9):
        t=dump()
        match=[n for n in nodes(t) if n.get('package')==PKG and bounds(n) and n.get('class')!='android.widget.EditText' and norm(n.get('text',''))==sentence]
        if match:break
        scroll(t)
    else:raise RuntimeError('Exact punctuation result context not visible')
    preserve('punctuation-exact-context')
    # Verify original draft remains unchanged after reading the result.
    for _ in range(16):
        t=dump(); n=edit(t)
        if n is not None:break
        scroll(t,up=True)
    else:raise RuntimeError('Draft editor not visible after returning upward')
    query_visible(sentence)
    preserve('draft-after')
    print('PASS section filter and actual punctuation hint preserved exact marked source text',flush=True)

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
    adb('logcat','-c')
    shell('am','force-stop',PKG);shell('run-as',PKG,'mkdir','-p','shared_prefs')
    prefs=b'<map><boolean name="auto" value="false"/><boolean name="motion" value="false"/><boolean name="live_motion" value="false"/><string name="theme">dark</string><string name="wallpaper">plain</string></map>'
    adb('shell',f"run-as {PKG} sh -c 'cat > shared_prefs/p.xml'",data=prefs)
    shell('am','start','-n',ACTIVITY)
    click('Фото',exact=True,timeout=180)
    click('Справочник',exact=True)
    wait_text(QUERY_LABEL)
    wait_text('33 из 33 правил',exact=True)
    preserve('reference-initial')
    test_query(1,'каталог',1,['Ударения в трудных словах'])
    test_query(2,'катало́г',1,['Ударения в трудных словах'])
    test_query(3,'лесной',1,['Безударная гласная в корне'])
    test_query(4,'лесно́й',1,['Безударная гласная в корне'])
    test_query(5,'корень',3,['Безударная гласная в корне','Непроверяемые написания','Двойная согласная на стыке морфем'])
    test_query(6,'ко́рень',3,['Безударная гласная в корне','Непроверяемые написания','Двойная согласная на стыке морфем'])
    test_punctuation()
    log=adb('logcat','-d','-t','4000').decode(errors='replace')
    if re.search(r'Process: ru\.teacher\.helper\.qa,',log):raise AssertionError('QA app crash in emulator logcat')
    assert shell('settings','get','global','airplane_mode_on')=='1'
    print('ANDROID REFERENCE UI PASS: six real Unicode queries, clear/section filters, exact punctuation context and unchanged source text. Offline.',flush=True)

try:main()
finally:
    try:(OUT/'logcat.txt').write_bytes(adb('logcat','-d','-t','4000',check=False))
    except Exception:pass
