'use strict';
// Modern and legacy WebViews open the same screens, style sheets and data. Only the script syntax differs.
const {transformSync} = require('../desktop/node_modules/esbuild');
const fs = require('node:fs');
const path = require('node:path');
const assets = path.resolve(__dirname, '../app/src/main/assets');
const dest = path.resolve(process.argv[2], 'legacy');
fs.mkdirSync(path.join(dest, 'i18n'), {recursive:true});
const support = fs.readFileSync(path.join(__dirname, 'legacy-webview.js'),'utf8');
const modules = fs.readdirSync(assets).filter(file => file.endsWith('.js'));
for (const name of [...modules, 'i18n/bootstrap.js','i18n/runtime.js','i18n/languages.js']) {
  const script = fs.readFileSync(path.join(assets,name),'utf8');
  const compiled = transformSync((name === 'i18n/languages.js' ? support+'\n' : '')+script,{
    target:'chrome66',minifySyntax:false,legalComments:'inline',charset:'utf8'
  });
  fs.writeFileSync(path.join(dest,name),compiled.code);
}
