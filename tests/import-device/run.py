#!/usr/bin/env python3
"""Offline synthetic boundary, worksheet text/photo/PDF import, no real records/auth."""
from pathlib import Path
import hashlib, re, subprocess, sys, time, xml.etree.ElementTree as ET

PKG='ru.teacher.helper.qa'
ACTIVITY=f'{PKG}/ru.teacher.helper.MainActivity'
ROOT=Path(__file__).resolve().parent
OUT=Path('import-device-proof');OUT.mkdir(exist_ok=True)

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

def labels(t):return [norm(n.get('text','')+' '+n.get('content-desc',''))[:300] for n in t.iter('node') if n.get('text') or n.get('content-desc')]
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



LIMIT=12000
PHOTO='teacher-import-photo.jpg'
PDF='teacher-import-two-pages.pdf'
PHOTO_TEXT='Задание № 10. Укажите все варианты. На берегу реки растёт высокая сосна. Подберите проверочное слово к корню. В тетради запишите подробное объяснение.'
PDF_TEXT='Первая страница. На берегу реки растёт сосна. В тетради запишите ответ. Вторая страница. В саду растут цветы. Запишите два слова.'
PHOTO_SHA='955ef5ba4b34db79819f8f1320a7947e06841c12dac2fb0db0cd399dca540f6e'
PDF_SHA='67c779aa75b4f1f9600bfba4eeaa8d9811065cada7cd0b15d15def516c3e9607'
def full(n,tag):
    a=f'Начало {tag} ';b=f' Конец {tag}'
    middle=('слово '*n)[:n-len(a)-len(b)]
    result=a+middle+b
    assert len(result)==n and result.strip()==result
    return result
A=full(11999,'А'); B=full(12000,'Б'); C=full(11997,'В')
ONE='Г'; FIRST='Первая запись.'; SECOND='Вторая запись.'
def edits(t):
    return [n for n in nodes(t) if n.get('package')==PKG and n.get('class')=='android.widget.EditText' and bounds(n)]
def anchor():
    click_app('К тексту',150)
    return wait(lambda t:edits(t)[0] if edits(t) else None,'editor at explicit anchor',30)
def field_content(n):
    v=n.get('text','')
    return '' if not v or v.startswith('Сфотографируйте, вставьте') else v
def check_value(expected,tag,normalize=False):
    anchor()
    def exact(t):
        for n in edits(t):
            raw=field_content(n)
            if (norm(raw)==norm(expected)) if normalize else (raw==expected):
                return n
        return None
    n=wait(exact,tag+' expected editable value, length '+str(len(expected)),90)
    value=field_content(n)
    preserve(tag)
    print(f'PASS {tag}: full editable characters={len(value)}, sha256={hashlib.sha256(value.encode()).hexdigest()}',flush=True)
    return value
def clear():
    click_app('Очистить')
    wait(lambda t:find(t,('Очистить черновик?',),package=PKG,enabled=False),'clear confirmation',30)
    click_app('Очистить')
    wait(lambda t:pkg(t,PKG) and find(t,('Очистить черновик?',),package=PKG,enabled=False) is None,'dialog dismissed',30)
    check_value('','cleared-'+str(time.monotonic_ns()))
def ensure_import():
    for _ in range(8):
        t=dump()
        if find(t,('Фото / PDF',),package=PKG) is not None:return
        # Left content padding, not the internally scrollable long EditText.
        shell('input','swipe','35','580','35','1650','400')
    raise RuntimeError('Import control not reached by scroll: '+repr(labels(t)))
def stage(file,value=None):
    if value is not None:
        local=OUT/file;local.write_text(value,encoding='utf-8')
    else:
        local=ROOT/'fixtures'/file
        expected={PHOTO:PHOTO_SHA,PDF:PDF_SHA}[file]
        assert hashlib.sha256(local.read_bytes()).hexdigest()==expected,(file,'fixture hash')
    remote='/sdcard/Download/'+file
    adb('push',str(local),remote)
    assert shell('sha256sum',remote).split()[0]==hashlib.sha256(local.read_bytes()).hexdigest()
    shell('am','broadcast','-a','android.intent.action.MEDIA_SCANNER_SCAN_FILE','-d','file://'+remote,check=False)
    return remote
def import_file(file,value=None):
    ensure_import()
    remote=stage(file,value)
    began=choose_file(file)
    return remote,began
def remove_fixture(remote):
    # Only the single synthetic fixture created in this fresh test emulator.
    assert remote.startswith('/sdcard/Download/teacher-import-')
    shell('rm','-f',remote)
def accepted(file,value,expected,tag,normalize=False):
    remote,began=import_file(file,value)
    try:
        actual=check_value(expected,tag,normalize)
        print(f'IMPORT {tag} elapsed={time.monotonic()-began:.2f}s',flush=True)
        return actual
    finally:remove_fixture(remote)
def rejected(file,value,old,tag,reason):
    remote,began=import_file(file,value)
    try:
        wait(lambda t:find(t,('Текст не добавлен',),package=PKG,enabled=False),tag+' explicit limit dialog',150)
        t=dump()
        label=' '.join(labels(t))
        assert '12000' in label and 'разделите файл' in label.casefold(), label
        assert reason.casefold() in label.casefold(),(reason,label)
        preserve(tag+'-dialog')
        click_app('Понятно')
        wait(lambda t:pkg(t,PKG) and find(t,('Понятно',),package=PKG,enabled=False) is None,'limit dialog dismissed',30)
        actual=check_value(old,tag+'-preserved')
        assert actual==old
        print(f'REJECT {tag}: explicit reason, unchanged full prior value, elapsed={time.monotonic()-began:.2f}s',flush=True)
    finally:remove_fixture(remote)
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
    shell('am','start','-n',ACTIVITY)
    for _ in range(8):
        t=dump();target=find(t,('Мультитул',),package=PKG)
        if target is not None:tap(target);break
        shell('input','swipe','500','1500','500','600','400')
    else:raise RuntimeError('Multitool not reached from home')
    wait_app_button('Фото / PDF',timeout=220)
    preserve('multitool-before')
    pid=shell('pidof',PKG);assert pid and pid.isdigit(),pid
    # Raw document boundary before trim; each case uses the real DocumentsUI.
    rejected('teacher-import-over.txt',B+'Д','','raw-12001','в нём больше')
    rejected('teacher-import-whitespace.txt',B+' '+'НЕПРОЧИТАННЫЙ ХВОСТ','','raw-whitespace-tail','в нём больше')
    accepted('teacher-import-11999.txt',A,A,'accepted-11999')
    rejected('teacher-import-short.txt',FIRST,A,'combined-over-existing','вместе с черновиком')
    clear()
    accepted('teacher-import-12000.txt',B,B,'accepted-12000')
    rejected(PHOTO,None,B,'full-photo-rejected','вместе с черновиком')
    rejected(PDF,None,B,'full-two-page-pdf-rejected','вместе с черновиком')
    clear()
    accepted('teacher-import-11997.txt',C,C,'accepted-11997')
    combined=C+'\n\n'+ONE
    assert len(combined)==12000
    accepted('teacher-import-one.txt',ONE,combined,'combined-exact-12000')
    rejected('teacher-import-one.txt',ONE,combined,'combined-over-12000','вместе с черновиком')
    clear()
    first=accepted('teacher-import-first.txt',FIRST,FIRST,'first-ordinary')
    second=accepted('teacher-import-second.txt',SECOND,first+'\n\n'+SECOND,'second-ordinary')
    pdf=accepted(PDF,None,second+'\n\n'+PDF_TEXT,'ordinary-two-page-pdf',True)
    accepted(PHOTO,None,pdf+'\n\n'+PHOTO_TEXT,'ordinary-photo',True)
    assert shell('pidof',PKG)==pid,'App process restarted'
    log=adb('logcat','-d','-t','4000').decode(errors='replace')
    if re.search(r'Process: ru\\.teacher\\.helper\\.qa,|ANR in ru\\.teacher\\.helper\\.qa|OutOfMemoryError',log):raise AssertionError('QA app crash/ANR/OOM')
    print('ANDROID IMPORT QA PASS: exact text boundaries and combined capacity, explicit no-partial rejection with original text preserved, two-page PDF and photo ordinary plus full-draft rejection, offline.',flush=True)

try:main()
finally:
    try:(OUT/'logcat.txt').write_bytes(adb('logcat','-d','-t','4000',check=False))
    except Exception:pass
