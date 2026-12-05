/* Shared offline translations; device names and protocol values stay unchanged. */
'use strict';
var tr = (key,...values) => globalThis.ThuisI18n ? globalThis.ThuisI18n.t(key,...values) : key.replace(/\{(\d+)\}/g,(_,i)=>String(values[+i]??''));
const $ = id => document.getElementById(id);
let api=window.thuis, selected=null, status=null, busy=false, inspectedSerial='', currentPane='device', availableDevices=[];
const paneCopy={device:['Your TV','It starts with a connection.'],apps:['Clean up','Voorkeuren en functies om te behouden'],launcher:['Settings and photos','Move your layout and preferences to another TV. Reconnect media services on that device.'],restore:['Restore','Restore an app or a whole session. Device identity, Android user and firmware are checked again.']};
function say(text,error=false){$('message').textContent=text;$('activity').classList.toggle('error',error);}
function renderRoute(){
  const connected=!!selected&&selected.compatible&&inspectedSerial===$('device').value;
  const needsInstall=currentPane==='launcher'&&connected&&!selected.installed;
  const gated=currentPane!=='device'&&(!connected||needsInstall);
  for(const el of document.querySelectorAll('[data-page]'))el.hidden=el.dataset.page!==currentPane||gated;
  $('connectionRequired').hidden=!gated;
  $('connectionRequired').querySelector('h2').textContent=needsInstall?tr('Install Thuis'):tr('Connect your TV');
  $('connectionRequired').querySelector('p').textContent=needsInstall?tr('Installation leaves your current home screen in place. Try Thuis as an app and connect your media services first.'):tr('Ready to connect your TV.');
  $('goConnect').textContent=needsInstall?tr('Install Thuis'):tr('Connect your TV');
  $('pageTitle').textContent=tr(paneCopy[currentPane][0]);$('pageIntro').textContent=tr(paneCopy[currentPane][1]);
  document.querySelectorAll('[data-pane]').forEach(b=>{const active=b.dataset.pane===currentPane;b.classList.toggle('active',active);active?b.setAttribute('aria-current','page'):b.removeAttribute('aria-current');});
}
function showPane(pane){if(!paneCopy[pane])return;currentPane=pane;renderRoute();window.scrollTo({top:0,behavior:'instant'});document.dispatchEvent(new CustomEvent('thuis-pane-changed',{detail:pane}));}
for(const b of document.querySelectorAll('[data-pane]'))b.onclick=()=>showPane(b.dataset.pane);
$('brandHome').onclick=e=>{e.preventDefault();if(!busy)showPane('device');};
$('goConnect').onclick=()=>{showPane('device');if(selected)$('install').focus();else{$('connectionDetails').open=true;$('address').focus();}};
function controls(){
  document.querySelectorAll('button,input,select').forEach(n=>n.disabled=busy||n.dataset.locked==='true');
  const ready=!!status?.adbReady&&!!selected&&selected.compatible&&inspectedSerial===$('device').value;
  for(const n of document.querySelectorAll('[data-needs]'))n.disabled||=!ready||(n.dataset.needs==='installed'&&!selected?.installed);
  for(const key of ['connect','pair','refresh','inspect'])$(key).disabled||=!status?.adbReady;
  $('inspect').disabled||=!$('device').value;
  $('install').disabled||=!ready||!status?.release;
  $('activate').disabled||=!ready||!selected?.installed||!!selected?.replacement?.canRestore;
  $('restore').disabled||=!ready||!(selected?.backup?.originalHome||selected?.replacement?.canRestore);
  $('allowBridge').disabled||=!ready||!selected?.installed;
  $('activity').setAttribute('aria-busy',String(busy));
  window.syncManagementControls?.();window.syncGuideControls?.();window.syncReplacementControls?.();window.syncGoogleControls?.();renderRoute();
}
async function task(fn){
  if(busy)return;busy=true;controls();$('activity').classList.add('busy');$('activity').classList.remove('error');
  try{return await fn();}catch(e){say(e.message,true);}finally{busy=false;$('activity').classList.remove('busy');controls();}
}
async function refreshStatus(){
  status=await api.status();$('version').textContent=tr('Version {0}',status.version);
  $('adbBadge').textContent=status.adbReady?tr('READY'):tr('REQUIRED');$('adbDetails').open=!status.adbReady;
  $('adbCopy').textContent=status.adbReady?tr('ADB is available. You can connect a TV.'):tr('Download Android Platform Tools for your computer, extract them and choose adb (Windows: adb.exe).');
  $('downloadAdb').hidden=status.adbReady;
  if(!status.release)say(tr('The bundled APK is missing or has an incorrect checksum. Use a complete Thuis release.'),true);
}
function clearDevice(){
  selected=null;inspectedSerial='';$('allowBridge').checked=false;$('includePhotos').checked=false;$('deviceCard').hidden=true;$('homeCard').hidden=true;$('connectionDetails').open=true;$('guideTeaser').hidden=false;
  $('connectedSummary').classList.remove('connected');$('connectedName').textContent=$('device').value?tr('Check the connection'):tr('No device selected');
  for(const key of ['stepConnect','stepInstall','stepHome']){$(key).classList.remove('active','done');}
  $('stepConnect').classList.add('active');document.dispatchEvent(new Event('thuis-device-changed'));renderRoute();
}
function showDevices(list,preferred){
  const old=$('device').value;availableDevices=list;
  $('device').replaceChildren(new Option(list.length?tr('Choose your TV…'):tr('No devices found'),''));
  for(const d of list){const suffix=({device:tr('Connected'),unauthorized:tr('Allow on the TV'),offline:tr('Offline'),'no permissions':tr('No access')})[d.state]||d.state;$('device').append(new Option(d.model+' · '+d.serial+' · '+suffix,d.serial));}
  if(preferred!==undefined)$('device').value=list.find(d=>d.serial===preferred||d.serial===preferred+':5555')?.serial||'';
  else if(list.some(d=>d.serial===old))$('device').value=old;
  else if(list.length===1)$('device').value=list[0].serial;
  if(inspectedSerial!==$('device').value||!list.some(d=>d.serial===inspectedSerial&&d.state==='device'))clearDevice();
}
function showInfo(info){
  if(selected&&(selected.identity!==info.identity||selected.user!==info.user||selected.serial!==info.serial))clearDevice();
  selected=info;inspectedSerial=info.serial;$('deviceCard').hidden=false;$('homeCard').hidden=!info.installed||!info.compatible;
  $('connectionDetails').open=!info.compatible;$('guideTeaser').hidden=info.compatible;
  $('stepConnect').classList.remove('active');$('stepConnect').classList.add('done');$('stepInstall').classList.toggle('active',!info.installed);$('stepInstall').classList.toggle('done',info.installed);$('stepHome').classList.toggle('active',info.installed);
  $('deviceName').textContent=[info.manufacturer,info.model].filter(Boolean).join(' ');$('connectedName').textContent=$('deviceName').textContent;$('connectedSummary').classList.toggle('connected',info.compatible);
  $('compatibility').textContent=info.compatible?'ANDROID TV':tr('UNSUPPORTED');
  const facts=[[tr('Device family'),info.profile?.name||tr('Generic Android TV')],['WebView',info.profile?.webview?.version||tr('Not verified')],['Android',info.android+' · API '+info.sdk],[tr('Thuis'),info.installed?tr('Installed'):tr('Not installed')],[tr('Recovery file'),info.backup?.originalHome?tr('Saved for this device'):tr('Saved during installation')]];
  $('facts').replaceChildren();for(const [k,v] of facts){const dt=document.createElement('dt'),dd=document.createElement('dd');dt.textContent=k;dd.textContent=v;$('facts').append(dt,dd);}
  $('deviceNote').textContent=[...(info.profile?.blockers||[]),...(info.profile?.notes||[])].map(v=>tr(v)).join(' ');
  $('repairManagement').hidden=!info.installed;$('install').textContent=info.installed?tr('Update Thuis'):tr('Install Thuis');
  $('restoreHint').textContent=(info.backup?.originalHome||info.replacement?.canRestore)?tr('Saved for this device'):tr('Saved during installation');renderRoute();
}
const id=()=>{const value=$('device').value;if(!value||value!==inspectedSerial||!selected)throw new Error(tr('Inspect the selected device first.'));return value;};
async function inspect(){
  const target=$('device').value;clearDevice();say(tr('Inspecting device capabilities…'));
  showInfo(await api.inspect(target));say(selected.compatible?tr('Your TV was recognised. You can install or open Thuis.'):tr('This installer supports Android TV and Google TV with Android 8 or newer.'),!selected.compatible);
}
$('chooseAdb').onclick=()=>task(async()=>{await api.chooseAdb();await refreshStatus();if(status.adbReady){showDevices(await api.devices());say(tr('ADB is ready. Connect your TV.'));}});
$('downloadAdb').onclick=()=>task(()=>api.platformTools());
function connectionFeedback(device){
  if(device?.state==='unauthorized')say(tr('Allow USB/network debugging on the TV first.'));
  else if(device)say(tr('This device is offline or inaccessible. Check ADB on the TV.'),true);
  else say(tr('This device is no longer connected. Refresh the device list.'),true);
}
$('connectForm').onsubmit=e=>{
  e.preventDefault();task(async()=>{
    say(tr('Connecting…'));const address=$('address').value.trim();showDevices(await api.connect(address),address);
    const device=availableDevices.find(d=>d.serial===$('device').value);
    if(device?.state==='device')await inspect();else connectionFeedback(device);
  });
};
$('pairForm').onsubmit=async e=>{
  e.preventDefault();if(busy)return;
  const code=$('pairCode').value;$('pairCode').value='';
  const paired=await task(async()=>{say(tr('Pairing with your TV…'));const result=await api.pair($('pairAddress').value,code);say(tr(result.message));return true;});
  if(paired)$('pairDetails').open=false;
  $(paired?'address':'pairCode').focus();
};
$('refresh').onclick=()=>task(async()=>{showDevices(await api.devices());say(tr('Device list updated.'));});
$('device').onchange=()=>{if(inspectedSerial!==$('device').value)clearDevice();controls();};
$('inspect').onclick=()=>task(()=>{const device=availableDevices.find(d=>d.serial===$('device').value);if(device?.state==='device')return inspect();connectionFeedback(device);});
$('install').onclick=()=>task(async()=>{say(tr('Checking the APK and saving recovery information…'));showInfo(await api.install(id()));say(tr('Thuis is installed. Choose Open on TV to connect your media library.'));});
$('launch').onclick=()=>task(async()=>say((await api.launch(id())).message));
$('display').onclick=()=>task(async()=>say((await api.launch(id(),'display')).message));
$('activate').onclick=()=>task(async()=>{say(tr('Setting up Thuis and checking the Home button…'));const result=await api.activate(id(),$('allowBridge').checked);showInfo(await api.inspect(id()));say(result.message);});
$('restore').onclick=()=>task(async()=>{say(tr('Restoring the original home screen…'));const result=await api.restore(id());showInfo(await api.inspect(id()));say(result.message);});
$('repairManagement').onclick=()=>task(async()=>{const result=await api.repairManagement(id());if(result)say(result.message);});
const languageLabel=document.createElement('label');languageLabel.className='language-control';const languageTitle=document.createElement('span');languageTitle.textContent=tr('Language');const languageSelect=document.createElement('select');languageSelect.id='appLanguage';languageSelect.setAttribute('aria-label',tr('Choose your language'));for(const [code,name] of [['auto',tr('Follow system language')],...ThuisI18n.languages.map(l=>[l.code,l.name])])languageSelect.append(new Option(name,code));languageSelect.value=ThuisI18n.preference;languageSelect.onchange=async()=>{if(busy){languageSelect.value=ThuisI18n.preference;return;}languageSelect.disabled=true;if(!await ThuisI18n.select(languageSelect.value)){languageSelect.disabled=false;say(tr('The language could not be saved. Try again.'),true);}};languageLabel.append(languageTitle,languageSelect);$('languageSlot').append(languageLabel);
if(api){api.onProgress(message=>say(message));task(async()=>{await refreshStatus();if(status.adbReady)showDevices(await api.devices());if(status.release)say(status.adbReady?tr('Ready to connect your TV.'):tr('Choose Android Platform Tools first.'));});}
else{say(tr('Open this interface using the Thuis desktop app.'),true);controls();}
