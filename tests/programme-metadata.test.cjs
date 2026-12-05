'use strict';
const assert=require('node:assert/strict'),fs=require('fs'),path=require('path'),crypto=require('crypto');
const {chromium}=require('../desktop/node_modules/playwright');
const evidence=path.resolve(__dirname,'../test-results/programme-metadata');
const live=process.argv.includes('--live'),output=live?evidence:path.join(evidence,'fixture-ui');
const publicResults=live?JSON.parse(fs.readFileSync(path.join(output,'live-results.json'))).cases:Array.from({length:11},(_,i)=>({programme:{title:'Programme '+i,country:'NL',channelTitle:'Channel '+i},result:{art:'https://fixture.test/'+(i===5?'portrait':'landscape')+'.jpg',artKind:i===5?'poster':'programme',metadataSource:'TVmaze · CC BY-SA',metadataUrl:'https://www.tvmaze.com/shows/42',summary:'Programme description'}}));
fs.mkdirSync(output,{recursive:true});
const images=new Map(),checks=[];
function imageUrl(url){if(!url)return '';const local='/metadata-art/'+crypto.createHash('sha256').update(url).digest('hex')+'.jpg';images.set(local,url);return local;}
const metadata=publicResults.map(row=>{const extra={};for(const key of ['art','artKind','artFallback','summary','genres','metadataSource','metadataUrl'])if(row.result?.[key])extra[key]=row.result[key];for(const key of ['art','artFallback'])extra[key]=imageUrl(extra[key]);return{programme:row.programme,extra};});
(async()=>{const browser=await chromium.launch({headless:true,executablePath:process.env.THUIS_CHROMIUM||undefined,args:['--no-sandbox']});
try{
 const page=await browser.newPage({viewport:{width:1920,height:1080},locale:'nl-NL',reducedMotion:'reduce'}),errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.route('**/metadata-art/**',async route=>{const address=images.get(new URL(route.request().url()).pathname);assert(address);if(!live){await route.fulfill({contentType:'image/svg+xml',body:'<svg xmlns="http://www.w3.org/2000/svg" width="'+(address.includes('portrait')?400:1600)+'" height="900"><rect width="100%" height="100%" fill="#374853"/></svg>'});return;}const response=await route.fetch({url:address,timeout:15000});assert.equal(response.status(),200);await route.fulfill({response});});
 await page.addInitScript(data=>{
  localStorage.setItem('thuis-language','nl');window.calls=[];window.pendingEnrich=[];window.maxInFlight=0;
  const source='src_'+'a'.repeat(32),now=Date.now();window.feed={now:[],today:[]};window.enriched={};
  for(const [kind,list]of Object.entries(feed))for(let i=0;i<(kind==='now'?10:data.length);i++){
   const row=data[i],p={...row.programme,id:kind+'_'+i,sourceId:source,channelId:String(i).padStart(32,'a'),channel:String(i).padStart(32,'a'),start:now+(kind==='now'?-600000:3600000),end:now+(kind==='now'?1800000:7200000),summary:'',art:'',source:kind,provider:'television',canPlay:true};list.push(p);enriched[p.id]={...p,...row.extra,metadataChecked:true};
  }
  window.answer=q=>{const result=enriched[q.id];for(const list of Object.values(feed)){const p=list.find(v=>v.id===q.id);if(p)Object.assign(p,result);}onNativeEvent('homeTv',{requestId:q.requestId,item:result});};
  window.ThuisAndroid={request:(action,raw)=>{const q=JSON.parse(raw);calls.push({action,...q});const send=(type,data)=>setTimeout(()=>onNativeEvent(type,{requestId:q.requestId,...data}),10);
   if(action==='ready')send('apps',{apps:[{name:'Plex',package:'com.plexapp.android',icon:'art/plex-icon.svg'}],preferences:{config:{version:2,wizard:{status:'done'},home:{slider:{enabled:true,sources:[]}},liveTv:{}}}});
   if(action==='liveTv')send('liveTv',{sources:[{id:source,name:'Programme metadata test',type:'xtream'}]});
   if(action==='homeTv'){if(q.op==='feed')send('homeTv',feed);else{pendingEnrich.push(q);maxInFlight=Math.max(maxInFlight,pendingEnrich.length);}}
   if(action==='startLivePreview')send('heroPreview',{status:'playing'});
  }};
 },metadata);
 await page.goto(process.env.THUIS_PREVIEW_URL||'http://127.0.0.1:8767');await page.waitForFunction(()=>pendingEnrich.length===2);
 assert.deepEqual(await page.evaluate(()=>pendingEnrich.map(q=>q.id)),['now_0','today_0']);checks.push('Now and Today share the metadata queue from the first requests');
 await page.locator('[data-id="now_8"]').focus();await page.locator('#nowRow').evaluate(n=>n.scrollLeft=1300);await page.waitForFunction(()=>calls.some(c=>c.action==='startLivePreview'));
 await page.evaluate(()=>{window.savedNode=document.querySelector('[data-id="now_8"]');window.savedScroll=document.querySelector('#nowRow').scrollLeft;window.previewStarts=calls.filter(c=>c.action==='startLivePreview').length;answer(pendingEnrich.shift());});
 assert.equal(await page.evaluate(()=>pendingEnrich[1].id),'now_8');checks.push('Focused programme takes priority over offscreen enrichment');
 await page.evaluate(()=>{const index=pendingEnrich.findIndex(q=>q.id==='now_8');answer(pendingEnrich.splice(index,1)[0]);});
 assert.equal(await page.evaluate(()=>document.activeElement===savedNode&&savedNode.isConnected&&document.querySelector('#nowRow').scrollLeft===savedScroll),true);
 assert.equal(await page.evaluate(()=>calls.filter(c=>c.action==='startLivePreview').length===previewStarts),true);checks.push('Metadata patches keep the original card, horizontal scroll and live preview');
 await page.evaluate(()=>{let limit=60;while(pendingEnrich.length&&limit-->0)answer(pendingEnrich.shift());});assert.equal(await page.evaluate(()=>maxInFlight),2);checks.push('At most two concurrent enrichment requests');
 await page.evaluate(()=>__thuis.homeTv.refresh(true));await page.waitForTimeout(150);assert.equal(await page.evaluate(()=>document.querySelector('#nowRow').scrollLeft===savedScroll),true);assert.equal(await page.evaluate(()=>pendingEnrich.length),0);checks.push('Fresh native metadata cache skips lookups and feed refresh retains scroll');
 await page.locator('[data-id="today_0"]').focus();await page.waitForTimeout(500);
 await page.waitForFunction(()=>{const image=document.querySelector('[data-id="today_0"] .programme-art');return image?.complete&&image.naturalWidth>0;});
 assert.equal(await page.locator('[data-id="today_0"] .programme-art').evaluate(n=>getComputedStyle(n).objectFit),'cover');checks.push('Wide programme artwork fills the tile');
 await page.screenshot({path:path.join(output,'real-metadata-home.png')});
 await page.locator('[data-id="today_1"]').focus();await page.waitForFunction(()=>{const image=document.querySelector('[data-id="today_1"] .programme-art');return image?.complete&&image.naturalWidth>0;});assert.equal(await page.locator('[data-id="today_1"] .programme-art').evaluate(n=>getComputedStyle(n).objectFit),'cover');checks.push('Landscape artwork uses the full tile');
 await page.screenshot({path:path.join(output,'real-metadata-landscape.png')});
 assert.equal(await page.locator('[data-id="today_5"]').count(),0);assert.equal(await page.locator('[data-id="now_5"] .programme-art').count(),0);checks.push('Portrait-only Today tiles are hidden and Now retains a watchable channel');
 await page.locator('[data-id="today_1"]').click();await page.waitForSelector('.programme-detail-art');assert.equal(await page.locator('.programme-detail-art').evaluate(n=>getComputedStyle(n).objectFit),'cover');assert.match(await page.locator('#modal').innerText(),/TVmaze/);await page.screenshot({path:path.join(output,'real-metadata-details.png')});await page.keyboard.press('Escape');checks.push('Programme details retain landscape artwork and source attribution');
 // A bad primary image should use its alternate before asking native for another lookup.
 await page.route('**/broken-programme.jpg',r=>r.fulfill({status:404,body:''}));
 await page.evaluate(()=>{const p=feed.today[0];p.art='/broken-programme.jpg';p.artFallback=enriched[p.id].art;__thuis.homeTv.refresh(true);});await page.waitForTimeout(150);await page.locator('[data-id="today_0"]').focus();await page.waitForFunction(()=>{const image=document.querySelector('[data-id="today_0"] .programme-art');return image?.complete&&image.naturalWidth>0&&image.getAttribute('src').startsWith('/metadata-art/');});assert.equal(await page.evaluate(()=>pendingEnrich.length),0);checks.push('Broken primary artwork uses the saved alternative without a request loop');
 await page.evaluate(()=>{__thuis.setup.config.liveTv.homeMetadata=false;for(const list of Object.values(feed))for(const p of list){p.art='/broken-programme.jpg';delete p.artFallback;p.metadataChecked=false;}window.beforeOptOut=calls.length;__thuis.homeTv.refresh(true);});await page.waitForTimeout(200);assert.equal(await page.evaluate(()=>calls.slice(beforeOptOut).filter(c=>c.op==='enrich').length),0);checks.push('Metadata opt-out also prevents image-error retries');
 assert.deepEqual(errors,[]);fs.writeFileSync(path.join(output,'ui-results.json'),JSON.stringify({livePublicImages:live,checks},null,2));console.log(checks.join('\n'));
}finally{await browser.close();}})().catch(e=>{console.error(e);process.exitCode=1;});
