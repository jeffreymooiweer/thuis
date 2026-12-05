#!/usr/bin/env python3
"""Run browser-only acceptance tests. Never invokes ADB or connects to a TV."""
import argparse, os, pathlib, shutil, subprocess, sys, time, urllib.request
ROOT=pathlib.Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser();p.add_argument('tests',nargs='*');a=p.parse_args()
node=os.environ.get('THUIS_NODE') or shutil.which('node')
if not node:raise SystemExit('Install Node.js or set THUIS_NODE.')
env=os.environ.copy();server=None
if not env.get('THUIS_CHROMIUM'):
 for candidate in ['chromium','chromium-browser','google-chrome']:
  if shutil.which(candidate):env['THUIS_CHROMIUM']=shutil.which(candidate);break
if not env.get('THUIS_CHROMIUM'):
 env['THUIS_CHROMIUM']=subprocess.check_output([node,'-p',"require('./desktop/node_modules/playwright').chromium.executablePath()"],cwd=ROOT,text=True).strip()
if not env.get('THUIS_PREVIEW_URL'):
 import socket
 with socket.socket() as s:s.bind(('127.0.0.1',0));port=s.getsockname()[1]
 env['THUIS_PREVIEW_URL']='http://127.0.0.1:'+str(port)
 server=subprocess.Popen([sys.executable,str(ROOT/'preview.py'),'--port',str(port)],stdout=subprocess.DEVNULL)
 for _ in range(50):
  try:urllib.request.urlopen(env['THUIS_PREVIEW_URL'],timeout=1).close();break
  except OSError:time.sleep(.1)
files=a.tests or ['i18n','store','navigation','usability','dutch-ui','setup','onboarding','browse','discovery','xtream','lineups','variants','live-tv','live-ux','home-cinema','preview-fade','intro-local','single-layout','visual-polish','title-logos','requests','combined-guide','continuous-guide','tuner-guide','native-handoff','desktop-ui','desktop-management']
out=ROOT/'test-results/browser';out.mkdir(parents=True,exist_ok=True);failed=[]
try:
 for name in files:
  try:
   entry={'desktop-ui':ROOT/'desktop/tests/ui.cjs','desktop-management':ROOT/'desktop/tests/manage-ui.cjs'}.get(name,ROOT/'tests'/f'{name}.test.cjs')
   r=subprocess.run([node,str(entry)],cwd=ROOT,env=env,capture_output=True,text=True,timeout=180)
   output=r.stdout+r.stderr;code=r.returncode
  except subprocess.TimeoutExpired as e:output=str(e);code=124
  (out/f'{name}.log').write_text(output)
  print(f'{name}: '+('PASS' if code==0 else 'FAIL'),flush=True)
  if code:failed.append(name);print(output[-2500:],flush=True)
finally:
 if server:server.terminate();server.wait(timeout=10)
print(f'{len(files)-len(failed)}/{len(files)} browser suites passed.')
sys.exit(bool(failed))
