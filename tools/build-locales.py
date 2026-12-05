#!/usr/bin/env python3
"""Build deterministic offline language assets from reviewed/draft source catalogues."""
import json,re,shutil,html
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
SOURCE=ROOT/'i18n'
def expand_app_name(value,language):
 # Only authored catalogue templates contain this token. Interpolated media data
 # is added later by the runtime and is never searched or rewritten.
 name=language['intro'];name=name[:1].upper()+name[1:]
 if isinstance(value,dict):return {key:expand_app_name(text,language) for key,text in value.items()}
 return value.replace('{appName}',name)
def build():
 languages=json.loads((SOURCE/'languages.json').read_text());source=json.loads((SOURCE/'messages.json').read_text());base=json.loads((SOURCE/'locales/en.json').read_text());report={}
 source={k:v for k,v in source.items() if k not in ['ServerName','De (aanvraagdienst|catalogus) gaf HTTP-fout [1-5][0-9]{2}']}
 folders=[ROOT/'app/src/main/assets/i18n',ROOT/'desktop/src/ui/i18n']
 for folder in folders:
  folder.mkdir(parents=True,exist_ok=True)
  (folder/'languages.json').write_text(json.dumps(languages,ensure_ascii=False,separators=(',',':'))+'\n')
  (folder/'languages.js').write_text('globalThis.ThuisLanguages='+json.dumps(languages,ensure_ascii=False,separators=(',',':'))+';\n')
  for filename in ['runtime.js','bootstrap.js']:shutil.copyfile(SOURCE/filename,folder/filename)
 for lang in languages:
  code=lang['code'];path=SOURCE/'locales'/(code+'.json');pack=json.loads(path.read_text()) if path.exists() else {}
  override=SOURCE/'overrides'/(code+'.json')
  if override.exists():pack.update(json.loads(override.read_text()))
  missing=[];invalid=[];result={}
  for key,entry in source.items():
   value=pack.get(key)
   if value is None:missing.append(key);value=key if code=='nl' and entry['language']=='nl' else base.get(key,key)
   def slots(v):return sorted(re.findall(r'\{\d+\}|%\d+\$[sd]|\$\d+',v))
   variants=value.values() if isinstance(value,dict) else [value]
   if any(not isinstance(v,str) or slots(v)!=slots(key) or v.count('{appName}')!=key.count('Thuis') for v in variants):invalid.append(key);value=base.get(key,key)
   result[key]=expand_app_name(value,lang)
  fallbacks=json.loads((SOURCE/'fallbacks.json').read_text()).get(code,[]) if (SOURCE/'fallbacks.json').exists() else []
  explicit=set(json.loads(override.read_text())) if override.exists() else set()
  report[code]={'messages':len(result),'missing':missing,'invalid':invalid,'englishFallbacks':[k for k in fallbacks if k in source and k not in explicit]}
  compact=json.dumps(result,ensure_ascii=False,separators=(',',':'))
  for folder in folders:
   (folder/(code+'.json')).write_text(compact+'\n')
   (folder/(code+'.js')).write_text('ThuisI18n.register('+json.dumps(code)+','+compact+');\n')
  # Android resource identifiers remain unchanged; format arguments are validated above.
  import xml.etree.ElementTree as ET
  originals=ET.fromstring((SOURCE/'android-strings.xml').read_text())
  suffix='' if code=='en' else '-b+'+code.replace('-','+')
  dest=ROOT/'app/src/main/res'/('values'+suffix);dest.mkdir(exist_ok=True)
  lines=['<?xml version="1.0" encoding="utf-8"?>','<resources>']
  for node in originals:
   text=''.join(node.itertext()).strip('"');value=result.get(text,base.get(text,text));value=value if isinstance(value,str) else value.get('other',text)
   escaped=html.escape(value,quote=False).replace('\\','\\\\').replace("'","\\'").replace('"','\\"').replace('\n','\\n')
   # Quoted Android values preserve intentional leading/trailing spaces.
   lines.append('    <string name="'+node.attrib['name']+'">"'+escaped+'"</string>')
  (dest/'strings.xml').write_text('\n'.join(lines+['</resources>'])+'\n')
 (ROOT/'test-results/i18n/catalogue-report.json').parent.mkdir(parents=True,exist_ok=True)
 (ROOT/'test-results/i18n/catalogue-report.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
 print('Built',len(languages),'offline language packs;',sum(len(v['missing']) for v in report.values()),'missing entries;',sum(len(v['invalid']) for v in report.values()),'invalid placeholders;',sum(len(v['englishFallbacks']) for v in report.values()),'documented English fallbacks')
if __name__=='__main__':build()
