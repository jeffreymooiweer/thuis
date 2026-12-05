'use strict';
const fs=require('node:fs/promises'),path=require('node:path'),crypto=require('node:crypto');
const {t:tr}=require('./locale.cjs');
const {HOME,PACKAGE,BRIDGE,same,component,foreground}=require('./adb.cjs');
const {packageState}=require('./debloat.cjs');
// Dedicated launchers only. OEM settings, setup and system packages never enter this path.
const supported=require('./launcher-packages.cjs');
const RECOVERY='com.google.android.tungsten.setupwraith/.RecoveryActivity';
const bridgeReady=s=>s?.protocol===2&&s.enabled&&s.connected&&s.ownsHome;
const unfinished=new Set(['preparing','applying','active','restoring','needsReview']);
const enabled=s=>s.installed&&[0,1].includes(s.enabled)&&!s.shared&&!!s.version;
const equal=(a,b)=>JSON.stringify(a)===JSON.stringify(b);
class LauncherReplacement {
 constructor(adb,{now=Date.now}={}){this.adb=adb;this.now=now;this.plans=new Map();this.directory=path.join(adb.dataDir,'launcher-replacement');}
 file(identity){if(!/^[a-f0-9]{64}$/.test(identity||''))throw Error(tr('The device identity could not be verified for automatic recovery.'));return path.join(this.directory,identity+'.json');}
 validate(j){if(j.startupAssist!==undefined&&typeof j.startupAssist!=='boolean')throw Error(tr('Invalid recovery file.'));if(j.schema!==1||!supported[j.package]||!same(j.original,j.package+'/'+component(j.original).split('/')[1])||!/^\d+$/.test(j.user)||!j.firmware||!j.before||typeof j.before.bridge!=='boolean'||!enabled(j.before.package)||!j.before.home||!['preparing','applying','active','restoring','needsReview','restored','rolledBack'].includes(j.status))throw Error(tr('Invalid recovery file.'));component(j.before.home);this.file(j.identity);return j;}
 async read(identity){try{const j=this.validate(JSON.parse(await fs.readFile(this.file(identity),'utf8')));if(j.identity!==identity)throw Error(tr('Invalid recovery file.'));return j;}catch(e){if(e.code==='ENOENT')return null;throw e;}}
 async write(j){this.validate(j);await fs.mkdir(this.directory,{recursive:true,mode:0o700});const file=this.file(j.identity),temp=file+'.'+crypto.randomUUID()+'.tmp',handle=await fs.open(temp,'wx',0o600);try{await handle.writeFile(JSON.stringify(j,null,2));await handle.sync();}finally{await handle.close();}await fs.rename(temp,file);}
 async snapshot(id,pkg,user){if(!supported[pkg]&&pkg!==PACKAGE)throw Error(tr('Invalid Android component.'));return packageState(await this.adb.shell(id,'dumpsys','package',pkg),user,pkg);}
 async firmware(id){const value=await this.adb.shell(id,'getprop','ro.build.fingerprint');if(!value||/\s/.test(value))throw Error(tr('Could not determine the app state reliably.'));return value;}
 async identity(id,j){const info=await this.adb.inspect(id);if(info.identity!==j.identity||info.user!==j.user||await this.firmware(id)!==j.firmware)throw Error(tr('The device identity could not be verified for automatic recovery.'));return info;}
 async describe(id,info){
  if(!info.identity)return {...info,replacement:null};const j=await this.read(info.identity);
  if(!j||!unfinished.has(j.status))return {...info,replacement:null};
  const state=await this.snapshot(id,j.package,info.user),hasBridge=info.services.some(s=>same(s,BRIDGE));
  const assisted=hasBridge?await this.adb.homeBridgeStatus(id,info.user):null;
  const route=hasBridge?bridgeReady(assisted)&&(same(info.home,HOME)||same(info.home,RECOVERY)):!j.startupAssist&&same(info.home,HOME);
  const active=j.status==='active'&&state.installed&&state.enabled===3&&info.installed&&same(info.roleHome||info.home,HOME)&&route;
  return {...info,replacement:{status:active?'active':'needsReview',name:supported[j.package],canRestore:true,startupAssist:hasBridge&&bridgeReady(assisted)}};
 }

 async preview(id,choice){return this.adb.exclusive(async()=>{
  const info=await this.adb.inspect(id);this.adb.assertCompatible(info);this.file(info.identity);
  if(!info.installed||!info.homes.some(h=>same(h,HOME)))throw Error(tr('Install Thuis first.'));
  const previous=await this.read(info.identity);if(previous&&unfinished.has(previous.status))throw Error(tr('Restore the original launcher before replacing it again.'));
  const candidates=[...new Map(info.homes.filter(h=>supported[h.split('/')[0]]).map(h=>[h.split('/')[0],{component:h,package:h.split('/')[0],name:supported[h.split('/')[0]]}])).values()];
  const preferred=info.backup?.originalHome||(!same(info.home,HOME)?info.home:null);
  const selected=choice?candidates.find(c=>c.package===choice):candidates.find(c=>same(c.component,preferred))||(candidates.length===1?candidates[0]:null);
  if(choice&&!selected||!candidates.length)throw Error(tr('This launcher cannot be replaced automatically on this TV.'));
  if(!selected)return {candidates,id:null};
  if(info.services.some(s=>s.split('/')[0]===selected.package))throw Error(tr('Required for controls, recovery or system features'));
  const original=await this.snapshot(id,selected.package,info.user),home=await this.snapshot(id,PACKAGE,info.user),firmware=await this.firmware(id);
  if(!enabled(original)||!enabled(home))throw Error(tr('Could not determine the app state reliably.'));
  const beforeHome=info.roleHome||info.home;if(!beforeHome||!info.homes.some(h=>same(h,beforeHome)))throw Error(tr('The original home screen is unknown. Choose the default launcher manually in TV settings.'));
  // Google's recovery Activity can re-enable itself after this scan. Keep the
  // helper ready before disabling Google TV, without touching its setup package.
  const setup=selected.package==='com.google.android.apps.tv.launcherx'?await this.adb.shell(id,'pm','list','packages','-e','--user',info.user,RECOVERY.split('/')[0]):'';
  const startupAssist=setup.split(/\r?\n/).includes('package:'+RECOVERY.split('/')[0]);
  if(startupAssist&&(await this.adb.homeBridgeStatus(id,info.user))?.protocol!==2)throw Error(tr('Update Thuis before setting up automatic startup.'));
  const plan={id:crypto.randomUUID(),serial:id,created:this.now(),identity:info.identity,user:info.user,firmware,original:selected.component,package:selected.package,home,startupAssist,before:{package:original,home:beforeHome,bridge:info.services.some(s=>same(s,BRIDGE))}};
  // Keep review tokens short-lived, single-use and bound to this device and observed state.
  for(const [key,value] of this.plans)if(value.serial===id||this.now()-value.created>900000)this.plans.delete(key);
  this.plans.set(plan.id,plan);return {id:plan.id,candidates,package:plan.package,name:selected.name,startupAssist,device:[info.manufacturer,info.model].join(' ')};
 });}
 discard(id){this.plans.delete(id);}
 async verifyFromSettings(id,user,expected,startupAssist=false){
  // A saved HOME role and a remapped remote key can both look correct while
  // Google's higher-priority RecoveryActivity wins HOME at the next boot.
  const verify=async()=>{const resolved=await this.adb.resolveHome(id,user);if(startupAssist){if(!same(expected,HOME)||(!same(resolved,HOME)&&!same(resolved,RECOVERY))||!bridgeReady(await this.adb.homeBridgeStatus(id,user)))throw Error(tr('Could not confirm automatic startup.'));}else if(!same(resolved,expected))throw Error(tr('Could not confirm the change.'));};
  await verify();
  const result=await this.adb.shell(id,'am','start','--user',user,'-W','-a','android.settings.SETTINGS');
  if(!/Status: ok/.test(result)||/Error:/.test(result))throw Error(tr('Could not confirm the change.'));
  await this.adb.wait(500);const other=foreground(await this.adb.shell(id,'dumpsys','activity','activities'));
  if(!other||same(other,expected)||!other.includes('/'))throw Error(tr('Could not confirm the change.'));
  if(!same(await this.adb.pressHome(id),expected))throw Error(tr('Could not confirm the change.'));
  await verify();
 }
 async restorePackage(id,j){
  await this.identity(id,j);const state=await this.snapshot(id,j.package,j.user);
  // A Play Store update must not prevent re-enabling a dedicated launcher.
  // Restore the enabled state, leaving the currently installed APK and its data intact.
  if(!state.installed||!state.version||state.shared||![j.before.package.enabled,3].includes(state.enabled))throw Error(tr('The app changed after cleanup. Recovery stopped.'));
  if(state.enabled!==j.before.package.enabled){const result=await this.adb.shell(id,'pm',j.before.package.enabled===0?'default-state':'enable','--user',j.user,j.package);if(/Error|Exception|Failure/i.test(result))throw Error(tr('Android refused the change.'));}
  const restored=await this.snapshot(id,j.package,j.user);
  if(!restored.installed||restored.shared||!restored.version||restored.enabled!==j.before.package.enabled)throw Error(tr('Could not confirm recovery.'));
 }
 async rollback(id,j){
  j.status='restoring';await this.write(j).catch(()=>{});await this.restorePackage(id,j);
  await this.adb.setHome(id,j.user,j.before.home);await this.adb.bridge(id,j.user,j.before.bridge);
  // Restore the prior role and our own accessibility state, preserving other services.
  const info=await this.identity(id,j);if(!same(info.roleHome||info.home,j.before.home)||info.services.some(s=>same(s,BRIDGE))!==j.before.bridge)throw Error(tr('Could not confirm recovery.'));
  await this.adb.pressHome(id);j.status='rolledBack';await this.write(j);
 }
 async apply(id,token){return this.adb.exclusive(async()=>{
  const plan=this.plans.get(token);this.plans.delete(token);
  if(!plan||plan.serial!==id||this.now()-plan.created>900000)throw Error(tr('This plan expired. Review a new plan.'));
  const info=await this.identity(id,plan),prior=await this.read(plan.identity);
  if(prior&&unfinished.has(prior.status))throw Error(tr('Restore the original launcher before replacing it again.'));
  if(!equal(await this.snapshot(id,plan.package,plan.user),plan.before.package)||!equal(await this.snapshot(id,PACKAGE,plan.user),plan.home)||!same(info.roleHome||info.home,plan.before.home)||info.services.some(s=>same(s,BRIDGE))!==plan.before.bridge)throw Error(tr('The app state changed after the preview.'));
  const j={schema:1,...plan,status:'preparing',created:new Date(this.now()).toISOString()};delete j.serial;delete j.home;
  await this.write(j);
  try{
   await this.adb.launch(id);await this.adb.wait(700);
   if(!same(foreground(await this.adb.shell(id,'dumpsys','activity','activities')),HOME))throw Error(tr('Could not confirm the change.'));
   await this.identity(id,j);
   if(!equal(await this.snapshot(id,j.package,j.user),j.before.package)||!equal(await this.snapshot(id,PACKAGE,j.user),plan.home))throw Error(tr('The app state changed after the preview.'));
   await this.adb.setHome(id,j.user,HOME);await this.adb.bridge(id,j.user,!!j.startupAssist);
   if(j.startupAssist){
    let ready=false;for(let attempt=0;attempt<8;attempt++){if(bridgeReady(await this.adb.homeBridgeStatus(id,j.user))){ready=true;break;}await this.adb.wait(350);}
    if(!ready)throw Error(tr('Could not confirm automatic startup.'));
   }
   j.status='applying';await this.write(j);
   const result=await this.adb.shell(id,'pm','disable-user','--user',j.user,j.package);
   if(/Error|Exception|Failure/i.test(result))throw Error(tr('Android refused the change.'));
   const after=await this.snapshot(id,j.package,j.user);
   if(!after.installed||after.shared||after.enabled!==3||after.version!==j.before.package.version)throw Error(tr('Could not confirm the change.'));
   // Disabling an app changes the candidate set. Reapply and independently
   // verify the actual resolver; a successful role assignment is not enough.
   await this.adb.setHome(id,j.user,HOME);
   await this.verifyFromSettings(id,j.user,HOME,!!j.startupAssist);await this.identity(id,j);
   j.status='active';await this.write(j);return {message:tr(j.startupAssist?'Thuis is ready with automatic startup. The original launcher is disabled.':'Thuis is now the launcher. The original launcher is disabled.'),mode:j.startupAssist?'replacement-bridge':'replacement'};
  }catch(e){
   try{await this.rollback(id,j);}catch(recovery){j.status='needsReview';j.error=String(recovery.message).slice(0,800);await this.write(j);throw Error(tr('Recovery stopped: {0}',recovery.message));}
   throw Error(e.message+' '+tr('The previous Home setting was restored.'));
  }
 });}
 async restore(id){return this.adb.exclusive(async()=>{
  const info=await this.adb.inspect(id),j=await this.read(info.identity);
  if(!j||!unfinished.has(j.status))throw Error(tr('No original home screen was saved for this TV and Android user.'));
  await this.identity(id,j);j.status='restoring';await this.write(j);
  try{await this.restorePackage(id,j);await this.adb.bridge(id,j.user,false);await this.adb.setHome(id,j.user,j.original);await this.verifyFromSettings(id,j.user,j.original);j.status='restored';await this.write(j);return {message:tr('The original home screen was restored.')};}
  catch(e){j.status='needsReview';j.error=String(e.message).slice(0,800);await this.write(j);throw Error(tr('Recovery stopped: {0}',e.message));}
 });}
}
module.exports={LauncherReplacement,supported};
