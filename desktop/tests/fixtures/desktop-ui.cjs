'use strict';
const path=require('node:path');
async function prepare(page,{language='en',installed=true,adbReady=true,connected=true,unauthorized=false,startupAssist=false}={}){
  await page.addInitScript(({language,installed,adbReady,connected,unauthorized,startupAssist})=>{
    window.testCalls=[];
    const info={serial:'example-tv.local:5555',identity:'test-tv-1',manufacturer:'Example',model:'Google TV',sdk:31,android:'12',user:'0',compatible:true,installed,backup:installed?{originalHome:'com.example/.Home'}:null,profile:{name:'Generic Android TV',notes:[],blockers:[],webview:{version:'130.0'}}};
    const measure={ram:{mean:600*1048576,min:580*1048576,max:620*1048576,samples:6},totalRam:2*1073741824,storage:{total:8*1073741824,free:3*1073741824},foreground:['example/.Player']};
    const rows=[
      {package:'com.example.promotions',name:'Promotional offers',impact:'Optionele promotie-apps',category:'promotions',system:true},
      {package:'com.example.tips',name:'TV tips',impact:'Optionele promotie-apps',category:'promotions',system:true},
      {package:'com.example.stats',name:'Usage diagnostics',impact:'Anonymous product usage diagnostics',category:'diagnostics',system:true},
      {package:'com.example.games',name:'Games centre',impact:'Games app and recommendations',category:'optional',system:false},
      {package:'com.android.systemui',name:'System controls',reason:'Required for controls, recovery or system features',blocked:true,system:true},
      {package:'com.example.disabled',name:'Disabled app',impact:'Disabled',disabled:true,system:false},
    ];
    window.testState={info,rows,devices:connected?[{serial:info.serial,model:info.model,state:unauthorized?'unauthorized':'device'}]:[],adbReady,failScan:false,scanning:false};
    const copy=v=>JSON.parse(JSON.stringify(v));const log=(...args)=>testCalls.push(args);
    let session={id:'session-demo',created:new Date().toISOString(),device:info,status:'completed',before:measure,after:{...measure,ram:{mean:650*1048576,min:640*1048576,max:660*1048576,samples:6}},changes:[{package:rows[0].package,name:rows[0].name,status:'done'}]};
    window.thuis={language:async()=>({preference:language,systemLanguages:[language]}),status:async()=>({version:'0.7.0-dev17',adbReady:testState.adbReady,release:{version:'0.7.0-dev17'}}),onProgress(){},devices:async()=>{log('devices');return copy(testState.devices);},chooseAdb:async()=>{testState.adbReady=true;},platformTools:async()=>log('tools'),
      connect:async address=>{log('connect',address);return copy(testState.devices);},pair:async(address,code)=>{log('pair',address,code);return {message:'Paired. Connect using the TV connection address; it may use a different port.'};},
      inspect:async serial=>{log('inspect',serial);const device=testState.devices.find(d=>d.serial===serial);if(device?.state!=='device')throw Error('Allow USB/network debugging on the TV first.');return {...copy(testState.info),serial};},
      install:async()=>{log('install');testState.info.installed=true;testState.info.backup={originalHome:'com.example/.Home'};return copy(testState.info);},launch:async(id,page)=>{log('launch',id,page);return {message:'Opened on TV.'};},activate:async()=>{log('activate');return {message:'Home opens Thuis.'};},restore:async()=>{log('restore');testState.info.replacement=null;return {message:'Original home screen restored.'};},
      previewLauncherReplacement:async(id,choice)=>{log('replacementPreview',id,choice);if(testState.unsupportedLauncher)throw Error('This launcher cannot be replaced automatically on this TV.');const candidates=[{package:'com.google.android.apps.tv.launcherx',name:'Google TV'}];if(testState.multipleLaunchers)candidates.push({package:'com.google.android.tvlauncher',name:'Android TV Home'});return {id:!testState.multipleLaunchers||choice?'replace-1':null,candidates,package:choice||candidates[0].package,name:choice&&choice===candidates[1]?.package?'Android TV Home':'Google TV',device:'Example Google TV',startupAssist};},
      discardLauncherReplacement:async token=>log('replacementDiscard',token),applyLauncherReplacement:async(id,token)=>{log('replacementApply',id,token);if(testState.failReplacement)throw Error('The previous Home setting was restored.');testState.info.replacement={status:'active',name:'Google TV',canRestore:true,startupAssist};return {message:'Home is now the launcher. The original launcher is disabled.'};},
      inventory:async(id,options)=>{log('inventory',id,options);if(testState.failScan)throw Error('TV disconnected.');if(testState.scanning)await new Promise(r=>window.finishScan=r);return {device:copy(testState.info),rows:copy(testState.rows),recommended:options.preset==='custom'?[]:[rows[0].package,rows[1].package],advisories:[{id:'firmware',title:'Firmware review',status:'Not verified',message:'Findings are based on detected packages and documented features. This is not a complete firmware audit.'}],rulesVersion:'test',canRestoreSystem:true};},
      readTvPreferences:async()=>({debloatPreset:'light',preserve:['cast','google','voice','liveTV'],protectedApps:[]}),
      debloatPreview:async(id,options,selection)=>{log('preview',id,options,selection);return {id:'plan-1',device:copy(testState.info),changes:selection.map(s=>({...s,name:rows.find(r=>r.package===s.package)?.name||s.package,impact:'Optionele promotie-apps'})),storageNotice:'Disabling removes no files. System APKs remain on the system partition. App data is preserved.'};},
      debloatApply:async(id,plan)=>{log('apply',id,plan);return copy(session);},debloatHistory:async()=>[],debloatReconcile:async()=>copy(session),debloatUndo:async()=>{log('undo');session.status='restored';session.changes[0].status='restored';return copy(session);},
      exportSettings:async(id,photos)=>{log('export',id,photos);return {message:'Saved without credentials.'};},importSettings:async()=>null,addPhotos:async()=>({message:'Photo added.'}),restoreScreensaver:async()=>({message:'Screensaver restored.'}),evidence:async key=>log('evidence',key),repairManagement:async()=>null
    };
  },{language,installed,adbReady,connected,unauthorized,startupAssist});
  await page.goto('file://'+path.resolve(__dirname,'../../src/ui/index.html'));
  await page.waitForFunction(()=>document.documentElement.classList.contains('i18n-ready')&&!document.querySelector('#activity').classList.contains('busy'));
}
module.exports={prepare};
