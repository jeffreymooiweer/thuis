'use strict';
const assert=require('node:assert/strict'),path=require('node:path'),fs=require('node:fs');
const {chromium}=require(process.env.THUIS_PLAYWRIGHT||'playwright'),{prepare}=require('./fixtures/desktop-ui.cjs');
const out=path.resolve(__dirname,'../../test-results/desktop-ux');fs.mkdirSync(out,{recursive:true});
(async()=>{
  const browser=await chromium.launch({headless:true,executablePath:process.env.THUIS_CHROMIUM||undefined,args:['--no-sandbox']});const checks=[],errors=[];
  const make=async(opts={})=>{const p=await browser.newPage({viewport:{width:1180,height:840},reducedMotion:'reduce'});p.setDefaultTimeout(5000);p.on('pageerror',e=>errors.push(e.message));await prepare(p,opts);return p;};
  try{
    const setup=await make({connected:false,adbReady:false});
    assert(await setup.locator('#adbDetails').getAttribute('open')!==null);assert(await setup.locator('#connect').isDisabled());
    await setup.locator('[data-pane=apps]').click();assert(await setup.locator('#connectionRequired').isVisible());assert(await setup.locator('#scanApps').isDisabled());
    await setup.locator('#goConnect').click();await setup.locator('#startGuide').click();await setup.locator('#nextGuide').click();
    assert.equal(await setup.locator('#guideStage').getAttribute('data-press-count'),'7');assert(await setup.locator('#pauseGuide').isDisabled());
    assert.equal((await setup.evaluate(()=>testCalls)).filter(c=>c[0]!=='devices').length,0);
    await setup.keyboard.press('Escape');assert.equal(await setup.evaluate(()=>document.activeElement.id),'startGuide');
    await setup.locator('#chooseAdb').click();assert(!(await setup.locator('#connect').isDisabled()));assert(await setup.locator('#adbDetails').getAttribute('open')===null);
    await setup.screenshot({path:path.join(out,'setup-en.png'),fullPage:true});checks.push('Missing tools, no-TV guidance, keyboard focus return, reduced-motion tutorial and no TV side effects');await setup.close();

    const page=await make();await page.locator('#inspect').click();await page.locator('[data-pane=apps]').click();assert(await page.locator('#previewDebloat').isDisabled());
    const size=await page.locator('#scanApps').boundingBox();assert(size.height<=46&&size.width<230,JSON.stringify(size));
    await page.locator('#scanApps').click();assert.equal(await page.locator('.package-row').count(),2);assert.equal(await page.locator('#selectionCount').innerText(),'2 selected');
    await page.locator('#packageSearch').fill('TV tips');assert.equal(await page.locator('.package-row').count(),1);assert.equal(await page.locator('#selectionCount').innerText(),'2 selected');
    await page.locator('#packageSearch').fill('');await page.locator('#packageFilter').selectOption('protected');assert(await page.locator('.package-row input').isDisabled());
    await page.locator('#packageFilter').selectOption('available');assert(await page.locator('[data-package="com.example.disabled"] input').isDisabled());
    await page.locator('#packageFilter').selectOption('suggested');await page.screenshot({path:path.join(out,'cleanup-en.png'),fullPage:true});
    await page.locator('#previewDebloat').click();assert.equal(await page.evaluate(()=>document.activeElement.id),'cancelDebloat');await page.keyboard.press('Escape');assert(!(await page.locator('#debloatDialog').isVisible()));assert(!(await page.evaluate(()=>testCalls)).some(c=>c[0]==='apply'));
    await page.locator('#previewDebloat').click();await page.locator('#cancelDebloat').click();assert(!(await page.evaluate(()=>testCalls)).some(c=>c[0]==='apply'));
    await page.locator('#clearSelection').click();assert(await page.locator('#previewDebloat').isDisabled());await page.locator('.package-row input').first().check();
    await page.locator('#previewDebloat').click();await page.locator('#applyDebloat').click();assert((await page.evaluate(()=>testCalls)).some(c=>c[0]==='apply'));assert(await page.locator('#restorePane').isVisible());assert(await page.locator('#measurements').isVisible());
    await page.locator('[data-pane=launcher]').click();assert(await page.locator('#measurements').isHidden());assert(await page.locator('#connectionCard').isHidden());assert(await page.locator('#homeCard').isHidden());
    checks.push('Compact scan, suggested-first results, locked essentials, selections survive filters, Escape/cancel never apply, explicit confirmation and isolated settings');

    await page.locator('[data-pane=apps]').click();await page.locator('#scanApps').click();await page.locator('#debloatPreset').selectOption('custom');assert(await page.locator('#scanResults').isHidden());assert(await page.locator('#previewDebloat').isDisabled());
    await page.locator('#scanApps').click();assert.equal(await page.locator('#packageFilter').inputValue(),'available');assert.equal(await page.locator('#selectionCount').innerText(),'0 selected');assert(await page.locator('#previewDebloat').isDisabled());
    await page.locator('.package-row input').first().check();await page.locator('#packageFilter').selectOption('selected');assert.equal(await page.locator('.package-row').count(),1);
    await page.evaluate(()=>testState.failScan=true);await page.locator('#scanApps').click();assert(await page.locator('#scanResults').isHidden());assert(await page.locator('#previewDebloat').isDisabled());assert((await page.locator('#message').innerText()).includes('disconnected'));
    await page.evaluate(()=>{testState.failScan=false;testState.scanning=true;});await page.locator('#scanApps').click();assert(await page.locator('#debloatPreset').isDisabled());assert(await page.locator('#appLanguage').isDisabled());await page.evaluate(()=>finishScan());await page.waitForFunction(()=>!document.querySelector('#scanApps').disabled);
    checks.push('Changing presets clears old plans; custom starts empty; scan failure removes stale results; busy operations lock conflicting actions');

    await page.locator('[data-pane=device]').click();await page.locator('#connectionDetails > summary').click();
    await page.evaluate(()=>{testState.devices=[{serial:'second-tv.local:5555',model:'Second TV',state:'device'}];testState.info={...testState.info,serial:'second-tv.local:5555',identity:'test-tv-2',model:'Second TV'};});
    await page.locator('#refresh').click();assert(await page.locator('#deviceCard').isHidden());await page.locator('[data-pane=apps]').click();assert(await page.locator('#connectionRequired').isVisible());assert(await page.locator('#scanResults').isHidden());assert(await page.locator('#previewDebloat').isDisabled());assert(await page.locator('#measurements').isHidden());
    checks.push('A device replaced by Refresh invalidates inspection, scan, selection, recovery and measured results');await page.close();

    const denied=await make({unauthorized:true,installed:false});await denied.locator('#address').fill('example-tv.local');await denied.locator('#connect').click();assert.equal(await denied.locator('#message').innerText(),'Allow USB/network debugging on the TV first.');assert(await denied.locator('#deviceCard').isHidden());assert(!(await denied.evaluate(()=>testCalls)).some(c=>c[0]==='install'));
    await denied.evaluate(()=>testState.devices[0].state='device');await denied.locator('#connect').click();assert(await denied.locator('#deviceCard').isVisible());assert(!(await denied.evaluate(()=>testCalls)).some(c=>c[0]==='install'));checks.push('Authorization prompt is respected; connecting a ready TV inspects it but never installs automatically');await denied.close();

    const animated=await browser.newPage({viewport:{width:1180,height:900},reducedMotion:'no-preference'});animated.on('pageerror',e=>errors.push(e.message));await prepare(animated,{language:'nl'});await animated.clock.install();await animated.locator('#startGuide').click();await animated.locator('#nextGuide').click();await animated.clock.runFor(1200);
    const before=await animated.locator('#guideStage').getAttribute('data-press-count');assert(+before>0&&+before<7);
    await animated.locator('#pauseGuide').click();await animated.clock.runFor(2000);assert.equal(await animated.locator('#guideStage').getAttribute('data-press-count'),before);
    await animated.screenshot({path:path.join(out,'guide-nl.png')});await animated.locator('#pauseGuide').click();await animated.clock.runFor(6000);assert.equal(await animated.locator('#guideStage').getAttribute('data-press-count'),'7');assert.equal(await animated.locator('#guideStepLabel').innerText(),'Stap 2 van 5');
    await animated.locator('#replayGuide').click();assert.equal(await animated.locator('#guideStage').getAttribute('data-press-count'),'0');
    await animated.locator('#guideSystem').selectOption('mi');assert((await animated.locator('#lessonPath').innerText()).includes('Productmodel'));await animated.locator('#nextGuide').click();assert((await animated.locator('#lessonPath').innerText()).includes('Account en beveiliging'));
    await animated.locator('#guideSystem').selectOption('android');await animated.locator('#guideMethod').selectOption('pair');assert((await animated.locator('#lessonPath').innerText()).includes('Apparaatvoorkeuren'));await animated.locator('#nextGuide').click();assert((await animated.locator('#lessonText').innerText()).includes('poort'));
    await animated.locator('#nextGuide').click();await animated.locator('#nextGuide').click();assert(!(await animated.locator('#guideDialog').isVisible()));assert.equal(await animated.evaluate(()=>document.activeElement.id),'pairAddress');assert.equal((await animated.evaluate(()=>testCalls)).filter(c=>c[0]!=='devices').length,0);
    checks.push('Real animation: seven presses, pause/resume, replay, no automatic step advance, Xiaomi/Android/pairing routes, form handoff without ADB');await animated.close();
    assert.deepEqual(errors,[]);fs.writeFileSync(path.join(out,'ux-results.json'),JSON.stringify({checks,errors,passed:true},null,2));console.log(checks.length+' extended desktop UX scenarios passed.');
  }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exit(1);});
