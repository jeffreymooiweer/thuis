'use strict';
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path');
const {chromium}=require(process.env.THUIS_PLAYWRIGHT||'playwright'),{prepare}=require('./fixtures/desktop-ui.cjs');
const root=path.resolve(__dirname,'../..'),out=path.join(root,'test-results/desktop-ux'),languages=require('../../i18n/languages.json');
(async()=>{const browser=await chromium.launch({headless:true,executablePath:process.env.THUIS_CHROMIUM||undefined,args:['--no-sandbox']});const results=[],errors=[];
 try{for(const language of languages){
  const page=await browser.newPage({viewport:{width:900,height:680},reducedMotion:'reduce'});page.setDefaultTimeout(5000);page.on('pageerror',e=>errors.push(language.code+': '+e.message));await prepare(page,{language:language.code});
  assert.equal(await page.locator('html').getAttribute('lang'),language.code);
  assert.equal(await page.locator('#brandHome [data-brand-text]').textContent(),language.intro);
  assert.equal(await page.title(),await page.evaluate(()=>ThuisI18n.t('Thuis Desktop')));
  assert(await page.locator('#brandHome').evaluate(n=>{const b=n.getBoundingClientRect(),p=n.parentElement.getBoundingClientRect();return b.left>=p.left&&b.right<=p.right&&n.scrollWidth<=n.clientWidth+1;}),language.code+' wordmark overflow');
  await page.locator('#startGuide').click();await page.locator('#nextGuide').click();
  assert.equal(await page.locator('.lesson-brand [data-brand-text]').textContent(),language.intro);
  assert.equal(await page.locator('#brandHome').getAttribute('dir'),language.dir);
  const fit=await page.evaluate(()=>{const d=document.querySelector('#guideDialog'),b=document.querySelector('#nextGuide').getBoundingClientRect();return {page:document.documentElement.scrollWidth<=innerWidth+1,modal:d.scrollWidth<=d.clientWidth+1,next:b.bottom<=innerHeight&&b.top>=0};});assert(fit.page&&fit.modal&&fit.next,JSON.stringify({language:language.code,fit}));
  if(['nl','ar','ta','de'].includes(language.code))await page.screenshot({path:path.join(out,'guide-'+language.code+'-900.png')});
  await page.locator('#closeGuide').click();await page.locator('#inspect').click();await page.locator('[data-pane=apps]').click();await page.locator('#scanApps').click();
  assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),language.code+' cleanup overflow');
  await page.locator('#previewDebloat').click();const dialogFit=await page.locator('#debloatDialog').evaluate(d=>d.scrollWidth<=d.clientWidth+1);assert(dialogFit,language.code+' review overflow');await page.locator('#cancelDebloat').click();
  if(language.code==='nl')await page.screenshot({path:path.join(out,'cleanup-nl-900.png'),fullPage:true});
  results.push({language:language.code,guide:fit,cleanup:true,review:true});await page.close();
 }assert.deepEqual(errors,[]);fs.writeFileSync(path.join(out,'locale-layouts.json'),JSON.stringify({results,errors},null,2));console.log(results.length+' languages: guide, cleanup and review fit at 900 × 680, including RTL.');
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exit(1);});
