#!/usr/bin/env python3
"""Package the local Tauri build on Zorin and bind it to the verified signed APK."""
import argparse
import hashlib
import json
from pathlib import Path
import os
import platform
import shutil
import subprocess
import tempfile
import xml.etree.ElementTree as ET

DESKTOP = Path(__file__).resolve().parent
ROOT = DESKTOP.parent
p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--run', action='store_true', help='Open the local system-webview build on this desktop')
p.add_argument('--binary', type=Path, help='Use an already-built release executable')
p.add_argument('--node', default=shutil.which('node'), type=Path)
p.add_argument('--apksigner', type=Path, help='APK verifier from Android build-tools')
p.add_argument('--prepare-only', action='store_true', help='Stage the signed APK and runtime for a native desktop build')
args = p.parse_args()
version = json.loads((DESKTOP / 'package.json').read_text())['version']
manifest = ET.parse(ROOT / 'app/src/main/AndroidManifest.xml').getroot()
android = '{http://schemas.android.com/apk/res/android}'
assert manifest.get(android + 'versionName') == version
assert json.loads((DESKTOP / 'src-tauri/tauri.conf.json').read_text())['version'] == version
apk = ROOT / 'build' / f'Thuis-{version}.apk'
if not apk.is_file():
    p.error(f'Build the signed Android release first: {apk.name}')
if not args.apksigner:
    sdk = Path(os.environ.get('ANDROID_HOME') or ROOT.parent / '.local-tools/android-sdk')
    args.apksigner = next(iter(sorted(sdk.glob('build-tools/*/apksigner*'), reverse=True)), None)
if not args.apksigner:
    p.error('Set ANDROID_HOME or supply --apksigner.')
subprocess.run([args.apksigner, 'verify', apk], check=True)
if not args.prepare_only and not args.run and (platform.system() != 'Linux' or platform.machine() != 'x86_64'):
    p.error('This packaging target is Linux amd64.')
node_version = subprocess.check_output([args.node, '--version'], text=True).strip()
if int(node_version.split('.')[0][1:]) < 22:
    p.error('Node.js 22 or newer is required for the management worker.')
with apk.open('rb') as signed_apk:
    sha256 = hashlib.file_digest(signed_apk, 'sha256').hexdigest()
release = {'package':manifest.get('package'), 'file':apk.name, 'version':version, 'minSdk':26, 'sha256':sha256}
payload = DESKTOP / 'payload'
payload.mkdir(exist_ok=True)
target = payload / apk.name
temporary = target.with_suffix('.apk.tmp')
shutil.copyfile(apk, temporary)
temporary.replace(target)
record = payload / 'release.json.tmp'
record.write_text(json.dumps(release, indent=2) + '\n')
record.replace(payload / 'release.json')
if args.prepare_only:
    print(f'{target}\nAPK SHA-256 {sha256}')
    raise SystemExit(0)

if args.binary is None:
    env = os.environ.copy()
    local = ROOT.parent / '.local-tools/tauri'
    target_dir = Path(env.get('CARGO_TARGET_DIR', DESKTOP / 'src-tauri/target')).resolve()
    cargo = 'cargo'
    if (local / 'rust/bin/cargo').is_file():
        cargo = str(local / 'rust/bin/cargo')
        target_dir = local / 'target'
        lib = local / 'sysroot/usr/lib/x86_64-linux-gnu'
        env.update(PATH=str(local / 'rust/bin') + os.pathsep + env['PATH'], CARGO_HOME=str(local / 'cargo'),
                   PKG_CONFIG_PATH=os.pathsep.join(map(str, [lib / 'pkgconfig', local / 'sysroot/usr/share/pkgconfig'])),
                   LIBRARY_PATH=str(lib), CPATH=str(local / 'sysroot/usr/include'))
    env.update(CARGO_TARGET_DIR=str(target_dir), THUIS_NODE_RUNTIME=str(args.node.resolve()))
    env.setdefault('CARGO_BUILD_JOBS', '4')
    subprocess.run([cargo, 'build', '--locked', '--release', '--features', 'custom-protocol'],
                   cwd=DESKTOP / 'src-tauri', env=env, check=True)
    args.binary = target_dir / 'release/thuis-installer'

if args.run:
    raise SystemExit(subprocess.run([args.binary]).returncode)

dist = DESKTOP / 'dist'
dist.mkdir(exist_ok=True)
package = dist / f'Thuis-Installer-{version}-linux-amd64.deb'
with tempfile.TemporaryDirectory(prefix='thuis-deb-') as name:
    stage = Path(name)
    bindir = stage / 'usr/bin'
    resources = stage / 'usr/lib/Thuis Installer'
    meta = stage / 'DEBIAN'
    for folder in (meta, bindir, resources / 'runtime', resources / 'payload', resources / 'backend/src/ui/i18n'):
        folder.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(args.binary, bindir / 'thuis-installer')
    shutil.copyfile(args.node.resolve(), resources / 'runtime/node')
    shutil.copyfile(apk, resources / 'payload' / apk.name)
    (resources / 'payload/release.json').write_text(json.dumps(release, indent=2) + '\n')
    shutil.copyfile(DESKTOP / 'package.json', resources / 'backend/package.json')
    for src in (DESKTOP / 'src').iterdir():
        if src.is_file() and src.name not in ('main.cjs', 'preload.cjs'):
            shutil.copyfile(src, resources / 'backend/src' / src.name)
    # The window embeds its UI. Node only reads its own locale runtime and translation dictionaries.
    locales = DESKTOP / 'src/ui/i18n'
    for src in [locales / 'runtime.js', *locales.glob('*.json')]:
        shutil.copyfile(src, resources / 'backend/src/ui/i18n' / src.name)
    docs = stage / 'usr/share/doc/thuis-desktop'
    docs.mkdir(parents=True)
    for src in [ROOT / 'LICENSE', ROOT / 'THIRD_PARTY_NOTICES.md', Path('/usr/share/doc/nodejs/LICENSE')]:
        shutil.copyfile(src, docs / ('NODE-LICENSE' if src.is_absolute() and src.parent == Path('/usr/share/doc/nodejs') else src.name))
    applications = stage / 'usr/share/applications'
    applications.mkdir(parents=True)
    (applications / 'nl.thuis.desktop.desktop').write_text('[Desktop Entry]\nType=Application\nName=Thuis Installer\nComment=Installeer en beheer Thuis op Android TV\nExec=thuis-installer\nIcon=nl.thuis.desktop\nTerminal=false\nCategories=Utility;\nStartupNotify=true\n')
    icons = stage / 'usr/share/icons/hicolor/scalable/apps'
    icons.mkdir(parents=True)
    shutil.copyfile(DESKTOP / 'resources/icon.svg', icons / 'nl.thuis.desktop.svg')
    installed_kib = (sum(f.stat().st_size for f in (stage / 'usr').rglob('*') if f.is_file()) + 1023) // 1024
    (meta / 'control').write_text(f'Package: thuis-desktop\nVersion: {version.replace("-dev", "~dev")}\nArchitecture: amd64\nInstalled-Size: {installed_kib}\nMaintainer: Jeffrey Mooiweer and home-atv contributors\nSection: utils\nPriority: optional\nDepends: adb, libwebkit2gtk-4.1-0, libgtk-3-0, libstdc++6, libc6\nDescription: Thuis Installer for Android TV\n Install and manage Thuis using the system webview and the bundled local APK.\n')
    for file in stage.rglob('*'):
        file.chmod(0o755 if file.is_dir() or file == bindir / 'thuis-installer' or file == resources / 'runtime/node' else 0o644)
    with tempfile.TemporaryDirectory(prefix='.package-',dir=dist) as work:
        result = Path(work) / package.name
        subprocess.run(['dpkg-deb', '--root-owner-group', '-Zxz', '-z5', '--threads-max=2', '--build', stage, result], check=True)
        result.replace(package)
print(f'{package}\nAPK SHA-256 {sha256}')
