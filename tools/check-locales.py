#!/usr/bin/env python3
"""Check offline catalogue structure, placeholders, and authored JS coverage."""
import ast,json,re,sys
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
def read(p):return json.loads(p.read_text())
def slots(v):return sorted(re.findall(r'\{\d+\}|%\d+\$[sd]|\$\d+',v))
def main():
 errors=[];source=read(ROOT/'i18n/messages.json');languages=read(ROOT/'i18n/languages.json');codes=[x['code'] for x in languages]
 if len(codes)!=len(set(codes)):errors.append('Duplicate language codes')
 packs={}
 for language in languages:
  code=language['code'];p=ROOT/'app/src/main/assets/i18n'/(code+'.json');pack=read(p);packs[code]=pack
  if pack!=read(ROOT/'desktop/src/ui/i18n'/(code+'.json')):errors.append(code+': TV and desktop differ')
  for key,value in pack.items():
   for item in value.values() if isinstance(value,dict) else [value]:
    if not isinstance(item,str) or not item.strip():errors.append(code+': empty '+key);continue
    if slots(item)!=slots(key):errors.append(code+': placeholders '+key)
    if re.search(r'<unk>|\u2047|87[0-9]{4}|\{appName\}',item):errors.append(code+': unreplaced translation token '+key)
    if 'Thuis' in key and code!='nl' and 'Thuis' in item:errors.append(code+': untranslated app name '+key)
  name=language['intro'];name=name[:1].upper()+name[1:]
  if pack.get('Thuis')!=name:errors.append(code+': app name and intro differ')
  if not language['intro'] or language['dir'] not in ['ltr','rtl']:errors.append(code+': invalid intro metadata')
  if code not in (ROOT/'app/src/main/java/nl/thuis/launcher/LauncherConfig.java').read_text():errors.append(code+': Android choice missing')
 # This codebase uses literal gettext keys; dynamic provider values must not become keys.
 files=list((ROOT/'app/src/main/assets').glob('*.js'))+list((ROOT/'desktop/src/ui').glob('*.js'))+list((ROOT/'desktop/src').glob('*.cjs'))
 literal=re.compile(r'''\btr\(\s*((?:"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'))''')
 for path in files:
  for match in literal.finditer(path.read_text()):
   try:key=ast.literal_eval(match[1])
   except (ValueError,SyntaxError):continue
   if key not in source:errors.append(str(path.relative_to(ROOT))+': unregistered '+key)
 if any(set(pack)!=set(packs['en']) for pack in packs.values()):errors.append('Catalogue key sets differ')
 for text in errors:print(text)
 if errors:return 1
 print(str(len(languages))+' languages: identical TV/desktop keys, valid placeholders, authored JS coverage and intro metadata.')
 return 0
if __name__=='__main__':sys.exit(main())
