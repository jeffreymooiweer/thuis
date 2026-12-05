'use strict';
// Local-only acceptance suite. No ADB, device discovery or TV changes.
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path');
const {chromium}=require(process.env.THUIS_PLAYWRIGHT||'../desktop/node_modules/playwright');
const url=process.env.THUIS_PREVIEW_URL||'http://127.0.0.1:8765';
const out=path.resolve(__dirname,'../test-results/intro-dev5');fs.mkdirSync(out,{recursive:true});
const profile={memorySaving:false,animations:true,startupSound:true,lowRam:false,systemReducedMotion:false};
const localDot=path.resolve(__dirname,'../.local-audio/res/raw/startup_dot.wav');
const dotPath=fs.existsSync(localDot)?localDot:path.resolve(__dirname,'../app/src/main/res/raw/startup_dot.wav');
const dotMeta=JSON.parse(fs.readFileSync(path.resolve(__dirname,fs.existsSync(localDot)?'../.local-audio/startup-snap.json':'../tools/startup-snap.json'),'utf8'));
const checks=[],errors=[],snapshots=[];
async function nativePage(browser,viewport={width:1920,height:1080}){
 const page=await browser.newPage({locale:'nl-NL',viewport,reducedMotion:'no-preference'});
 page.on('pageerror',e=>errors.push(e.message));
 await page.addInitScript(()=>{window.calls=[];window.ThuisAndroid={request:(action,raw)=>window.calls.push({action,payload:JSON.parse(raw),at:performance.now()})};});
 await page.goto(url);await page.waitForFunction(()=>window.__thuis);await page.evaluate(p=>window.onNativeEvent('display',p),profile);return page;
}
async function freezeIntro(page,ms){
 await page.evaluate(ms=>{
  const intro=document.getElementById('startup');
  intro.hidden=false;intro.classList.toggle('startup-dot-on',ms>=2000);
  intro.classList.toggle('startup-leaving',ms>=3600);
  void intro.offsetWidth;
  for(const a of intro.getAnimations({subtree:true})){
   a.pause();a.currentTime=Math.max(0,ms-(a.animationName==='startup-dot-pop'?2000:a.transitionProperty==='opacity'?3600:0));
  }
 },ms);
}
(async()=>{
 const browser=await chromium.launch({headless:true,executablePath:process.env.THUIS_CHROMIUM||undefined,args:['--no-sandbox']});
 try{
  for(const [width,height] of [[1280,720],[1920,1080],[3840,2160]]){
   const page=await nativePage(browser,{width,height});
   await page.evaluate(()=>window.onNativeEvent('startup',{}));await page.keyboard.press('ArrowDown');
   for(const ms of [0,450,1000,1700,2010,2080,2240,3200,3800]){
    await freezeIntro(page,ms);
    assert.equal(await page.locator('#startup .startup-echo,#startup .startup-horizon,#startup .startup-underline').count(),0);
    const frame=await page.evaluate(()=>{
     const rect=n=>{const r=n.getBoundingClientRect();return{x:r.x,y:r.y,width:r.width,height:r.height};};
     const dot=document.querySelector('.startup-dot-core');
     return{word:rect(document.querySelector('.startup-wordmark')),dot:rect(dot),opacity:getComputedStyle(dot).opacity,shadow:getComputedStyle(dot).boxShadow};
    });
    assert.equal(frame.shadow,'none');assert(frame.word.x>width*.1&&frame.word.x+frame.word.width<width*.9);
    if(ms<2000)assert.equal(frame.opacity,'0');else if(ms>=2240)assert.equal(frame.opacity,'1');
    const name=height+'p-'+ms+'.png';await page.screenshot({path:path.join(out,name)});
    snapshots.push({name,width,height,ms,...frame});
   }
   checks.push('Nine animation phases fit '+height+'p, without rings, stray lines or glow around the dot');await page.close();
  }
  const page=await nativePage(browser);await page.clock.install({time:new Date(2026,0,1,10)});
  await page.clock.pauseAt(new Date(2026,0,1,10,1));
  await page.evaluate(()=>window.onNativeEvent('startup',{}));await page.clock.runFor(1990);
  assert.equal(await page.evaluate(()=>window.calls.filter(c=>c.action==='playStartupSound').length),1);
  await page.keyboard.press('ArrowDown');await page.clock.runFor(2500);
  assert(await page.locator('#startup').isHidden());assert.equal(await page.evaluate(()=>window.calls.filter(c=>c.action==='playStartupSound').length),1);
  checks.push('Skip immediately before the snap cancels the queued sound and visual');
  await page.evaluate(()=>window.thuisDisplay());await page.locator('[data-action="previewStartup"]').click();await page.clock.runFor(400);
  await page.locator('[data-action="previewStartup"]').click();await page.clock.runFor(1990);
  assert.equal(await page.evaluate(()=>window.calls.filter(c=>c.action==='playStartupSound'&&c.payload.cue==='dot').length),0);
  await page.clock.runFor(10);
  assert.equal(await page.evaluate(()=>window.calls.filter(c=>c.action==='playStartupSound'&&c.payload.cue==='dot').length),1);
  await page.clock.runFor(2300);assert(await page.locator('#startup').isHidden());
  checks.push('Rapid replay restarts one sequence and never leaves an old click scheduled');
  for(const offset of [1800,2150]){
   await page.locator('[data-action="previewStartup"]').click();await page.clock.runFor(offset);
   await page.evaluate(()=>window.onNativeEvent('paused',{}));const before=await page.evaluate(()=>window.calls.length);
   await page.clock.runFor(5000);assert(await page.locator('#startup').isHidden());
   assert.equal(await page.evaluate(()=>window.calls.length),before);await page.evaluate(()=>window.onNativeEvent('resumed',{}));
  }
  checks.push('Backgrounding before and after the snap cancels the sequence; resuming does not replay it');
  for(const preference of [{startupSound:false},{animations:false},{memorySaving:true},{systemReducedMotion:true}]){
   await page.evaluate(({profile,preference})=>{window.onNativeEvent('display',{...profile,...preference});window.calls=[];},{profile,preference});
   await page.locator('[data-action="previewStartup"]').click();await page.clock.runFor(2100);
   const cues=await page.evaluate(()=>window.calls.filter(c=>c.action==='playStartupSound'));
   if(preference.startupSound===false){assert.equal(cues.length,0);assert(await page.locator('#startup').isVisible());}
   else{assert(await page.locator('#startup').isHidden());assert.deepEqual(cues.map(c=>c.payload.cue),['reveal','dot']);}
   await page.clock.runFor(2200);
  }
  checks.push('Sound off, animation off, RAM saving and reduced-motion settings each preserve their intended behavior');
  await page.close();
  const slow=await nativePage(browser);const cdp=await slow.context().newCDPSession(slow);await cdp.send('Emulation.setCPUThrottlingRate',{rate:4});
  await slow.evaluate(()=>window.onNativeEvent('startup',{}));await slow.waitForTimeout(2350);
  const cues=await slow.evaluate(()=>window.calls.filter(c=>c.action==='playStartupSound'));
  assert.deepEqual(cues.map(c=>c.payload.cue),['reveal','dot']);assert(cues[1].at-cues[0].at>=1990&&cues[1].at-cues[0].at<2350);
  assert(await slow.locator('#startup').evaluate(n=>n.classList.contains('startup-dot-on')));
  await slow.waitForFunction(()=>document.getElementById('startup').hidden);await slow.close();
  checks.push('With 4× CPU slowdown the dot and click still share the same cue and the overlay exits');
  const audio=await browser.newPage({locale:'nl-NL',viewport:{width:1280,height:720}});audio.on('pageerror',e=>errors.push(e.message));
  await audio.addInitScript(()=>{
   const Original=window.Audio;window.realAudio=[];
   window.Audio=function(src){const element=new Original(src),entry={src,element,requestedAt:performance.now(),playingAt:null,error:null};
    element.addEventListener('playing',()=>entry.playingAt=performance.now());element.addEventListener('error',()=>entry.error=element.error?.message||'error');window.realAudio.push(entry);return element;};
  });
  await audio.goto(url);await audio.waitForFunction(()=>window.__thuis);await audio.evaluate(()=>window.thuisDisplay());await audio.locator('[data-action="previewStartup"]').click();await audio.waitForTimeout(2300);
  const playback=await audio.evaluate(()=>window.realAudio.map(a=>({src:a.src,playing:a.playingAt,requested:a.requestedAt,duration:a.element.duration,error:a.error,paused:a.element.paused})));
  assert.equal(playback.length,2);assert(playback.every(p=>p.playing!==null&&!p.error&&!p.paused));
  assert(Math.abs(playback[1].duration-dotMeta.durationSeconds)<.001);assert(playback[1].playing-playback[1].requested<250);
  await audio.keyboard.press('ArrowDown');assert(await audio.evaluate(()=>window.realAudio.every(a=>a.element.paused)));
  const wav=fs.readFileSync(dotPath).toString('base64');
  const decoded=await audio.evaluate(async wav=>{const context=new AudioContext();const buffer=await context.decodeAudioData(Uint8Array.from(atob(wav),c=>c.charCodeAt(0)).buffer);
   const values=buffer.getChannelData(0);let first=values.findIndex(x=>Math.abs(x)>.001),peak=0;for(const x of values)peak=Math.max(peak,Math.abs(x));
   await context.close();return{duration:buffer.duration,channels:buffer.numberOfChannels,onsetSeconds:first/buffer.sampleRate,peak};},wav);
  assert(decoded.onsetSeconds<.01&&decoded.peak<.8&&decoded.channels===2);await audio.close();
  checks.push('Real browser audio decodes and plays both WAVs; the new snap starts within 10 ms of its file and stops on skip');
  assert.deepEqual(errors,[]);
  fs.writeFileSync(path.join(out,'results.json'),JSON.stringify({localOnly:true,checks,passed:checks.length,errors,playback,decoded,snapshots},null,2));
  console.log(checks.length+' detailed local intro scenarios passed.');
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exit(1);});
