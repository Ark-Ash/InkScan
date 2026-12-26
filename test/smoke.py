import subprocess as s, re, time
from xml.etree import ElementTree as ET
def adb(*cmd):
    return s.check_output(['adb','-s','emulator-5582',*cmd])
def ui():
    for _ in range(3):
        output=adb('shell','uiautomator','dump','/data/local/tmp/ink.xml')
        if b'dumped' in output:
            return ET.fromstring(adb('exec-out','cat','/data/local/tmp/ink.xml'))
        time.sleep(1)
    raise RuntimeError('No current UI hierarchy')
def tap(name):
    for e in ui().iter():
        if name in (e.get('text'),e.get('content-desc')):
            x,y,r,b=map(int,re.findall(r'\d+',e.get('bounds')))
            adb('shell','input','tap',str((x+r)//2),str((y+b)//2))
            time.sleep(.5)
            return
    raise AssertionError(name)
if __name__=='__main__':
    adb('shell','am','start','-W','-n','ink.scan/.Main')
    time.sleep(1.25)
    tap('全部工具')
    tap('二维码')
    adb('shell','input','keyevent','4')
    adb('shell','input','keyevent','4')
    tap('拍摄扫描')
    time.sleep(1)
    status=adb('shell','dumpsys','activity','activities').decode('utf8','replace')
    assert any('ink.scan/.Capture' in line and ('mResumedActivity' in line or 'topResumedActivity' in line) for line in status.splitlines())
    adb('shell','input','keyevent','4')
    print('Smoke passed')
