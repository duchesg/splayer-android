import os, sys, subprocess as sp, pathlib, zipfile, shutil, secrets
path=pathlib.Path
# The bundled script also runs from an unpacked source tree without moving the project.
home=path(__file__).resolve().parent
in_project=(home/'app/src/main/AndroidManifest.xml').is_file()
project=home if in_project else home/'project'
work=home/'local-build' if in_project else home
sdk=path(os.environ.get('SPLAYER_TOOLS',str(home/'toolchain'))).resolve()
bt=sdk/'build-tools'
api=sdk/'platform/android.jar'
bin=sdk/'jdk/bin'
src=project/'app/src/main'
out=work/'build'
dist=home/'outputs' if in_project else work.parent/'outputs'
def call(*args):
    sp.run([str(a) for a in args],check=True)
def build():
    if not all(p.is_file() for p in (api,bt/'aapt2.exe',bin/'javac.exe',src/'AndroidManifest.xml')):
        raise RuntimeError('Check the project, SPLAYER_TOOLS and SDK paths in README.md')
    work.mkdir(exist_ok=True)
    if work.resolve().parent!=home.resolve() and in_project: raise RuntimeError('Unsafe build folder')
    if out.resolve().parent!=work.resolve(): raise RuntimeError('Unsafe output folder')
    out.mkdir(exist_ok=True)
    dist.mkdir(exist_ok=True)
    for n in ['gen','dex','classes']:
        d=out/n
        if d.exists() and d.resolve().parent==out.resolve():shutil.rmtree(d)
        d.mkdir()
    m=(src/'AndroidManifest.xml').read_text(encoding='utf-8')
    m=m.replace('<manifest ', '<manifest package="app.splayer.mobile" android:versionCode="4" android:versionName="0.2.1" ')
    m=m.replace('    <uses-permission', '    <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="35"/>\n    <uses-permission',1)
    (out/'AndroidManifest.xml').write_text(m,encoding='utf-8')
    call(bt/'aapt2.exe','compile','--dir',src/'res','-o',out/'res.zip')
    call(bt/'aapt2.exe','link','-I',api,'-A',src/'assets','--manifest',out/'AndroidManifest.xml','--java',out/'gen','-o',out/'base.apk',out/'res.zip')
    sources=list((src/'java').rglob('*.java'))+list((out/'gen').rglob('*.java'))
    call(bin/'javac.exe','-source','8','-target','8','-encoding','UTF-8','-bootclasspath',str(api)+';'+str(bt/'core-lambda-stubs.jar'),'-g:source,lines','-d',out/'classes',*sources)
    call(bin/'jar.exe','cf',out/'app.jar','-C',out/'classes','.')
    call(bin/'java.exe','-cp',bt/'lib/d8.jar','com.android.tools.r8.D8','--release','--min-api','26','--lib',api,'--output',out/'dex',out/'app.jar')
    with zipfile.ZipFile(out/'base.apk','a') as z:
        for dex in (out/'dex').glob('*.dex'):z.write(dex,dex.name)
    call(bt/'zipalign.exe','-p','-f','4',out/'base.apk',out/'aligned.apk')
    keydir=work/'signing'
    keydir.mkdir(exist_ok=True)
    key=keydir/'local.p12'
    if not key.exists():
        (keydir/'password').write_text(secrets.token_urlsafe(32))
        call(bin/'keytool.exe','-genkeypair','-keyalg','RSA','-keysize','3072','-alias','splayerlocal','-validity','10000','-keystore',key,'-storetype','pkcs12','-storepass:file',keydir/'password','-dname','CN=SPlayer Local Android Personal Build')
    dest=dist/'SPlayer-Next-0.2.1.apk'
    signer=[bin/'java.exe','-jar',bt/'lib/apksigner.jar']
    call(*signer,'sign','--ks',key,'--ks-pass','file:'+str(keydir/'password'),'--v4-signing-enabled','false','--out',dest,out/'aligned.apk')
    call(*signer,'verify','--verbose','--print-certs',dest)
    call(bt/'zipalign.exe','-c','4',dest)
    print(dest,dest.stat().st_size)
if __name__=='__main__':build()
