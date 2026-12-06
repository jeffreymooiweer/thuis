#!/usr/bin/env python3
"""Stage a built APK and export an allowlisted public source tree. No device access."""
from pathlib import Path
import argparse,hashlib,json,re,shutil,zipfile,xml.etree.ElementTree as ET
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--source-only',action='store_true',help='Export public source without staging a desktop APK.')
args=parser.parse_args()
ROOT=Path(__file__).resolve().parent
VERSION=ET.parse(ROOT/'app/src/main/AndroidManifest.xml').getroot().get('{http://schemas.android.com/apk/res/android}versionName')
if not re.fullmatch(r'\d+\.\d+\.\d+(?:-[A-Za-z0-9.]+)?',VERSION):raise SystemExit('Invalid version.')
APK=ROOT/'build'/f'Thuis-{VERSION}.apk'
if json.loads((ROOT/'desktop/package.json').read_text())['version']!=VERSION:raise SystemExit('Launcher and desktop versions differ.')
if not args.source_only:
 if not APK.exists():raise SystemExit('Build the APK first with python3 build.py --public-audio.')
 info_path=ROOT/'build/build-info.json'
 if not info_path.exists():raise SystemExit('Build metadata is missing. Run python3 build.py --public-audio.')
 info=json.loads(info_path.read_text())
 if info.get('sha256')!=hashlib.sha256(APK.read_bytes()).hexdigest() or not info.get('startupAudioResources'):
  raise SystemExit('Build metadata does not match the APK. Run python3 build.py --public-audio.')
 with zipfile.ZipFile(APK) as apk:
  for name in ('startup.wav','startup_dot.wav'):
   if apk.read(info['startupAudioResources'][name])!=(ROOT/'app/src/main/res/raw'/name).read_bytes():
    raise SystemExit('The APK contains local audio. Build distributable audio with python3 build.py --public-audio, or export source with --source-only.')
# Explicit allowlist; never recursively export the workspace or every test helper.
files=[]
for folder in ['app/src','desktop/src','desktop/tests','desktop/resources','.github/workflows','docs','data','i18n','tools/lab','tests/fixtures']:
 files.extend(p for p in (ROOT/folder).rglob('*') if p.is_file() and '__pycache__' not in p.parts and not (folder=='tools/lab' and 'media' in p.relative_to(ROOT/folder).parts))
files.extend((ROOT/'tests').glob('*Test.java'))
browsers=['navigation','store','onboarding','native-handoff','i18n','usability','dutch-ui','setup','browse','discovery','xtream','lineups','variants','live-tv','live-ux','home-cinema','preview-fade','intro-local','single-layout','visual-polish','title-logos','requests','combined-guide','continuous-guide','tuner-guide','toggle-switches','home-tv','programme-metadata']
files.extend(ROOT/'tests'/f'{name}.test.cjs' for name in browsers+['core','config','guide','sports','search-model','live-text'])
for name in ['README.md','LICENSE','THIRD_PARTY_NOTICES.md','CONTRIBUTING.md','SECURITY.md','updates/channel.json',
 'build.py','preview.py','prepare-release.py','tests/run-java.py','tests/settings-navigation.cjs','tests/run-browser.py','tests/startup-audio.test.py','tests/desktop-smoke.cjs','tests/desktop-i18n.cjs',
 'tools/check-release-apk.py','tools/stage-desktop.py','tests/ManagementCryptoProbe.java','tests/RecordingCopyProbe.java','tools/build-tv-screens.cjs','tools/legacy-webview.js','tools/check-locales.py','tools/build-locales.py','tools/generate-startup-audio.py','tools/startup-snap.json','tools/startup_audio.py','tools/prepare-startup-snap.py','tools/generate-channel-order.py','tools/import-channel-feeds.py',
 'settings.gradle','build.gradle','gradle.properties','gradlew','gradlew.bat','app/build.gradle','app/gradle.lockfile',
 'gradle/verification-metadata.xml','gradle/wrapper/gradle-wrapper.jar','gradle/wrapper/gradle-wrapper.properties',
 '.gitignore','desktop/package-system.py','desktop/src-tauri/Cargo.toml','desktop/src-tauri/Cargo.lock','desktop/src-tauri/build.rs','desktop/src-tauri/tauri.conf.json','desktop/src-tauri/src/main.rs','desktop/src-tauri/src/bridge.js','desktop/package.json','desktop/pnpm-lock.yaml','desktop/pnpm-workspace.yaml']:
 files.append(ROOT/name)
files=sorted(set(files));private=re.compile(rb'/(?:config|tmp)/(?:Documents|\.cache|codex-remote-attachments)/|/(?:mnt)/user/|192\.168\.1\.(?:6|85)\b|-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----|gh[pousr]_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{30,}')
for p in files:
 if not p.is_file() or p.is_symlink():raise SystemExit('Missing or symlinked source: '+str(p.relative_to(ROOT)))
 if p.suffix not in ('.webp','.png','.jpg','.wav','.jar') and private.search(p.read_bytes()):raise SystemExit('Private or environment-specific source: '+str(p.relative_to(ROOT)))
# Stage payload only after the public-source validation succeeds.
release=None
if not args.source_only:
 payload=ROOT/'desktop/payload';payload.mkdir(parents=True,exist_ok=True)
 for old in payload.glob('Thuis-*.apk'):old.unlink()
 shutil.copy2(APK,payload/APK.name)
 release={'package':'nl.thuis.launcher','version':VERSION,'file':APK.name,'sha256':hashlib.sha256(APK.read_bytes()).hexdigest(),'minSdk':26}
 (payload/'release.json').write_text(json.dumps(release,indent=2)+'\n')
public=ROOT/'build/public-source/home-atv'
if public.exists():shutil.rmtree(public)
public.mkdir(parents=True)
archive=ROOT/'build'/f'home-atv-{VERSION}-source.zip'
with zipfile.ZipFile(archive,'w',zipfile.ZIP_DEFLATED) as z:
 for p in files:
  relative=p.relative_to(ROOT);dest=public/relative;dest.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(p,dest);dest.chmod(0o755 if relative.as_posix() in ('gradlew','desktop/tests/system-window.py') else 0o644);z.write(dest,'home-atv/'+relative.as_posix())
print(json.dumps({'version':VERSION,'source':archive.name,'files':len(files),'apkSha256':release['sha256'] if release else None},indent=2))
