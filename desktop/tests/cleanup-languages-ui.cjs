'use strict';
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path'),{chromium}=require('playwright'),{prepare}=require('./fixtures/desktop-ui.cjs');
(async()=>{const browser=await chromium.launch({headless:true,executablePath:'/usr/bin/chromium',args:['--no-sandbox']});const reports=[],errors=[];
try{for(const language of require('../../i18n/languages.json')){
 const page=await browser.newPage({viewport:{width:900,height:680},reducedMotion:'reduce'});page.on('pageerror',e=>errors.push(e.message));await prepare(page,{language:language.code});await page.locator('#inspect').click();await page.locator('[data-pane=apps]').click();await page.locator('#scanApps').click();await page.locator('.package-open').first().click();
 assert.equal(await page.locator('#itemDialog').getAttribute('open'),'');assert(await page.locator('#itemDialog').evaluate(n=>n.scrollWidth<=n.clientWidth),language.code+' detail overflow');assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),language.code+' page overflow');
 // Tab navigation remains inside the modal, even in RTL languages.
 for(let i=0;i<8;i++){await page.keyboard.press('Tab');assert(await page.evaluate(()=>document.querySelector('#itemDialog').contains(document.activeElement)),language.code+' focus escaped');}
 if(['en','ar','ja'].includes(language.code))await page.screenshot({path:path.resolve(__dirname,'../../test-results/cleanup-ux/details-'+language.code+'.png')});
 await page.keyboard.press('Escape');await page.locator('#privacyFindings button').last().click();assert(await page.locator('#itemDialog').evaluate(n=>n.scrollWidth<=n.clientWidth));reports.push(language.code);await page.close();
}assert.deepEqual(errors,[]);fs.writeFileSync(path.resolve(__dirname,'../../test-results/cleanup-ux/language-ui-results.json'),JSON.stringify({languages:reports,errors},null,2));console.log(reports.length+' cleanup language layouts and keyboard focus passed.');}finally{await browser.close();}})().catch(e=>{console.error(e);process.exitCode=1;});
