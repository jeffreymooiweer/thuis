'use strict';
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path');
const {chromium}=require('playwright'),{prepare}=require('./fixtures/desktop-ui.cjs');
const {catalog}=require('../src/google-services.cjs');
const out=path.resolve(__dirname,'../../test-results/google-services/ui');fs.mkdirSync(out,{recursive:true});
const SETUP='com.google.android.tungsten.setupwraith',GMS='com.google.android.gms',STORE='com.android.vending';
async function fixture(page,language='en'){
 await prepare(page,{language,startupAssist:true});
 await page.evaluate(catalog=>{
  const copy=v=>JSON.parse(JSON.stringify(v));
  testState.googleRows=catalog.map(c=>({...c,name:ThuisI18n.t(c.name),impact:ThuisI18n.t(c.impact),disabled:c.package==='com.android.vending'}));
  testState.googlePlan=null;testState.googleSession=null;testState.info.replacement={status:'active',name:'Google TV',canRestore:true,startupAssist:true};
  Object.assign(window.thuis,{
   googleInventory:async id=>{testCalls.push(['googleInventory',id]);return {device:'Example Google TV',rows:copy(testState.googleRows),session:copy(testState.googleSession)};},
   googlePreview:async(id,selection)=>{
    testCalls.push(['googlePreview',id,selection]);if(testState.failGooglePreview)throw Error('Make Home your home screen and disable the original launcher first.');
    const changes=testState.googleRows.filter(c=>selection.includes(c.package)),plan={id:'google-plan',core:changes.some(c=>c.group==='core'),setup:changes.some(c=>c.setup),network:'unknown',changes};testState.googlePlan=plan;return copy(plan);
   },
   googleDiscard:async token=>{testCalls.push(['googleDiscard',token]);testState.googlePlan=null;},
   googleApply:async(id,token)=>{
    testCalls.push(['googleApply',id,token]);const plan=testState.googlePlan;testState.googleSession={count:plan.changes.length,core:plan.core,canRestore:true,changes:plan.changes,status:testState.failGoogleApply?'needsReview':'active'};testState.info.googleServices=copy(testState.googleSession);testState.googlePlan=null;
    if(testState.failGoogleApply)throw Error('TV disconnected. Reconnect and restore Google services.');
    for(const row of testState.googleRows)if(plan.changes.some(c=>c.package===row.package))row.disabled=true;
    return {message:ThuisI18n.t('The selected Google services are disabled. Test your apps and restart the TV when convenient. Restore is available here.')};
   },
   googleRestore:async id=>{testCalls.push(['googleRestore',id]);testState.googleSession=null;testState.info.googleServices=null;return {message:ThuisI18n.t('Your previous Google-service settings were restored.')};}
  });
 },catalog);
 await page.locator('#inspect').click();await page.locator('[data-pane=apps]').click();
}
async function settle(p){await p.waitForFunction(()=>!document.querySelector('#activity').classList.contains('busy'));}
async function open(p){await p.locator('#openGoogle').click();await p.locator('#googleDialog').waitFor({state:'visible'});await settle(p);}
const item=(p,pkg)=>p.locator('#googleList input[value="'+pkg+'"]');
(async()=>{
 const browser=await chromium.launch({headless:true,executablePath:process.env.THUIS_CHROMIUM||'/usr/bin/chromium',args:['--no-sandbox']});
 const errors=[],results=[];
 try{
  const p=await browser.newPage({viewport:{width:1180,height:840},reducedMotion:'reduce'});p.on('pageerror',e=>errors.push(e.message));p.setDefaultTimeout(5000);await fixture(p);await open(p);
  assert.equal(await p.locator('#googleList input:checked').count(),0);assert(await p.locator('#googleContinue').isDisabled());assert(await item(p,STORE).isDisabled());await p.keyboard.press('Escape');assert(await p.locator('#googleDialog').isHidden());assert(!(await p.evaluate(()=>testCalls)).some(c=>['googleApply','googleRestore','launch'].includes(c[0])));results.push('Opening, scanning and cancelling do not change the TV; no selection is prechecked');
  await open(p);await item(p,SETUP).check();await item(p,GMS).check();await p.locator('#googleContinue').click();await settle(p);assert(await p.locator('#googleApply').isEnabled());assert(await p.locator('#googleSetupNotice').isVisible());assert(await p.locator('#googleNetworkNotice').isVisible());assert(!(await p.evaluate(()=>testCalls)).some(c=>c[0]==='googleApply'));await p.locator('#googleReviewBack').click();assert(await item(p,SETUP).isChecked());assert(await item(p,GMS).isChecked());await p.locator('#googleContinue').click();await settle(p);await p.locator('#googleApply').click();await settle(p);
  assert(await p.locator('#googleRestoreReview').isVisible());assert((await p.evaluate(()=>testState.googleSession)).core);assert.equal((await p.evaluate(()=>testCalls)).filter(c=>c[0]==='googleApply').length,1);await p.locator('#closeGoogle').click();await p.locator('[data-pane=restore]').click();assert(await p.locator('#restore').isDisabled());assert(await p.locator('#googleRestoreFirst').isVisible());await p.locator('#openGoogleRestore').click();await settle(p);await p.locator('#googleRestoreReview').click();assert.equal((await p.evaluate(()=>testCalls)).filter(c=>c[0]==='googleRestore').length,0);await p.locator('#googleRestoreApply').click();await settle(p);assert.equal((await p.evaluate(()=>testCalls)).filter(c=>c[0]==='googleRestore').length,1);await p.locator('#closeGoogle').click();assert(await p.locator('#restore').isEnabled());results.push('Explicit review/apply, preserved selection on Back, saved restore and correct launcher restore ordering');
  await p.locator('[data-pane=apps]').click();await open(p);await p.locator('#googleSelectAll').click();const selectable=await p.locator('#googleList input:not(:disabled)').count();assert.equal(await p.locator('#googleList input:checked').count(),selectable);assert(!(await item(p,STORE).isChecked()));await p.locator('#googleSelectAll').click();assert.equal(await p.locator('#googleList input:checked').count(),0);await p.locator('#closeGoogle').click();results.push('Select all includes only available services and can be cleared');
  await p.evaluate(()=>{testState.googleRows.forEach(r=>r.disabled=false);testState.failGooglePreview=true;});await open(p);await item(p,GMS).check();await p.locator('#googleContinue').click();await settle(p);assert((await p.locator('#googleFeedback').textContent()).includes('home screen'));assert(await p.locator('#googleDialog').isVisible());assert(await p.locator('#googleApply').isHidden());await p.locator('#closeGoogle').click();results.push('Prerequisite failure is visible inside the dialog and leaves selection editable');
  await p.evaluate(()=>{testState.failGooglePreview=false;testState.failGoogleApply=true;});await open(p);await item(p,GMS).check();await p.locator('#googleContinue').click();await settle(p);await p.locator('#googleApply').click();await settle(p);assert((await p.locator('#googleFeedback').textContent()).includes('disconnected'));assert(await p.locator('#googleRestoreReview').isEnabled());assert((await p.locator('#googleList').textContent()).includes('did not finish'));await p.locator('#closeGoogle').click();results.push('Interrupted apply retains a visible recovery action without automatic retry');
  await p.evaluate(()=>{testState.failGoogleApply=false;testState.googleSession=null;testState.info.googleServices=null;});await open(p);await item(p,SETUP).check();await p.locator('#googleContinue').click();await settle(p);await p.evaluate(()=>{document.querySelector('#device').value='';document.querySelector('#device').dispatchEvent(new Event('change'));});assert(await p.locator('#googleDialog').isHidden());assert(await p.locator('#googleApply').isDisabled());results.push('Changing the device invalidates the review and closes the dialog');await p.close();
  const languages=require('../../i18n/languages.json');
  for(const language of languages){
   const page=await browser.newPage({viewport:{width:900,height:680},reducedMotion:'reduce'});page.setDefaultTimeout(5000);page.on('pageerror',e=>errors.push(language.code+': '+e.message));await fixture(page,language.code);await open(page);
   const fit=()=>page.locator('#googleDialog').evaluate(d=>{const r=d.getBoundingClientRect(),actions=d.querySelector('.dialog-actions').getBoundingClientRect();return d.scrollWidth<=d.clientWidth+1&&r.left>=0&&r.right<=innerWidth+1&&r.top>=0&&r.bottom<=innerHeight&&actions.bottom<=innerHeight&&actions.top>0;});
   assert(await fit(),language.code+' selection overflow');assert((await page.locator('#googleScroll').evaluate(el=>el.scrollHeight>el.clientHeight)),'List must scroll, not the footer');
   if(['en','nl'].includes(language.code))await page.screenshot({path:path.join(out,'selection-'+language.code+'.png')});
   await page.locator('#googleSelectAll').click();await page.locator('#googleContinue').click();await settle(page);assert(await fit(),language.code+' review overflow');
   const important=await page.locator('#googleSetupNotice').evaluate(el=>{const r=el.getBoundingClientRect(),parent=document.querySelector('#googleScroll').getBoundingClientRect();return r.top>=parent.top&&r.bottom<=parent.bottom;});assert(important,language.code+' critical Setup effects need to be visible before scrolling');
   if(['en','nl','ar','ta'].includes(language.code))await page.screenshot({path:path.join(out,'review-'+language.code+'.png')});
   if(language.code==='nl'){assert.equal(await page.locator('#googleTitle').textContent(),'Google-diensten controleren');assert((await page.locator('#googleCoreNotice').textContent()).includes('Thuis'));}
   await page.close();
  }
  assert.deepEqual(errors,[]);fs.writeFileSync(path.join(out,'results.json'),JSON.stringify({results,languages:languages.length,errors},null,2));console.log(results.length+' Google services UI journeys and '+languages.length+' language layouts passed.');
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
