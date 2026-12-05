'use strict';
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path'),crypto=require('node:crypto');
const {chromium}=require('../desktop/node_modules/playwright');
const out=path.resolve(__dirname,'../test-results/store'),data=JSON.parse(fs.readFileSync(path.resolve(__dirname,'fixtures/apkmirror/catalogue.json')));
const url=process.env.THUIS_PREVIEW_URL||'http://127.0.0.1:8767';
function localImages(o){if(Array.isArray(o)){o.forEach(localImages);return;}if(!o||typeof o!=='object')return;for(const [key,value]of Object.entries(o)){if(key==='image')o[key]='https://thuis.local/store-art/'+Buffer.from(value).toString('base64url');else if(key==='screenshots')o[key]=value.map(u=>'https://thuis.local/store-art/'+Buffer.from(u).toString('base64url'));else localImages(value);}}
localImages(data);
async function fixture(p,locale){await p.addInitScript(({data,locale})=>{
 localStorage.setItem('thuis-language',locale);localStorage.setItem('thuis-preview-prefs',JSON.stringify({display:{animations:false}}));window.storeCalls=[];window.storeOffline=false;window.storePlain=false;
 const send=(type,q,value)=>setTimeout(()=>onNativeEvent(type,{...value,requestId:q.requestId}),30);
 window.ThuisAndroid={language:()=>JSON.stringify({preference:locale,systemLanguages:[locale]}),request(action,raw){const q=JSON.parse(raw);storeCalls.push({action,...q});
  if(action==='ready')send('apps',q,{apps:[],preferences:{config:{version:2,wizard:{status:'done'}}}});
  if(action!=='store')return;
  if(q.op==='list')send('store',q,storeOffline?{error:'offline',op:'list'}:{...data.list,op:'list',page:q.page,savedAt:Date.now(),hasMore:q.page<3});
  if(q.op==='detail'){const result=structuredClone(data.detail);result.url=q.url;if(storePlain){result.variants[0].bundle=false;}send('store',q,{...result,op:'detail',savedAt:Date.now()});}
  if(q.op==='download')send('storeTransfer',q,{status:'downloading',percent:32});
  if(q.op==='cancel')send('storeTransfer',q,{status:'cancelled'});
  if(q.op==='install')send('storeTransfer',q,{status:'permission'});
 }};
 },{data,locale});
 await p.route('https://thuis.local/store-art/**',async route=>{const u=Buffer.from(route.request().url().split('/store-art/')[1],'base64url').toString(),file=path.join(out,'images',crypto.createHash('sha256').update(u).digest('hex')+'.image');if(fs.existsSync(file)){const b=fs.readFileSync(file);await route.fulfill({status:200,contentType:b[0]===0x89?'image/png':'image/jpeg',body:b});}else await route.fulfill({status:404,body:''});});
}
const key=async(p,k,n=1)=>{for(let i=0;i<n;i++){await p.keyboard.press(k);await p.waitForTimeout(30);}};
(async()=>{const b=await chromium.launch({headless:true,executablePath:process.env.THUIS_CHROMIUM||'/usr/bin/chromium',args:['--no-sandbox','--disable-dev-shm-usage']});const errors=[],checks=[];
try{for(const locale of ['nl','en','ar']){
 const p=await b.newPage({bypassCSP:true,viewport:{width:1920,height:1080}});p.on('pageerror',e=>errors.push(e.message));await fixture(p,locale);await p.goto(url);await p.waitForFunction(()=>window.__thuis?.store);await p.locator('#navStore').click();await p.waitForSelector('.store-card');
 assert.equal(await p.locator('#storeView').isVisible(),true);assert.equal(await p.locator('#homeView').isVisible(),false);assert.equal(await p.locator('.store-shelf').count(),2);
 assert.equal(await p.locator('.store-shelf').first().locator('.store-card').count(),9);assert(!await p.locator('.store-shelf').first().textContent().then(x=>x.includes('CapCut')));
 if(fs.existsSync(path.join(out,'images')))await p.waitForFunction(()=>document.querySelector('.store-card img')?.naturalWidth>0);await p.waitForTimeout(200);await p.screenshot({path:path.join(out,'store-'+locale+'.png')});
 for(const [w,h]of [[960,540],[1280,720],[1920,1080],[3840,2160]]){await p.setViewportSize({width:w,height:h});await p.locator('[data-action="store:search"]').first().focus();await key(p,locale==='ar'?'ArrowLeft':'ArrowRight');assert.equal(await p.locator(':focus').getAttribute('data-action'),'store:options');assert(await p.locator('#storeView').evaluate(n=>n.getBoundingClientRect().right<=innerWidth+1));}
 await p.setViewportSize({width:1920,height:1080});await p.locator('.store-row .store-card').first().focus();const horizontal=locale==='ar'?'ArrowLeft':'ArrowRight';await key(p,horizontal,8);assert(await p.locator('.store-row').first().evaluate(n=>Math.abs(n.scrollLeft)>10));const selected=await p.locator(':focus').getAttribute('data-url');await key(p,'Enter');await p.waitForSelector('.store-detail-hero');assert(await p.locator('.store-detail-hero').textContent().then(x=>x.includes('SWEET.TV')));assert.equal(await p.locator('.store-shot').count(),6);assert.equal(await p.locator('[data-action="store:helper"]').count(),0);assert.equal(await p.locator('[data-action="store:download"]').count(),1);
 await p.waitForTimeout(300);await p.screenshot({path:path.join(out,'detail-'+locale+'.png')});await key(p,'Escape');assert.equal(await p.locator(':focus').getAttribute('data-url'),selected);assert(await p.locator('.store-row').first().evaluate(n=>Math.abs(n.scrollLeft)>10));
 checks.push(locale+': source-backed shelves, card focus, detail, built-in bundle installation and back position');
 await p.locator('[data-action="store:search"]').first().click();await p.locator('#storeQuery').fill('Plex');await p.locator('[data-action="store:submit"]').click();await p.waitForSelector('.store-grid');assert.equal(await p.evaluate(()=>storeCalls.filter(x=>x.op==='list').at(-1).query),'Plex');assert.equal(await p.locator('.store-grid .store-card').count(),9);
 await p.locator('[data-action="store:more"]').click();await p.waitForTimeout(120);assert.equal(await p.locator('.store-grid .store-card').count(),9);assert.equal(await p.evaluate(()=>storeCalls.filter(x=>x.op==='list').at(-1).page),2);
 await p.locator('[data-action="store:options"]').click();const sw=p.locator('[data-action="store:tv"]');assert.equal(await sw.getAttribute('aria-checked'),'true');await sw.click();await p.waitForTimeout(100);assert.equal(await p.locator('[data-action="store:tv"]').getAttribute('aria-checked'),'false');await key(p,'Escape');
 checks.push(locale+': search query, lazy pages, duplicate suppression and themed filters');
 await p.locator('.store-card').first().click();await p.waitForSelector('[data-action="store:download"]');await p.locator('[data-action="store:download"]').click();assert.equal(await p.evaluate(()=>storeCalls.filter(x=>x.op==='download').length),0);await p.locator('[data-action="store:confirmDownload"]').click();await p.waitForSelector('progress');assert.equal(await p.evaluate(()=>storeCalls.filter(x=>x.op==='download').length),1);assert.equal(await p.locator('progress').getAttribute('value'),'32');assert.equal(await p.evaluate(()=>storeCalls.filter(x=>x.op==='download').at(-1).install),true);
 await p.evaluate(()=>onNativeEvent('storeTransfer',{status:'ready',percent:100,bundle:false}));await p.locator('[data-action="store:install"]').click();await p.waitForTimeout(70);assert(await p.locator('.store-transfer').textContent().then(x=>x.length>20));
 await p.evaluate(()=>onNativeEvent('storeTransfer',{status:'installing',percent:50}));assert.equal(await p.locator('progress').getAttribute('value'),'50');await p.evaluate(()=>onNativeEvent('storeTransfer',{status:'installed',package:'tv.sweet.tvplayer'}));await p.waitForSelector('.store-transfer [data-action="store:openApp"]');await p.locator('.store-transfer [data-action="store:openApp"]').click();assert.equal(await p.evaluate(()=>storeCalls.at(-1).action),'launchApp');await key(p,'Escape');await p.evaluate(()=>{storeOffline=true;});await p.locator('[data-action="store:refresh"]').click();await p.waitForTimeout(100);assert(await p.locator('.store-status').textContent().then(x=>x.length>20));
 const count=await p.locator('.store-card').count();await p.evaluate(()=>onNativeEvent('store',{requestId:'stale',op:'list',items:[{title:'Wrong request'}]}));assert.equal(await p.locator('.store-card').count(),count);
 checks.push(locale+': explicit download confirmation, progress, Android permission handoff, offline and late responses');await p.close();
}assert.deepEqual(errors,[]);fs.writeFileSync(path.join(out,'browser-results.json'),JSON.stringify({checks,errors},null,2));console.log(checks.length+' store journeys passed');}finally{await b.close();}})().catch(e=>{console.error(e);process.exit(1)});
