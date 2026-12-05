'use strict';
// Exercise actual settings, saves, remote navigation and delayed native acknowledgements.
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path');
const {chromium}=require('../desktop/node_modules/playwright'),nav=require('./settings-navigation.cjs');
const out=path.resolve('test-results/toggle-switches');fs.mkdirSync(out,{recursive:true});
const url=process.env.THUIS_PREVIEW_URL||'http://127.0.0.1:8767';
(async()=>{const browser=await chromium.launch({headless:true,executablePath:process.env.THUIS_CHROMIUM||undefined,args:['--no-sandbox']}),errors=[],checks=[];
try{
 async function inspect(p){
  const controls=await p.locator('#modal [role="switch"]').evaluateAll(ns=>ns.map(n=>({label:n.firstElementChild.textContent,state:n.getAttribute('aria-checked'),track:!!n.querySelector('.switch-track[aria-hidden="true"]'),thumb:!!n.querySelector('.switch-thumb'),text:!!n.querySelector('.setting-value')})));
  assert(controls.length);assert(controls.every(c=>c.label&&['true','false'].includes(c.state)&&c.track&&c.thumb&&!c.text));return controls;
 }
 for(const [locale,width,height]of [['nl-NL',1920,1080],['en-GB',1280,720],['ar',1920,1080]]){
  const p=await browser.newPage({locale,viewport:{width,height},reducedMotion:'no-preference'});p.on('pageerror',e=>errors.push(e.message));await p.goto(url);await p.waitForFunction(()=>window.__thuis);
  await nav.root(p);await nav.click(p,'homeLayout');await inspect(p);
  const hero=p.locator('[data-action="heroEnabled"]');await hero.focus();await p.keyboard.down('Enter');for(let i=0;i<4;i++)await p.keyboard.down('Enter');await p.keyboard.up('Enter');
  assert.equal(await hero.getAttribute('aria-checked'),'false');assert.equal(await p.evaluate(()=>__thuis.setup.layout().slider.enabled),false,'Held OK changes a boolean once even if the sheet is rebuilt');
  assert.equal(await p.locator(':focus').getAttribute('data-action'),'heroEnabled');await p.keyboard.press('Enter');assert.equal(await hero.getAttribute('aria-checked'),'true');
  await nav.click(p,'homeRowsSettings');await inspect(p);const recent=p.locator('[data-action="rows:toggle"][data-id="recent"]');await recent.click();assert.equal(await recent.getAttribute('aria-checked'),'false');assert(await p.locator('#recentShelf').isHidden());
  const grip=p.locator('[data-action="rows:grab"][data-id="recent"]');await grip.focus();await p.keyboard.press('Enter');assert(await recent.isDisabled());await p.keyboard.press('ArrowUp');await p.keyboard.press('Escape');assert.equal(await recent.getAttribute('aria-checked'),'false','Moving and cancelling never changes a switch');assert(!await recent.isDisabled());
  const track=p.locator('[data-action="rows:toggle"][data-id="apps"] .switch-track'),thumb=track.locator('.switch-thumb');
  const rect=await track.boundingBox(),dot=await thumb.boundingBox();assert(locale==='ar'?dot.x<rect.x+rect.width/2:dot.x>rect.x+rect.width/2-2,'On thumb follows text direction');
  const columns=await p.locator('.home-row-setting .switch-track').evaluateAll(ns=>ns.map(n=>n.getBoundingClientRect().x));assert(Math.max(...columns)-Math.min(...columns)<1,'All row switches align in the same column, including RTL');
  await recent.focus();await p.waitForTimeout(260);await p.screenshot({path:path.join(out,'rows-'+locale+'.png')});
  await nav.root(p);await nav.click(p,'displaySettings');await inspect(p);await p.locator('[data-action="startupSound"]').click();await p.waitForTimeout(40);
  assert(await p.locator('[data-action="startupSound"] .switch-thumb').evaluate(n=>n.getAnimations().length>0),'Confirmed change animates across a rebuilt sheet');
  await p.waitForTimeout(260);assert.equal(await p.locator('[data-action="startupSound"]').getAttribute('aria-checked'),'false');
  await p.locator('[data-action="memorySaving"]').click();assert(await p.locator('[data-action="animations"]').isDisabled());assert.equal(await p.locator('[data-action="animations"]').getAttribute('aria-checked'),'false');
  assert(await p.locator('.switch-thumb').evaluateAll(ns=>ns.every(n=>getComputedStyle(n).transitionDuration==='0s'&&n.getAnimations().length===0)),'Memory saving stops switch animations');
  await p.screenshot({path:path.join(out,'disabled-'+locale+'.png')});
  await p.locator('[data-action="memorySaving"]').click();await p.emulateMedia({reducedMotion:'reduce'});await p.locator('[data-action="startupSound"]').click();await p.waitForTimeout(30);
  assert(await p.locator('.switch-thumb').evaluateAll(ns=>ns.every(n=>getComputedStyle(n).transitionDuration==='0s'&&n.getAnimations().length===0)),'Reduced-motion preference stops switch animations');
  await p.reload();await p.waitForFunction(()=>window.__thuis);assert.equal(await p.evaluate(()=>__thuis.setup.layout().rows.recent),false,'State survives reload');
  for(const route of ['heroSettings','visibleApps','preserveSettings','protectedApps','dreamOptions','privacyFilter']){await nav.root(p);await nav.click(p,route);await inspect(p);}
  checks.push(locale+': row/app/library preferences, keyboard holds, reorder compatibility, focus, persisted state, animated confirmation, disabled and reduced-motion switches');await p.close();
 }
 const p=await browser.newPage({locale:'nl-NL',viewport:{width:1920,height:1080},reducedMotion:'reduce'});p.on('pageerror',e=>errors.push(e.message));
 await p.addInitScript(()=>{window.calls=[];window.ThuisAndroid={request:(action,raw)=>calls.push({action,...JSON.parse(raw)})};});await p.goto(url);await p.waitForFunction(()=>window.__thuis);
 await p.evaluate(()=>{onNativeEvent('apps',{apps:[],preferences:{config:{version:2,wizard:{status:'done'}}}});onNativeEvent('filter',{status:'off',logging:false,mode:'basic'});});
 await nav.root(p);await nav.click(p,'privacyFilter');await p.locator('[data-action="filterToggle"]').click();
 assert(await p.evaluate(()=>calls.some(c=>c.action==='startFilter')));assert.equal(await p.locator('[data-action="filterToggle"]').getAttribute('aria-checked'),'false','Permission request alone must not claim the filter is active');
 await p.evaluate(()=>onNativeEvent('filter',{status:'off',mode:'basic',logging:false,message:'Permission declined'}));assert.equal(await p.locator('[data-action="filterToggle"]').getAttribute('aria-checked'),'false');
 await p.evaluate(()=>onNativeEvent('filter',{status:'active',mode:'basic',logging:false}));await p.waitForTimeout(40);assert.equal(await p.locator('[data-action="filterToggle"]').getAttribute('aria-checked'),'true');
 await p.locator('[data-action="filterToggle"]').click();assert(await p.evaluate(()=>calls.some(c=>c.action==='stopFilter')));assert.equal(await p.locator('[data-action="filterToggle"]').getAttribute('aria-checked'),'true','Stop waits for native confirmation too');
 await p.evaluate(()=>onNativeEvent('filter',{status:'off',mode:'basic',logging:false}));await p.waitForTimeout(40);assert.equal(await p.locator('[data-action="filterToggle"]').getAttribute('aria-checked'),'false');
 await p.evaluate(()=>__thuis.homeTv.homeSettings());await inspect(p);await p.locator('[data-action="tvhome:toggle"][data-key="homePrefetch"]').click();assert.equal(await p.evaluate(()=>__thuis.setup.config.liveTv.homePrefetch),false);await p.screenshot({path:path.join(out,'live-settings-nl.png')});
 await p.evaluate(()=>__thuis.homeTv.handle('tvhome:recordSettings',{dataset:{}}));await inspect(p);const standby=p.locator('[data-action="tvhome:standby"]');await standby.click();
 assert.equal(await standby.getAttribute('aria-checked'),'false','No optimistic standby enable');assert(await p.evaluate(()=>calls.some(c=>c.action==='recordings'&&c.op==='standby'&&c.enabled===true)));
 checks.push('Native privacy/standby switches wait for actual confirmation; Home TV switch saves typed configuration');
 assert.deepEqual(errors,[]);fs.writeFileSync(path.join(out,'results.json'),JSON.stringify({checks,errors},null,2));console.log(checks.length+' switch journeys passed');
}finally{await browser.close();}})().catch(e=>{console.error(e);process.exit(1)});
