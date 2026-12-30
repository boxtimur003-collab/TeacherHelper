#!/usr/bin/env python3
"""Offline synthetic worksheet editor UI, no real records or sign-in."""
from pathlib import Path
import hashlib, re, subprocess, sys, time, xml.etree.ElementTree as ET

PKG='ru.teacher.helper.qa'
ACTIVITY=f'{PKG}/ru.teacher.helper.MainActivity'
ROOT=Path(__file__).resolve().parent
OUT=Path('draft-device-proof');OUT.mkdir(exist_ok=True)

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

def locate_file(tree, name):
    # Search only within the OS document picker, never select other data or providers.
    if not picker(tree): return None
    stem=Path(name).stem
    exact=find(tree,(name,stem))
    return exact if exact is not None else find(tree,(name,stem),contains=True)

def try_file(name, seconds=7):
    try:return wait(lambda t:locate_file(t,name),name,seconds)
    except RuntimeError:return None

def drawer():
    t=dump()
    root_btn=find(t,('Show roots','Open navigation drawer','Show navigation drawer','Open roots','Navigation menu'))
    if root_btn is None:root_btn=find(t,('Show roots','navigation drawer'),contains=True)
    if root_btn is None:raise RuntimeError('Document picker does not expose a roots navigation control: '+repr(labels(t)))
    tap(root_btn);return dump()

def choose_file(name):
    click_app('Фото / PDF')
    wait(picker,'Android document picker',60)
    item=try_file(name)
    if item is not None:
        began=time.monotonic(); tap(item);return began
    t=drawer();download=find(t,('Downloads','Download'))
    if download is not None:
        tap(download); item=try_file(name,15)
        if item is not None:
            began=time.monotonic();tap(item);return began
    # The Download root can present only registered DownloadProvider entries; the
    # external-storage provider exposes the actual synthetic files pushed to Download.
    # Re-open roots and use only the known local/internal storage root as fallback.
    t=drawer();internal=find(t,('Internal storage','This device','Pixel','sdk_gphone'),contains=True)
    if internal is None:
        # Enable the stock Android picker display of device storage if exposed.
        # Close only the navigation drawer; the file chooser remains open.
        shell('input','keyevent','4');time.sleep(.5);t=dump()
        if not picker(t):raise RuntimeError('Picker closed while trying local storage')
        menu=find(t,('More options',))
        if menu is not None:
            tap(menu);t=dump();show=find(t,('Show internal storage','Show device storage'),contains=True)
            if show is not None:tap(show)
            else:shell('input','keyevent','4')
        t=drawer();internal=find(t,('Internal storage','This device','Pixel','sdk_gphone'),contains=True)
    if internal is None:raise RuntimeError('No local storage root visible: '+repr(labels(t)))
    tap(internal);t=dump();folder=find(t,('Download','Downloads'))
    if folder is None:raise RuntimeError('No Download directory in local device storage: '+repr(labels(t)))
    tap(folder);item=try_file(name,20)
    if item is None:raise RuntimeError('Synthetic worksheet not visible in local Download directory')
    began=time.monotonic();tap(item);return began


A='teacher-draft-long.txt'
B='teacher-draft-short.txt'
LONG='\n'.join(f'Строка {i:02d}: в саду растёт яблоня.' for i in range(1,31))
SHORT='Ученики внимательно читают правило.'
BUTTONS=('К тексту','Копировать','Очистить')
def edits(t):
    return [n for n in nodes(t) if n.get('package')==PKG and n.get('class')=='android.widget.EditText' and bounds(n)]
def exact_field(expected, desc, timeout=45):
    n=wait(lambda t:next((n for n in edits(t) if norm(n.get('text',''))==norm(expected)),None),desc,timeout)
    raw=n.get('text','')
    assert norm(raw)==norm(expected),(desc,raw)
    return raw
def anchor():
    click_app('К тексту')
    return wait(lambda t:edits(t)[0] if edits(t) else None,'editor at explicit anchor',30)
def controls(desc, require_all=True):
    t=dump()
    for b in BUTTONS:
        n=find(t,(b,),package=PKG,enabled=require_all)
        assert n is not None,(desc,b,labels(t))
    preserve(desc)
    print('PASS fixed controls '+desc,flush=True)
def clear_dialog(confirm):
    click_app('Очистить')
    wait(lambda t:find(t,('Очистить черновик?',),package=PKG,enabled=False),'clear confirmation',30)
    preserve('confirm-dialog' if confirm else 'cancel-dialog')
    click_app('Очистить' if confirm else 'Отмена')
    wait(lambda t:pkg(t,PKG) and find(t,('Очистить черновик?',),package=PKG,enabled=False) is None,'dialog dismissed',30)
def empty():
    anchor()
    t=dump()
    assert edits(t) and all(not n.get('text','') or 'Сфотографируйте' in n.get('text','') for n in edits(t)),labels(t)
    parent={child:n for n in nodes(t) for child in list(n) if child.tag=='node'}
    for b in BUTTONS[1:]:
        n=find(t,(b,),package=PKG,enabled=False);assert n is not None,labels(t)
        chain=[]
        while n is not None:chain.append(n);n=parent.get(n)
        assert any(x.get('enabled')=='false' for x in chain),(b,labels(t))
    preserve('confirmed-empty')
def paste_action():
    # The existing paste chip is below a four-line empty field. Scroll only to it.
    for _ in range(5):
        t=dump(); n=find(t,('Вставить',),package=PKG)
        if n is not None:tap(n);return
        shell('input','swipe','500','1300','500','680','300')
    raise RuntimeError('Existing paste action not reached '+repr(labels(t)))
def keyboard_shown():
    state=shell('dumpsys','input_method')
    return bool(re.search(r'mInputShown=true|mImeWindowVis=0x[37]',state))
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
    shell('mkdir','-p','/sdcard/Download')
    for file,value in ((A,LONG),(B,SHORT)):
        local=OUT/file;local.write_text(value,encoding='utf-8')
        remote='/sdcard/Download/'+file;adb('push',str(local),remote)
        assert shell('sha256sum',remote).split()[0]==hashlib.sha256(local.read_bytes()).hexdigest()
        shell('am','broadcast','-a','android.intent.action.MEDIA_SCANNER_SCAN_FILE','-d','file://'+remote,check=False)
    shell('am','start','-n',ACTIVITY)
    for _ in range(8):
        t=dump();target=find(t,('Мультитул',),package=PKG)
        if target is not None:tap(target);break
        shell('input','swipe','500','1500','500','600','400')
    else:raise RuntimeError('Multitool not reached from home')
    wait_app_button('Фото / PDF',timeout=220)
    preserve('multitool-before')
    choose_file(A)
    wait_app_button('Копировать',timeout=90)
    controls('normal-long')
    anchor(); before=exact_field(LONG,'complete long imported draft'); preserve('anchor-long')
    print('PASS anchor to editable 30-line draft, chars='+str(len(before)),flush=True)
    # Copy via the UI, cancel clear, confirm clear, then paste from the same
    # fresh AVD clipboard using the existing app control. Never inspect real clipboard.
    click_app('Копировать');time.sleep(3)
    clear_dialog(False);anchor();assert exact_field(LONG,'cancel retained full draft')==before
    preserve('cancel-preserved')
    clear_dialog(True);empty()
    paste_action();anchor();assert exact_field(LONG,'paste returned exact full original UI value')==before
    preserve('copied-and-pasted')
    print('PASS explicit copy, cancel retains, confirm clears, paste restores exact full original UI value',flush=True)
    shell('wm','size','720x1600');shell('wm','density','360');time.sleep(3)
    controls('compact-long');edit=anchor();assert exact_field(LONG,'compact anchor retained long draft')==before
    shell('settings','put','secure','show_ime_with_hard_keyboard','1')
    tap(edit)
    for _ in range(12):
        if keyboard_shown():break
        time.sleep(1)
    else:raise RuntimeError('IME did not become visible; keyboard test not reached')
    (OUT/'ime-state.txt').write_text(shell('dumpsys','input_method'))
    controls('compact-keyboard')
    assert keyboard_shown(),'IME closed before capture'
    # Hide the IME first; don't mistake Back for leaving the screen.
    shell('input','keyevent','4');time.sleep(2);assert pkg(dump(),PKG)
    clear_dialog(True);empty()
    # Restore regular size to verify old import and result navigation on short text.
    shell('wm','size','1080x2340');shell('wm','density','440');time.sleep(2)
    for _ in range(6):
        t=dump()
        if find(t,('Фото / PDF',),package=PKG) is not None:break
        shell('input','swipe','500','520','500','1500','450')
    else:raise RuntimeError('Import control not reached by scroll')
    camera=find(t,('Снять фото',),package=PKG)
    assert camera is not None,('Camera button missing', labels(t))
    print('PASS camera control present; bounds='+str(bounds(camera)),flush=True)
    preserve('camera-control')
    choose_file(B);wait_app_button('Копировать',timeout=90);anchor();exact_field(SHORT,'short control')
    # Scroll to punctuation mode and run the existing deterministic checker; no network.
    for _ in range(6):
        t=dump();n=find(t,('Запятые',),package=PKG)
        if n is not None:tap(n);break
        shell('input','swipe','500','1600','500','700','450')
    else:raise RuntimeError('Check mode not reached')
    for _ in range(6):
        t=dump();n=find(t,('Найти места для проверки',),package=PKG)
        if n is not None:tap(n);break
        shell('input','swipe','500','1600','500','700','450')
    else:raise RuntimeError('Check button not reached')
    wait(lambda t:find(t,('Результат',),package=PKG,enabled=False),'result auto-scroll',90)
    controls('result-visible');anchor();exact_field(SHORT,'jump from result retained short draft')
    preserve('short-control')
    log=adb('logcat','-d','-t','4000').decode(errors='replace')
    if re.search(r'Process: ru\\.teacher\\.helper\\.qa,|ANR in ru\\.teacher\\.helper\\.qa|OutOfMemoryError',log):raise AssertionError('QA app crash/ANR/OOM')
    print('ANDROID DRAFT QA PASS: normal/compact/IME fixed controls, explicit anchor, copy/cancel/confirm/paste, short import and result auto-scroll; offline.',flush=True)

try:main()
finally:
    try:(OUT/'logcat.txt').write_bytes(adb('logcat','-d','-t','4000',check=False))
    except Exception:pass
