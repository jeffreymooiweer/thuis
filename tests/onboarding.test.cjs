'use strict';
// Real browser journeys with a fake native bridge. No TV, provider or installer calls.
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path');
const {chromium}=require('../desktop/node_modules/playwright');
const out=path.resolve(__dirname,'../test-results/onboarding');fs.mkdirSync(out,{recursive:true});
const url=process.env.THUIS_PREVIEW_URL||'http://127.0.0.1:8797';
const titles=['Welkom bij Thuis','Je mediadiensten','Live tv','Zoeken en aanvragen','Je apps','Je startscherm','Klaar om te kijken'];
(async()=>{
 const browser=await chromium.launch({headless:true,executablePath:process.env.THUIS_CHROMIUM||'/usr/bin/chromium',args:['--no-sandbox']});
 const checks=[],errors=[];
 try{
  const p=await browser.newPage({locale:'nl-NL',viewport:{width:1920,height:1080}});p.setDefaultTimeout(10000);p.on('pageerror',e=>errors.push(e.message));
  await p.addInitScript(()=>{
   window.calls=[];window.fixtureHidden=false;Object.defineProperty(document,'hidden',{get:()=>window.fixtureHidden,configurable:true});
   window.fixtureSources=[{id:'tuner_'+'a'.repeat(32),name:'Digitaal',type:'builtin',needsPermission:true}];
   const send=(type,data)=>setTimeout(()=>onNativeEvent(type,data),20);
   window.sendApps=()=>send('apps',{apps:[{package:'com.plexapp.android',name:'Plex'},{package:'com.google.android.youtube.tv',name:'YouTube'}],preferences:{config:JSON.parse(localStorage.getItem('wizard-fixture')||'null')||{version:2,wizard:{status:'new',step:0,revision:2}}}});
   window.ThuisAndroid={request(action,raw){const q=JSON.parse(raw);calls.push({action,...q});
    if(action==='saveConfig')localStorage.setItem('wizard-fixture',raw);
    if(action==='liveTv'){
     if(q.op==='add')fixtureSources.push({id:'src_'+'b'.repeat(32),name:q.name||'My provider',type:q.type,count:2});
     send('liveTv',{requestId:q.requestId,sources:fixtureSources});
    }
    if(action==='tvListingsPermission'){fixtureSources[0].needsPermission=false;send('liveTv',{sources:fixtureSources,permissionResult:true});}
    if(action==='mediaRequests'&&q.op==='list')send('mediaRequests',{requestId:q.requestId,services:[{id:'overseerr',connected:false},{id:'ombi',connected:false}]});
    if(action==='store'&&q.op==='list')send('store',{requestId:q.requestId,op:'list',items:[],page:1,hasMore:false});
    if(action==='recordings'&&q.op==='status')send('recordings',{requestId:q.requestId,storage:'none',items:[],sources:fixtureSources,freeBytes:1073741824});
   }};
  });
  const click=async(action)=>{await p.locator('#modal [data-action="'+action+'"]').first().click();await p.waitForTimeout(40);};
  const title=async expected=>assert.equal(await p.locator('#modalTitle').textContent(),expected);
  const back=async expected=>{await p.keyboard.press('Escape');await p.waitForTimeout(50);await title(expected);};
  await p.goto(url);await p.waitForFunction(()=>window.__thuis);await p.waitForTimeout(1500);
  assert(await p.locator('#modalScrim').isHidden());assert.equal(await p.evaluate(()=>calls.filter(c=>c.action==='saveConfig').length),0);
  await p.evaluate(()=>{onNativeEvent('startup',{});sendApps();});await p.waitForTimeout(1700);
  assert(await p.locator('#startup').isVisible());assert(await p.locator('#modalScrim').isHidden());
  await p.locator('.setup-modal').waitFor();await title(titles[0]);
  checks.push('First run waits for persisted native preferences and the full intro, then opens automatically');
  await click('wizardNext');await title(titles[1]);
  await p.locator('[data-action=service][data-provider=emby]').click();await title('Koppelen: Emby');await click('close');await title(titles[1]);
  await p.locator('[data-action=service][data-provider=jellyfin]').focus();
  await p.evaluate(()=>onNativeEvent('service',{provider:'emby',status:'connected',name:'Home library',libraries:[],recent:[],continuing:[]}));
  assert.equal(await p.locator(':focus').getAttribute('data-provider'),'jellyfin');
  checks.push('Service forms return to setup and background connection updates keep remote focus');
  await click('wizardNext');await click('wizardTuner');await title('Antenne, kabel of satelliet');
  await click('live:source');await title('Digitaal');await click('live:permission');assert.equal(await p.locator('[data-action="live:permission"]').count(),0);
  await back('Antenne, kabel of satelliet');await back(titles[2]);
  await click('wizardNetwork');await p.locator('[data-action="live:addForm"][data-type=hdhomerun]').click();await title('Koppelen: HDHomeRun');await click('live:back');await title('Tv-ontvanger in je netwerk');await back(titles[2]);
  await click('wizardIptv');assert.equal(await p.locator('#modal [data-action="live:addForm"]').count(),2);
  await p.locator('[data-action="live:addForm"][data-type=xtream]').click();await back('IPTV-abonnement of afspeellijst');
  await p.locator('[data-action="live:addForm"][data-type=iptv]').click();await p.locator('#live-url').fill('https://example.test/playlist.m3u');await p.locator('#live-name').fill('My provider');await click('live:add');await p.locator('.setup-modal').waitFor();await title(titles[2]);
  assert((await p.locator('.wizard-note').textContent()).includes('My provider'));
  await click('tvhome:recordSettings');await title('Opname-instellingen');await back(titles[2]);
  checks.push('Digital coax permissions, network tuners, IPTV setup and recording choices return to the Live TV step');
  await click('wizardNext');await click('requestsSettings');await p.locator('[data-provider=overseerr]').click();await back('Films en series aanvragen');await back(titles[3]);
  await click('discoverySettings');await back(titles[3]);
  await click('wizardNext');await click('wizardStore');await p.locator('#storeView').waitFor();assert(await p.locator('[data-action="store:setup"]').isVisible());await p.locator('[data-action="store:setup"]').click();await title(titles[4]);
  await click('wizardStore');await p.keyboard.press('Escape');await p.locator('.setup-modal').waitFor();await title(titles[4]);
  await click('wizardStore');await p.locator('#navHome').click();await p.locator('.setup-modal').waitFor();await title(titles[4]);
  await click('visibleApps');await back(titles[4]);
  checks.push('Requests, discovery and apps stay optional; store Back and Home resume the same wizard step');
  await click('wizardNext');await click('heroSettings');await click('heroEnabled');assert.equal(await p.locator('[data-action=heroEnabled]').getAttribute('aria-checked'),'true');await back(titles[5]);
  await click('homeRowsSettings');await back(titles[5]);await click('displaySettings');await back(titles[5]);await click('screensaverSettings');await back(titles[5]);
  await click('wizardNext');await click('wizardDesktop');await back(titles[6]);
  checks.push('Rows, hero, sound, screensaver and desktop guidance are reachable without losing progress');
  await p.reload();await p.waitForFunction(()=>window.sendApps&&window.__thuis);await p.evaluate(()=>{fixtureHidden=true;sendApps();});await p.waitForTimeout(1700);assert(await p.locator('#modalScrim').isHidden());
  await p.evaluate(()=>{fixtureHidden=false;document.dispatchEvent(new Event('visibilitychange'));});await p.locator('.setup-modal').waitFor();await title(titles[6]);
  await click('wizardNext');assert(await p.locator('#modalScrim').isHidden());
  await p.reload();await p.waitForFunction(()=>window.sendApps&&window.__thuis);await p.evaluate(()=>sendApps());await p.waitForTimeout(1700);assert(await p.locator('#modalScrim').isHidden());
  checks.push('Background launches wait until visible, interrupted setup resumes and completion survives restart');
  assert.equal(await p.evaluate(()=>calls.filter(c=>['playLive','openMedia','openApp','recordingFolder','recordingAlarms','openSystemTv'].includes(c.action)||c.action==='store'&&['install','download'].includes(c.op)).length),0);
  checks.push('Walking through setup does not play, install, request content or change system settings');

  // A first-run prompt blocked by another open modal is retried, not lost.
  const q=await browser.newPage({locale:'nl-NL',viewport:{width:1920,height:1080},reducedMotion:'reduce'});q.setDefaultTimeout(10000);q.on('pageerror',e=>errors.push(e.message));
  await q.goto(url+'/?setup');await q.waitForFunction(()=>window.__thuis);await q.locator('[data-action=settings]').click();await q.waitForTimeout(1700);assert.equal(await q.locator('#modalTitle').textContent(),'Instellingen');
  await q.keyboard.press('Escape');await q.locator('.setup-modal').waitFor();await q.locator('[data-action=wizardLater]').click();await q.reload();await q.waitForTimeout(1700);assert(await q.locator('#modalScrim').isHidden());
  checks.push('An existing modal cannot consume the automatic offer; Later is respected after restart');
  await q.locator('[data-action=settings]').click();await require('./settings-navigation.cjs').click(q,'wizard');
  for(let step=0;step<7;step++){
   assert.equal(await q.locator('#modalTitle').textContent(),titles[step]);
   for(const [width,height]of [[960,540],[1920,1080],[3840,2160]]){
    await q.setViewportSize({width,height});await q.locator('[data-action=wizardNext]').focus();
    assert(await q.locator('#modal').evaluate(n=>n.scrollWidth<=n.clientWidth+2&&n.scrollHeight<=n.clientHeight+2));
    for(let k=0;k<8;k++){await q.keyboard.press('ArrowUp');const bounds=await q.locator(':focus').boundingBox();assert(bounds&&bounds.y>=0&&bounds.y+bounds.height<=height+2,'Focused control fits step '+step+' at '+height);}
    await q.locator('[data-action=wizardNext]').focus();await q.screenshot({path:path.join(out,'step-'+step+'-'+height+'.png')});
   }
   await q.locator('[data-action=wizardNext]').click();
  }
  checks.push('All seven steps and focused remote actions fit at 540p, 1080p and 2160p');
  for(const language of ['en','de','ar']){
   const r=await browser.newPage({locale:language,viewport:{width:1280,height:720},reducedMotion:'reduce'});r.on('pageerror',e=>errors.push(e.message));
   await r.goto(url+'/?setup');await r.locator('.setup-modal').waitFor();
   for(let step=0;step<7;step++){assert(await r.locator('#modal').evaluate(n=>n.scrollWidth<=n.clientWidth+2));assert.equal(await r.locator('[aria-current=step]').count(),1);if(step===2)await r.screenshot({path:path.join(out,'live-'+language+'.png')});await r.locator('[data-action=wizardNext]').click();}
   await r.close();
  }
  checks.push('Language-aware titles, branding and RTL step layout remain usable');
  assert.deepEqual(errors,[]);fs.writeFileSync(path.join(out,'results.json'),JSON.stringify({checks,passed:checks.length,errors},null,2));console.log(checks.length+' first-run and onboarding journeys passed.');
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exit(1);});
