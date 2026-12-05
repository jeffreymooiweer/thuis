#!/usr/bin/env python3
"""Local browser preview of the exact assets embedded in the Android app."""
from functools import partial
from http.server import ThreadingHTTPServer,SimpleHTTPRequestHandler
from pathlib import Path
import argparse
from tools.startup_audio import sound_path
p=argparse.ArgumentParser();p.add_argument('--port',type=int,default=8765);p.add_argument('--host',default='127.0.0.1');args=p.parse_args()
assets=Path(__file__).resolve().parent/'app/src/main/assets'
class QuietHandler(SimpleHTTPRequestHandler):
    def translate_path(self,path):
        name=path.split('?',1)[0]
        if name in ['/audio/startup.wav','/audio/startup_dot.wav']:
            return str(sound_path(name.rsplit('/',1)[-1]))
        return super().translate_path(path)
    def log_message(self,format,*args):pass
    def end_headers(self):
        self.send_header('Cache-Control','no-store')
        super().end_headers()
server=ThreadingHTTPServer((args.host,args.port),partial(QuietHandler,directory=str(assets)))
print(f'Thuis preview: http://{args.host}:{args.port}',flush=True)
server.serve_forever()
