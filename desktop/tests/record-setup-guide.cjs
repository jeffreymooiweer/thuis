'use strict';
// Records the actual renderer guide with a fake device API; never contacts a TV.
const fs=require('node:fs'),path=require('node:path');
const {chromium}=require(process.env.THUIS_PLAYWRIGHT||'playwright'),{prepare}=require('./fixtures/desktop-ui.cjs');
const out=path.resolve(__dirname,'../../test-results/desktop-ux');
(async()=>{const browser=await chromium.launch({headless:true,executablePath:process.env.THUIS_CHROMIUM||undefined,args:['--no-sandbox']});
 try{const context=await browser.newContext({viewport:{width:1180,height:900},recordVideo:{dir:path.join(out,'recordings'),size:{width:1180,height:900}},reducedMotion:'no-preference'});const page=await context.newPage();await prepare(page,{language:'nl',connected:false});
  await page.locator('#startGuide').click();await page.waitForTimeout(3900);await page.locator('#nextGuide').click();await page.waitForTimeout(5400);await page.screenshot({path:path.join(out,'guide-nl.png')});
  for(let i=0;i<3;i++){await page.locator('#nextGuide').click();await page.waitForTimeout(3700);}
  const calls=await page.evaluate(()=>testCalls);if(calls.some(c=>c[0]!=='devices'))throw Error('Guide unexpectedly invoked a device operation');
  const video=page.video();await context.close();await video.saveAs(path.join(out,'desktop-setup-guide-nl.webm'));
  const preview=await browser.newPage({viewport:{width:1180,height:1150},reducedMotion:'reduce'});await prepare(preview,{language:'nl'});await preview.locator('#inspect').click();await preview.locator('[data-pane=apps]').click();await preview.locator('#scanApps').click();await preview.evaluate(()=>window.scrollTo(0,0));await preview.screenshot({path:path.join(out,'cleanup-nl.png')});await preview.close();
  console.log('Recorded the offline guide; fake ADB only.');
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exit(1);});
