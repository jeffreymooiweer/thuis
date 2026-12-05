'use strict';
const assert=require('node:assert/strict'),{chromium}=require('../desktop/node_modules/playwright');
(async()=>{
 const browser=await chromium.launch({headless:true,executablePath:process.env.THUIS_CHROMIUM||'/usr/bin/chromium',args:['--no-sandbox']});
 try{
  const page=await browser.newPage({locale:'nl-NL',viewport:{width:1920,height:1080},reducedMotion:'reduce'}),errors=[];
  page.on('pageerror',e=>errors.push(e.message));
  await page.addInitScript(()=>{
   window.calls=[];
   window.ThuisAndroid={request:(action,raw)=>{
    const q=JSON.parse(raw);calls.push({action,...q});const send=(type,data)=>setTimeout(()=>onNativeEvent(type,data),25);
    if(action==='ready'){
     send('apps',{apps:[],preferences:{config:{version:2,wizard:{status:'done'},home:{}}}});
     for(const provider of ['emby','jellyfin'])send('service',{provider,status:'connected',libraries:[{id:'l',name:"Bibliotheek"}],recent:[],continuing:[]});
    }
    if(action==='liveTv')send('liveTv',{requestId:q.requestId,sources:[]});
    if(action==='catalog'&&q.op==='live'){
     const start=Math.floor(Date.now()/3600000)*3600000,all=Array.from({length:7},(_,i)=>({id:String(i),title:q.provider+' Channel '+i,number:String(i+1),group:i%2?'Sport':'News'}));
     const channels=q.channelIds?all.filter(c=>q.channelIds.includes(c.id)):all.slice(q.offset||0,(q.offset||0)+5);
     send('catalog',{requestId:q.requestId,provider:q.provider,channels,programs:q.indexOnly?[]:channels.map(c=>({id:'p'+c.id,channel:c.id,title:c.id==='2'?'Cup final':'Daily news',start,end:start+3600000})),start,end:start+10800000,total:7,next:q.channelIds||q.offset?-1:5});
    }
   }};
  });
  await page.goto(process.env.THUIS_PREVIEW_URL);await page.waitForFunction(()=>window.__thuis);await page.waitForTimeout(150);await page.locator('#navLive').click();
  await page.waitForFunction(()=>__thuis.browse.live.data?.channels.length===14&&__thuis.browse.live.data.programs.length===14);
  assert.equal(await page.evaluate(()=>new Set(__thuis.browse.live.data.channels.map(x=>x.id)).size),14);
  assert.equal(await page.locator('[data-action="browse:liveMore"],[data-action="browse:livePage"]').count(),0);
  await page.locator('[data-action="browse:liveFilter"]').click();await page.locator('#guideQuery').fill('Cup final');await page.locator('[data-action="browse:liveApplyFilter"]').click();
  assert.equal(await page.locator('.guide-row').count(),2);await page.locator('.guide-program').last().click();await page.locator('[data-action="browse:openLiveApp"]').click();
  assert.equal(await page.evaluate(()=>calls.filter(x=>x.action==='launchApp').at(-1).package),'org.jellyfin.androidtv');
  await page.locator('[data-action="browse:channelOptions"]').click();await page.locator('[data-action="browse:channelTop"]').click();assert.equal(await page.evaluate(()=>__thuis.browse.live.data.channels[0].sourceId),'jellyfin');
  await page.locator('.guide-program').first().click();await page.locator('[data-action="browse:channelOptions"]').click();await page.locator('[data-action="browse:channelHide"]').click();
  assert.equal(await page.locator('.guide-row').count(),1);assert.equal(await page.evaluate(()=>__thuis.setup.config.liveTv.hiddenChannels[0]),'jellyfin:2');
  await page.locator('[data-action="browse:clearLiveFilter"]').click();await page.locator('[data-action="browse:liveSource"]').click();await page.locator('.live-advanced summary').click();await page.locator('#guideGroup').click();await page.locator('.live-choice-option[data-value="Sport"]').click();await page.locator('#modal [data-action=close]').click();
  assert.equal(await page.locator('.guide-row').count(),6);
  await page.locator('[data-action="browse:clearLiveFilter"]').click();
  assert.equal(await page.evaluate(()=>__thuis.browse.live.data.total),13);assert(await page.evaluate(()=>calls.some(x=>x.indexOnly&&x.offset===5)));
  assert.deepEqual(errors,[]);console.log('Combined guide: source identity, programme search, custom filters, handoff, pinning, hidden channels and automatic continuation passed.');
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exit(1)});
