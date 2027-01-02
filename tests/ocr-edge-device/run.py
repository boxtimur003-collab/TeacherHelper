#!/usr/bin/env python3
"""Actual QA edge-crop photo import, one synthetic fixture in a disposable API34 AVD."""
from pathlib import Path
import base64, hashlib, re, subprocess, sys, time, xml.etree.ElementTree as ET

SERIAL='emulator-5554'; AVD='teacherocredgeqa'; PKG='ru.teacher.helper.qa'
ACTIVITY=f'{PKG}/ru.teacher.helper.MainActivity'
ROOT=Path(__file__).resolve().parent
OUT=Path('ocr-edge-device-proof');OUT.mkdir(exist_ok=True)
FIXTURE='teacher-ocr-edge.png'
FIXTURE_SHA='281ad7566da8d2b6f51418a5857a8a1097477295a4161c17a0c78592c5345a15'
EXPECTED='Задание номер десять. Прочитайте внимательно текст и выберите все правильные варианты ответов. Прочитайте внимательно текст и запишите в тетрадь подробное объяснение каждого выбранного ответа.'
LAB_VERIFIED=False


def adb(*args, data=None, check=True, timeout=60):
    p=subprocess.run(['adb','-s',SERIAL,*args],input=data,capture_output=True,timeout=timeout)
    if check and p.returncode:raise RuntimeError(f'adb {args!r}: {p.stderr.decode(errors="replace")} {p.stdout.decode(errors="replace")}')
    return p.stdout

def shell(*args,**kw):return adb('shell',*args,**kw).decode(errors='replace').strip()
def norm(t):return ' '.join(t.split())
def bounds(n):
    v=[int(x) for x in re.findall(r'\d+',n.get('bounds',''))]
    return v if len(v)==4 and v[2]>v[0] and v[3]>v[1] else None

def nodes(t):return list(t.iter('node'))
def vals(n):return (norm(n.get('text','')),norm(n.get('content-desc','')))
def labels(t):return [norm(' '.join(vals(n))) for n in nodes(t) if any(vals(n))]
def find(t,names,contains=False,packages=(),enabled=True):
    targets=tuple(norm(x).casefold() for x in names);matches=[]
    for n in nodes(t):
        if packages and not any(n.get('package','')==p for p in packages):continue
        if enabled and n.get('enabled')!='true':continue
        if bounds(n) is None:continue
        values=tuple(x.casefold() for x in vals(n))
        if any((v==a if not contains else a in v) for a in targets for v in values):matches.append(n)
    return max(matches,key=lambda n:bounds(n)[1]) if matches else None

def tap(n):
    a,b,c,d=bounds(n);shell('input','tap',str((a+c)//2),str((b+d)//2));time.sleep(.6)
def dump():
    for _ in range(5):
        shell('rm','-f','/sdcard/teacher-ocr-edge-ui.xml',check=False)
        try:
            shell('uiautomator','dump','/sdcard/teacher-ocr-edge-ui.xml',timeout=25)
            raw=adb('exec-out','cat','/sdcard/teacher-ocr-edge-ui.xml',timeout=10)
            tree=ET.fromstring(raw);(OUT/'current.xml').write_bytes(raw)
            if any("System UI isn't responding" in n.get('text','') for n in nodes(tree)):
                x=find(tree,('Wait',));
                if x is not None:tap(x);time.sleep(2);continue
            return tree
        except (RuntimeError,subprocess.TimeoutExpired,ET.ParseError):time.sleep(2)
    raise RuntimeError('No valid UI hierarchy after bounded retries')

def wait(predicate,desc,timeout=120):
    end=time.monotonic()+timeout;last=None
    while time.monotonic()<end:
        try:last=dump()
        except RuntimeError:time.sleep(2);continue
        result=predicate(last)
        if isinstance(result,ET.Element) or result:return result
        time.sleep(2)
    raise RuntimeError(f'Timed out waiting for {desc}; last labels={labels(last) if last is not None else []}')

def click_app(name,timeout=180):tap(wait(lambda t:find(t,(name,),packages=(PKG,)),name,timeout))
def preserve(name):
    dump();(OUT/f'{name}.xml').write_bytes((OUT/'current.xml').read_bytes())
    (OUT/f'{name}.png').write_bytes(adb('exec-out','screencap','-p'))

# Only the disposable lab emulator named by this exact QA workflow can be touched.
def gate_device():
    v=subprocess.check_output(['adb','devices'],text=True).splitlines()
    actual=[ln.split() for ln in v[1:] if ln.strip()]
    assert actual==[[SERIAL,'device']],actual
    assert adb('emu','avd','name').decode().splitlines()[0]==AVD
    assert shell('getprop','ro.kernel.qemu')=='1'
    assert shell('getprop','ro.build.version.sdk')=='34'
    assert shell('getprop','ro.debuggable')=='1'
    assert shell('am','get-current-user')=='0'

def verify_offline():
    gate_device();assert shell('id','-u')=='0'
    states={k:shell('settings','get','global',k) for k in ('airplane_mode_on','wifi_on','mobile_data')}
    assert states=={'airplane_mode_on':'1','wifi_on':'0','mobile_data':'0'},states
    rules=[]
    for table in ('iptables','ip6tables'):
        shell(table,'-C','OUTPUT','!','-o','lo','-j','DROP')
        first=next(x for x in shell(table,'-S','OUTPUT').splitlines() if x.startswith('-A OUTPUT '))
        assert first=='-A OUTPUT ! -o lo -j DROP',(table,first)
        rules.append(table+' '+first)
    # Fresh AOSP image: no Google Play Services and no configured accounts.
    assert not shell('pm','list','packages','com.google.android.gms')
    counts=re.findall(r'^\s*Accounts: ([0-9]+)\s*$',shell('dumpsys','account'),re.M)
    assert counts and all(c=='0' for c in counts),counts
    with (OUT/'offline-checks.txt').open('a') as f:f.write(str(states)+'\n'+'\n'.join(rules)+'\naccount counts '+str(counts)+'\n')
    print('PASS dedicated API34 AOSP, no accounts/GMS, airplane, Wi-Fi/data off, IPv4/IPv6 non-loopback DROP',flush=True)

def setup_offline():
    global LAB_VERIFIED
    adb('wait-for-device',timeout=180)
    for _ in range(120):
        if shell('getprop','sys.boot_completed')=='1':break
        time.sleep(3)
    else:raise RuntimeError('Android did not boot')
    gate_device();LAB_VERIFIED=True
    shell('input','keyevent','82');shell('wm','size','1080x2340');shell('wm','density','440')
    shell('cmd','connectivity','airplane-mode','enable');shell('svc','wifi','disable');shell('svc','data','disable')
    adb('root');adb('wait-for-device',timeout=90);gate_device();assert shell('id','-u')=='0'
    # Same disposable AOSP-only fail-closed egress gates used by previous exact delta QA.
    shell('iptables','-I','OUTPUT','1','!','-o','lo','-j','DROP')
    shell('ip6tables','-I','OUTPUT','1','!','-o','lo','-j','DROP')
    verify_offline()

PICKER=('com.android.documentsui','com.google.android.documentsui')
def picker(t):return any(n.get('package') in PICKER for n in nodes(t))
def locate_file(t):return find(t,(FIXTURE,Path(FIXTURE).stem),packages=PICKER) if picker(t) else None
def try_file(seconds=8):
    try:return wait(locate_file,FIXTURE,seconds)
    except RuntimeError:return None

def drawer():
    t=dump();assert picker(t)
    n=find(t,('Show roots','Open navigation drawer','Show navigation drawer','Open roots','Navigation menu'),packages=PICKER)
    if n is None:n=find(t,('Show roots','navigation drawer'),contains=True,packages=PICKER)
    if n is None:raise RuntimeError('Picker storage roots inaccessible: '+repr(labels(t)))
    tap(n);return dump()

def choose_file():
    click_app('Фото / PDF',timeout=220);wait(picker,'Android document picker',60)
    item=try_file()
    roots=None
    if item is None:
        roots=drawer();download=find(roots,('Downloads','Download'),packages=PICKER)
        if download is not None:
            tap(download);roots=None;item=try_file(15)
    if item is None:
        t=roots if roots is not None else drawer();internal=find(t,('Internal storage','This device','Pixel','sdk_gphone'),contains=True,packages=PICKER)
        if internal is None:
            shell('input','keyevent','4');time.sleep(.5);t=dump();assert picker(t)
            menu=find(t,('More options',),packages=PICKER)
            if menu is not None:
                tap(menu);t=dump();show=find(t,('Show internal storage','Show device storage'),contains=True,packages=PICKER)
                if show is not None:tap(show)
                else:shell('input','keyevent','4')
            t=drawer();internal=find(t,('Internal storage','This device','Pixel','sdk_gphone'),contains=True,packages=PICKER)
        if internal is None:raise RuntimeError('No local storage root: '+repr(labels(t)))
        tap(internal);t=dump();folder=find(t,('Download','Downloads'),packages=PICKER)
        if folder is None:raise RuntimeError('No local Download directory: '+repr(labels(t)))
        tap(folder);item=try_file(20)
    if item is None:raise RuntimeError('Only allowed synthetic fixture not found')
    # Reacquire the exact named file in the visible local document picker.
    preserve('picker-synthetic-file')
    item=locate_file(dump());assert item is not None
    tap(item)

def recognized_editor(variant):
    click_app('К тексту',timeout=180)
    def predicate(t):
        fields=[n for n in nodes(t) if n.get('package')==PKG and n.get('class')=='android.widget.EditText' and bounds(n)]
        for n in fields:
            value=n.get('text','')
            if variant=='candidate' and norm(value)==EXPECTED:return n
            if variant=='baseline' and len(norm(value))>120 and 'внимательно текст' in norm(value):return n
        return None
    return wait(predicate,'actual OCR from synthetic edge-crop photo',180)

def main():
    apk=Path(sys.argv[1]).resolve();assert apk.is_file()
    variant=sys.argv[2];assert variant in ('baseline','candidate')
    setup_offline();assert not shell('pm','list','packages',PKG)
    assert not shell('pm','list','packages','ru.teacher.helper')
    assert 'Success' in adb('install','-g',str(apk),timeout=120).decode()
    assert shell('pm','path',PKG).startswith('package:')
    verify_offline();adb('logcat','-c')
    shell('am','force-stop',PKG);shell('run-as',PKG,'mkdir','-p','shared_prefs')
    prefs=b'<map><boolean name="auto" value="false"/><boolean name="motion" value="false"/><boolean name="live_motion" value="false"/><string name="theme">dark</string><string name="wallpaper">plain</string></map>'
    adb('shell',f"run-as {PKG} sh -c 'cat > shared_prefs/p.xml'",data=prefs)
    # Decode exactly one locally generated worksheet; never read user files.
    raw=base64.b64decode(b''.join((ROOT/'fixture.b64').read_bytes().split()),validate=True)
    assert len(raw)==59523 and hashlib.sha256(raw).hexdigest()==FIXTURE_SHA
    assert raw.startswith(b'\x89PNG\r\n\x1a\n')
    local=OUT/FIXTURE;local.write_bytes(raw);remote='/sdcard/Download/'+FIXTURE
    shell('mkdir','-p','/sdcard/Download');adb('push',str(local),remote)
    assert shell('sha256sum',remote).split()[0]==FIXTURE_SHA
    shell('am','broadcast','-a','android.intent.action.MEDIA_SCANNER_SCAN_FILE','-d','file://'+remote,check=False)
    shell('am','start','-n',ACTIVITY)
    click_app('Фото',timeout=180);wait(lambda t:find(t,('Текст',),packages=(PKG,)),'multitool',120)
    preserve('multitool-before')
    choose_file();node=recognized_editor(variant);actual=node.get('text','')
    if variant=='candidate':assert norm(actual)==EXPECTED,repr(actual)
    else:assert norm(actual)!=EXPECTED, 'Baseline already exact: edge bug not reproduced natively'
    (OUT/'actual-editor.txt').write_text(actual);preserve('ocr-editor-exact')
    print('PASS ACTUAL PHOTO IMPORT: '+repr(actual),flush=True)
    print('PASS '+variant+': '+('exact complete normalized OCR' if variant=='candidate' else 'native baseline not exact'),flush=True)
    shell('rm','-f',remote);verify_offline()
    log=adb('logcat','-d','-t','4000').decode(errors='replace')
    if re.search(r'Process: ru\.teacher\.helper\.qa,',log):raise AssertionError('App crash in disposable emulator logcat')
    print('ANDROID OCR EDGE PHOTO IMPORT PASS',flush=True)

if sys.argv[1:]==['--verify-offline-only']:
    verify_offline()
else:
    try:main()
    finally:
        if LAB_VERIFIED:
            try:
                gate_device()
                (OUT/'logcat.txt').write_bytes(adb('logcat','-d','-t','4000',check=False))
            except Exception:pass
