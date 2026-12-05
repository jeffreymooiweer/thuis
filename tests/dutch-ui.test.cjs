'use strict';
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path');
const {chromium}=require('../desktop/node_modules/playwright');
const out=path.resolve(__dirname,'../test-results/dutch-audit');fs.mkdirSync(out,{recursive:true});
const legacy=/\b(Continue Watching|Recently added|Your apps|View all|My watchlist|Make yourself at home|Choose what you|Loading|Connected|Disconnected|Unavailable|Settings|Back|Close|Cancel|Next|Previous|Done|Request status|Requested|Not requested|Available|Pending approval)\b/;
(async()=>{
  const browser=await chromium.launch({headless:true,executablePath:process.env.THUIS_CHROMIUM||'/usr/bin/chromium',args:['--no-sandbox']});
  const records=[],errors=[];
  try {
    const p=await browser.newPage({locale:'nl-NL',viewport:{width:1920,height:1080},reducedMotion:'reduce'});
    p.on('pageerror',e=>errors.push(e.message));
    const click=action=>require('./settings-navigation.cjs').click(p,action);
    async function audit(name,title,screenshot=false){
      console.log('Checking '+name);
      if(title){await p.locator('#modalTitle').waitFor();assert.equal(await p.locator('#modalTitle').textContent(),title,name);}
      const result=await p.evaluate(()=>{
        const root=document.getElementById('modalScrim').hidden?document.querySelector('main:not([hidden])'):document.getElementById('modal');
        const labels=[...root.querySelectorAll('[aria-label],[placeholder]')].flatMap(n=>[n.getAttribute('aria-label'),n.getAttribute('placeholder')]).filter(Boolean);
        return {text:root.innerText,labels,horizontalOverflow:root.scrollWidth>root.clientWidth+2};
      });
      assert(!legacy.test(result.text+'\n'+result.labels.join('\n')),name+' still contains an English control: '+result.text);
      assert(!result.horizontalOverflow,name+' is wider than its container');
      records.push({name,...result});
      if(screenshot)await p.screenshot({path:path.join(out,name+'.png')});
    }
    async function settings(){
      for(let i=0;i<8&&await p.locator('#modalScrim').isVisible();i++)await p.keyboard.press('Escape');
      await p.locator('.utilities [data-action="settings"]').click();
    }
    await p.goto(process.env.THUIS_PREVIEW_URL);await p.waitForFunction(()=>window.__thuis);await p.locator('#appRow .app-tile').first().waitFor();
    assert.equal(await p.locator('html').getAttribute('lang'),'nl');
    for(const [id,name]of [['navHome','start'],['navApps','apps'],['navLibrary','bibliotheek'],['navWatchlist','kijklijst'],['navSearch','zoeken'],['navLive','live-tv']]){
      await p.locator('#'+id).click();await audit(name,null,['start','zoeken','live-tv'].includes(name));
    }
    const pages=[['homeLayout','Startscherm en apps'],['displaySettings','Beweging en geluid'],['services','Diensten en bibliotheken'],['requestsSettings','Films en series aanvragen'],['discoverySettings','Zoeken buiten je bibliotheken'],['homeRowsSettings','Rijen beheren'],['visibleApps','Apps op Start'],['debloatPreferences','Opruimen via de computer'],['privacyFilter','Privacyfilter'],['screensaverSettings','Schermbeveiliging'],['homeBridge','Je Home-knop'],['stockHome','Oorspronkelijk startscherm?'],['about','Over Thuis'],['liveSettings','Live-tv-instellingen']];
    for(const [action,title]of pages){await settings();await click(action);await audit(action,title,['displaySettings','services','screensaverSettings'].includes(action));}
    for(const [width,height]of [[960,540],[1280,720],[1920,1080],[3840,2160]]){
      await p.setViewportSize({width,height});await settings();await audit('instellingen-'+height,'Instellingen',true);
      await click('displaySettings');await audit('weergave-'+height,'Beweging en geluid',true);
      await p.locator('#modal [data-action="previewStartup"]').focus();const box=await p.locator(':focus').boundingBox();assert(box.y>=0&&box.y+box.height<=height+1,'Focused setting remains visible at '+height);
    }
    await p.setViewportSize({width:1920,height:1080});
    for(const [parent,child,title]of [['homeLayout','heroSettings','Uitgelicht op Start'],['privacyFilter','filterDomains','Eigen domeinen'],['screensaverSettings','dreamPhotos','Eigen foto’s']]){
      await settings();await click(parent);await click(child);await audit(child,title);
    }
    await settings();await click('services');await p.locator('[data-action="service"][data-provider="emby"]').click();await audit('emby-koppelen','Koppelen: Emby',true);
    await settings();await click('services');await p.locator('[data-action="service"][data-provider="jellyfin"]').click();await audit('jellyfin-koppelen','Koppelen: Jellyfin');
    await settings();await click('requestsSettings');await p.locator('[data-action="requests:connectForm"][data-provider="overseerr"]').click();await audit('overseerr-koppelen','Koppelen: Overseerr',true);
    await settings();await click('requestsSettings');await p.locator('[data-action="requests:connectForm"][data-provider="ombi"]').click();await audit('ombi-koppelen','Koppelen: Ombi');
    await settings();await click('discoverySettings');await click('discover:tmdbForm');await audit('tmdb-koppelen','TMDB koppelen');
    await settings();await click('wizard');
    const steps=['Welkom bij Thuis','Je mediadiensten','Live tv','Zoeken en aanvragen','Je apps','Je startscherm','Klaar om te kijken'];
    for(const [i,title]of steps.entries()){await audit('wizard-'+(i+1),title,i===0);await click('wizardNext');}
    assert(await p.locator('#modalScrim').isHidden());
    await p.locator('#navHome').click();await p.locator('#heroDetails').click();await audit('titelgegevens',null,true);
    await click('browse:detailMore');await audit('meer-over-titel');await click('browse:cast');await audit('cast','Cast en makers');
    await settings();await p.keyboard.press('Escape');await p.locator('#navLibrary').click();await p.locator('#catalogSource').click();await audit('bibliotheek-kiezen','Bibliotheek kiezen');
    await settings();await p.keyboard.press('Escape');await p.locator('#navSearch').click();await p.locator('[data-action="browse:searchSources"]').click();await audit('zoekfilters','Zoekopties');
    // Native protocol values must remain stable while their displayed labels are Dutch.
    const q=await browser.newPage({locale:'nl-NL',viewport:{width:1920,height:1080},reducedMotion:'reduce'});
    q.on('pageerror',e=>errors.push(e.message));
    await q.addInitScript(()=>{
      window.calls=[];
      window.ThuisAndroid={request:(action,raw)=>{
        const a=JSON.parse(raw);calls.push({action,...a});if(action!=='mediaRequests')return;
        const data=a.op==='list'?{services:[{id:'overseerr',connected:true}]}:a.op==='search'?{items:[{id:'tv:42',title:'The English Title',type:'tv',status:'Not requested',year:'2026'}]}:['detail','inspect'].includes(a.op)?{id:a.id,title:'The English Title',summary:'Original provider description.',type:'tv',status:'Requested',seasons:[1]}:{items:[{title:'The English Title',status:'Pending approval'}]};
        setTimeout(()=>onNativeEvent('mediaRequests',{...data,requestId:a.requestId}),10);
      }};
    });
    await q.goto(process.env.THUIS_PREVIEW_URL);await q.waitForFunction(()=>window.__thuis);
    await q.evaluate(()=>onNativeEvent('apps',{apps:[],preferences:{config:ThuisConfig.migrate({},true)}}));
    await q.locator('.utilities [data-action="settings"]').click();await require('./settings-navigation.cjs').click(q,'requestsSettings');await q.locator('[data-action="requests:open"]').click();
    await q.evaluate(()=>__thuis.requests.openTitle('overseerr','tv:42',()=>__thuis.requests.handle('requests:open',{dataset:{}})));
    await q.waitForFunction(()=>document.getElementById('modal').innerText.includes('Aangevraagd'));
    assert.equal(await q.locator('[data-action="requests:prepare"]').count(),0,'Already requested state must still prevent a duplicate request');
    assert((await q.locator('#modal').innerText()).includes('The English Title'));assert((await q.locator('#modal').innerText()).includes('Original provider description.'));
    await q.locator('[data-action="requests:return"]').click();await q.locator('[data-action="requests:status"]').click();await q.waitForFunction(()=>document.getElementById('modal').innerText.includes('Wacht op goedkeuring'));
    assert.equal(await q.evaluate(()=>calls.filter(c=>c.op==='submit').length),0);
    assert.deepEqual(errors,[]);fs.writeFileSync(path.join(out,'screens.json'),JSON.stringify({screens:records.length,records,errors,requestStatesVerified:true},null,2));
    console.log(records.length+' Dutch screen states checked; provider text and request protocol states preserved.');
  }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exit(1);});
