'use strict';
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path'),{chromium}=require('../desktop/node_modules/playwright');
const out=path.resolve(__dirname,'../test-results/preview-hdr'),url=process.env.THUIS_PREVIEW_URL||'http://127.0.0.1:8767';fs.mkdirSync(out,{recursive:true});
(async()=>{const browser=await chromium.launch({headless:true,executablePath:process.env.THUIS_CHROMIUM||'/usr/bin/chromium',args:['--no-sandbox']});const errors=[];try{
 for(const [width,height] of [[960,540],[1280,720],[1920,1080],[3840,2160]]){
  const p=await browser.newPage({locale:'nl-NL',viewport:{width,height}});p.on('pageerror',e=>errors.push(e.message));await p.addInitScript(()=>{window.sent=[];window.ThuisAndroid={request:(action,raw)=>sent.push({action,...JSON.parse(raw)})};});await p.goto(url);await p.waitForFunction(()=>window.__thuis);
  await p.evaluate(()=>{const config=ThuisConfig.normalize({version:2,wizard:{status:'done'},home:{slider:{enabled:true,sources:['plex'],rotate:false}}});onNativeEvent('apps',{apps:[{package:'plex',name:'Plex'}],preferences:{config}});const sample=n=>({id:String(n),ratingKey:String(n),title:'Charge',type:'movie',duration:300000,viewOffset:120000,art:'art/charge.webp',libraryId:'1',summary:'Een korte terugblik op waar je gebleven was.'});onNativeEvent('library',{serverName:'Test',libraries:[{id:'1',name:'Films',type:'movie'}],recent:[sample(3)],continuing:[sample(1),sample(2)]});onNativeEvent('display',{animations:true,previews:true,memorySaving:false});document.body.style.setProperty('background','url(art/charge.webp) center / cover no-repeat','important');});
  await p.waitForTimeout(200);await p.locator('#appRow .app-tile').focus();await p.keyboard.press('ArrowDown');await p.waitForTimeout(800);const request=await p.evaluate(()=>sent.filter(x=>x.action==='startPreview').at(-1));assert(request);await p.evaluate(()=>{
   document.getElementById('homeRows').addEventListener('transitionrun',function capture(e){
     if(e.propertyName!=='opacity'||!document.getElementById('screen').classList.contains('preview-quiet'))return;
     this.removeEventListener('transitionrun',capture);
     const fade=this.getAnimations().find(a=>a.transitionProperty==='opacity');
     if(!fade)return;
     fade.pause();fade.currentTime=fade.effect.getTiming().duration/2;
     window.testFade={opacity:Number(getComputedStyle(this).opacity),animation:fade};
   });
  });await p.evaluate(r=>onNativeEvent('heroPreview',{...r,status:'playing'}),request);await p.screenshot({path:path.join(out,'visible-'+height+'.png')});
  await p.waitForFunction(()=>window.testFade);
  const opacity=await p.evaluate(()=>window.testFade.opacity);assert(opacity>0&&opacity<1,'A real intermediate fade frame exists');
  await p.screenshot({path:path.join(out,'fading-'+height+'.png')});
  await p.evaluate(()=>window.testFade.animation.finish());
  await p.waitForFunction(()=>getComputedStyle(document.getElementById('homeRows')).opacity==='0');await p.screenshot({path:path.join(out,'hidden-'+height+'.png')});
  const focus=await p.locator(':focus').getAttribute('data-id');await p.keyboard.press('Enter');await p.waitForTimeout(480);assert.equal(await p.locator(':focus').getAttribute('data-id'),focus);assert(await p.locator('#modalScrim').isHidden());await p.waitForFunction(()=>getComputedStyle(document.getElementById('homeRows')).opacity==='1');await p.screenshot({path:path.join(out,'restored-'+height+'.png')});
  await p.evaluate(r=>onNativeEvent('heroPreview',{...r,status:'ended'}),request);await p.waitForTimeout(1900);assert(!await p.locator('#screen').evaluate(n=>n.classList.contains('preview-quiet')),'Ended videos never hide rows');await p.close();
 }assert.deepEqual(errors,[]);console.log('4 preview fade visual scenarios passed');}finally{await browser.close();}})().catch(e=>{console.error(e);process.exit(1)});
