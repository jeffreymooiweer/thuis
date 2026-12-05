'use strict';
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path');
const {chromium}=require(process.env.THUIS_PLAYWRIGHT||'../desktop/node_modules/playwright');
const out=path.resolve(__dirname,'../test-results/title-logos');fs.mkdirSync(out,{recursive:true});
const url=process.env.THUIS_PREVIEW_URL||'http://127.0.0.1:8765';
(async()=>{
 const browser=await chromium.launch({headless:true,executablePath:process.env.THUIS_CHROMIUM||undefined,args:['--no-sandbox']});
 const checks=[],errors=[];
 try{
  for(const [width,height] of [[960,540],[1280,720],[1920,1080],[3840,2160]]){
   const page=await browser.newPage({locale:'nl-NL',viewport:{width,height},reducedMotion:'reduce'});page.on('pageerror',e=>errors.push(e.message));
   await page.goto(url);await page.waitForFunction(()=>window.__thuis);await page.waitForFunction(()=>!!window.__thuis?.state.hero.length);
   const icons=await page.locator('#appRow').innerHTML();
   // Procedural transparent fixtures exercise wide, square and tall server artwork.
   const fixtures=await page.evaluate(()=>Object.fromEntries([[1200,300,'wide'],[500,500,'square'],[350,800,'tall']].map(([w,h,name])=>{
    const c=document.createElement('canvas');c.width=w;c.height=h;const x=c.getContext('2d');x.fillStyle='#ffd600';x.font=`900 ${Math.min(w/4,h/2)}px sans-serif`;x.fillText('TITEL',w*.04,h*.49);x.fillStyle='white';x.font=`700 ${Math.min(w/7,h/3)}px sans-serif`;x.fillText('LOGO',w*.04,h*.85);return[name,c.toDataURL('image/png').split(',')[1]];
   })));
   let releaseSlow,slowStarted=false,missingReady=false,missingCalls=0;
   await page.route('**/art/title-*.png',async route=>{
    const name=route.request().url().split('title-')[1].split('.')[0];
    if(name==='missing'){missingCalls++;if(!missingReady){await route.fulfill({status:404,body:''});return;}}
    if(name==='slow'){slowStarted=true;await new Promise(resolve=>releaseSlow=resolve);}
    await route.fulfill({contentType:'image/png',body:Buffer.from(fixtures[name]||fixtures.wide,'base64')}).catch(()=>{});
   });
   const set=async(logo,title='Voorbeeldfilm')=>page.evaluate(({logo,title})=>{
    const s=__thuis.state;s.rotate=false;s.slide=0;s.recent=[{...s.recent[0],id:'logo-fixture',title,titleLogo:logo}];s.continuing=[];__thuis.renderAll();
   },{logo,title});
   const ready=()=>page.waitForFunction(()=>document.getElementById('heroTitle').classList.contains('title-logo-ready'));
   for(const shape of ['wide','square','tall']){
    await set('/art/title-'+shape+'.png');await ready();
    assert.equal(await page.getByRole('heading',{name:'Voorbeeldfilm',exact:true}).count(),1,'Logo heading retains accessible title');
    const box=await page.locator('#heroTitle .title-logo').boundingBox(),meta=await page.locator('#heroMeta').boundingBox(),actions=await page.locator('.hero-actions').boundingBox(),rows=await page.locator('#homeRows').boundingBox();
    assert(box.y+box.height<=meta.y+1,'Logo fits above metadata');assert(actions.y+actions.height<rows.y+1,'Buttons never overlap shelves');
    assert.equal(await page.locator('#heroTitle .title-logo').evaluate(n=>getComputedStyle(n).objectFit),'contain');
    assert.equal(await page.locator('#appRow').innerHTML(),icons,'App icons stay original');
   }
   await set('/art/title-wide.png');await ready();await page.screenshot({path:path.join(out,'home-logo-'+height+'p.png')});
   await page.locator('#heroDetails').click();await page.waitForFunction(()=>document.getElementById('modalTitle')?.classList.contains('title-logo-ready'));
   assert.equal(await page.locator(':focus').getAttribute('data-action'),'openMedia');
   await page.screenshot({path:path.join(out,'detail-logo-'+height+'p.png')});await page.keyboard.press('Escape');
   assert.equal(await page.locator(':focus').getAttribute('id'),'heroDetails','Detail returns focus normally');
   await set('/art/title-missing.png','Titel zonder logo');await page.waitForFunction(()=>!document.getElementById('heroTitle').querySelector('img'));
   assert.equal(await page.locator('#heroTitle').innerText(),'Titel zonder logo');
   await set('/art/title-missing.png','Een bijzonder lange filmtitel die ook zonder titellogo volledig bruikbaar moet blijven');await page.waitForFunction(()=>!document.getElementById('heroTitle').querySelector('img'));
   assert(await page.locator('#heroTitle').evaluate(n=>n.classList.contains('compact')),'Long fallback titles retain compact layout');
   const fallbackActions=await page.locator('.hero-actions').boundingBox(),fallbackRows=await page.locator('#homeRows').boundingBox();assert(fallbackActions.y+fallbackActions.height<fallbackRows.y+1,'Long fallback stays above shelves');
   const previousCalls=missingCalls;await page.evaluate(()=>__thuis.renderAll());assert.equal(missingCalls,previousCalls,'No repeated missing-image request on every redraw');
   missingReady=true;await page.evaluate(()=>{const now=Date.now;Date.now=()=>now()+301000;__thuis.renderAll();});await ready();assert(missingCalls>previousCalls,'A formerly offline logo can recover on refresh, even with a single slide');
   await set('','Gewone teksttitel');assert.equal(await page.locator('#heroTitle').innerText(),'Gewone teksttitel');
   for(const bad of ['https://elsewhere.invalid/logo.png','javascript:alert(1)','https://user:secret@thuis.local/plex-art/'+ 'a'.repeat(64),'/art/title-wide.png?token=secret']){
    await set(bad,'Tekst blijft beschikbaar');assert.equal(await page.locator('#heroTitle img').count(),0,'Reject foreign or credential-bearing image URL');
   }
   await set('/art/title-slow.png','Oude titel');
   for(let i=0;i<30&&!slowStarted;i++)await page.waitForTimeout(10);
   assert(slowStarted);assert.equal(await page.locator('#heroTitle').innerText(),'Oude titel','Title visible while loading');
   await set('/art/title-square.png','Nieuwe titel');await ready();releaseSlow();await page.waitForTimeout(80);
   assert.equal(await page.locator('#heroTitle').textContent(),'Nieuwe titel');assert((await page.locator('#heroTitle img').getAttribute('src')).endsWith('title-square.png'),'Late image cannot replace the next slide');
   // Disabling the slider clears pending title artwork and keeps the app row usable.
   await page.evaluate(()=>{__thuis.state.recent=[];__thuis.state.continuing=[];__thuis.renderAll();});
   assert(await page.locator('.hero').isHidden());assert.equal(await page.locator('#heroTitle img').count(),0);assert(await page.locator('#appRow').isVisible());
   checks.push(height+'p: wide/square/tall artwork, accessible titles, shelves, unchanged icons, details/focus, missing/slow/invalid images, slider off');await page.close();
  }
  assert.deepEqual(errors,[]);fs.writeFileSync(path.join(out,'ui-results.json'),JSON.stringify({passed:checks.length,checks,errors},null,2));console.log(checks.length+' title-logo UI scenarios passed.');
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exit(1);});
