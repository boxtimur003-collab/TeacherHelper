#!/usr/bin/env python3
"""Actual offline subordinate-clause exception theory UI QA on one disposable AOSP AVD."""
from pathlib import Path
import re, subprocess, sys, time, xml.etree.ElementTree as ET
SERIAL='emulator-5554'; AVD='teachersppqa'; PKG='ru.teacher.helper.qa'
ACTIVITY=f'{PKG}/ru.teacher.helper.MainActivity'
OUT=Path('spp-device-proof');OUT.mkdir(exist_ok=True)
LAB_VERIFIED=False

def adb(*args, data=None, check=True, timeout=60):
    p=subprocess.run(['adb','-s',SERIAL,*args],input=data,capture_output=True,timeout=timeout)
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
        shell('rm','-f','/sdcard/teacher-spp-ui.xml',check=False)
        try:
            shell('uiautomator','dump','/sdcard/teacher-spp-ui.xml',timeout=25)
            raw=adb('exec-out','cat','/sdcard/teacher-spp-ui.xml',timeout=10)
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

QUERY_LABEL='Номер или тема задания'

def hide_ime():
    t=dump()
    if any(n.get('package','').endswith('inputmethod.latin') for n in nodes(t)) or 'mInputShown=true' in shell('dumpsys','input_method'):
        shell('input','keyevent','4');time.sleep(.8)
    wait(edit,'unique theory search field after hiding keyboard',30)

def set_query(number):
    n=wait(edit,'unique theory search field',30)
    tap(n);shell('input','keyevent','123')
    shell('input','keyevent',*(['67']*8))
    shell('input','text',str(number))
    query_visible(str(number));hide_ime();query_visible(str(number))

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

def evidence(prefix):
    targets=(
        ('rule','Обычно придаточная до главной'),
        ('lone','усечена до одного союзного слова'),
        ('emphasis','логическом выделении слова запятая возможна'),
        ('opposition','после НЕ в противопоставлении НЕ… А'),
        ('direct','И непосредственно присоединяет придаточную'),
        ('series','в однородный ряд обычных членов предложения'),
        ('example1','Кто-то оставил зонт, но я не выяснил кто.'),
        ('example2','Начни не когда стемнеет, а утром.'),
        ('example3','Теперь станет понятно и где поставить шкаф.'),
        ('example4','Я помогу на выходных или когда закончу проект.'),
    )
    for name,target in targets:
        scroll_find(target,steps=20)
        preserve(prefix+'-'+name)
        print(f'PASS {prefix} {name}: {target}',flush=True)

def main():
    apk=Path(sys.argv[1]).resolve();assert apk.is_file()
    setup_offline();assert not shell('pm','list','packages',PKG)
    assert not shell('pm','list','packages','ru.teacher.helper')
    assert 'Success' in adb('install','-g',str(apk),timeout=120).decode()
    assert shell('pm','path',PKG).startswith('package:')
    verify_offline();adb('logcat','-c')
    shell('am','force-stop',PKG);shell('run-as',PKG,'mkdir','-p','shared_prefs')
    prefs=b'<map><boolean name="auto" value="false"/><boolean name="motion" value="false"/><boolean name="live_motion" value="false"/><string name="theme">dark</string><string name="wallpaper">plain</string></map>'
    adb('shell',f"run-as {PKG} sh -c 'cat > shared_prefs/p.xml'",data=prefs)
    shell('am','start','-n',ACTIVITY)
    click('Тесты',exact=True,timeout=180);wait_text('Поиск по всем темам')
    tap(scroll_find('Теория',exact=True,steps=8))
    wait_text(QUERY_LABEL)
    click('ЕГЭ',exact=True)
    set_query(19);wait_text('ЕГЭ №19 · Сложноподчинённые предложения')
    preserve('ege19-list')
    click('ЕГЭ №19 · Сложноподчинённые предложения')
    wait_text('ЕГЭ №19',exact=True);preserve('ege19-header')
    evidence('ege19')
    for num,title in [(4,'Правила пунктуации'),(5,'Знаки препинания')]:
        shell('input','keyevent','4');wait_text(QUERY_LABEL)
        click('ОГЭ',exact=True)
        set_query(num)
        target=f'ОГЭ №{num} · {title}'
        wait_text(target);preserve(f'oge{num}-list')
        click(target);wait_text(f'ОГЭ №{num}',exact=True)
        preserve(f'oge{num}-header')
        tap(scroll_find('СПП',exact=True,steps=25))
        evidence(f'oge{num}-related')
    log=adb('logcat','-d','-t','4000').decode(errors='replace')
    if re.search(r'Process: ru\.teacher\.helper\.qa,',log):raise AssertionError('QA app crash in emulator logcat')
    verify_offline()
    print('ANDROID SPP THEORY UI PASS: EGE19, OGE4, OGE5, all four exceptions and four examples per route, offline.',flush=True)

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
