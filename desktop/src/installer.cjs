'use strict';
const locale = require('./locale.cjs');
const {t:tr} = locale;
const path = require('node:path');
const fs = require('node:fs/promises');
const {existsSync} = require('node:fs');
const {Adb} = require('./adb.cjs');
const {LauncherReplacement} = require('./launcher-replacement.cjs');
const {Debloater} = require('./debloat.cjs');
const {GoogleServices} = require('./google-services.cjs');
const {Management,validateBackup} = require('./management.cjs');
const debloatRules = require('./debloat-rules.json');

async function installer(host) {
    const {dataDir, payloadDir, systemLanguages, version} = host;
    const configFile = path.join(dataDir, 'settings.json');
    let config = {};
    try {config = JSON.parse(await fs.readFile(configFile, 'utf8'));} catch {}
    locale.configure(config.language||'auto',systemLanguages);
    function updateAppName(){ host.title(tr('Thuis Desktop')); }
    updateAppName();
    const exe = process.platform === 'win32' ? 'adb.exe' : 'adb';
    const candidates = [config.adbPath,
      ...[process.env.ANDROID_HOME, process.env.ANDROID_SDK_ROOT].filter(Boolean).map(p => path.join(p,'platform-tools',exe)),
      ...[process.env.PATH || ''].flatMap(p => p.split(path.delimiter)).filter(Boolean).map(p => path.join(p,exe))];
    const selected = candidates.find(p => typeof p === 'string' && path.isAbsolute(p) && existsSync(p));
    const adb = new Adb({adb:selected || exe, dataDir, payloadDir, progress:host.progress});
    const debloater = new Debloater(adb);
    const replacement = new LauncherReplacement(adb);
    const googleServices = new GoogleServices(adb);
    const inspect = async id => googleServices.describe(await replacement.describe(id,await adb.inspect(id)));
    const management = new Management(adb);
    let activeOperations=0;
    const actions = new Map();
    const handle = (name, fn) => actions.set(name, fn);
    async function invoke(name, ...args) {
      if (!actions.has(name)) throw new Error(tr('Unknown sender.'));
      const operation = name !== 'language' && name !== 'setLanguage';
      if (activeOperations && ['googleApply','googleRestore','activate','restore','previewLauncherReplacement','applyLauncherReplacement'].includes(name)) throw new Error(tr('Wait for the current operation to finish.'));
      if (operation) activeOperations++;
      try { return await actions.get(name)(...args); }
      finally { if (operation) activeOperations--; }
    }
    handle('language',()=>locale.snapshot());
    handle('setLanguage',async value=>{if(adb.busy||activeOperations>0)throw new Error(tr('Wait for the current operation to finish.'));if(!locale.valid(value))throw new Error('Invalid language.');const next={...config,language:value};await fs.mkdir(dataDir,{recursive:true});await fs.writeFile(configFile,JSON.stringify(next),{mode:0o600});config=next;const result=locale.configure(value,systemLanguages);updateAppName();setImmediate(host.reload);return result;});
    handle('status', async () => {
      let adbReady = false;
      try {adbReady = /Android Debug Bridge/.test(await adb.command(['version']));} catch {}
      let release = null;
      try {const p = await adb.payload(); release = {version:p.version,sha256:p.sha256};} catch {}
      return {platform:process.platform,version:version,adbReady,adbPath:adbReady?adb.adb:null,release};
    });
    handle('chooseAdb', async () => {
      if (adb.busy) throw new Error(tr("Wait for the current operation to finish."));
      const selection = await host.openDialog( {title:tr("Choose adb from Android Platform Tools"),properties:['openFile'],...(process.platform==='win32'?{filters:[{name:'ADB',extensions:['exe']}]}:{})});
      if (selection.canceled) return null;
      const old = adb.adb; adb.adb = selection.filePaths[0];
      try {if (!/Android Debug Bridge/.test(await adb.command(['version']))) throw new Error(tr("This file is not a working ADB executable."));}
      catch(e) {adb.adb = old; throw e;}
      await fs.mkdir(dataDir,{recursive:true}); await fs.writeFile(configFile,JSON.stringify({...config,adbPath:adb.adb}),{mode:0o600});
      config.adbPath=adb.adb;return {path:adb.adb};
    });
    handle('platformTools', async () => {await host.external('https://developer.android.com/tools/releases/platform-tools');});
    handle('devices', () => adb.list());
    handle('connect', address => adb.connect(address));
    handle('pair', (address,code) => adb.pair(address,code));
    handle('inspect', inspect);
    handle('previewLauncherReplacement',async(id,choice)=>{await googleServices.assertLauncherChangeAllowed(id);return replacement.preview(id,choice);});
    handle('applyLauncherReplacement',async(id,token)=>{await googleServices.assertLauncherChangeAllowed(id);return replacement.apply(id,token);});
    handle('discardLauncherReplacement',token=>replacement.discard(token));
    handle('install', async id => googleServices.describe(await replacement.describe(id,await adb.install(id))));
    handle('launch', (id,page) => adb.exclusive(() => adb.launch(id,page)));
    handle('activate', async (id,allowBridge) => {await googleServices.assertLauncherChangeAllowed(id);const info=await inspect(id);if(info.replacement?.canRestore)throw Error(tr('Restore the original launcher before replacing it again.'));return adb.activate(id,allowBridge === true);});
    handle('restore', async id => {await googleServices.assertLauncherChangeAllowed(id);const info=await inspect(id);return info.replacement?.canRestore?replacement.restore(id):adb.restore(id);});
    handle('repairManagement', async id=>{const plan=await management.repairPreview(id);if(plan.unchanged)return {message:tr("This device is already paired with the same management key.")};const answer=await host.question({type:'warning',buttons:[tr("Cancel"),tr("Pair this device again")],defaultId:0,cancelId:0,title:tr("Review management pairing"),message:tr("Replace the saved management identity for {0}?", plan.device),detail:tr("Use this after reinstalling Thuis or resetting its data.\n\nPrevious SHA-256: {0}\nNew SHA-256: {1}\n\nContinue only if this is the device you intended to pair.", plan.previous, plan.fingerprint)});if(answer.response!==1)return null;return management.repairConfirm(id,plan.id);});
    handle('readTvPreferences', id => management.session(id, s=>s.call('preferences')));
    handle('exportSettings', async (id,includePhotos) => {
      const selection=await host.saveDialog({title:tr("Save Thuis settings"),defaultPath:'Thuis-settings.thuis',filters:[{name:tr("Thuis backup"),extensions:['thuis']}]});if(selection.canceled)return null;
      const backup=await management.session(id,async s=>{const b=await s.call('export');b.device={manufacturer:s.info.manufacturer,model:s.info.model};if(includePhotos===true){b.photos=[];for(const p of await s.call('photoList'))b.photos.push(await s.call('photoGet',{id:p.id}));}return b;});const bytes=JSON.stringify(backup);if(Buffer.byteLength(bytes)>64000000)throw Error(tr("The backup exceeds 64 MB. Export without photos and add them separately."));await fs.writeFile(selection.filePath,bytes,{mode:0o600});return {message:tr("Settings saved. Credentials and ADB keys were excluded.")};
    });
    handle('importSettings', async id => {
      const selection=await host.openDialog({title:tr("Restore Thuis settings"),properties:['openFile'],filters:[{name:tr("Thuis backup"),extensions:['thuis','json']}]});if(selection.canceled)return null;const file=selection.filePaths[0];if((await fs.stat(file)).size>64000000)throw Error(tr("This backup exceeds 64 MB."));const backup=validateBackup(JSON.parse(await fs.readFile(file,'utf8')));
      return management.session(id,async s=>{const answer=await host.question({type:'question',buttons:[tr("Cancel"),tr("Restore settings")],defaultId:0,cancelId:0,title:tr("Restore settings"),message:tr("Replace Thuis settings on {0} {1}?", s.info.manufacturer, s.info.model),detail:tr("Home screen settings and {0} photos. Existing media connections are kept. Debloat and the privacy filter are not applied automatically.", backup.photos?.length||0)});if(answer.response!==1)return null;const result=await s.call('import',backup);let photos=0;try{for(const p of backup.photos||[]){await s.call('photoPut',{bytes:p.bytes});photos++;}}catch(e){return {message:tr("Settings restored; {0} photos added. Could not transfer the remaining photos.", photos)};}return result;});
    });
    handle('addPhotos', async id => {
      const selection=await host.openDialog({title:tr("Photos for the TV screensaver"),properties:['openFile','multiSelections'],filters:[{name:tr("Photos"),extensions:['jpg','jpeg','png','webp']}]});if(selection.canceled)return null;if(selection.filePaths.length>24)throw Error(tr("Choose up to 24 photos."));for(const file of selection.filePaths)if((await fs.stat(file)).size>12*1024*1024)throw Error(tr("A photo exceeds 12 MB."));return management.session(id,async s=>{let count=0;for(const file of selection.filePaths){await s.call('photoPut',{bytes:(await fs.readFile(file)).toString('base64')});count++;}return {message:count+' photos added to the TV.'};});
    });
    handle('restoreScreensaver', id => management.session(id,async s=>{const saved=await s.call('screensaverOriginal');if(saved.firmware!==await adb.shell(id,'getprop','ro.build.fingerprint'))throw Error(tr("Firmware changed. Select the screensaver again in TV settings."));if(typeof saved.component!=='string'||!/^([A-Za-z][A-Za-z0-9_.]*\/[A-Za-z.][A-Za-z0-9_.$]*)(,([A-Za-z][A-Za-z0-9_.]*\/[A-Za-z.][A-Za-z0-9_.$]*))*$/.test(saved.component)||saved.component.includes('nl.thuis.launcher'))throw Error(tr("The original screensaver could not be verified. Select it in TV settings."));await adb.shell(id,'settings','--user',s.info.user,'put','secure','screensaver_components',saved.component);const current=await adb.shell(id,'settings','--user',s.info.user,'get','secure','screensaver_components');if(current!==saved.component)throw Error(tr("Could not confirm recovery."));return {message:tr("The original screensaver was restored.")};}));
    handle('googleInventory',id=>googleServices.inventory(id));
    handle('googlePreview',(id,selection)=>googleServices.preview(id,selection));
    handle('googleApply',(id,token)=>googleServices.apply(id,token));
    handle('googleRestore',id=>googleServices.restore(id));
    handle('googleDiscard',token=>googleServices.discard(token));
    handle('inventory', (id,options) => debloater.inventory(id,options));
    handle('debloatPreview', (id,options,selection) => debloater.preview(id,options,selection));
    handle('debloatApply', (id,plan) => debloater.apply(id,plan));
    handle('debloatHistory', () => debloater.history());
    handle('debloatReconcile', (id,session) => debloater.reconcile(id,session));
    handle('debloatUndo', (id,session,packages) => debloater.undo(id,session,packages));
    handle('measure', id => adb.exclusive(() => debloater.measure(id)));
    handle('evidence', async key => {const url=key==='rules'?debloatRules.source:(debloatRules.advisories.find(a=>a.id===key)?.source||debloatRules.rules.find(r=>'package:'+r.package===key)?.source);if(url)await host.external(url);});
    return {methods: [...actions.keys()], invoke, busy: () => adb.busy || activeOperations > 0};
}
module.exports = {installer};
