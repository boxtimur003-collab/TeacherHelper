#!/usr/bin/env python3
"""Offline synthetic OCR exercise through exactly the existing app and Android document picker."""
from pathlib import Path
import hashlib, re, subprocess, sys, time, threading, json, xml.etree.ElementTree as ET

PKG='ru.teacher.helper.qa'
ACTIVITY=f'{PKG}/ru.teacher.helper.MainActivity'
ROOT=Path(__file__).resolve().parent
OUT=Path('perspective-device-proof');OUT.mkdir(exist_ok=True)
CASES=[('teacher-page-upright.png', '7e5b14da378c42e5cb3a960d2026a96d50238a532730a8c9dc5af27fc4c177ff', 'Задание № 10. Укажите все варианты. На берегу реки растёт высокая сосна. Подберите проверочное слово к корню. В тетради запишите подробное объяснение.', 'upright', 1000, 340, 1645600), ('teacher-page-mild.png', '5d4789e2e5b78112d00f11f3b01afda9d9e0bca7f71b84e3b9d9c19311552f30', 'Задание № 10. Укажите все варианты. На берегу реки растёт высокая сосна. Подберите проверочное слово к корню. В тетради запишите подробное объяснение.', 'mild', 1200, 570, 2299000), ('teacher-page-stronger.png', 'e57866216c577859fe40f80af5e1c0bd7183a4ed3805702be4dc74c1b90202f0', 'Задание № 10. Укажите все варианты. На берегу реки растёт высокая сосна. Подберите проверочное слово к корню. В тетради запишите подробное объяснение.', 'stronger', 1200, 570, 2299000), ('teacher-page-opposite.png', '73348213dfb1ab2d5a43d79e6f1cbaa681ee45b82d9ea70ee5d9cf371fb83f8a', 'Задание № 10. Укажите все варианты. На берегу реки растёт высокая сосна. Подберите проверочное слово к корню. В тетради запишите подробное объяснение.', 'opposite', 1200, 570, 2299000), ('teacher-page-ambiguous.png', '22aee0faf9a1e1737ea768ee27546990a8d08ef3f4e9ce1afae7ad772885c34b', 'Задание № 10. Укажите все варианты. На берегу реки растёт высокая сосна. Подберите проверочное слово к корню. В тетради запишите подробное объяснение.', 'ambiguous', 1200, 570, 2299000)]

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

def draft(t):
    results=[norm(n.get('text','')) for n in nodes(t) if n.get('package')==PKG and n.get('class')=='android.widget.EditText' and n.get('enabled')=='true']
    return results

def capture_draft(previous, name, began, allow_empty=False):
    end=began+150;actual=[]; observed=[];last=None
    while time.monotonic()<end:
        t=dump();last=t
        if not pkg(t,PKG):time.sleep(1);continue
        actual=draft(t)
        status=find(t,('Уточняю перспективу листа…',),contains=True,package=PKG,enabled=False)
        if status is not None:
            if not observed or observed[-1]!='perspective':observed.append('perspective')
            (OUT/f'{name}-perspective-stage.xml').write_bytes((OUT/'current.xml').read_bytes())
        elif observed and observed[-1]=='perspective':observed.append('other')
        if find(t,('Текст не найден.',),contains=True,package=PKG,enabled=False) and allow_empty:
            elapsed=time.monotonic()-began;preserve(name+'-empty')
            print(f'OBSERVED {name}: baseline OCR returned empty in {elapsed:.2f}s',flush=True)
            return elapsed,previous,'',observed
        if find(t,('Текст не найден.','Не удалось открыть файл.'),contains=True,package=PKG,enabled=False):
            preserve(name+'-failure');raise AssertionError(f'{name}: OCR returned failure, not a valid reading')
        # The real text field is disabled while busy; only a newly appended
        # enabled EditText value is completion proof. The notification may be
        # below the viewport after several long imports.
        for value in actual:
            if previous and value.startswith(previous+' '):added=value[len(previous)+1:]
            elif not previous:added=value
            else:continue
            if not added or added.startswith('Сфотографируйте, вставьте или напишите задание'):continue
            elapsed=time.monotonic()-began
            preserve(name)
            print(f'OBSERVED {name}: editable OCR in {elapsed:.2f}s: {added}',flush=True)
            assert observed.count('perspective')<=1,('Repeated visible perspective phase',name,observed)
            return elapsed,value,added,observed
        time.sleep(.8)
    preserve(name+'-failure');raise AssertionError(f'{name}: timed out, actual editable fields {actual!r}; packages={sorted({n.get("package","") for n in nodes(last)}) if last is not None else []}; labels={labels(last) if last is not None else []}')

def clear_draft():
    # Only the synthetic draft in the isolated QA package is removed. Use the
    # actual app clear/confirmation UI, and require a visible enabled empty field.
    click_app('Очистить',timeout=30)
    wait(lambda t:find(t,('Очистить черновик?',),package=PKG,enabled=False),'draft clear confirmation',30)
    tap(wait(lambda t:find(t,('Очистить',),package=PKG),'confirm clear button',30))
    def empty(t):
        if not pkg(t,PKG):return False
        values=draft(t)
        return bool(values) and all(not v or v.startswith('Сфотографируйте, вставьте или напишите задание') for v in values) and find(t,('Фото / PDF',),package=PKG) is not None
    t=wait(empty,'visible empty draft and enabled import after clear',45)
    print('QA synthetic draft reset verified in '+PKG,flush=True)

def exercise(apk, variant, compare=None):
    assert apk.is_file(),apk
    adb('wait-for-device',timeout=180)
    for _ in range(120):
        if shell('getprop','sys.boot_completed')=='1':break
        time.sleep(3)
    else:raise RuntimeError('Android did not boot')
    # Fresh hosted AVD only: isolate network and use test package. Never sign in.
    shell('input','keyevent','82');shell('wm','size','1080x2340');shell('wm','density','440')
    shell('cmd','connectivity','airplane-mode','enable');shell('svc','wifi','disable');shell('svc','data','disable')
    assert shell('settings','get','global','airplane_mode_on')=='1'
    if shell('pm','path',PKG,check=False).startswith('package:'):assert 'Success' in adb('uninstall',PKG).decode()
    assert 'Success' in adb('install','-g',str(apk),timeout=120).decode()
    assert shell('pm','path',PKG).startswith('package:'), 'Expected only the QA flavor'
    adb('logcat','-c');shell('am','force-stop',PKG);shell('run-as',PKG,'mkdir','-p','shared_prefs')
    prefs=b'<map><boolean name="auto" value="false"/><boolean name="motion" value="false"/><boolean name="live_motion" value="false"/><string name="theme">dark</string><string name="wallpaper">plain</string></map>'
    adb('shell',f"run-as {PKG} sh -c 'cat > shared_prefs/p.xml'",data=prefs)
    shell('mkdir','-p','/sdcard/Download')
    for file,hashed,_,name,w,h,count in CASES:
        # Bounded deterministic synthetic fixture; EXIF mirror does not swap dimensions.
        assert max(w,h)<1800 and count<=8_000_000 and count==round(w*2200/max(w,h))*round(h*2200/max(w,h))
        print(f'Fixture {name}: stored {w}x{h}, expected prepared pixels {count} <= 8000000',flush=True)
        src=ROOT/'fixtures'/file;assert hashlib.sha256(src.read_bytes()).hexdigest()==hashed
        # Directly under Download; no unrelated file selection.
        remote='/sdcard/Download/'+file;adb('push',str(src),remote)
        assert shell('sha256sum',remote).split()[0]==hashed
        shell('am','broadcast','-a','android.intent.action.MEDIA_SCANNER_SCAN_FILE','-d','file://'+remote,check=False)
    shell('am','start','-n',ACTIVITY)
    for _ in range(8):
        t=dump();target=find(t,('Мультитул',),package=PKG)
        if target is not None:tap(target);break
        shell('input','swipe','500','1500','500','600','400')
    else:raise RuntimeError('Multitool not reached from home')
    wait_app_button('Фото / PDF',timeout=220)
    preserve(variant+'-multitool-before')
    previous='';results=[]
    pid=shell('pidof',PKG);assert pid and pid.isdigit(),pid
    for file,_,sentence,name,*_ in CASES:
        samples=[]; stop=threading.Event()
        def sample():
            while not stop.is_set():
                try:
                    info=shell('dumpsys','meminfo',PKG,timeout=12)
                    hit=re.search(r'TOTAL PSS:\s*(\d+)',info)
                    if hit: samples.append(int(hit.group(1)))
                except Exception: pass
                stop.wait(2)
        worker=threading.Thread(target=sample,daemon=True);worker.start()
        try:
            began=choose_file(file)
            elapsed,previous,added,observed=capture_draft(previous,variant+'-'+name,began,allow_empty=compare is None and name in ('stronger','opposite'))
        finally:
            stop.set();worker.join(15)
        # Measure the actual QA process, not the system/renderer aggregate.
        info=shell('dumpsys','meminfo',PKG,timeout=20);(OUT/f'{variant}-{name}-meminfo.txt').write_text(info)
        hit=re.search(r'TOTAL PSS:\s*(\d+)',info);assert hit,'Missing memory observation'
        samples.append(int(hit.group(1)))
        assert shell('pidof',PKG)==pid,'App process restarted during OCR'
        assert len(samples)>=2,'Insufficient PSS evidence'
        result={'variant':variant,'case':name,'text':added,'exact':added==sentence,'elapsed_s':round(elapsed,2),'pss_peak_kib':max(samples),'pss_end_kib':samples[-1],'pss_samples':samples,'observed_status':observed}
        results.append(result);(OUT/f'{variant}-metrics.json').write_text(json.dumps(results,indent=2))
        print('OCR_METRIC '+json.dumps(result),flush=True)
        if compare is None:
            if name in ('upright','mild'):assert added==sentence,(name,added)
            elif name=='ambiguous':assert added,(name,added)
        else:
            prior=compare[len(results)-1];assert prior['case']==name
            if name in ('upright','mild','stronger','opposite'):assert added==sentence,(name,added)
            else:assert added==prior['text'],('Ambiguous control changed',added,prior['text'])
            if name in ('upright','mild','ambiguous'):assert 'perspective' not in observed,('Unexpected visible perspective phase',name)
            assert elapsed<=max(55,prior['elapsed_s']*3),('OCR unusually slow',result,prior)
            assert result['pss_peak_kib']<=prior['pss_peak_kib']+96*1024,('OCR memory increase',result,prior)
            assert result['pss_end_kib']<=prior['pss_end_kib']+64*1024,('OCR retained memory increase',result,prior)
        if added:
            clear_draft()
            previous=''
        else:
            assert not previous,('Empty result should keep empty isolated draft',previous)
    # No crash signal from the isolated synthetic test app.
    log=adb('logcat','-d','-t','4000').decode(errors='replace')
    (OUT/f'{variant}-logcat.txt').write_text(log)
    if re.search(r'Process: ru\.teacher\.helper\.qa,|ANR in ru\.teacher\.helper\.qa|OutOfMemoryError',log):raise AssertionError('QA crash/ANR/OOM signal in emulator logcat')
    return results

def main():
    old=exercise(Path(sys.argv[1]).resolve(),'baseline')
    # Separate clean test install (debug signing keys need not match). Same emulator, same files;
    # app data from the baseline is not carried into the candidate.
    new=exercise(Path(sys.argv[2]).resolve(),'candidate',old)
    recovery=[(a,b) for a,b in zip(old,new) if a['case'] in ('stronger','opposite')]
    assert any(not a['exact'] and b['exact'] for a,b in recovery),('No device-measured recovery',recovery)
    print('ANDROID OCR PERSPECTIVE UI PASS: baseline/candidate 5 identical real imports each; recovered text, unchanged controls, bounded sizes/time/PSS, offline.',flush=True)

try:main()
finally:
    try:(OUT/'logcat.txt').write_bytes(adb('logcat','-d','-t','4000',check=False))
    except Exception:pass
