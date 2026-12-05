#!/usr/bin/env python3
"""Build a signed Thuis APK with JDK 17 + Android SDK 36 and the pinned Gradle wrapper.

Set THUIS_JAVA_HOME and THUIS_ANDROID_SDK to use another installation.
This script only builds local files. It never connects to or changes a TV.
"""
from pathlib import Path
import argparse, hashlib, json, os, re, secrets, shutil, subprocess, sys, zipfile
import xml.etree.ElementTree as ET
from tools.startup_audio import sound_path, LOCAL

parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--public-audio',action='store_true',help='Use only the bundled sounds, ignoring optional local audio.')
args=parser.parse_args()

ROOT=Path(__file__).resolve().parent
TOOLS=ROOT.parent/'.local-tools'
def locate_java():
    configured=os.environ.get('THUIS_JAVA_HOME') or os.environ.get('JAVA_HOME')
    if configured:return Path(configured)
    matches=list((TOOLS/'jdk17').glob('*/bin/javac'))
    if matches:return matches[0].parent.parent
    raise SystemExit('JDK 17 is missing. Set THUIS_JAVA_HOME.')
JAVA=locate_java()
SDK=Path(os.environ.get('THUIS_ANDROID_SDK') or os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT') or str(TOOLS/'android-sdk'))
EXT='.exe' if os.name=='nt' else ''
platforms=list(SDK.glob('**/android-36/android.jar'))
tools=sorted(SDK.glob('**/aapt2'+EXT),reverse=True)
if not platforms or not tools:raise SystemExit('Android SDK 36 is missing. Set THUIS_ANDROID_SDK.')
ANDROID=platforms[0];BUILD_TOOLS=tools[0].parent
OUT=ROOT/'build';OUT.mkdir(exist_ok=True)
APP=ROOT/'app/src/main'
VERSION=ET.parse(APP/'AndroidManifest.xml').getroot().get('{http://schemas.android.com/apk/res/android}versionName')
ENV=os.environ.copy();ENV['JAVA_HOME']=str(JAVA);ENV['PATH']=str(JAVA/'bin')+os.pathsep+ENV.get('PATH','')
def run(args):
    result=subprocess.run([str(a) for a in args],cwd=ROOT,env=ENV,capture_output=True,text=True)
    if result.returncode:
        print(result.stdout);print(result.stderr);raise SystemExit(result.returncode)
    if result.stderr.strip():print(result.stderr.strip())
    return result.stdout

run([sys.executable, ROOT/'tools/build-locales.py'])

# Media3 and its transitive Android resources are assembled by the pinned wrapper.
ENV['ANDROID_HOME']=str(SDK.resolve());ENV['ANDROID_SDK_ROOT']=str(SDK.resolve())
ENV['GRADLE_USER_HOME']=os.environ.get('THUIS_GRADLE_CACHE',str(ROOT/'.build-cache/gradle'))
wrapper=ROOT/('gradlew.bat' if os.name=='nt' else 'gradlew')
if not wrapper.exists():raise SystemExit('The Gradle wrapper is missing.')
run([wrapper,'--no-daemon',':app:assembleRelease']+(['-PthuisPublicAudio=true'] if args.public_audio else []))
unsigned=ROOT/'app/build/outputs/apk/release/app-release-unsigned.apk'
if not unsigned.exists():raise SystemExit('Gradle did not produce a release APK.')
aligned=OUT/'aligned.apk';aligned.unlink(missing_ok=True)
run([BUILD_TOOLS/('zipalign'+EXT),'-p','-f','4',unsigned,aligned])
sign=ROOT/'.signing';sign.mkdir(exist_ok=True,mode=0o700)
password=sign/'password';keystore=sign/'thuis.p12'
if not keystore.exists():
    password.write_text(secrets.token_urlsafe(32));password.chmod(0o600)
    run([JAVA/('bin/keytool'+EXT),'-genkeypair','-keystore',keystore,'-storetype','PKCS12','-storepass:file',password,'-keypass:file',password,'-alias','thuis','-keyalg','RSA','-keysize','3072','-validity','10000','-dname','CN=Thuis Personal Launcher'])
    keystore.chmod(0o600)
final=OUT/('Thuis-'+VERSION+'.apk')
run(([JAVA/'bin/java.exe','-jar',BUILD_TOOLS/'lib/apksigner.jar'] if os.name=='nt' else [BUILD_TOOLS/'apksigner'])+['sign','--ks',keystore,'--ks-pass','file:'+str(password),'--ks-key-alias','thuis','--out',final,aligned])
verification=run(([JAVA/'bin/java.exe','-jar',BUILD_TOOLS/'lib/apksigner.jar'] if os.name=='nt' else [BUILD_TOOLS/'apksigner'])+['verify','--verbose','--print-certs',final])
(OUT/'apk-verification.txt').write_text(verification)
audio_hashes={};audio_resources={}
resources=run([BUILD_TOOLS/('aapt2'+EXT),'dump','resources',final])
with zipfile.ZipFile(final) as apk:
    for name in ('startup.wav','startup_dot.wav'):
        entry=re.search(r'\braw/'+re.escape(Path(name).stem)+r'\s*\n\s*\(\) \(file\) (\S+)',resources)
        if not entry:raise SystemExit('Missing startup audio resource: '+name)
        audio_resources[name]=entry.group(1)
        expected=sound_path(name,args.public_audio).read_bytes()
        if apk.read(audio_resources[name])!=expected:
            raise SystemExit('Packaged startup sound does not match the selected local/public resource: '+name)
        audio_hashes[name]=hashlib.sha256(expected).hexdigest()
summary={'apk':str(final),'bytes':final.stat().st_size,'sha256':hashlib.sha256(final.read_bytes()).hexdigest(),'minSdk':26,'targetSdk':32,'version':VERSION,'package':'nl.thuis.launcher','startupAudioSha256':audio_hashes,'startupAudioResources':audio_resources,'localStartupAudio':any(sound_path(name,args.public_audio).is_relative_to(LOCAL) for name in audio_hashes)}
(OUT/'build-info.json').write_text(json.dumps(summary,indent=2))
print(json.dumps(summary,indent=2))
