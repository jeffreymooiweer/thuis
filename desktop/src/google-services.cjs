'use strict';
const fs = require('node:fs/promises');
const path = require('node:path');
const crypto = require('node:crypto');
const {t:tr} = require('./locale.cjs');
const {HOME, PACKAGE, BRIDGE, same, foreground} = require('./adb.cjs');
const {packageList, packageState} = require('./debloat.cjs');
const {LauncherReplacement, supported:launchers} = require('./launcher-replacement.cjs');

// Explicit, disable-only choices. Never infer eligibility from a Google prefix.
// The ordinary presets still protect core Google services. See docs/google-services.md.
const catalog = require('./google-service-catalog.cjs');
const byPackage = new Map(catalog.map(item => [item.package,item]));
const active = new Set(['preparing','applying','active','restoring','needsReview']);
const stepStates = new Set(['prepared','running','done','restoring','restored']);
const validState = s => s?.installed === true && [0,1].includes(s.enabled) && /^\d+$/.test(s.version) && Number.isInteger(s.uid) && s.uid % 100000 >= 10000;
const sameApp = (a,b) => a.installed === b.installed && a.uid === b.uid && a.shared === b.shared && a.version === b.version;
const restorableApp = (a,b) => a.installed === true && a.uid === b.uid && a.shared === b.shared && /^\d+$/.test(a.version);
const equal = (a,b) => sameApp(a,b) && a.enabled === b.enabled;
const ownBridge = info => info.services.some(service => same(service,BRIDGE));
const core = changes => changes.some(c => byPackage.get(c.package)?.group === 'core');
const setup = changes => changes.some(c => byPackage.get(c.package)?.setup);
const bridgeReady = s => s?.protocol === 2 && s.enabled && s.connected && s.ownsHome;

class GoogleServices {
 constructor(adb,{now=Date.now}={}) {
  this.adb=adb; this.now=now; this.plans=new Map();
  this.directory=path.join(adb.dataDir,'google-services');
  this.startup=new LauncherReplacement(adb);
 }
 file(identity) {
  if(!/^[a-f0-9]{64}$/.test(identity||'')) throw Error(tr('Could not verify the TV identity.'));
  return path.join(this.directory,identity+'.json');
 }
 validate(j) {
  this.file(j.identity);
  if(j.schema!==1 || !/^\d+$/.test(j.user) || typeof j.firmware!=='string' || !j.firmware || typeof j.before?.bridge!=='boolean' ||
     !Array.isArray(j.changes) || !j.changes.length || j.changes.length>catalog.length || new Set(j.changes.map(c=>c.package)).size!==j.changes.length ||
     ![...active,'restored','rolledBack'].includes(j.status) || j.changes.some(c=>!byPackage.has(c.package)||!validState(c.before)||!stepStates.has(c.status)))
   throw Error(tr('Invalid recovery file.'));
  return j;
 }
 async read(identity) {
  try {const j=this.validate(JSON.parse(await fs.readFile(this.file(identity),'utf8'))); if(j.identity!==identity) throw Error(tr('Invalid recovery file.')); return j;}
  catch(e) {if(e.code==='ENOENT') return null; throw e;}
 }
 async write(j) {
  this.validate(j); await fs.mkdir(this.directory,{recursive:true,mode:0o700});
  const file=this.file(j.identity), temp=file+'.'+crypto.randomUUID()+'.tmp', handle=await fs.open(temp,'wx',0o600);
  try {await handle.writeFile(JSON.stringify(j,null,2)); await handle.sync();} finally {await handle.close();}
  await fs.rename(temp,file);
 }
 async context(id,expected) {
  const info=await this.adb.inspect(id); this.adb.assertCompatible(info); this.file(info.identity);
  const firmware=await this.adb.shell(id,'getprop','ro.build.fingerprint');
  if(!firmware || /\s/.test(firmware)) throw Error(tr('The firmware version is unknown.'));
  if(expected && (expected.identity!==info.identity || expected.user!==info.user || expected.firmware!==firmware))
   throw Error(tr('The device, Android user or firmware changed. Create a new review.'));
  return {...info,firmware};
 }
 async snapshot(id,pkg,user) {
  if(!byPackage.has(pkg) && pkg!==PACKAGE) throw Error(tr('Invalid package.'));
  return packageState(await this.adb.shell(id,'dumpsys','package',pkg),user,pkg,{includeUid:true});
 }
 summary(j) {return j&&active.has(j.status)?{status:j.status,count:j.changes.length,core:core(j.changes),canRestore:true,changes:j.changes.map(c=>({package:c.package,name:tr(byPackage.get(c.package).name)}))}:null;}
 async describe(info) {return {...info,googleServices:info.identity?this.summary(await this.read(info.identity)):null};}
 async assertLauncherChangeAllowed(id) {
  const info=await this.adb.inspect(id), j=await this.read(info.identity);
  if(j&&active.has(j.status)&&core(j.changes)) throw Error(tr('Restore your Google services before changing the launcher.'));
 }
 async scan(id) {
  const info=await this.context(id), j=await this.read(info.identity);
  const installed=new Set(packageList(await this.adb.shell(id,'pm','list','packages','--user',info.user)));
  const disabled=new Set(packageList(await this.adb.shell(id,'pm','list','packages','-d','--user',info.user)));
  return {device:[info.manufacturer,info.model].join(' '), session:this.summary(j),
   rows:catalog.filter(c=>installed.has(c.package)).map(c=>({...c,name:tr(c.name),impact:tr(c.impact),disabled:disabled.has(c.package)}))};
 }
 inventory(id) {return this.adb.exclusive(()=>this.scan(id));}
 discard(token) {this.plans.delete(token);}
 async requireHome(id,info) {
  if(!info.installed || !same(info.roleHome||info.home,HOME)) throw Error(tr('Make Thuis your home screen and disable the original launcher first.'));
  const enabledPackages=new Set(packageList(await this.adb.shell(id,'pm','list','packages','-e','--user',info.user)));
  if(Object.keys(launchers).some(p=>enabledPackages.has(p))) throw Error(tr('Make Thuis your home screen and disable the original launcher first.'));
  if((await this.adb.homeBridgeStatus(id,info.user))?.protocol!==2) throw Error(tr('Update Thuis before setting up automatic startup.'));
 }
 async checkSetupNetwork(id) {
  // Read only the owner markers. Never persist SSIDs, addresses or raw Wi-Fi diagnostics.
  let dump;try {dump=await this.adb.shell(id,'dumpsys','wifi');} catch {return 'unknown';}
  const owners=[...dump.matchAll(/\bcname=([^\s,}\]]+)/g)].map(m=>m[1]);
  if(owners.some(owner=>/(?:^|\.)setupwraith(?:$|[:/])/.test(owner)))
   throw Error(tr('Google Setup owns saved Wi-Fi settings. Forget those networks and reconnect through TV Settings, then review again. Disabling Setup now could remove the connection.'));
  return owners.length?'checked':'unknown';
 }
 preview(id,selection) {return this.adb.exclusive(async()=>{
  if(!Array.isArray(selection)||!selection.length||selection.length>catalog.length||new Set(selection).size!==selection.length||selection.some(p=>!byPackage.has(p)))
   throw Error(tr('Choose only the Google services listed here.'));
  const info=await this.context(id), existing=await this.read(info.identity);
  if(existing&&active.has(existing.status)) throw Error(tr('Restore this Google-services session before making a new selection.'));
  const changes=[];
  // Setup first means it is restored last, after Play services/framework.
  for(const item of catalog.filter(c=>selection.includes(c.package))) {
   const before=await this.snapshot(id,item.package,info.user);
   if(!validState(before)) throw Error(tr('Cannot change {0}: {1}',tr(item.name),tr('Could not determine the app state reliably.')));
   if(info.services.some(s=>s.split('/')[0]===item.package)) throw Error(tr('Used for the current Home screen or an enabled accessibility service.'));
   changes.push({package:item.package,before,status:'prepared'});
  }
  if(core(changes)) await this.requireHome(id,info);
  const network=setup(changes)?await this.checkSetupNetwork(id):null;
  const home=core(changes)?await this.snapshot(id,PACKAGE,info.user):null;
  if(home&&!validState(home)) throw Error(tr('Install Thuis first.'));
  const plan={id:crypto.randomUUID(),serial:id,created:this.now(),identity:info.identity,user:info.user,firmware:info.firmware,
   before:{bridge:ownBridge(info),roleHome:info.roleHome||info.home,home},changes};
  for(const [key,value] of this.plans) if(value.serial===id||this.now()-value.created>900000) this.plans.delete(key);
  this.plans.set(plan.id,plan);
  return {id:plan.id,device:[info.manufacturer,info.model].join(' '),core:core(changes),setup:setup(changes),network,
   changes:changes.map(c=>({package:c.package,name:tr(byPackage.get(c.package).name),impact:tr(byPackage.get(c.package).impact)}))};
 });}
 async readyBridge(id,user) {
  await this.adb.bridge(id,user,true);
  for(let i=0;i<8;i++) {if(bridgeReady(await this.adb.homeBridgeStatus(id,user))) return; await this.adb.wait(350);}
  throw Error(tr('Could not confirm automatic startup.'));
 }
 async verifyHome(id,j,native=false) {
  const info=await this.context(id,j);
  if(!same(info.roleHome||info.home,HOME)) throw Error(tr('Could not confirm automatic startup.'));
  if(!bridgeReady(await this.adb.homeBridgeStatus(id,j.user))) throw Error(tr('Could not confirm automatic startup.'));
  const assisted=!native&&!same(await this.adb.resolveHome(id,j.user),HOME);
  await this.startup.verifyFromSettings(id,j.user,HOME,assisted);
 }
 async rollback(id,j,finalStatus,emergency=false) {
  await this.context(id,j);
  // A full disk must not prevent best-effort reversal of an in-flight change.
  // Final persistence still reports failure; the old record can be reconciled.
  const save=async()=>{try{await this.write(j);}catch(e){if(!emergency)throw e;}};
  j.status='restoring'; await save();
  if(core(j.changes)) {
   const home=await this.snapshot(id,PACKAGE,j.user);
   if(!validState(home)||home.uid!==j.before.home.uid) throw Error(tr('The app changed after cleanup. Recovery stopped.'));
   // Recovery must still be possible if firmware re-enabled the stock launcher
   // or changed the HOME role after the session. Restore the known prior Home
   // role; do not require the disabled-stock precondition used for applying.
   await this.adb.setHome(id,j.user,HOME);
   await this.readyBridge(id,j.user);
  }
  for(const change of [...j.changes].reverse()) {
   // A command can time out after taking effect. Reconcile "running" from the
   // device, never assume a timeout means nothing changed.
   if(change.status==='prepared'||change.status==='restored') continue;
   await this.context(id,j);
   const current=await this.snapshot(id,change.package,j.user);
   if(!restorableApp(current,change.before)||![change.before.enabled,3].includes(current.enabled)) throw Error(tr('The app changed after cleanup. Recovery stopped.'));
   if(current.enabled!==change.before.enabled) {
    change.status='restoring'; await save();
    const result=await this.adb.shell(id,'pm',change.before.enabled===0?'default-state':'enable','--user',j.user,change.package);
    if(/Error|Exception|Failure/i.test(result)) throw Error(tr('Android refused the change.'));
   }
   const restored=await this.snapshot(id,change.package,j.user);
   if(!restorableApp(restored,change.before)||restored.enabled!==change.before.enabled) throw Error(tr('Could not confirm recovery.'));
   change.status='restored'; await save();
  }
  let startupWarning='';
  if(core(j.changes)) {
   try {await this.verifyHome(id,j);} catch {
    // Package recovery is complete, even if the current launcher route needs
    // repair. Unlock original-launcher restoration rather than deadlocking both.
    startupWarning=tr('Google services were restored, but automatic startup could not be confirmed. Use Restore original home screen if needed.');
   }
   // Re-enabled Setup can reclaim HOME. Keep the helper in that case, even
   // when it wasn't necessary before this session on this firmware.
   if(!startupWarning&&!j.before.bridge&&same(await this.adb.resolveHome(id,j.user),HOME)) await this.adb.bridge(id,j.user,false);
  }
  j.status=finalStatus; j.startupVerified=!startupWarning; delete j.error; await this.write(j);return startupWarning;
 }
 apply(id,token) {return this.adb.exclusive(async()=>{
  const plan=this.plans.get(token); this.plans.delete(token);
  if(!plan||plan.serial!==id||this.now()-plan.created>900000) throw Error(tr('This plan expired. Review a new plan.'));
  const info=await this.context(id,plan), existing=await this.read(info.identity);
  if(existing&&active.has(existing.status)) throw Error(tr('Restore this Google-services session before making a new selection.'));
  if(ownBridge(info)!==plan.before.bridge||!same(info.roleHome||info.home,plan.before.roleHome)) throw Error(tr('The app state changed after the preview.'));
  if(core(plan.changes)) {
   await this.requireHome(id,info);
   if(!equal(await this.snapshot(id,PACKAGE,info.user),plan.before.home)) throw Error(tr('The app state changed after the preview.'));
  }
  for(const c of plan.changes) if(!equal(await this.snapshot(id,c.package,info.user),c.before)) throw Error(tr('The app state changed after the preview.'));
  const j={schema:1,...plan,created:new Date(this.now()).toISOString(),status:'preparing'}; delete j.serial;
  await this.write(j);
  try {
   if(core(j.changes)) {
    await this.adb.launch(id); await this.adb.wait(700);
    if(!same(foreground(await this.adb.shell(id,'dumpsys','activity','activities')),HOME)) throw Error(tr('Could not confirm automatic startup.'));
    await this.readyBridge(id,j.user);
   }
   for(const c of j.changes) {
    await this.context(id,j);
    if(!equal(await this.snapshot(id,c.package,j.user),c.before)) throw Error(tr('The app state changed after the preview.'));
    if(byPackage.get(c.package).setup) await this.checkSetupNetwork(id);
    c.status='running'; j.status='applying'; await this.write(j);
    this.adb.progress(tr('Disabling {0}…',tr(byPackage.get(c.package).name)));
    const result=await this.adb.shell(id,'pm','disable-user','--user',j.user,c.package);
    if(/Error|Exception|Failure/i.test(result)) throw Error(tr('Android refused the change.'));
    const after=await this.snapshot(id,c.package,j.user);
    if(!sameApp(after,c.before)||after.enabled!==3) throw Error(tr('Could not confirm the change.'));
    c.status='done'; await this.write(j);
   }
   if(core(j.changes)) {await this.adb.setHome(id,j.user,HOME); await this.verifyHome(id,j,setup(j.changes));}
   await this.context(id,j); j.status='active'; await this.write(j);
   return {message:tr('The selected Google services are disabled. Test your apps and restart the TV when convenient. Restore is available here.')};
  } catch(e) {
   let warning='';
   try {warning=await this.rollback(id,j,'rolledBack',true);}
   catch(recovery) {j.status='needsReview';j.error=String(recovery.message).slice(0,800);await this.write(j);throw Error(tr('Google-services recovery is incomplete. Reconnect this TV and choose Restore Google services. {0}',recovery.message));}
   throw Error(e.message+' '+(warning||tr('The Google-service changes were rolled back.')));
  }
 });}
 restore(id) {return this.adb.exclusive(async()=>{
  const info=await this.context(id), j=await this.read(info.identity);
  if(!j||!active.has(j.status)) throw Error(tr('No Google-services session is saved for this TV.'));
  try {const warning=await this.rollback(id,j,'restored');return {message:warning||tr('Your previous Google-service settings were restored.')};}
  catch(e) {j.status='needsReview';j.error=String(e.message).slice(0,800);await this.write(j);throw Error(tr('Google-services recovery is incomplete. Reconnect this TV and choose Restore Google services. {0}',e.message));}
 });}
}
module.exports={GoogleServices,catalog};
