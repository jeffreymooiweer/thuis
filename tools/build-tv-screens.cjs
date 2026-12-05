'use strict';
// Modern and legacy WebViews open the same screens, style sheets and data. Only the script syntax differs.
const {transformSync} = require('../desktop/node_modules/esbuild');
const fs = require('node:fs');
const path = require('node:path');
const assets = path.resolve(__dirname, '../app/src/main/assets');
const output = path.resolve(process.argv[2]);
const dest = path.join(output, 'legacy');
fs.mkdirSync(path.join(dest, 'i18n'), {recursive:true});
// Both Android and the web preview use the same menu order, copy and language names.
const {settingsMenu: rows} = require(path.join(assets,'config.js'));
const languages = require(path.join(assets,'i18n/languages.json'));
const names = Object.fromEntries(languages.map(({code,name}) => [code,name]));
fs.writeFileSync(path.join(output,'settings-menu.json'),JSON.stringify({rows,names}));
const support = fs.readFileSync(path.join(__dirname, 'legacy-webview.js'),'utf8');
const modules = fs.readdirSync(assets).filter(file => file.endsWith('.js'));
for (const name of [...modules, 'i18n/bootstrap.js','i18n/runtime.js','i18n/languages.js']) {
  const script = fs.readFileSync(path.join(assets,name),'utf8');
  const compiled = transformSync((name === 'i18n/languages.js' ? support+'\n' : '')+script,{
    target:'chrome66',minifySyntax:false,legalComments:'inline',charset:'utf8'
  });
  fs.writeFileSync(path.join(dest,name),compiled.code);
}
