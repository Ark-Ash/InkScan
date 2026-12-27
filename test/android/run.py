"""Run only on a disposable Android 10+ emulator. Uses the build's signing key."""
from pathlib import Path
import os, sys, subprocess, tempfile, zipfile

os.chdir(Path(__file__).resolve().parents[2])
sdk = Path(os.environ['INK_SDK'])
bt = sdk/'build-tools/35.0.0'
if not bt.exists(): bt = sdk/'android-15'
jar = sdk/'platforms/android-35/android.jar'
if not jar.exists(): jar = sdk/'android-35/android.jar'
serial = sys.argv[1]
if not serial.startswith('emulator-'): raise SystemExit('Use a disposable emulator')
adb = [os.environ.get('ADB','adb'), '-s',serial]
def run(*args):
    subprocess.run(list(map(str,args)),check=True)
with tempfile.TemporaryDirectory() as d:
    out = Path(d)
    classes = out/'classes'
    classes.mkdir()
    (out/'AndroidManifest.xml').write_text("""<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="ink.scan.qa">
<uses-sdk android:minSdkVersion="29" android:targetSdkVersion="34"/>
<application android:label="InkScan QA"/>
<instrumentation android:name="ink.scan.ToolChecks" android:targetPackage="ink.scan"/>
</manifest>""",encoding='utf-8')
    run(bt/'aapt2','link','-I',jar,'--manifest',out/'AndroidManifest.xml','-o',out/'base.apk')
    run('javac','-encoding','UTF-8','-source','8','-target','8','-Xlint:-options','-classpath',
        os.pathsep.join([str(jar),'build/code.jar','build/classes.jar','zxing.jar']),'-d',classes,'test/android/ToolChecks.java')
    run('jar','cf',out/'test.jar','-C',classes,'.')
    run('java','-cp',bt/'lib/d8.jar','com.android.tools.r8.D8','--min-api','29','--lib',jar,'--classpath','build/code.jar','--output',out,out/'test.jar')
    with zipfile.ZipFile(out/'base.apk','a',compression=zipfile.ZIP_DEFLATED) as f:
        f.write(out/'classes.dex','classes.dex')
    run(bt/'zipalign','-f','4',out/'base.apk',out/'aligned.apk')
    run('java','-jar',bt/'lib/apksigner.jar','sign','--ks','.sign/release.p12','--ks-pass','file:.sign/pass','--out',out/'qa.apk',out/'aligned.apk')
    run(*adb,'install','-r',out/'qa.apk')
    result = subprocess.check_output(adb+['shell','am','instrument','-w','-e','group',sys.argv[2] if len(sys.argv)>2 else 'all','ink.scan.qa/ink.scan.ToolChecks'],timeout=350).decode('utf-8',errors='replace')
    print(result)
    if 'INSTRUMENTATION_CODE: -1' not in result: raise SystemExit(1)
