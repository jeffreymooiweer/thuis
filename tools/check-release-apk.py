"""Match a release APK to the source version, package and established public signing certificate."""
import os
from pathlib import Path
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile
from startup_audio import verify_apk_sounds

root = Path(__file__).resolve().parents[1]
android = '{http://schemas.android.com/apk/res/android}'
manifest = ET.parse(root / 'app/src/main/AndroidManifest.xml').getroot()
version = manifest.attrib[android + 'versionName']
apk = Path(sys.argv[1]).resolve()
if apk.name != f'Thuis-{version}.apk':
    raise SystemExit('APK name does not match the source version.')
sdk = Path(os.environ.get('ANDROID_HOME') or os.environ['ANDROID_SDK_ROOT']) / 'build-tools/35.0.0'
cert = subprocess.check_output([sdk / 'apksigner', 'verify', '--print-certs', apk], text=True)
found = re.findall(r'Signer #\d+ certificate SHA-256 digest: ([0-9a-f]{64})', cert)
if found != ['55ca8cfcb16c8d5d6f180040923eb4fda82968d135f7c9686134740b212a7770']:
    raise SystemExit('The APK was not signed by the Thuis publisher.')
badging = subprocess.check_output([sdk / 'aapt2', 'dump', 'badging', apk], text=True)
package = next(line for line in badging.splitlines() if line.startswith('package:'))
for key, value in [('name', manifest.attrib['package']), ('versionCode', manifest.attrib[android+'versionCode']), ('versionName', version)]:
    if f"{key}='{value}'" not in package:
        raise SystemExit(f'APK {key} does not match the source manifest.')
resources = subprocess.check_output([sdk / 'aapt2', 'dump', 'resources', apk], text=True)
with zipfile.ZipFile(apk) as archive:
    verify_apk_sounds(archive, resources, public=True)
print(f'Verified {apk.name}, the Thuis release certificate and both bundled startup sounds.')
