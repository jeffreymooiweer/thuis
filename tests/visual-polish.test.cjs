'use strict';
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path');
const {chromium}=require(process.env.THUIS_PLAYWRIGHT||'../desktop/node_modules/playwright');
const out=path.resolve(__dirname,'../test-results/visual-polish');fs.mkdirSync(out,{recursive:true});
const url=process.env.THUIS_PREVIEW_URL||'http://127.0.0.1:8765',checks=[],errors=[];
const storeFixture='<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 96 96"><path d="M0 0 96 48 0 96Z" fill="#34a853"/><path d="m0 0 48 48L0 96Z" fill="#4285f4"/></svg>';
async function seed(page){
  await page.route('**/test-store-icon',route=>route.fulfill(process.env.THUIS_TEST_PLAYSTORE_ICON?{path:process.env.THUIS_TEST_PLAYSTORE_ICON,contentType:'image/webp'}:{body:storeFixture,contentType:'image/svg+xml'}));
  await page.goto(url);await page.waitForFunction(()=>window.__thuis);await page.waitForTimeout(180);
  await page.evaluate(()=>{
    const s=window.__thuis.state;s.rotate=false;
    s.continuing=s.continuing.map((m,i)=>({...m,provider:['plex','emby','jellyfin','plex'][i],quality:['4K','1080p','720p','unknown'][i]}));
    s.recent=s.continuing.map(m=>({...m,id:'recent-'+m.id,source:'recent'}));
    const store={package:'com.android.vending',name:'Play Store',icon:'/test-store-icon'};s.apps.splice(4,0,store);s.order=s.apps.map(a=>a.package);
    window.__thuis.renderAll();
  });
  await page.locator('#continueRow .provider-badge img').evaluateAll(ns=>Promise.all(ns.map(n=>n.decode())));
}
(async()=>{
 const browser=await chromium.launch({headless:true,executablePath:process.env.THUIS_CHROMIUM||undefined,args:['--no-sandbox']});
 try{
  for(const [width,height] of [[960,540],[1280,720],[1920,1080],[3840,2160]]){
   const page=await browser.newPage({locale:'nl-NL',viewport:{width,height},reducedMotion:'reduce'});page.on('pageerror',e=>errors.push(e.message));await seed(page);
   for(const row of ['#continueRow','#recentRow','#libraryGrid']){
    const groups=row==='#libraryGrid'?2:1;
    assert.equal(await page.locator(row+' .provider-badge').count(),4*groups);
    assert.equal(await page.locator(row+' .quality-badge').count(),0);
    assert.equal(await page.locator(row+' .quality-label').count(),0);
   }
   const badges=await page.locator('#continueRow .provider-badge img').evaluateAll(ns=>ns.map(n=>({alt:n.alt,url:new URL(n.src).pathname,loaded:n.naturalWidth>0})));
   assert.deepEqual(badges.slice(0,3).map(b=>b.alt),['Plex','Emby','Jellyfin']);assert(badges.every(b=>b.loaded&&b.url.startsWith('/art/')));
   const first=page.locator('#continueRow .media-card').first(),poster=await first.locator('.poster').boundingBox();
   const source=await first.locator('.provider-badge').boundingBox();
   assert(source.x>poster.x&&source.x+source.width<poster.x+poster.width/2);
   assert((await first.getAttribute('aria-label')).includes('Bronkwaliteit: 4K ULTRA HD'));
   await page.locator('#navHome').focus();
   const icon=await page.locator('#appRow .app-icon').first().boundingBox();assert(icon.width>=width*.049&&icon.width<=width*.05);assert(Math.abs(icon.width-icon.height)<.1);
   await page.screenshot({path:path.join(out,'home-'+height+'p.png')});
   await page.keyboard.press('ArrowDown');assert.equal(await page.locator(':focus').getAttribute('id'),'navApps');
   await page.keyboard.press('Enter');assert(await page.locator('#appsView').isVisible());await page.keyboard.press('Escape');
   assert(await page.locator('#appRow .app-tile').first().evaluate(n=>n===document.activeElement));
   await page.locator('#heroOpen').focus();
   const style=await page.locator('#heroOpen').evaluate(n=>{const s=getComputedStyle(n);return{background:s.backgroundColor,shadow:s.textShadow,color:s.color};});
   assert.equal(style.background,'rgba(0, 0, 0, 0)');assert.notEqual(style.shadow,'none');assert.equal(style.color,'rgb(255, 255, 255)');
   if(height===1080)await page.screenshot({path:path.join(out,'hero-text-focus.png')});
   await page.locator('#appRow [data-package="com.android.vending"]').focus();await page.waitForTimeout(340);
   const geometry=await page.evaluate(()=>{
    const rows=document.getElementById('homeRows'),h=document.querySelector('#continueShelf h2').getBoundingClientRect();
    const tile=document.querySelector('#appRow [data-package="com.android.vending"]'),icon=tile.querySelector('.app-icon'),img=icon.querySelector('img');
    return{scroll:rows.scrollTop,heading:h.top,rowsTop:rows.getBoundingClientRect().top,bottom:tile.getBoundingClientRect().bottom,ratio:img.getBoundingClientRect().width/icon.getBoundingClientRect().width,clip:getComputedStyle(img).clipPath,loaded:img.naturalWidth>0};
   });
   assert(geometry.heading>=geometry.rowsTop-1,'Home app focus must not clip the first row heading: '+JSON.stringify(geometry));
   assert(geometry.bottom<height);assert(geometry.loaded);assert(geometry.ratio<=Math.SQRT1_2+.002,'Complete square app artwork fits within its circle');assert.equal(geometry.clip,'none');
   if(height===1080)await page.screenshot({path:path.join(out,'play-store-focus.png')});
   checks.push(height+'p: provider marks without thumbnail resolution labels, text focus, larger app icons and unclipped Play Store');await page.close();
  }
  assert.deepEqual(errors,[]);fs.writeFileSync(path.join(out,'results.json'),JSON.stringify({passed:checks.length,checks,javascriptErrors:errors},null,2));console.log(checks.length+' visual-polish scenarios passed.');
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exit(1);});
