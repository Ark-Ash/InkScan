from pathlib import Path as P
import os,subprocess as s,shutil,zipfile,urllib.request,hashlib,secrets,sys
os.chdir(P(__file__).resolve().parent)
sdk=P(os.environ.get('INK_SDK',os.environ.get('ANDROID_HOME','..'))).resolve()
bt=sdk/'build-tools'/'35.0.0'
if not bt.exists(): bt=sdk/'android-15'
jar=sdk/'platforms'/'android-35'/'android.jar'
if not jar.exists():jar=sdk/'android-35'/'android.jar'
def run(*args):
    s.run(list(map(str,args)),check=True)
out=P('build')
if out.exists():shutil.rmtree(out)
for folder in ['classes','dex','gen']:(out/folder).mkdir(parents=True)
lib=P('zxing.jar')
if not lib.exists(): urllib.request.urlretrieve('https://repo.maven.apache.org/maven2/com/google/zxing/core/3.5.3/core-3.5.3.jar',lib)
assert hashlib.sha256(lib.read_bytes()).hexdigest()=='8d8064c1636fdaef7189dd9055c7d59950a8940a12f2293956446ec3c109fd82'
a=bt/('aapt2.exe' if os.name=='nt' else 'aapt2')
lite='--lite' in sys.argv
ai='--ai' in sys.argv
if ai and lite:raise ValueError('Choose one edition')
def fetch(name,url,digest):
    path=P(name)
    if not path.exists():urllib.request.urlretrieve(url,path)
    if hashlib.sha256(path.read_bytes()).hexdigest()!=digest:raise RuntimeError('Hash mismatch: '+name)
fetch('ocr.aar','https://jitpack.io/cz/adaptech/tesseract4android/tesseract4android/4.9.0/tesseract4android-4.9.0.aar','bce5d6413a1a5ae3d7240033fbbc851ba3217d0a08d9769400e17a077f42cb2a')
models={'chi_sim.traineddata':'a5fcb6f0db1e1d6d8522f39db4e848f05984669172e584e8d76b6b3141e1f730','eng.traineddata':'7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2','pdf.ttf':'c7845420925a23d88ed830a63957b8af85a66a8daf8d9fc90e843673b2ef1a59'}
if not lite:
    for name,digest in models.items():fetch(name,'https://raw.githubusercontent.com/tesseract-ocr/'+('tessconfigs' if name=='pdf.ttf' else 'tessdata_fast')+'/main/'+name,digest)
with zipfile.ZipFile('ocr.aar') as ocr:ocr.extract('classes.jar','build')
extra=[]
if ai:
    P('models').mkdir(exist_ok=True)
    fetch('models/ort.aar','https://repo.maven.apache.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/1.24.3/onnxruntime-android-1.24.3.aar','67397e4a970e75617f765d2015ceaf911917e1d822276cfb5792744e8085cbce')
    for name,digest in [('encoder.onnx','cf6cc98a54c97254adee4e251f56af2da045062503663b001a254303dab2aa97'),('decoder.onnx','b765a9c522f43cff7dcc6379e9c39dfc441d6ee189822cb71be8f5e7cd703a69')]:
        fetch('models/'+name,'https://github.com/AquilaIgnis/viveNotes/releases/download/models-unimernet-tiny-v1/unimernet-tiny-'+name.split('.')[0]+'-int8.onnx',digest)
    with zipfile.ZipFile('models/ort.aar') as ort:
        P('build/onnx.jar').write_bytes(ort.read('classes.jar'))
    extra=['build/onnx.jar']
run(a,'compile','--dir','res','-o','build/res.zip')
run(a,'link','-I',jar,'--manifest','AndroidManifest.xml','--java','build/gen','-o','build/base.apk','build/res.zip')
run('javac','-encoding','UTF-8','-source','8','-target','8','-Xlint:-options','-classpath',os.pathsep.join([str(jar),str(lib),'build/classes.jar',*extra]),'-d','build/classes',*P('ai' if ai else 'basic').glob('*.java'),*P('src').glob('*.java'),*P('build/gen').rglob('*.java'))
run('jar','cf','build/code.jar','-C','build/classes','.')
run('java','-cp',bt/'lib/d8.jar','com.android.tools.r8.D8','--min-api','26','--lib',jar,'--output','build/dex','build/code.jar',lib,'build/classes.jar',*extra)
with zipfile.ZipFile('build/base.apk','a',compression=zipfile.ZIP_DEFLATED) as f:
    f.write('build/dex/classes.dex','classes.dex')
    for n in P('.').glob('*LICENSE.txt'):f.write(n,'assets/'+n.name)
    if ai:
        for n in ['encoder.onnx','decoder.onnx']:f.write('models/'+n,'assets/'+n)
        for n in P('ai').glob('*'):
            if n.suffix in ('.bin','.txt'):f.write(n,'assets/'+n.name)
        with zipfile.ZipFile('models/ort.aar') as ort:
            for n in ort.namelist():
                if n.startswith('jni/') and n.endswith('.so'):f.writestr('lib/'+n[4:],ort.read(n))
    if not lite:
        for n in models:f.write(n,'assets/'+n)
        with zipfile.ZipFile('ocr.aar') as ocr:
            for n in ocr.namelist():
                if n.endswith('.so'):f.writestr('lib/'+n[4:],ocr.read(n))
run(bt/('zipalign.exe' if os.name=='nt' else 'zipalign'),'-f','4','build/base.apk','build/aligned.apk')
key=P('.sign');key.mkdir(exist_ok=True)
if not (key/'release.p12').exists():
    (key/'pass').write_text(secrets.token_urlsafe(28))
    run('keytool','-genkeypair','-alias','ink','-keyalg','RSA','-keysize','3072','-validity','10000','-dname','CN=Ink Personal','-keystore',key/'release.p12','-storepass:file',key/'pass')
sign=['java','-jar',bt/'lib/apksigner.jar']
run(*sign,'sign','--ks',key/'release.p12','--ks-pass','file:.sign/pass','--out','build/InkScan.apk','build/aligned.apk')
run(*sign,'verify','--verbose','build/InkScan.apk')
