#!/usr/bin/env python3
"""Offline QA-only account-card behavior; no Google sign-in or account records."""
from pathlib import Path
import hashlib, re, subprocess, sys, time, xml.etree.ElementTree as ET

PKG='ru.teacher.helper.qa'
ACTIVITY=f'{PKG}/ru.teacher.helper.MainActivity'
ROOT=Path(__file__).resolve().parent
OUT=Path('account-device-proof');OUT.mkdir(exist_ok=True)


def adb(*args, data=None, check=True, timeout=60):
    p=subprocess.run(['adb',*args],input=data,capture_output=True,timeout=timeout)
    if check and p.returncode: raise RuntimeError(f'adb {args!r}: {p.stderr.decode(errors="replace")} {p.stdout.decode(errors="replace")}')
    return p.stdout

def shell(*args, **kw): return adb('shell',*args,**kw).decode(errors='replace').strip()
def norm(t): return ' '.join(t.split())
def bounds(n):
    xs=[int(x) for x in re.findall(r'\d+',n.get('bounds',''))]
    if len(xs)==4 and xs[2]>xs[0] and xs[3]>xs[1]:return xs
    return None

def dump():
    for _ in range(5):
        shell('rm','-f','/sdcard/teacher-ocr-ui.xml',check=False)
        try:
            shell('uiautomator','dump','/sdcard/teacher-ocr-ui.xml',timeout=25)
            raw=adb('exec-out','cat','/sdcard/teacher-ocr-ui.xml',timeout=10)
            tree=ET.fromstring(raw);(OUT/'current.xml').write_bytes(raw)
            # Emulator system ANR is not an app pass. Wait only for this known OS popup.
            if any("System UI isn't responding" in n.get('text','') for n in tree.iter('node')):
                wait=find(tree,('Wait',));
                if wait is not None:tap(wait);time.sleep(4);continue
            return tree
        except (RuntimeError, subprocess.TimeoutExpired, ET.ParseError): time.sleep(2)
    raise RuntimeError('No valid UI hierarchy after bounded retries')

def labels(t):return [norm(n.get('text','')+' '+n.get('content-desc','')) for n in t.iter('node') if n.get('text') or n.get('content-desc')]
def nodes(t): return list(t.iter('node'))
def pkg(t, prefix): return any(n.get('package','').startswith(prefix) for n in nodes(t))
def picker(t): return any(pkg(t,x) for x in ('com.android.documentsui','com.google.android.documentsui'))
def text(n):return (norm(n.get('text','')),norm(n.get('content-desc','')))
def find(t, names, contains=False, package=None, enabled=True):
    targets=tuple(norm(x).casefold() for x in names)
    matches=[]
    for n in nodes(t):
        if package and not n.get('package','').startswith(package):continue
        if enabled and n.get('enabled')!='true':continue
        if bounds(n) is None:continue
        values=tuple(x.casefold() for x in text(n))
        if any((v==a if not contains else a in v) for a in targets for v in values):matches.append(n)
    # Prefer displayed semantic text with full file name; avoid clicking non-content duplicates.
    return max(matches,key=lambda n:bounds(n)[1]) if matches else None

def tap(n):
    a,b,c,d=bounds(n);shell('input','tap',str((a+c)//2),str((b+d)//2));time.sleep(.6)
def wait(condition, desc, timeout=150):
    end=time.monotonic()+timeout; last=None
    while time.monotonic()<end:
        try:last=dump()
        except RuntimeError:time.sleep(2);continue
        result=condition(last)
        if isinstance(result, ET.Element) or result:return result
        time.sleep(2)
    raise RuntimeError(f'Timed out waiting for {desc}; last labels={labels(last) if last is not None else []}')

def screenshot(name): (OUT/f'{name}.png').write_bytes(adb('exec-out','screencap','-p'))
def preserve(name):
    dump();(OUT/f'{name}.xml').write_bytes((OUT/'current.xml').read_bytes());screenshot(name)

def wait_app_button(name, timeout=180):return wait(lambda t:find(t,(name,),package=PKG),name,timeout)
def click_app(name, timeout=180):tap(wait_app_button(name,timeout))


def main():
    apk=Path(sys.argv[1]).resolve();assert apk.is_file(),apk
    adb('wait-for-device',timeout=180)
    for _ in range(120):
        if shell('getprop','sys.boot_completed')=='1':break
        time.sleep(3)
    else:raise RuntimeError('Android did not boot')
    shell('input','keyevent','82');shell('wm','size','1080x2340');shell('wm','density','440')
    shell('cmd','connectivity','airplane-mode','enable');shell('svc','wifi','disable');shell('svc','data','disable')
    assert shell('settings','get','global','airplane_mode_on')=='1'
    assert 'Success' in adb('install','-g',str(apk),timeout=120).decode()
    assert shell('pm','path',PKG).startswith('package:')
    adb('logcat','-c');shell('am','force-stop',PKG);shell('run-as',PKG,'mkdir','-p','shared_prefs')
    prefs=b'<map><boolean name="auto" value="false"/><boolean name="motion" value="false"/><boolean name="live_motion" value="false"/><string name="theme">dark</string><string name="wallpaper">plain</string></map>'
    adb('shell',f"run-as {PKG} sh -c 'cat > shared_prefs/p.xml'",data=prefs)
    shell('am','start','-n',ACTIVITY)
    for _ in range(8):
        t=dump();target=find(t,('Настройки',),package=PKG)
        if target is not None:tap(target);break
        shell('input','swipe','500','1500','500','600','400')
    else:raise RuntimeError('Settings not reached from home')
    # The disabled Google control may expose its text as a child; all ancestor
    # disabled state is inspected, without clicking any Google action.
    deadline=time.monotonic()+80;seen_guest=False;seen_release=False;seen_google_disabled=False
    found_retry=False; snapshots=0
    while time.monotonic()<deadline and not (seen_guest and seen_release and seen_google_disabled):
        t=dump();assert pkg(t,PKG),labels(t)
        guest=find(t,('Учитесь без регистрации',),package=PKG,enabled=False)
        rel=find(t,('Google-вход доступен только в подписанном релизе.',),package=PKG,enabled=False)
        parent={child:n for n in nodes(t) for child in list(n) if child.tag=='node'}
        for n in nodes(t):
            if n.get('package')!=PKG or bounds(n) is None:continue
            values=text(n)
            if any('Войти через Google' in v for v in values):
                chain=[];current=n
                while current is not None:
                    chain.append(current);current=parent.get(current)
                disabled=any(x.get('enabled')=='false' for x in chain)
                assert disabled,('Google sign-in unexpectedly enabled in QA',values)
                seen_google_disabled=True
        seen_guest=seen_guest or guest is not None;seen_release=seen_release or rel is not None
        if find(t,('Повторить подключение',),package=PKG,enabled=False) is not None:found_retry=True
        preserve(f'account-{snapshots}');snapshots+=1
        if not (seen_guest and seen_release and seen_google_disabled):shell('input','swipe','500','1450','500','650','400')
    assert seen_guest and seen_release and seen_google_disabled and not found_retry,(seen_guest,seen_release,seen_google_disabled,found_retry,labels(t))
    # Scroll to the appearance section, including the rest of the account card.
    for i in range(5):
        t=dump();assert pkg(t,PKG)
        assert find(t,('Повторить подключение',),package=PKG,enabled=False) is None,'QA showed recovery button'
        if find(t,('Внешний вид',),package=PKG,enabled=False) is not None:break
        shell('input','swipe','500','1450','500','650','400');preserve(f'account-tail-{i}')
    else:raise RuntimeError('Account card end not reached')
    print('ANDROID ACCOUNT QA PASS: guest text, release-required explanation, disabled Google button, no retry through whole account card; no sign-in attempted.',flush=True)
    shell('input','keyevent','4')
    wait(lambda t:find(t,('Тесты',),package=PKG),'guest test navigation',60)
    click_app('Тесты');wait(lambda t:find(t,('Поиск по всем темам',),package=PKG,enabled=False),'guest exam catalog',60)
    preserve('guest-exam-catalog');print('ANDROID GUEST PASS: exam catalog available without account/network.',flush=True)
    log=adb('logcat','-d','-t','4000').decode(errors='replace')
    if re.search(r'Process: ru\.teacher\.helper\.qa,|ANR in ru\.teacher\.helper\.qa',log):raise AssertionError('QA app crash/ANR')

try:main()
finally:
    try:(OUT/'logcat.txt').write_bytes(adb('logcat','-d','-t','4000',check=False))
    except Exception:pass
