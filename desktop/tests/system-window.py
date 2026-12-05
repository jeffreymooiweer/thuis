#!/usr/bin/env python3
"""Exercise the installed Linux window, its IPC and bundled APK on a local Android TV fixture."""
import argparse
import base64
import hashlib
import json
import os
from pathlib import Path
import socket
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request

SERIAL = 'thuis-local-fixture'
HOME_ACTIVITY = 'com.google.android.tvlauncher/.MainActivity'

def adb_fixture():
    root = Path(os.environ['THUIS_FIXTURE'])
    args = sys.argv[1:]
    assert args[:2] == ['-P', '5039']
    args = args[2:]
    if args == ['version']:
        return 'Android Debug Bridge version 1.0.41'
    if args == ['devices', '-l']:
        return 'List of devices attached\n' + SERIAL + '\tdevice model:Android_TV_9'
    assert args[:2] == ['-s', SERIAL], args
    args = args[2:]
    if args[0] == 'install':
        apk = Path(args[-1])
        assert args[1:-1] == ['-r', '--user', '0', '--no-incremental']
        assert hashlib.file_digest(apk.open('rb'), 'sha256').hexdigest() == os.environ['THUIS_FIXTURE_SHA']
        backups = list((root/'config/thuis-desktop/backups').glob('*.json'))
        assert len(backups) == 1 and json.loads(backups[0].read_text())['originalHome'] == HOME_ACTIVITY
        (root/'installed').touch()
        return 'Success'
    assert args[0] == 'shell', args
    cmd = ' '.join(args[1:])
    if args[1] == 'getprop':
        return {'ro.product.manufacturer':'Voorbeeld','ro.product.model':'Android TV 9','ro.build.version.sdk':'28',
                'ro.build.version.release':'9','ro.product.brand':'Voorbeeld','ro.serialno':'LOCAL-FIXTURE',
                'ro.build.fingerprint':'fixture/androidtv/9'}.get(args[2], '')
    answers = {'am get-current-user':'0','pm list features':'feature:android.software.leanback',
               'wm size':'Physical size: 1920x1080','wm density':'Physical density: 320',
               'dumpsys webviewupdate':'Current WebView package (name, version): (com.android.webview, 138.0.0)'}
    if cmd in answers: return answers[cmd]
    if cmd.endswith('get secure android_id'): return 'abcdef0123456789'
    if cmd.endswith('get secure enabled_accessibility_services'): return 'null'
    if cmd.startswith('cmd role get-role-holders'): return HOME_ACTIVITY.split('/')[0]
    if cmd.startswith('cmd package resolve-activity'): return HOME_ACTIVITY
    if cmd.startswith('cmd package query-activities'): return HOME_ACTIVITY + ('\nnl.thuis.launcher/.MainActivity' if (root/'installed').exists() else '')
    if cmd == 'pm list packages --user 0 nl.thuis.launcher': return 'package:nl.thuis.launcher' if (root/'installed').exists() else ''
    if cmd.startswith('am start ') and 'nl.thuis.launcher/.MainActivity' in cmd and (root/'installed').exists():
        (root/'launched').touch()
        return 'Status: ok'
    raise ValueError(f'Unsupported fixture command {cmd}')

def free_port():
    with socket.socket() as sock:
        sock.bind(('127.0.0.1',0))
        return sock.getsockname()[1]

def run():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('package',type=Path)
    parser.add_argument('driver',type=Path)
    parser.add_argument('--screenshot',type=Path)
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix='thuis-system-window-') as name:
        root=Path(name)
        subprocess.run(['dpkg-deb','-x',args.package,root/'app'],check=True)
        executable=root/'app/usr/bin/thuis-installer'
        payload=root/'app/usr/lib/Thuis Installer/payload'
        release=json.loads((payload/'release.json').read_text())
        conf=root/'config/thuis-desktop'
        conf.mkdir(parents=True)
        fake=root/'adb'
        fake.symlink_to(Path(__file__).resolve())
        (conf/'settings.json').write_text(json.dumps({'adbPath':str(fake),'language':'nl'}))
        env = dict(os.environ,XDG_CONFIG_HOME=str(root/'config'),XDG_CACHE_HOME=str(root/'cache'),XDG_DATA_HOME=str(root/'data'),
                   TAURI_WEBVIEW_AUTOMATION='true',THUIS_FIXTURE=str(root),THUIS_FIXTURE_SHA=release['sha256'])
        port=free_port()
        with subprocess.Popen([args.driver.resolve(),'--port='+str(port)],env=env) as driver:
            prefix=f'http://127.0.0.1:{port}'
            session=''
            def call(path,body=None,method=None):
                req=urllib.request.Request(prefix+path,data=None if body is None else json.dumps(body).encode(),method=method,headers={'Content-Type':'application/json'})
                try:
                    with urllib.request.urlopen(req,timeout=45) as response: return json.load(response)['value']
                except urllib.error.HTTPError as error: raise RuntimeError(error.read().decode()) from error
            def js(script): return call(session+'/execute/sync',{'script':script,'args':[]})
            def ready(script):
                until=time.monotonic()+35
                while time.monotonic()<until:
                    if js(script): return
                    time.sleep(.15)
                raise AssertionError(f'Window condition failed: {script}; DOM: '+str(js("return [location.href, document.readyState, document.documentElement.className, document.getElementById('message')?.textContent, document.body.innerText.slice(0,900)]")))
            try:
                for _ in range(80):
                    try: call('/status');break
                    except OSError: time.sleep(.15)
                reply=call('/session',{'capabilities':{'alwaysMatch':{'pageLoadStrategy':'none','webkitgtk:browserOptions':{'binary':str(executable)}}}})
                session='/session/'+reply['sessionId']
                call(session+'/timeouts',{'script':10000,'pageLoad':15000,'implicit':0})
                ready("return document.getElementById('version')?.innerText.includes('"+release['version']+"')")
                status=call(session+'/execute/async',{'script':'const done=arguments[0]; window.thuis.status().then(done,e=>done({error:String(e)}))','args':[]})
                assert status['release']=={'version':release['version'],'sha256':release['sha256']} and status['adbPath']==str(fake),status
                ready("return document.getElementById('device').value==='"+SERIAL+"' && !document.getElementById('inspect').disabled")
                js("document.getElementById('inspect').click();return true;")
                ready("return !document.getElementById('install').disabled")
                js("document.querySelector('[data-pane=launcher]').click();return true;")
                ready("return !document.getElementById('connectionRequired').hidden")
                js("document.getElementById('goConnect').click();document.getElementById('install').click();return true;")
                ready("return !document.getElementById('launch').disabled && document.getElementById('install').disabled===false && document.getElementById('install').textContent.length>0")
                assert (root/'installed').is_file()
                js("document.getElementById('launch').click();return true;")
                for _ in range(160):
                    if (root/'launched').is_file(): break
                    time.sleep(.1)
                assert (root/'launched').is_file()
                if args.screenshot:
                    args.screenshot.parent.mkdir(parents=True,exist_ok=True)
                    args.screenshot.write_bytes(base64.b64decode(call(session+'/screenshot')))
                print(f'PASS: system window, Dutch navigation, bundled {release["version"]}, recovery, install and launch on the local TV fixture.')
            finally:
                if session: call(session,method='DELETE')
                driver.terminate()

if __name__=='__main__':
    if Path(sys.argv[0]).name=='adb': print(adb_fixture())
    else: run()
