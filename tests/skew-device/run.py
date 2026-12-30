#!/usr/bin/env python3
"""Offline synthetic OCR exercise through exactly the existing app and Android document picker."""
from pathlib import Path
import hashlib, re, subprocess, sys, time, threading, json, xml.etree.ElementTree as ET

PKG='ru.teacher.helper.qa'
ACTIVITY=f'{PKG}/ru.teacher.helper.MainActivity'
ROOT=Path(__file__).resolve().parent
OUT=Path('skew-device-proof');OUT.mkdir(exist_ok=True)
CASES=[('teacher-skew-upright.jpg', '955ef5ba4b34db79819f8f1320a7947e06841c12dac2fb0db0cd399dca540f6e', 'Задание № 10. Укажите все варианты. На берегу реки растёт высокая сосна. Подберите проверочное слово к корню. В тетради запишите подробное объяснение.', 'upright', 1000, 340, 1, 1645600), ('teacher-skew-plus12.jpg', 'd4baa27778f71c0a81e8841cd91453a95ac8458ea55c62a6f0a80faaa39106ad', 'Задание № 10. Укажите все варианты. На берегу реки растёт высокая сосна. Подберите проверочное слово к корню. В тетради запишите подробное объяснение.', 'plus12', 1050, 542, 1, 2499200), ('teacher-skew-minus15.jpg', '6b06ac6876f327c13e6fa7d5128723eb0362256da826712bb6af98d6fce6d24c', 'Задание № 10. Укажите все варианты. На берегу реки растёт высокая сосна. Подберите проверочное слово к корню. В тетради запишите подробное объяснение.', 'minus15', 1054, 588, 1, 2699400), ('teacher-skew-mirror12.jpg', '307c4a1e84406ec8cfa39bbfffac2975010aebca691f1813e9f82604f4542efe', 'Задание № 10. Укажите все варианты. На берегу реки растёт высокая сосна. Подберите проверочное слово к корню. В тетради запишите подробное объяснение.', 'mirror12', 1050, 542, 2, 2499200)]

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
    results=[norm(n.get('text','')) for n in nodes(t) if n.get('package')==PKG and n.get('class')=='android.widget.EditText']
    return results

def assert_draft(expected, name, began):
    end=began+120;actual=[]
    while time.monotonic()<end:
        t=dump()
        if not pkg(t,PKG):time.sleep(3);continue
        actual=draft(t)
        if expected in actual:
            elapsed=time.monotonic()-began
            preserve(name); print(f'PASS {name}: exact editable draft in {elapsed:.2f}s: {expected}',flush=True);return elapsed
        if find(t,('Текст не найден.','Не удалось открыть файл.'),contains=True):break
        time.sleep(3)
    preserve(name+'-failure')
    raise AssertionError(f'{name}: expected exact words and punctuation {expected!r}; actual editable fields {actual!r}')

def main():
    apk=Path(sys.argv[1]).resolve();assert apk.is_file(),apk
    adb('wait-for-device',timeout=180)
    for _ in range(120):
        if shell('getprop','sys.boot_completed')=='1':break
        time.sleep(3)
    else:raise RuntimeError('Android did not boot')
    # Fresh hosted AVD only: isolate network and use test package. Never sign in.
    shell('input','keyevent','82');shell('wm','size','1080x2340');shell('wm','density','440')
    shell('cmd','connectivity','airplane-mode','enable');shell('svc','wifi','disable');shell('svc','data','disable')
    assert shell('settings','get','global','airplane_mode_on')=='1'
    assert 'Success' in adb('install','-g',str(apk),timeout=120).decode()
    assert shell('pm','path',PKG).startswith('package:'), 'Expected only the QA flavor'
    adb('logcat','-c');shell('am','force-stop',PKG);shell('run-as',PKG,'mkdir','-p','shared_prefs')
    prefs=b'<map><boolean name="auto" value="false"/><boolean name="motion" value="false"/><boolean name="live_motion" value="false"/><string name="theme">dark</string><string name="wallpaper">plain</string></map>'
    adb('shell',f"run-as {PKG} sh -c 'cat > shared_prefs/p.xml'",data=prefs)
    shell('mkdir','-p','/sdcard/Download')
    for file,hashed,_,name,w,h,orientation,count in CASES:
        # Bounded deterministic synthetic fixture; EXIF mirror does not swap dimensions.
        assert max(w,h)<1800 and count<=8_000_000 and count==round(w*2200/max(w,h))*round(h*2200/max(w,h))
        print(f'Fixture {name}: stored {w}x{h}, EXIF {orientation}, expected prepared pixels {count} <= 8000000',flush=True)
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
    preserve('multitool-before')
    expected='';results=[]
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
            began=choose_file(file);expected=norm(expected+' '+sentence)
            elapsed=assert_draft(expected,name,began)
        finally:
            stop.set();worker.join(15)
        # Measure the actual QA process, not the system/renderer aggregate.
        info=shell('dumpsys','meminfo',PKG,timeout=20);(OUT/f'{name}-meminfo.txt').write_text(info)
        hit=re.search(r'TOTAL PSS:\s*(\d+)',info);assert hit,'Missing memory observation'
        samples.append(int(hit.group(1)))
        assert shell('pidof',PKG)==pid,'App process restarted during OCR'
        assert len(samples)>=2,'Insufficient PSS evidence'
        result={'case':name,'elapsed_s':round(elapsed,2),'pss_peak_kib':max(samples),'pss_end_kib':samples[-1],'pss_samples':samples}
        results.append(result);(OUT/'metrics.json').write_text(json.dumps(results,indent=2))
        print('OCR_METRIC '+json.dumps(result),flush=True)
        if len(results)>1:
            upright=results[0]
            assert elapsed<=max(45, upright['elapsed_s']*3),('Tilt OCR unusually slow',result,upright)
            assert result['pss_peak_kib']<=upright['pss_peak_kib']+96*1024,('Tilt OCR memory increase',result,upright)
    # No crash signal from the isolated synthetic test app.
    log=adb('logcat','-d','-t','4000').decode(errors='replace')
    if re.search(r'Process: ru\.teacher\.helper\.qa,|ANR in ru\.teacher\.helper\.qa|OutOfMemoryError',log):raise AssertionError('QA crash/ANR/OOM signal in emulator logcat')
    print('ANDROID OCR SKEW UI PASS: four real imports via Android DocumentsUI; exact Russian text, bounded fixture sizes, elapsed/PSS guards, offline mirror and tilt correction.',flush=True)

try:main()
finally:
    try:(OUT/'logcat.txt').write_bytes(adb('logcat','-d','-t','4000',check=False))
    except Exception:pass
