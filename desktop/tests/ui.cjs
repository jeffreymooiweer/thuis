'use strict';
const assert=require('node:assert/strict');
const path=require('node:path');
const fs=require('node:fs');
const {chromium}=require(process.env.THUIS_PLAYWRIGHT||'playwright');
const out=path.resolve(__dirname,'../../test-results/desktop');fs.mkdirSync(out,{recursive:true});
(async()=>{
  const browser=await chromium.launch({headless:true,executablePath:process.env.THUIS_CHROMIUM||undefined,args:['--no-sandbox']});
  try{
    const page=await browser.newPage({viewport:{width:1180,height:840},reducedMotion:'reduce'});const errors=[];page.on('pageerror',e=>errors.push(e.message));
    await page.addInitScript(()=>{
      window.testCalls=[];
      const info={serial:'example-tv.local:5555',manufacturer:'Example',model:'Google TV',sdk:31,android:'12',display:{physical:{width:3840,height:2160},effective:{width:1920,height:1080},override:{width:1920,height:1080}},compatible:true,installed:false,backup:null};
      const devices=[{serial:info.serial,model:'Example TV',state:'device'}];
      window.thuis={status:async()=>({version:'0.3.0',adbReady:true,release:{version:'0.3.0'}}),devices:async()=>devices,onProgress:()=>{},
        connect:async address=>{window.testCalls.push(['connect',address]);return devices;},
        inspect:async()=>({...info}),install:async()=>{info.installed=true;info.backup={originalHome:'com.example/.Home'};return {...info};},
        launch:async(id,page)=>{window.testCalls.push(['launch',id,page]);return {message:'Opened on TV.'};},
        activate:async(id,allowed)=>{window.testCalls.push(['activate',id,allowed]);return {message:'Home opens Thuis.'};},
        restore:async()=>({message:'Original home screen restored.'}),debloatHistory:async()=>[],
        pair:async(address,code)=>{window.testCalls.push(['pair',address,code]);if(code==='654321')return {message:'Paired'};throw new Error('Pairing code expired.');}
      };
    });
    await page.goto('file://'+path.resolve(__dirname,'../src/ui/index.html'));await page.waitForTimeout(100);
    assert(await page.locator('#deviceCard').isHidden());await page.screenshot({path:path.join(out,'connect.png')});
    await page.locator('#inspect').click();await page.locator('#deviceCard').waitFor({state:'visible'});
    assert(!(await page.locator('#facts').innerText()).includes('resolution'));assert.equal(await page.locator('#display').innerText(),'Appearance and performance');assert(await page.locator('#homeCard').isHidden());
    await page.locator('#install').click();await page.locator('#homeCard').waitFor({state:'visible'});
    await page.locator('#activate').click();assert((await page.evaluate(()=>window.testCalls)).some(c=>c[0]==='activate'&&c[2]===false));
    await page.locator('#homeCard summary').click();await page.locator('#allowBridge').check();await page.locator('#activate').click();assert((await page.evaluate(()=>window.testCalls)).some(c=>c[0]==='activate'&&c[2]===true));
    await page.locator('[data-pane=launcher]').click();await page.locator('#display').click();assert((await page.evaluate(()=>window.testCalls)).some(c=>c[0]==='launch'&&c[2]==='display'));
    await page.locator('[data-pane=restore]').click();await page.locator('#restore').click();assert((await page.locator('#message').innerText()).includes('restored'));
    await page.locator('[data-pane=device]').click();await page.locator('#deviceCard').scrollIntoViewIfNeeded();await page.screenshot({path:path.join(out,'device-and-recovery.png'),fullPage:true});
    await page.locator('#connectionDetails > summary').click();await page.locator('#pairDetails > summary').click();await page.locator('#pairAddress').fill('example-tv.local:37001');await page.locator('#pairCode').fill('123456');await page.locator('#pair').click();
    assert.equal(await page.locator('#pairCode').inputValue(),'');assert((await page.locator('#message').innerText()).includes('expired'));
    assert(await page.locator('#activity').evaluate(n=>n.classList.contains('error')));assert.deepEqual(errors,[]);
    assert.equal(await page.evaluate(()=>document.activeElement.id),'pairCode');await page.locator('#pairCode').fill('654321');await page.locator('#pair').click();
    await page.waitForFunction(()=>document.activeElement.id==='address');assert.equal(await page.locator('#pairDetails').getAttribute('open'),null);
    for(const [state,hint] of [['offline','offline'],['no permissions','inaccessible'],['missing','no longer connected'],['unauthorized','debugging']]){
      await page.evaluate(state=>{window.thuis.connect=async()=>state==='missing'?[]:[{serial:'example-tv.local:5555',state,model:'Test'}];},state);
      await page.locator('#address').fill('example-tv.local');await page.locator('#connect').click();await page.waitForFunction(h=>document.querySelector('#message').textContent.includes(h),hint);
      assert(await page.locator('#deviceCard').isHidden());
    }
    await page.setViewportSize({width:900,height:680});assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
    fs.writeFileSync(path.join(out,'ui-results.json'),JSON.stringify({passed:true,scenarios:['Initial setup','Inspection','Installation','Explicit bridge opt-in','Display settings','Restore','Pair failure and cleared PIN','900px layout'],errors},null,2));console.log('8 desktop UI scenarios passed.');
  }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exit(1);});
