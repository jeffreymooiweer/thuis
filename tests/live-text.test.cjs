'use strict';
const test=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm'),path=require('node:path');
const assets=path.resolve(__dirname,'../app/src/main/assets');
const language=require(path.join(assets,'i18n/runtime.js'));
language.register('nl',require(path.join(assets,'i18n/nl.json')));
language.configure('nl',['nl-NL']);
const context={window:{},Intl,ThuisI18n:language};
vm.runInNewContext(fs.readFileSync(path.join(assets,'live-tv-text.js'),'utf8'),context);
const T=context.window.ThuisLiveText;
test('Browser and native player agree on live TV messages and the tuner action',()=>{
  const {'Open TV app':openTvApp,...messages}=JSON.parse(fs.readFileSync(path.join(assets,'live-messages-nl.json'),'utf8'));
  assert.equal(language.t('Open TV app'),openTvApp);
  assert(Object.keys(messages).length>50);
  for(const [source,dutch] of Object.entries(messages))assert.equal(T.message(source),dutch,source);
});
test('Only application status fields are translated; EPG and names stay intact',()=>{const data={error:'Source unreachable',title:'News in English',programs:[{title:'The Late Show',summary:'Provider description'}],sources:[{name:'My IPTV'}]};const result=T.response(data);assert.notEqual(result.error,data.error);assert.equal(result.title,data.title);assert.equal(result.programs,data.programs);assert.equal(result.sources,data.sources);assert.equal(data.error,'Source unreachable');});
test('Unknown failures never echo raw addresses, credentials or API replies',()=>{assert.equal(T.message('https://user:password@provider.invalid/?token=secret'),'Dit is niet gelukt. Controleer de bron en je verbinding en probeer het opnieuw.');assert.equal(T.message('The TV source returned HTTP 503.'),'De tv-bron geeft fout 503. Probeer het opnieuw.');assert.equal(T.country('GB'),'Verenigd Koninkrijk');assert.equal(T.profile('Default · Main networks'),'Standaard · Hoofdzenders');});
