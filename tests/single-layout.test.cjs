'use strict';
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path');
const {chromium}=require(process.env.THUIS_PLAYWRIGHT||'../desktop/node_modules/playwright');
const out=path.resolve(__dirname,'../test-results/profile-removal');fs.mkdirSync(out,{recursive:true});
const url=process.env.THUIS_PREVIEW_URL||'http://127.0.0.1:8765';
(async()=>{
 const browser=await chromium.launch({headless:true,executablePath:process.env.THUIS_CHROMIUM||undefined,args:['--no-sandbox']});
 const checks=[],errors=[];
 try{
  const page=await browser.newPage({locale:'nl-NL',viewport:{width:1920,height:1080},reducedMotion:'reduce'});
  page.on('pageerror',e=>errors.push(e.message));
  const legacy={version:1,activeProfile:'second',profiles:[{id:'first',apps:['com.netflix.ninja']},{id:'second',name:'Old name',avatar:'O',color:'blue',apps:['com.google.android.youtube.tv','com.plexapp.android'],hiddenApps:['com.netflix.ninja'],recommendations:['com.example.app'],libraries:{plex:['9']},slider:{enabled:true,sources:['plex'],mode:'continue',rotate:false},rows:{recent:false,continue:true}}],wizard:{status:'done',step:6}};
  await page.addInitScript(value=>{if(!localStorage.getItem('thuis-config-v2')&&!localStorage.getItem('thuis-config-v1'))localStorage.setItem('thuis-config-v1',JSON.stringify(value));},legacy);
  await page.goto(url);await page.waitForFunction(()=>window.__thuis);
  const current=await page.evaluate(()=>__thuis.setup.config);
  assert.equal(current.version,2);assert.deepEqual(current.home.apps,legacy.profiles[1].apps);
  assert.deepEqual(current.home.hiddenApps,legacy.profiles[1].hiddenApps);assert.deepEqual(current.home.libraries,{plex:['9']});
  assert.equal(await page.locator('#appRow .app-tile').first().getAttribute('data-package'),'com.google.android.youtube.tv');
  assert.equal(await page.locator('#appRow [data-package="com.netflix.ninja"]').count(),0);
  assert.equal(await page.evaluate(()=>localStorage.getItem('thuis-config-v1')),null);
  assert.deepEqual(await page.evaluate(()=>JSON.parse(localStorage.getItem('thuis-config-v2'))),current);
  await page.reload();assert.deepEqual(await page.evaluate(()=>__thuis.setup.config),current);
  checks.push('An existing second profile migrates once, retains layout choices and removes the old stored identity');

  assert.equal(await page.locator('.avatar,[data-action="profiles"],[data-action="accountSettings"]').count(),0);
  await page.locator('#navHome').focus();await page.keyboard.press('ArrowUp');
  assert.equal(await page.locator(':focus').getAttribute('data-action'),'search');
  await page.keyboard.press('ArrowDown');assert.equal(await page.locator(':focus').getAttribute('id'),'navHome');
  await page.screenshot({path:path.join(out,'home.png')});
  await page.locator('.utilities [data-action="settings"]').click();
  assert(!/Google-accounts|Profielen|Thuis-profiel/.test(await page.locator('#modal').innerText()));
  assert.equal(await page.evaluate(()=>__thuis.setup.handle('profiles')),false);
  assert.equal(await page.evaluate(()=>__thuis.setup.handle('accountSettings')),false);
  await page.screenshot({path:path.join(out,'settings.png')});
  await page.locator('[data-action="screensaverSettings"]').click();
  assert((await page.locator('[data-action="systemScreensaver"]').first().innerText()).includes('Google Foto’s'));
  await page.keyboard.press('Escape');
  checks.push('Sidebar D-pad navigation, settings and the existing Google Photos screensaver remain reachable without account controls');

  const resumed=await browser.newPage({locale:'nl-NL',viewport:{width:1280,height:720},reducedMotion:'reduce'});
  resumed.on('pageerror',e=>errors.push(e.message));
  await resumed.addInitScript(()=>{if(!localStorage.getItem('thuis-config-v2'))localStorage.setItem('thuis-config-v1',JSON.stringify({version:1,profiles:[{id:'old'}],wizard:{status:'inProgress',step:6}}));});
  await resumed.goto(url);await resumed.waitForFunction(()=>window.__thuis);await resumed.locator('[data-action="wizardNext"]').waitFor();
  assert.equal(await resumed.locator('#modalTitle').innerText(),"Klaar om te kijken");
  assert((await resumed.locator('.wizard-kicker').textContent()).includes('Stap 7 van 7'));
  await resumed.reload();await resumed.locator('[data-action="wizardNext"]').waitFor();
  assert.equal(await resumed.locator('#modalTitle').innerText(),"Klaar om te kijken");
  await resumed.screenshot({path:path.join(out,'wizard-final-step.png')});
  await resumed.locator('[data-action="wizardNext"]').click();
  assert.equal(await resumed.evaluate(()=>__thuis.setup.config.wizard.status),'done');
  assert(await resumed.locator('#modalScrim').isHidden());
  checks.push('An interrupted legacy wizard resumes at the correct final step and can finish after another reload');
  assert.deepEqual(errors,[]);
  fs.writeFileSync(path.join(out,'ui-results.json'),JSON.stringify({checks,passed:checks.length,errors},null,2));
  console.log(checks.length+' single-layout migration/UI scenarios passed.');
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exit(1);});
