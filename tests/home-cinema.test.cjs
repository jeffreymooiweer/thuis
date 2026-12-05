'use strict';
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path');
const {chromium}=require('../desktop/node_modules/playwright');
const url=process.env.THUIS_PREVIEW_URL||'http://127.0.0.1:8767',out=path.resolve(__dirname,'../test-results/home-cinema');fs.mkdirSync(out,{recursive:true});
(async()=>{
 const browser=await chromium.launch({headless:true,executablePath:process.env.THUIS_CHROMIUM||'/usr/bin/chromium',args:['--no-sandbox']});const checks=[],errors=[];
 try{
  for(const [width,height] of [[960,540],[1280,720],[1920,1080],[3840,2160]]){
   const p=await browser.newPage({locale:'nl-NL',viewport:{width,height}});p.on('pageerror',e=>errors.push(e.message));await p.goto(url);await p.waitForFunction(()=>window.__thuis);await p.waitForTimeout(180);
   const apps=p.locator('#appRow .app-tile'),app=apps.nth(2);await app.focus();const pkg=await app.getAttribute('data-package');
   const top=(await p.locator('#appShelf').boundingBox()).y,before=(await p.locator('#continueShelf').boundingBox()).y;assert(before>top,'Apps above continue');
   await p.screenshot({path:path.join(out,'apps-'+height+'p.png')});await p.evaluate(()=>{
    document.querySelector('#appShelf').addEventListener('transitionrun',function capture(event){
      if(event.propertyName!=='opacity')return;
      this.removeEventListener('transitionrun',capture);
      const transitions=this.getAnimations();
      for(const effect of transitions){effect.pause();effect.currentTime=85;}
      window.appMidway={opacity:Number(getComputedStyle(this).opacity),top:this.getBoundingClientRect().top};
      for(const effect of transitions){effect.finish();}
    });
   });
   await p.keyboard.press('ArrowDown');await p.waitForFunction(()=>window.appMidway);
   const midway=await p.evaluate(()=>window.appMidway);
   assert(midway.opacity>0&&midway.opacity<1,'Apps fade, rather than vanish');assert(midway.top<top,'Apps move upward');
   await p.screenshot({path:path.join(out,'transition-'+height+'p.png')});await p.waitForTimeout(490);
   assert(await p.locator(':focus').evaluate(n=>!!n.closest('#continueRow')),'Focus enters continue');
   assert(Math.abs((await p.locator('#continueShelf').boundingBox()).y-top)<1.5,'Continue takes exact app slot without clipping its heading');
   assert.equal(await p.locator('#appShelf').evaluate(n=>getComputedStyle(n).opacity),'0');assert(await p.locator('#appShelf').evaluate(n=>n.inert),'Invisible apps cannot receive tab focus');
   const title=await p.locator(':focus .card-title').innerText();assert.equal(await p.locator('#heroTitle').textContent(),title,'Focused card owns hero');
   await p.screenshot({path:path.join(out,'continue-'+height+'p.png')});
   await p.keyboard.press('ArrowDown');await p.waitForTimeout(500);assert(await p.locator(':focus').evaluate(n=>!!n.closest('#recentRow')));const focus=await p.locator(':focus').boundingBox();assert(focus.y>=top-1&&focus.y+focus.height<=height,'Recent focused card fully visible');
   await p.keyboard.press('ArrowUp');await p.waitForTimeout(500);
   assert((await p.locator('#continueShelf .section-heading').boundingBox()).y>=top-1,'Returning from Recent also reveals the Continue heading');
   await p.keyboard.press('ArrowUp');await p.waitForTimeout(490);
   assert.equal(await p.locator(':focus').getAttribute('data-package'),pkg,'Return to the same app');await p.waitForFunction(()=>getComputedStyle(document.getElementById('appShelf')).opacity==='1');assert(!await p.locator('#appShelf').evaluate(n=>n.inert));assert(!await p.locator('#screen').evaluate(n=>n.classList.contains('cinema-mode')));
   // Reversing an in-flight animation must not lose focus or leave a scrolled gap.
   for(let i=0;i<5;i++){await p.keyboard.press('ArrowDown');await p.waitForTimeout(35);await p.keyboard.press('ArrowUp');}
   await p.waitForTimeout(500);assert.equal(await p.locator(':focus').getAttribute('data-package'),pkg);assert.equal(await p.locator('#homeRows').evaluate(n=>n.scrollTop),0);
   await p.evaluate(()=>{__thuis.state.continuing=[];__thuis.renderAll();});await p.keyboard.press('ArrowDown');await p.waitForTimeout(490);assert(await p.locator(':focus').evaluate(n=>!!n.closest('#recentRow')),'Empty continue row skipped');await p.keyboard.press('ArrowUp');await p.waitForTimeout(490);assert.equal(await p.locator(':focus').getAttribute('data-package'),pkg);
   await p.evaluate(()=>{__thuis.setup.persistLayout({slider:{...__thuis.setup.layout().slider,enabled:false}});});await p.keyboard.press('ArrowDown');await p.waitForTimeout(40);assert(await p.locator('.hero').isHidden(),'Slider off remains off');assert(!await p.locator('#screen').evaluate(n=>n.classList.contains('cinema-mode')),'No hero: use ordinary shelves');
   checks.push(height+'p order, intermediate animation, exact row slot, card hero, navigation, rapid reversal, empty rows, slider off');await p.close();
  }
  const p=await browser.newPage({locale:'nl-NL',viewport:{width:1920,height:1080},reducedMotion:'reduce'});p.on('pageerror',e=>errors.push(e.message));
  await p.addInitScript(()=>{window.sent=[];window.ThuisAndroid={request:(action,raw)=>sent.push({action,...JSON.parse(raw)})};});await p.goto(url);await p.waitForFunction(()=>window.__thuis);
  await p.evaluate(()=>{
   const config=ThuisConfig.normalize({version:2,wizard:{status:'done'},home:{slider:{enabled:true,sources:['plex'],rotate:false}}});
   onNativeEvent('apps',{apps:[{package:'com.plexapp.android',name:'Plex'},{package:'com.netflix.ninja',name:'Netflix'}],preferences:{config}});
   const sample=(n)=>({id:'fixture:'+n,ratingKey:String(n),title:'Film '+n,type:'movie',duration:300000,viewOffset:120000,art:'art/charge.webp',libraryId:'1'});
   onNativeEvent('library',{serverName:'Fixture',libraries:[{id:'1',name:'Films',type:'movie'}],recent:[sample(3),sample(4)],continuing:[sample(1),sample(2)]});
   onNativeEvent('display',{animations:true,previews:true,previewSound:true,memorySaving:false});
  });await p.waitForTimeout(180);await p.locator('#appRow .app-tile').first().focus();await p.keyboard.press('ArrowDown');await p.waitForTimeout(150);await p.keyboard.press('ArrowRight');await p.waitForTimeout(780);
  const starts=()=>p.evaluate(()=>sent.filter(x=>x.action==='startPreview'));let list=await starts();assert.equal(list.length,1,'Fast focus change starts only final selection');let current=list.at(-1);assert.equal(current.kind,'continue');assert.equal(current.id,'fixture:2');assert.equal(current.itemId,'plex:fixture:2');assert(!('url' in current)&&!('offset' in current),'Only identities; native resolves trusted stream and progress');
  await p.evaluate(data=>onNativeEvent('heroPreview',{...data,status:'playing'}),current);assert(await p.locator('#screen').evaluate(n=>n.classList.contains('preview-visible')));
  const previewFocus=await p.locator(':focus').getAttribute('data-id');await p.waitForTimeout(1900);
  assert.equal(await p.locator('#homeRows').evaluate(n=>getComputedStyle(n).opacity),'0','Overlapping rows disappear while video plays');assert.equal(await p.locator(':focus').getAttribute('data-id'),previewFocus,'Fade keeps the selected tile');
  await p.keyboard.down('Enter');await p.keyboard.down('Enter');await p.keyboard.up('Enter');assert.equal(await p.locator('#homeRows').evaluate(n=>getComputedStyle(n).opacity),'1','OK reveals controls');assert(await p.locator('#modalScrim').isHidden(),'First OK, including held repeats, does not open the title');
  await p.waitForTimeout(1900);assert(await p.locator('#screen').evaluate(n=>n.classList.contains('preview-quiet')),'Idle video hides rows again');await p.evaluate(()=>thuisBack());assert(!await p.locator('#screen').evaluate(n=>n.classList.contains('preview-quiet')),'Native Back reveals rows first');assert(!await p.locator('#screen').evaluate(n=>n.classList.contains('nav-open')));
  await p.waitForTimeout(1900);
  await p.keyboard.press('ArrowLeft');assert.equal(await p.locator('#homeRows').evaluate(n=>getComputedStyle(n).opacity),'1','Arrow reveals rows and still navigates');assert.notEqual(await p.locator(':focus').getAttribute('data-id'),previewFocus);assert(!await p.locator('#screen').evaluate(n=>n.classList.contains('preview-visible')),'Old picture removed immediately');await p.evaluate(data=>onNativeEvent('heroPreview',{...data,status:'playing'}),current);assert(!await p.locator('#screen').evaluate(n=>n.classList.contains('preview-visible')),'Late response cannot show old film');
  await p.waitForTimeout(770);current=(await starts()).at(-1);await p.evaluate(data=>onNativeEvent('heroPreview',{...data,status:'ended'}),current);assert((await p.locator('#heroPreviewStatus').innerText()).includes('Je bent weer bij'));
  const count=(await starts()).length;await p.waitForTimeout(800);assert.equal((await starts()).length,count,'Finished preview never loops');
  await p.keyboard.press('ArrowDown');await p.waitForTimeout(770);current=(await starts()).at(-1);assert.equal(current.kind,'recent','Recent starts a trailer, not the movie');await p.evaluate(data=>onNativeEvent('heroPreview',{...data,status:'unavailable'}),current);assert.equal(await p.locator('#heroPreviewStatus').innerText(),"Geen trailer beschikbaar");
  await p.keyboard.press('Enter');await p.waitForTimeout(60);assert(await p.locator('#modalScrim').isVisible());assert(!await p.locator('#screen').evaluate(n=>n.classList.contains('preview-visible')));await p.keyboard.press('Escape');await p.waitForTimeout(770);assert((await starts()).length>count,'Returning from details re-arms focused item');
  await p.evaluate(()=>onNativeEvent('paused',{}));const paused=(await starts()).length;await p.waitForTimeout(800);assert.equal((await starts()).length,paused,'Background/standby cannot start preview');await p.evaluate(()=>onNativeEvent('resumed',{}));await p.waitForTimeout(770);assert.equal((await starts()).length,paused+1);
  await p.evaluate(()=>onNativeEvent('display',{animations:false,previews:true,memorySaving:true,lowRam:true}));const saving=(await starts()).length;await p.keyboard.press('ArrowRight');await p.waitForTimeout(800);assert.equal((await starts()).length,saving,'RAM-saving suppresses playback');
  await p.evaluate(()=>onNativeEvent('display',{animations:true,previews:false,memorySaving:false,lowRam:false}));await p.waitForTimeout(800);assert.equal((await starts()).length,saving,'Explicit preview off suppresses playback');
  await p.evaluate(()=>onNativeEvent('disconnected',{}));assert(!await p.locator('#screen').evaluate(n=>n.classList.contains('cinema-mode')),'Disconnect clears stale selected hero');assert(await p.locator('.hero').isHidden());
  checks.push('Native bridge: fade and return on arrows/OK/Back, stable focus, no accidental Enter activation, debounce, identity-only requests, stale response cancellation, bounded/no-loop preview, trailer fallback, details, standby/resume, RAM-saving, preview off, disconnect');
  assert.deepEqual(errors,[]);fs.writeFileSync(path.join(out,'ui-results.json'),JSON.stringify({passed:checks.length,checks,errors},null,2));console.log(checks.length+' home cinema scenarios passed');
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exit(1)});
