'use strict';
const assert=require('node:assert/strict'),{chromium}=require('../desktop/node_modules/playwright');
(async()=>{const browser=await chromium.launch({headless:true,executablePath:process.env.THUIS_CHROMIUM||'/usr/bin/chromium',args:['--no-sandbox']});
 try{const page=await browser.newPage({locale:'nl-NL',viewport:{width:1920,height:1080},reducedMotion:'reduce'}),errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.addInitScript(()=>{
  window.calls=[];window.chosenFeed='';window.matchStation='';window.tunerState='empty';const sourceId='tuner_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',id='bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb';
  const channel={id,title:'NPO 1',number:'1',canPlay:true,sourceId};
  const send=(type,data)=>setTimeout(()=>onNativeEvent(type,data),10);
  window.ThuisAndroid={request:(action,raw)=>{const q=JSON.parse(raw);calls.push({action,...q});
   if(action==='ready')send('apps',{apps:[],preferences:{config:{version:2,wizard:{status:'done'},home:{},liveTv:{providers:[]}}}});
   if(action==='liveTv'){
    const feed='src_cccccccccccccccccccccccccccccccc';let out;
    if(q.op==='tunerSettings'||q.op==='setTunerFeed'){if(q.op==='setTunerFeed')chosenFeed=q.feed;out={feed:chosenFeed,feeds:[{id:feed,name:'Testgids'}]};}
    else if(q.op==='tunerChannels')out={channels:[{id,name:'NPO 1',number:'1',station:matchStation}],next:-1};
    else if(q.op==='tunerStations')out={stations:[{id:'one',name:'NPO 1 NL'}],next:-1};
    else if(q.op==='setTunerStation'){matchStation=q.station;out={saved:true};}
    else out={sources:[{id:sourceId,name:'Digitaal',type:'builtin',configured:true,hasSystemGuide:true}]};
    send('liveTv',{...out,requestId:q.requestId});
   }
   if(action==='catalog'&&q.op==='live'){
    const start=Math.floor(Date.now()/1800000)*1800000;const data={requestId:q.requestId,channels:window.noChannels?[]:[channel],programs:[],offset:0,total:window.noChannels?0:1,next:-1,start,end:start+10800000,indexOnly:!!q.indexOnly};
    if(!q.indexOnly){data.guideStatus=tunerState;if(tunerState==='restricted')data.hasSystemGuide=true;if(tunerState==='available')data.programs=[{id:'broadcast',channel:id,title:'Journaal',start,end:start+3600000}];else{data.warning=tunerState==='restricted'?"The TV allows channel playback but restricts access to its programme guide. Open the TV's own guide to check the broadcast listings.":"Geen programma-informatie";data.openSystem=true;}}
    send('catalog',data);
   }
  }};
 });
 await page.goto(process.env.THUIS_PREVIEW_URL);await page.waitForFunction(()=>window.__thuis);await page.locator('#navLive').click();await page.waitForSelector('.catalog-warning');
 assert((await page.locator('.catalog-warning').innerText()).includes('Geen programma-informatie'));assert.equal(await page.locator('.guide-channel').count(),1);
 assert.equal(await page.locator('[data-action="browse:sonyNow"]').count(),0);
 await page.locator('[data-action="browse:sonyGuide"]').click();
 assert.equal(await page.evaluate(()=>calls.find(c=>c.action==='openSystemGuide').sourceId),'tuner_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa');
 assert.equal(await page.locator('.guide-load-status > span').first().textContent(),'Zenders · 1','An exhausted channel list shows the count without promising more channels');
 await page.locator('.guide-channel').first().focus();const focus=await page.locator(':focus').getAttribute('data-id');
 await page.evaluate(()=>{tunerState='available';onNativeEvent('tvListingsChanged',{});});await page.waitForSelector('.guide-program');assert((await page.locator('.guide-program').innerText()).includes('Journaal'));assert.equal(await page.locator(':focus').getAttribute('data-id'),focus);
 assert.equal(await page.locator('.catalog-warning').count(),0);assert.equal(await page.evaluate(()=>calls.filter(c=>c.indexOnly).length),1,'An EPG notification must not reload the whole channel list');
 assert.equal(await page.evaluate(()=>calls.filter(c=>c.channelIds).length),2,'New broadcast EPG appears without the five-minute cache delay');
 await page.evaluate(()=>{tunerState='restricted';onNativeEvent('tvListingsChanged',{});});await page.waitForSelector('.catalog-warning');assert((await page.locator('.catalog-warning').innerText()).includes('blokkeert toegang'));
 assert.equal(await page.locator('.guide-program').count(),0,'Withdrawn programmes disappear from the visible schedule');
 await page.locator('[data-action="browse:openSystem"]').click();assert.equal(await page.evaluate(()=>calls.filter(c=>c.action==='openSystemGuide').at(-1).sourceId),'tuner_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa');
 await page.locator('[data-action="live:tunerGuide"]').click();await page.locator('#tunerGuideFeed').click();await page.locator('[role=option]').filter({hasText:'Testgids'}).click();await page.locator('[data-action="live:tunerChannels"]').click();
 await page.locator('#modal [data-entry-id="bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"]').click();await page.locator('#modal [data-entry-id="one"]').focus();await page.keyboard.press('Enter');
 await page.waitForFunction(()=>matchStation==='one'&&document.activeElement?.dataset.entryId==='bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb');
 await page.keyboard.press('Escape');await page.locator('#tunerGuideFeed').waitFor();await page.keyboard.press('Escape');await page.locator('#modalScrim').waitFor({state:'hidden'});
 await page.evaluate(()=>{window.noChannels=true;onNativeEvent('tvListingsChanged',{channels:true});});await page.waitForFunction(()=>document.querySelectorAll('.guide-channel').length===0);
 assert.equal(await page.evaluate(()=>calls.filter(c=>['playLive','sonyNow'].includes(c.action)).length),0,'Reading the guide does not start playback or a channel scan');
 assert.deepEqual(errors,[]);
 console.log('Tuner guide: localized empty/denied states, automatic EPG refresh, stable focus and scoped TV-app action passed.');
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exit(1);});
