'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const {execFileSync} = require('node:child_process');
const { chromium } = require('../desktop/node_modules/playwright');
(async () => {
  const browser = await chromium.launch({executablePath:process.env.THUIS_CHROMIUM,args:['--no-sandbox']});
  const generated = fs.mkdtempSync(path.join(os.tmpdir(),'thuis-webview-test-'));
  try {
    async function scene(name,payload={},legacy=false) {
      const page = await browser.newPage({locale:'nl-NL', reducedMotion:'reduce'});
      if (legacy) {
        execFileSync(process.execPath,[path.join(__dirname,'../tools/build-tv-screens.cjs'),generated]);
        await page.addInitScript(() => {
          delete Object.hasOwn;
          delete Object.fromEntries;
          delete Element.prototype.replaceChildren;
          delete DocumentFragment.prototype.replaceChildren;
          delete Array.prototype.at;
          delete Array.prototype.flat;
          delete Array.prototype.flatMap;
        });
        await page.route('**/*.js', route => {
          const file=path.join(generated,'legacy',new URL(route.request().url()).pathname);
          return fs.existsSync(file) ? route.fulfill({path:file,contentType:'text/javascript'}) : route.continue();
        });
      }
      await page.addInitScript(() => {
        window.calls=[];
        window.ThuisAndroid={language:()=>JSON.stringify({preference:'nl',systemLanguages:['nl-NL']}),request(name,raw) {
          const value=JSON.parse(raw);calls.push({name,value});
          if(name==='ready')setTimeout(()=>onNativeEvent('apps',{apps:[],preferences:{config:{version:2,language:'nl',wizard:{status:'done'},home:{}}}}),0);
        }};
      });
      await page.goto(process.env.THUIS_PREVIEW_URL);
      await page.waitForFunction(()=>window.__thuis?.setup.loaded);
      await page.evaluate(([key, data])=>window.__thuis.openNativePage(key,data),[name,payload]);
      return page;
    }
    for(const [route,header] of [['live','#navLive'],['search','#navSearch']]){
      const page=await scene(route);
      await page.locator(header).focus();await page.evaluate(()=>__thuis.focusNativePage());
      assert(await page.locator(':focus').evaluate(n=>!!n.closest('main')&&!n.closest('#sideNav')));
      assert(!(await page.locator('#screen').evaluate(n=>n.classList.contains('nav-open'))));
      await page.keyboard.press('Escape');await page.waitForFunction(()=>calls.some(c=>c.name==='nativeHome'));
      await page.close();
    }
    const detail=await scene('nativeDetail',{id:'plex:42',provider:'plex',nativeId:'42',title:'Proeffilm',type:'movie',year:2022});
    await detail.locator('#modal.details-modal').waitFor();
    assert((await detail.locator('#modal').innerText()).includes('Proeffilm'));
    await detail.keyboard.press('Escape');
    await detail.waitForFunction(()=>calls.some(c=>c.name==='nativeHome'));
    assert.equal(await detail.evaluate(()=>calls.filter(c=>c.name==='nativeHome').length),1);
    await detail.close();

    const settings=await scene('settings');
    await settings.locator('#modal [data-action=helpSettings]').click();
    const updates=settings.locator('#modal [data-action=launcherUpdates]');
    await updates.focus();
    await settings.keyboard.press('Enter');
    await settings.waitForFunction(()=>calls.some(c=>c.name==='launcherUpdates'&&c.value.op==='open'));
    const inline=settings.locator('#launcherUpdateDetails'),check=settings.locator('#launcherUpdateCheck'),install=settings.locator('#launcherUpdateInstall');
    assert(await inline.isVisible());
    assert.equal(await updates.getAttribute('aria-expanded'),'true');
    const automatic=settings.getByRole('switch',{name:/Automatisch controleren op updates/});
    const experimental=settings.getByRole('switch',{name:/Experimentele updates/});
    const reply=(available,message,busy=false,automaticChecks=true,experimentalUpdates=true,installBusy=false)=>settings.evaluate(payload=>onNativeEvent('launcherUpdateState',payload),
      {installed:'0.7.1-dev48',available,message,busy,automaticChecks,experimentalUpdates,installBusy});
    await reply('','Je hebt de nieuwste versie.');
    assert.equal(await settings.locator('#modalTitle').innerText(),'Hulp en uitleg');
    assert.equal(await install.isVisible(),false);
    assert.equal(await automatic.getAttribute('aria-checked'),'true');
    assert.equal(await experimental.getAttribute('aria-checked'),'true');
    await experimental.focus();await settings.keyboard.press('Enter');
    assert(await settings.evaluate(()=>calls.some(c=>c.value.op==='setExperimental'&&c.value.enabled===false)));
    await reply('','',false,true,false);
    assert.equal(await experimental.getAttribute('aria-checked'),'false');
    assert.equal(await settings.locator(':focus').getAttribute('id'),'launcherExperimentalUpdates');
    await settings.keyboard.press('Enter');
    assert(await settings.evaluate(()=>calls.some(c=>c.value.op==='setExperimental'&&c.value.enabled===true)));
    await reply('','Je hebt de nieuwste versie.');
    await automatic.focus();await settings.keyboard.press('Enter');
    assert(await settings.evaluate(()=>calls.some(c=>c.name==='launcherUpdates'&&c.value.op==='setAutomatic'&&c.value.enabled===false)));
    await reply('','',false,false);
    assert.equal(await automatic.getAttribute('aria-checked'),'false');
    assert.equal(await settings.locator(':focus').getAttribute('id'),'launcherAutomaticUpdates');
    await check.focus();await settings.keyboard.press('Enter');
    assert(await settings.evaluate(()=>calls.some(c=>c.value.op==='check')));
    await reply('0.7.0-dev49','Er is een nieuwe versie beschikbaar.',false,false);
    assert((await inline.innerText()).includes('0.7.0-dev49'));
    assert.equal(await settings.locator(':focus').getAttribute('id'),'launcherUpdateCheck');
    await automatic.focus();await settings.keyboard.press('Enter');
    assert(await settings.evaluate(()=>calls.some(c=>c.name==='launcherUpdates'&&c.value.op==='setAutomatic'&&c.value.enabled===true)));
    await reply('0.7.0-dev49','Er is een nieuwe versie beschikbaar.');
    assert.equal(await automatic.getAttribute('aria-checked'),'true');
    await install.focus();await settings.keyboard.press('Enter');
    await reply('0.7.0-dev49','De update wordt gedownload en gecontroleerd…',true,true,true,true);
    assert.equal(await experimental.getAttribute('aria-disabled'),'true');
    await settings.keyboard.press('Enter');
    assert.equal(await settings.evaluate(()=>calls.filter(c=>c.value.op==='install').length),1);
    await reply('0.7.0-dev49','De update kon niet worden geïnstalleerd.');
    assert.equal(await install.getAttribute('aria-disabled'),'false');
    await settings.keyboard.press('Escape');
    assert.equal(await inline.isVisible(),false);
    assert.equal(await settings.locator(':focus').getAttribute('id'),'launcherUpdateToggle');
    assert(await settings.evaluate(()=>calls.some(c=>c.value.op==='close')));
    await reply('0.7.0-dev49','Late result');
    assert.equal(await inline.isVisible(),false);
    await settings.keyboard.press('Escape');
    await settings.locator('#modal [data-action=services]').click();
    assert.equal(await settings.evaluate(()=>calls.some(c=>c.name==='nativeHome')),false);
    await settings.keyboard.press('Escape');
    assert(await settings.locator('#modal [data-action=services]').isVisible());
    await settings.keyboard.press('Escape');
    await settings.waitForFunction(()=>calls.some(c=>c.name==='nativeHome'));
    let returns = 1;
    for (const route of ['settings','live','settings']) {
      await settings.evaluate(name=>{
        window.__thuis.suspendNativePage();
        window.__thuis.beginNativePage();
        window.__thuis.openNativePage(name,{});
      },route);
      if(route==='settings'){
        assert(await settings.locator('#modal [data-action=services]').isVisible());
        assert.equal(await settings.locator('#homeView').isVisible(),false);
        assert.equal(await settings.locator('#startup').isVisible(),false);
        await settings.keyboard.press('Escape');
      }else{
        assert(await settings.locator('#liveView').isVisible());
        await settings.locator('#navApps').click();
      }
      await settings.waitForFunction(n=>calls.filter(c=>c.name==='nativeHome').length===n,++returns);
    }
    await settings.close();

    const child=await scene('helpSettings',{settingsParent:true,updatesExpanded:true});
    const parent=child.locator('#modal [data-action=sheetBack]');
    assert.equal(await parent.getAttribute('aria-label'),'Terug naar Instellingen');
    assert(await child.locator('#launcherUpdateDetails').isVisible());
    await child.locator('#modal [data-action=about]').click();
    await child.keyboard.press('Escape');
    assert(await child.locator('#modal [data-action=about]').isVisible());
    assert.equal(await child.evaluate(()=>calls.some(c=>c.name==='nativeHome')),false);
    await parent.focus();
    await child.keyboard.press('Enter');
    await child.waitForFunction(()=>calls.some(c=>c.name==='nativeHome' && !c.value.screen));
    await child.close();

    const guide=await scene('live');
    await guide.locator('#liveView').waitFor();
    await guide.locator('[data-action="browse:liveMoreMenu"]').click();
    await guide.keyboard.press('Escape');
    assert.equal(await guide.evaluate(()=>calls.some(c=>c.name==='nativeHome')),false);
    await guide.locator('#navApps').click();
    await guide.waitForFunction(()=>calls.some(c=>c.name==='nativeHome'&&c.value.screen==='apps'));
    await guide.close();

    const factory=await scene('displaySettings',{},true);
    await factory.locator('#modal.display-modal').waitFor();
    assert.equal(await factory.locator('#modalTitle').innerText(),'Beweging en geluid');
    assert(await factory.locator('#modal [role=switch]').count()>0);
    assert(await factory.evaluate(()=>!Object.hasOwn({},'toString') && Object.hasOwn({toString:0},'toString')));
    await factory.keyboard.press('Escape');
    await factory.waitForFunction(()=>calls.some(c=>c.name==='nativeHome'));
    await factory.close();
    console.log('PASS detail, nested settings, Live TV and the factory WebView scripts across the native bridge');
  } finally {await browser.close();fs.rmSync(generated,{recursive:true,force:true});}
})().catch(err=>{console.error(err);process.exit(1);});
