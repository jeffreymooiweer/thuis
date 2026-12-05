"""Stage the already verified APK, or collect native installer packages under predictable names."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import sys
import platform

root = Path(__file__).resolve().parents[1]
desktop = root / 'desktop'
version = json.loads((desktop/'package.json').read_text())['version']
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--collect', choices=['Windows-x64','macOS-Apple-Silicon','macOS-Intel','Linux-x64','Linux-arm64'])
args = parser.parse_args()
if args.collect:
    bundle = desktop/'src-tauri/target/release/bundle'
    out = root/'release'
    out.mkdir(exist_ok=True)
    family = args.collect.split('-')[0]
    arch = platform.machine().lower()
    expected = 'arm64' if args.collect in ('Linux-arm64','macOS-Apple-Silicon') else 'x64'
    if arch not in ({'arm64','aarch64'} if expected=='arm64' else {'amd64','x86_64'}):
        sys.exit(f'Runner CPU {arch} does not match {args.collect}.')
    extensions = {'Windows':['exe'], 'macOS':['dmg'], 'Linux':['deb','AppImage']}[family]
    for ext in extensions:
        choices = list(bundle.glob('*/*.' + ext))
        if len(choices) != 1:
            sys.exit(f'Expected one {ext} installer, found {len(choices)}.')
        shutil.copy2(choices[0], out/f'Thuis-Installer-{version}-{args.collect}.{ext}')
else:
    apk = root/'build'/f'Thuis-{version}.apk'
    payload = desktop/'payload'
    payload.mkdir(exist_ok=True)
    shutil.copyfile(apk, payload/apk.name)
    digest = hashlib.sha256(apk.read_bytes()).hexdigest()
    (payload/'release.json').write_text(json.dumps({'package':'nl.thuis.launcher','file':apk.name,
        'version':version,'minSdk':26,'sha256':digest},indent=2)+'\n')
