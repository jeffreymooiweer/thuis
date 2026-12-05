'use strict';
// Remote-only navigation journeys through real UI layouts; native data is a local fixture.
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path');
const {chromium}=require('../desktop/node_modules/playwright');
const out=path.resolve(__dirname,'../test-results/navigation-audit');fs.mkdirSync(out,{recursive:true});
const url=process.env.THUIS_PREVIEW_URL||'http://127.0.0.1:8767';
async function fixture(p){await p.addInitScript(()=>{
 window.calls=[];window.emptySports=false;const source='src_'+'a'.repeat(32),send=(type,q,data)=>setTimeout(()=>onNativeEvent(type,{requestId:q.requestId,...data}),20);
 const movie=i=>({id:'plex:server:'+i,nativeId:'server:'+i,ratingKey:String(i),provider:'plex',libraryId:'1',title:'Film '+i,type:'movie',year:'2026',summary:('A story about a journey. ').repeat(45),art:'art/charge.webp',thumb:'art/charge.webp',posterArt:'art/charge.webp'});
 window.ThuisAndroid={request(action,raw){const q=JSON.parse(raw);calls.push({action,...q});
  if(action==='ready'){send('apps',q,{apps:Array.from({length:20},(_,i)=>({package:'fixture.app'+i,name:'App '+i})),preferences:{config:{version:2,wizard:{status:'done'},display:{animations:false},home:{},liveTv:{}}}});send('service',q,{provider:'plex',status:'connected',libraries:[{id:'1',name:'Films',type:'movie'}],recent:[movie(1),movie(2)],continuing:[movie(3)]});}
  if(action==='liveTv')send('liveTv',q,{sources:[{id:source,type:'xtream',name:'Local fixture'}]});
  if(action==='catalog'){
   if(q.op==='live'){
    const start=Math.floor(Date.now()/1800000)*1800000,all=Array.from({length:60},(_,i)=>({id:String(i+1).padStart(32,'0'),title:i>=55?'ESPN Extra '+(i-54):'Channel '+(i+1),number:String(i+1),group:i>=55?'NL | Sports':'NL | General',country:'NL',canPlay:true}));
    const channels=q.indexOnly?all.slice(q.offset,q.offset+48):all.filter(c=>(q.channelIds||[]).includes(c.id));
    const programs=q.indexOnly?[]:channels.flatMap(c=>{const i=+c.number-1;if(i===2)return[];const points=i===1?[0,30,60,90,180]:i===3?[0,180]:[0,60,120,180];return points.slice(0,-1).map((v,j)=>({id:c.id+'p'+j,channel:c.id,title:i>=55?'Football: Ajax vs PSV':'Programme '+c.number+'/'+j,summary:'Programme information.',start:start+v*60000,end:start+points[j+1]*60000}));});
    send('catalog',q,{channels,programs,indexOnly:q.indexOnly,start,end:start+10800000,next:q.indexOnly&&q.offset===0?48:-1,total:60});
   }else if(q.op==='detail')send('catalog',q,{items:[movie(q.id)],next:-1,total:1});
   else send('catalog',q,{items:Array.from({length:24},(_,i)=>movie(i+1)),next:-1,total:24});
  }
 }};
});}
const focused=p=>p.locator(':focus');
async function action(p,value){assert.equal(await focused(p).getAttribute('data-action'),value);}
async function key(p,k,n=1){for(let i=0;i<n;i++)await p.keyboard.press(k);}
async function close(p){for(let i=0;i<15&&await p.locator('#modalScrim').isVisible();i++)await key(p,'Escape');}
(async()=>{const b=await chromium.launch({headless:true,executablePath:process.env.THUIS_CHROMIUM||'/usr/bin/chromium',args:['--no-sandbox']});const checks=[],errors=[];try{
 for(const [locale,width,height]of [['nl-NL',1920,1080],['en-GB',1280,720],['ar',1920,1080]]){
  const p=await b.newPage({locale,viewport:{width,height},reducedMotion:'reduce'});p.setDefaultTimeout(6000);p.on('pageerror',e=>errors.push(e.message));await fixture(p);await p.goto(url);await p.waitForFunction(()=>window.__thuis?.setup.loaded);await p.waitForTimeout(160);
  const rtl=locale==='ar',left=rtl?'ArrowRight':'ArrowLeft',right=rtl?'ArrowLeft':'ArrowRight';
  await p.locator('#navLive').click();await p.waitForSelector('.guide-program');
  await p.locator('#liveTabs [data-value=sports]').focus();await key(p,'Enter');await key(p,right);await action(p,'browse:liveFilter');assert.equal(await p.locator('#liveTabs [data-value=sports]').getAttribute('aria-pressed'),'true');
  await key(p,right);await action(p,'browse:liveSource');await key(p,right);await action(p,'browse:liveMoreMenu');await key(p,right,8);await action(p,'browse:liveMoreMenu');await key(p,left,3);await action(p,'browse:liveTab');assert.equal(await focused(p).getAttribute('data-value'),'sports');
  await key(p,'ArrowUp');assert.equal(await focused(p).getAttribute('data-value'),'sports','Up at the header cannot move sideways');
  await p.waitForSelector('.sport-event,.sport-bundle-toggle');await key(p,'ArrowDown');assert(await focused(p).evaluate(n=>!!n.closest('#guideBody')));await key(p,'ArrowUp');assert.equal(await focused(p).getAttribute('data-value'),'sports');
  await key(p,right);await key(p,'Enter');assert(await p.locator('#guideQuery').isVisible());await key(p,'Escape');await action(p,'browse:liveFilter');
  await p.locator('#liveTabs [data-value=guide]').focus();await key(p,'Enter');await p.waitForSelector('.guide-program');
  await p.locator('#liveTools [data-action="browse:liveSource"]').focus();await key(p,'ArrowDown');assert(await focused(p).evaluate(n=>!!n.closest('#liveTime')));assert(!await focused(p).isDisabled());
  const timeAction=await focused(p).getAttribute('data-action');await key(p,'ArrowDown');assert(await focused(p).evaluate(n=>!!n.closest('[data-guide-key]')));await key(p,'ArrowUp');await action(p,timeAction);
  await p.locator('#liveTabs [data-value=guide]').focus();await key(p,'ArrowDown');await action(p,'browse:channel');await key(p,'ArrowUp');assert.equal(await focused(p).getAttribute('data-value'),'guide');
  // Different EPG lengths, missing metadata and a long programme keep the time column.
  await p.locator('.guide-row').first().locator('.guide-program').nth(1).focus();const time=await focused(p).evaluate(n=>(+n.dataset.start + +n.dataset.end)/2);
  await key(p,'ArrowDown');assert(await focused(p).evaluate((n,t)=>+n.dataset.start<=t&&+n.dataset.end>t,time),'Down follows the same time, not the button index');
  await key(p,'ArrowDown');await action(p,'browse:channel');await key(p,'ArrowDown');assert(await focused(p).evaluate((n,t)=>+n.dataset.start<=t&&+n.dataset.end>t,time),'Time survives missing programme metadata');
  await key(p,'ArrowUp',3);assert(await focused(p).evaluate((n,t)=>+n.dataset.start<=t&&+n.dataset.end>t,time));
  // A late EPG paint must preserve the selected programme and its vertical anchor.
  const id=await focused(p).getAttribute('data-id');await p.waitForTimeout(300);assert.equal(await focused(p).getAttribute('data-id'),id);
  await p.locator('.guide-channel').first().focus();await key(p,'ArrowDown',42);assert((await focused(p).getAttribute('data-id')).endsWith(String(43).padStart(32,'0')));await key(p,'ArrowUp',42);await key(p,'ArrowUp');assert.equal(await focused(p).getAttribute('data-value'),'guide');
  await p.locator('#liveTabs [data-value=sports]').focus();await key(p,'Enter');await key(p,right);await p.screenshot({path:path.join(out,'sport-to-tools-'+locale+'.png')});
  // No results is still a navigable screen, and clear-filter controls may disappear.
  await key(p,'Enter');await p.locator('#guideQuery').fill('Unfindable navigation programme');await key(p,'Enter');await p.waitForSelector('[data-action="browse:showAllChannels"]');await p.locator('#liveTools [data-action="browse:liveFilter"]').focus();await key(p,'ArrowDown');await action(p,'browse:clearLiveFilter');await key(p,'ArrowDown');await action(p,'browse:showAllChannels');await key(p,'ArrowUp');await action(p,'browse:clearLiveFilter');await key(p,'ArrowUp');await action(p,'browse:liveFilter');
  await p.locator('#liveClearFilters').focus();await key(p,'Enter');assert(await focused(p).evaluate(n=>n.classList.contains('focusable')&&!!n.offsetWidth&&!!n.offsetHeight),'Clearing filters keeps focus on a visible control');
  for(const [w,h]of [[960,540],[1280,720],[1920,1080],[3840,2160]]){await p.setViewportSize({width:w,height:h});await p.locator('#liveTabs [data-value=sports]').focus();await key(p,right);await action(p,'browse:liveFilter');await key(p,left);assert.equal(await focused(p).getAttribute('data-value'),'sports');}
  await p.setViewportSize({width,height});
  checks.push(locale+': both live tool groups, boundaries, modal return, tabs to content, lazy rows and timeline alignment');
  // Library header, tabs, tools and grid all connect in both vertical directions.
  await p.locator('#navLibrary').click();await p.waitForSelector('#libraryGrid .media-card');await p.locator('#catalogTabs button').last().focus();await key(p,'ArrowDown');assert(await focused(p).evaluate(n=>!!n.closest('#catalogTools')));await key(p,'ArrowUp');assert.equal(await focused(p).getAttribute('data-tab'),'collections');
  await p.locator('#libraryGrid .media-card').first().focus();await key(p,'ArrowUp');assert(await focused(p).evaluate(n=>!!n.closest('#catalogTools')));await key(p,'ArrowDown');assert(await focused(p).evaluate(n=>!!n.closest('#libraryGrid')));
  await key(p,'Enter');await p.waitForSelector('.detail-summary');await p.locator('.detail-summary').focus();await key(p,'ArrowDown');assert(await p.locator('.detail-summary').evaluate(n=>n.scrollTop>0));await key(p,'ArrowUp');await key(p,'ArrowDown',12);assert(await focused(p).evaluate(n=>!!n.closest('.modal-actions')));await key(p,'Escape');assert(await focused(p).evaluate(n=>!!n.closest('#libraryGrid')));
  checks.push(locale+': library toolbars, grid, scrollable synopsis and detail return');
  // Search headers connect across the screen; vertical movement stays in its column.
  await p.locator('#navSearch').click();await p.locator('#searchTabs button').first().focus();await key(p,left);await action(p,'browse:searchSources');await key(p,left);assert.equal(await focused(p).getAttribute('id'),'searchInput');await key(p,right);await action(p,'browse:searchSources');await key(p,right);assert.equal(await focused(p).getAttribute('data-value'),'all');
  await key(p,'ArrowDown');assert(await focused(p).evaluate(n=>!!n.closest('.search-stage')));await p.locator('#searchResults .focusable').first().focus();await key(p,left);assert(await focused(p).evaluate(n=>!!n.closest('#tvKeyboard')));await key(p,right);assert(await focused(p).evaluate(n=>!!n.closest('#searchResults')));
  await p.locator('#searchTabs button').nth(2).focus();await key(p,'ArrowDown');await key(p,'ArrowUp');assert.equal(await focused(p).getAttribute('data-value'),'series');
  await p.locator('#tvKeyboard [data-key=a]').focus();await key(p,'ArrowRight');assert.equal(await focused(p).getAttribute('data-key'),'b');await key(p,'ArrowLeft');assert.equal(await focused(p).getAttribute('data-key'),'a');await key(p,'ArrowDown',6);assert(await focused(p).evaluate(n=>!!n.closest('#searchKeyboard')));await key(p,'ArrowUp');assert(await focused(p).evaluate(n=>!!n.closest('#searchKeyboard')));
  await p.locator('#searchEntry [data-action="browse:searchSources"]').focus();await key(p,'Enter');await key(p,'Escape');await action(p,'browse:searchSources');
  await p.locator('.system-keyboard').focus();await key(p,right);assert(await focused(p).evaluate(n=>!!n.closest('#searchResults')));await key(p,left);assert(await focused(p).evaluate(n=>n.matches('.system-keyboard')));
  await p.screenshot({path:path.join(out,'search-navigation-'+locale+'.png')});
  checks.push(locale+': search input/options/tabs, keyboard/results, remembered filters, column confinement');
  // Real editable fields keep their caret controls; modal focus stays contained.
  await p.locator('.utilities [data-action=settings]').click();await require('./settings-navigation.cjs').click(p,'services');await p.locator('#modal [data-provider=emby]').click();await p.waitForTimeout(40);const inputs=p.locator('#modal input:visible');assert(await inputs.count()>0);await inputs.first().focus();await inputs.first().fill('server');await key(p,'ArrowLeft');assert(await focused(p).evaluate(n=>n.tagName==='INPUT'));await close(p);
  await p.close();
 }
 assert.deepEqual(errors,[]);fs.writeFileSync(path.join(out,'results.json'),JSON.stringify({checks,errors},null,2));console.log(checks.length+' navigation journeys passed');
}finally{await b.close();}})().catch(e=>{console.error(e);process.exit(1)});
