'use strict';
const {test}=require('node:test'),assert=require('node:assert/strict');
const fs=require('node:fs/promises'),path=require('node:path'),os=require('node:os');
const {Adb,HOME,PACKAGE,GOOGLE,BRIDGE,same}=require('../src/adb.cjs');
const {LauncherReplacement}=require('../src/launcher-replacement.cjs');
const {classify}=require('../src/debloat.cjs');
const ID='example-tv.local:5555',STOCK=GOOGLE.split('/')[0],OTHER='org.example.reader/.Service',SETTINGS='com.android.tv.settings/.MainActivity';
const RECOVERY='com.google.android.tungsten.setupwraith/.RecoveryActivity';
async function fixture(t,overrides={}){
 const dir=await fs.mkdtemp(path.join(os.tmpdir(),'home-replacement-test-'));t.after(()=>fs.rm(dir,{recursive:true,force:true}));
 const state={role:GOOGLE,active:GOOGLE,services:[OTHER],installed:true,originalEnabled:0,homeEnabled:0,version:'200',shared:false,user:'0',identity:'0123456789abcdef',firmware:'Example/TV/12:release-keys',nativeHome:false,stock:GOOGLE,extra:[],...overrides},calls=[];
 const resolved=()=>state.originalEnabled===3&&state.resolverOverride?state.resolverOverride:state.originalEnabled===3&&state.recoveryActive?RECOVERY:state.originalEnabled===3||state.nativeHome?state.role:state.stock;
 const runner=async(args)=>{
  const cmd=args.slice(2);calls.push(cmd.slice());if(state.disconnected)throw Error('TV disconnected.');
  if(cmd[0]==='devices')return 'List of devices attached\n'+ID+' device model:Example_TV\n';
  assert.equal(cmd.shift(),'-s');assert.equal(cmd.shift(),ID);assert.equal(cmd.shift(),'shell');const s=cmd.join(' ');
  if(s==='am get-current-user')return state.user;
  if(cmd[0]==='getprop')return ({'ro.product.manufacturer':'Example','ro.product.brand':'Example','ro.product.model':'TV','ro.build.version.sdk':'31','ro.build.version.release':'12','ro.serialno':'TEST-1234','ro.build.fingerprint':state.firmware})[cmd[1]]||'';
  if(s==='dumpsys webviewupdate')return 'Current WebView package (name, version): (com.google.android.webview, 130.0)';
  if(s===`settings --user ${state.user} get secure android_id`)return state.identity;
  if(s==='pm list features')return 'feature:android.software.leanback';
  if(s==='wm size')return 'Physical size: 1920x1080';if(s==='wm density')return 'Physical density: 320';
  if(s.startsWith('cmd package resolve-activity'))return resolved();
  if(s.startsWith('cmd package query-activities'))return [state.originalEnabled===3?'':state.stock,...state.extra,state.installed&&state.homeEnabled<2?HOME:''].filter(Boolean).join('\n');
  if(s.startsWith('cmd role get-role-holders'))return state.role.split('/')[0];
  if(s===`settings --user ${state.user} get secure enabled_accessibility_services`)return state.services.join(':')||'null';
  if(s.startsWith('pm list packages')&&cmd.at(-1)===RECOVERY.split('/')[0])return state.setupPresent?'package:'+RECOVERY.split('/')[0]:'';
  if(s.startsWith('pm list packages'))return state.installed?'package:'+PACKAGE:'';
  if(s.startsWith('content call')&&cmd.at(-1)==='homeBridgeStatus')return state.bridgeProtocol===2?'Result: Bundle[{bootCount=4, enabled='+state.services.some(x=>same(x,BRIDGE))+', launches=0, protocol=2, connected='+(state.bridgeConnected!==false)+', recoveryEvents=0, handledBoot=4, ownsHome='+same(state.role,HOME)+', lastReason=boot}]':'Result: null';
  if(cmd[0]==='dumpsys'&&cmd[1]==='package'){
   const home=cmd[2]===PACKAGE;
   const current='Packages:\n  Package ['+cmd[2]+'] (current):\n    userId='+(state.shared&&!home?'1000':'10123')+'\n    versionCode='+(home?'41':state.version)+'\n    User '+state.user+': installed='+(home?state.installed:true)+' hidden=false enabled='+(home?state.homeEnabled:state.originalEnabled)+'\n';
   return current+(state.factoryCopy&&!home?'Hidden system packages:\n  Package ['+cmd[2]+'] (factory):\n    userId=10123\n    versionCode=100\n    User '+state.user+': installed=true enabled=0\n':'');
  }
  if(cmd[0]==='pm'&&['disable-user','default-state','enable'].includes(cmd[1])){
   assert.equal(cmd[2],'--user');assert.equal(cmd[3],state.user);assert.equal(cmd[4],state.stock.split('/')[0]);
   if(cmd[1]==='disable-user'){
    if(state.disableRefused)return 'Error: not allowed';state.originalEnabled=3;
    if(state.dropAfterDisable){state.disconnected=true;throw Error('TV disconnected.');}
    if(state.timeoutAfterDisable){state.timeoutAfterDisable=false;throw Error('ADB did not respond in time.');}
   }else state.originalEnabled=cmd[1]==='enable'?1:0;
   return 'Package '+cmd[4]+' new state: '+cmd[1];
  }
  if(s.startsWith('am start')){
   state.active=cmd.includes('android.settings.SETTINGS')?SETTINGS:HOME;
   if(state.active===HOME&&state.updateOnLaunch){state.version='201';state.updateOnLaunch=false;}
   if(state.active===HOME&&state.crashHome)state.active=SETTINGS;
   return 'Status: ok';
  }
  if(s.startsWith('cmd package set-home-activity')){state.role=cmd.at(-1);return 'Success';}
  if(s===`settings --user ${state.user} delete secure enabled_accessibility_services`){state.services=[];return 'Deleted 1 rows';}
  if(s.startsWith(`settings --user ${state.user} put secure enabled_accessibility_services `)){state.services=cmd.at(-1)==="''"?[]:cmd.at(-1).split(':');return '';}
  if(s.startsWith(`settings --user ${state.user} put secure accessibility_enabled `))return '';
  if(s==='input keyevent 3'){if(!state.consumeHome)state.active=state.mapperOpensHome||state.services.some(x=>same(x,BRIDGE))?HOME:resolved();return '';}
  if(s==='dumpsys activity activities')return 'mResumedActivity: ActivityRecord{abc u'+state.user+' '+state.active+' t1}';
  throw Error('Unexpected fake ADB command: '+s);
 };
 const adb=new Adb({dataDir:dir,payloadDir:dir,runner,wait:async()=>{}}),replacement=new LauncherReplacement(adb);
 return {state,calls,adb,replacement,dir};
}
const writes=calls=>calls.filter(c=>c.includes('disable-user')||c.includes('default-state')||c.includes('enable')||c.includes('set-home-activity')||c.includes('put')||c.includes('delete')||c.includes('start'));

test('replacement preview is read-only and debloat presets always keep launchers protected',async t=>{
 const {adb,replacement,calls}=await fixture(t);const plan=await replacement.preview(ID);assert.equal(plan.package,STOCK);assert(plan.id);assert.deepEqual(writes(calls),[]);
 const info=await adb.inspect(ID);for(const pkg of [STOCK,'com.google.android.tvlauncher','com.google.android.leanbacklauncher',PACKAGE])assert(classify({package:pkg,system:true},info,[]).blocked);
 replacement.discard(plan.id);await assert.rejects(replacement.apply(ID,plan.id),/expired/);assert.deepEqual(writes(calls),[]);
});
test('explicit disable replaces Google priority without a bridge; fresh process restores it',async t=>{
 const {adb,replacement,state,calls}=await fixture(t,{role:HOME,active:HOME,services:[OTHER,BRIDGE]});
 const plan=await replacement.preview(ID);assert.equal((await adb.inspect(ID)).backup,null,'Do not guess the immutable old default on a new PC');
 const result=await replacement.apply(ID,plan.id);assert.equal(result.mode,'replacement');assert.equal(state.originalEnabled,3);assert(same(state.active,HOME));assert.deepEqual(state.services,[OTHER]);
 assert.equal((await replacement.describe(ID,await adb.inspect(ID))).replacement.status,'active');assert(calls.some(c=>c.includes('android.settings.SETTINGS')));
 assert(!calls.some(c=>c.some(x=>['uninstall','clear','reboot'].includes(x))));assert.equal(calls.filter(c=>c.includes('disable-user')).length,1);
 const restarted=new LauncherReplacement(adb);await restarted.restore(ID);assert.equal(state.originalEnabled,0);assert(same(state.active,GOOGLE));assert.deepEqual(state.services,[OTHER]);assert.equal((await restarted.describe(ID,await adb.inspect(ID))).replacement,null);
 await assert.rejects(restarted.restore(ID),/No original/);
});
test('Android TV Home and leanback launcher are supported, and active user is preserved',async t=>{
 for(const stock of ['com.google.android.tvlauncher/.MainActivity','com.google.android.leanbacklauncher/.MainActivity']){
  const {replacement,state,calls}=await fixture(t,{stock,role:stock,active:stock,user:'10',originalEnabled:1});
  const plan=await replacement.preview(ID);await replacement.apply(ID,plan.id);await replacement.restore(ID);assert.equal(state.originalEnabled,1);assert(same(state.active,stock));
  const mutations=writes(calls);assert(mutations.filter(c=>!c.includes('start')).every(c=>c.includes('10')));
 }
});
test('updated system launcher completes review, disable verification and restoration despite a factory copy',async t=>{
 const {replacement,state,calls,adb}=await fixture(t,{factoryCopy:true,role:HOME,services:[OTHER,BRIDGE]});
 const plan=await replacement.preview(ID);assert.equal(plan.package,STOCK);assert.deepEqual(writes(calls),[]);
 await replacement.apply(ID,plan.id);assert.equal(state.originalEnabled,3);assert.equal((await replacement.describe(ID,await adb.inspect(ID))).replacement.status,'active');
 await new LauncherReplacement(adb).restore(ID);assert.equal(state.originalEnabled,0);assert.equal(state.version,'200');assert(same(state.active,GOOGLE));
});
test('factory copy does not prevent rollback after a disable timeout',async t=>{
 const {replacement,state}=await fixture(t,{factoryCopy:true,timeoutAfterDisable:true});const plan=await replacement.preview(ID);
 await assert.rejects(replacement.apply(ID,plan.id),/previous Home setting was restored/);assert.equal(state.originalEnabled,0);assert(same(state.role,GOOGLE));
});
test('multiple installed original launchers require an explicit selection when no previous default is known',async t=>{
 const {replacement,state}=await fixture(t,{role:HOME,nativeHome:true,extra:['com.google.android.tvlauncher/.MainActivity']});
 const plan=await replacement.preview(ID);assert.equal(plan.id,null);assert.equal(plan.candidates.length,2);const selected=await replacement.preview(ID,STOCK);assert(selected.id);assert.equal(state.originalEnabled,0);
});
test('unrecognised, shared UID, missing or disabled Home, and active stock accessibility are refused',async t=>{
 const bad=[{stock:'com.example.vendor/.Home',role:'com.example.vendor/.Home'},{shared:true},{installed:false},{homeEnabled:3},{services:[STOCK+'/.Service']}];
 for(const overrides of bad){const {replacement,calls}=await fixture(t,overrides);await assert.rejects(replacement.preview(ID));assert.deepEqual(writes(calls),[]);}
 const {replacement,calls}=await fixture(t);for(const choice of ['android','com.android.systemui','com.google.android.gms','x;reboot'])await assert.rejects(replacement.preview(ID,choice));assert.deepEqual(writes(calls),[]);
});
test('state, identity, Android user, firmware and expiration changes invalidate a reviewed plan',async t=>{
 for(const change of [{version:'201'},{identity:'fedcba9876543210'},{user:'10'},{firmware:'different'},{role:HOME},{services:[OTHER,BRIDGE]},{homeEnabled:3}]){
  const {replacement,state,calls}=await fixture(t);const plan=await replacement.preview(ID);Object.assign(state,change);await assert.rejects(replacement.apply(ID,plan.id));assert.deepEqual(writes(calls),[]);
 }
 const {replacement,calls}=await fixture(t);const plan=await replacement.preview(ID);replacement.now=()=>Date.now()+900001;await assert.rejects(replacement.apply(ID,plan.id),/expired/);assert.deepEqual(writes(calls),[]);
});
test('a review token is bound to a device and is single-use',async t=>{
 const {replacement,calls}=await fixture(t);const plan=await replacement.preview(ID);await assert.rejects(replacement.apply('another-tv:5555',plan.id),/expired/);await assert.rejects(replacement.apply(ID,plan.id),/expired/);assert.deepEqual(writes(calls),[]);
});
test('refused disable and timeouts after successful disable both restore prior state',async t=>{
 for(const failure of [{disableRefused:true},{timeoutAfterDisable:true}]){
  const {replacement,state,adb}=await fixture(t,{role:HOME,services:[OTHER,BRIDGE],...failure});const plan=await replacement.preview(ID);
  await assert.rejects(replacement.apply(ID,plan.id),/previous Home setting was restored/);assert.equal(state.originalEnabled,0);assert(same(state.role,HOME));assert.deepEqual(state.services,[OTHER,BRIDGE]);assert.equal((await replacement.describe(ID,await adb.inspect(ID))).replacement,null);
 }
});
test('a Home key consumed by a mapper cannot pass by leaving Home already visible',async t=>{
 const {replacement,state}=await fixture(t,{consumeHome:true});const plan=await replacement.preview(ID);await assert.rejects(replacement.apply(ID,plan.id),/previous Home setting was restored/);assert.equal(state.originalEnabled,0);assert(same(state.role,GOOGLE));assert.deepEqual(state.services,[OTHER]);
});
test('saved Home role cannot hide a recovery Activity that takes over after reboot',async t=>{
 const {replacement,state,adb}=await fixture(t);const plan=await replacement.preview(ID);await replacement.apply(ID,plan.id);
 state.recoveryActive=true;state.active=RECOVERY;
 const info=await adb.inspect(ID);assert(same(info.roleHome,HOME));assert(same(info.home,RECOVERY));
 const report=await new LauncherReplacement(adb).describe(ID,info);
 assert.equal(report.replacement.status,'needsReview');assert.equal(report.replacement.canRestore,true);
 await replacement.restore(ID);assert.equal(state.originalEnabled,0);assert(same(state.active,GOOGLE));
});
test('a key mapper opening Home cannot conceal a higher-priority boot recovery Activity',async t=>{
 const {replacement,state,calls}=await fixture(t,{recoveryActive:true,mapperOpensHome:true});
 const plan=await replacement.preview(ID);await assert.rejects(replacement.apply(ID,plan.id),/previous Home setting was restored/);
 assert.equal(state.originalEnabled,0);assert(same(state.role,GOOGLE));assert.deepEqual(state.services,[OTHER]);
 assert(!calls.some(c=>c.includes('android.settings.SETTINGS')),'Reject the resolver mismatch before the Home-key check');
 assert(!writes(calls).some(c=>c.includes(RECOVERY)||c.includes(RECOVERY.split('/')[0])),'Do not disable a setup package or component as an implicit workaround');
});
test('Google recovery uses the verified startup helper before disabling only the original launcher',async t=>{
 const {replacement,state,calls,adb}=await fixture(t,{setupPresent:true,recoveryActive:true,bridgeProtocol:2});
 const plan=await replacement.preview(ID);assert.equal(plan.startupAssist,true);assert.deepEqual(writes(calls),[]);
 const result=await replacement.apply(ID,plan.id);assert.equal(result.mode,'replacement-bridge');assert.equal(state.originalEnabled,3);assert.deepEqual(state.services,[OTHER,BRIDGE]);assert(same(state.active,HOME));
 const enable=calls.findIndex(c=>c.includes('put')&&c.includes('enabled_accessibility_services'));
 const disable=calls.findIndex(c=>c.includes('disable-user'));assert(enable>=0&&enable<disable);
 assert(!writes(calls).some(c=>c.includes(RECOVERY)||c.includes(RECOVERY.split('/')[0])));
 const status=(await new LauncherReplacement(adb).describe(ID,await adb.inspect(ID))).replacement;assert.equal(status.status,'active');assert.equal(status.startupAssist,true);
 await new LauncherReplacement(adb).restore(ID);assert.equal(state.originalEnabled,0);assert.deepEqual(state.services,[OTHER]);assert(same(state.active,GOOGLE));
});
test('an enabled setup package prepares for recovery even when it does not currently win HOME',async t=>{
 const {replacement,state,adb}=await fixture(t,{setupPresent:true,bridgeProtocol:2});
 const plan=await replacement.preview(ID);await replacement.apply(ID,plan.id);
 state.recoveryActive=true;assert.equal((await replacement.describe(ID,await adb.inspect(ID))).replacement.status,'active');
});
test('an old Home APK cannot enter assisted replacement',async t=>{
 const {replacement,calls}=await fixture(t,{setupPresent:true,recoveryActive:true});
 await assert.rejects(replacement.preview(ID),/Update .* before/);assert.deepEqual(writes(calls),[]);
});
test('an unbound helper cancels before disabling the original launcher',async t=>{
 const {replacement,state,calls}=await fixture(t,{setupPresent:true,bridgeProtocol:2,bridgeConnected:false});
 const plan=await replacement.preview(ID);await assert.rejects(replacement.apply(ID,plan.id),/automatic startup/);
 assert(!calls.some(c=>c.includes('disable-user')));assert.equal(state.originalEnabled,0);assert.deepEqual(state.services,[OTHER]);assert(same(state.role,GOOGLE));
});
test('assisted verification does not accept an unrelated recovery activity',async t=>{
 const {replacement,state}=await fixture(t,{setupPresent:true,bridgeProtocol:2,resolverOverride:'com.example.vendor/.RecoveryActivity'});
 const plan=await replacement.preview(ID);await assert.rejects(replacement.apply(ID,plan.id),/automatic startup/);assert.equal(state.originalEnabled,0);assert.deepEqual(state.services,[OTHER]);
});
test('assisted replacement requires the helper to stay enabled, bound, and own HOME',async t=>{
 const {replacement,state,adb}=await fixture(t,{setupPresent:true,recoveryActive:true,bridgeProtocol:2});
 const plan=await replacement.preview(ID);await replacement.apply(ID,plan.id);
 const good={services:[OTHER,BRIDGE],bridgeConnected:true,role:HOME};
 for(const change of [{services:[OTHER]},{bridgeConnected:false},{role:GOOGLE}]){
  Object.assign(state,good,change);assert.equal((await replacement.describe(ID,await adb.inspect(ID))).replacement.status,'needsReview');
 }
 Object.assign(state,good);assert.equal((await replacement.describe(ID,await adb.inspect(ID))).replacement.status,'active');
});
test('an older active replacement journal recognises a repaired, verified startup helper',async t=>{
 const {replacement,state,adb,dir}=await fixture(t);const plan=await replacement.preview(ID);await replacement.apply(ID,plan.id);
 const info=await adb.inspect(ID),file=path.join(dir,'launcher-replacement',info.identity+'.json'),journal=JSON.parse(await fs.readFile(file,'utf8'));
 delete journal.startupAssist;await fs.writeFile(file,JSON.stringify(journal));
 Object.assign(state,{services:[OTHER,BRIDGE],bridgeProtocol:2,recoveryActive:true});
 const report=(await new LauncherReplacement(adb).describe(ID,await adb.inspect(ID))).replacement;assert.equal(report.status,'active');assert.equal(report.startupAssist,true);
});
test('disconnect after disabling creates durable recovery; reconnect restores the original launcher',async t=>{
 const {replacement,state,adb}=await fixture(t,{dropAfterDisable:true});const plan=await replacement.preview(ID);await assert.rejects(replacement.apply(ID,plan.id),/Recovery stopped/);assert.equal(state.originalEnabled,3);
 state.disconnected=false;const restarted=new LauncherReplacement(adb);assert.equal((await restarted.describe(ID,await adb.inspect(ID))).replacement.status,'needsReview');await restarted.restore(ID);assert.equal(state.originalEnabled,0);assert(same(state.active,GOOGLE));
});
test('updates during launch cancel before disabling, and later stock app updates remain restorable',async t=>{
 const {replacement,state,calls}=await fixture(t,{updateOnLaunch:true});const plan=await replacement.preview(ID);await assert.rejects(replacement.apply(ID,plan.id),/previous Home setting was restored/);assert.equal(state.originalEnabled,0);assert(!calls.some(c=>c.includes('disable-user')));
 const next=await replacement.preview(ID);await replacement.apply(ID,next.id);state.version='205';await replacement.restore(ID);assert.equal(state.originalEnabled,0);assert.equal(state.version,'205');
});
test('Home must actually launch before the original launcher may be disabled',async t=>{
 const {replacement,state,calls}=await fixture(t,{crashHome:true});const plan=await replacement.preview(ID);await assert.rejects(replacement.apply(ID,plan.id));assert(!calls.some(c=>c.includes('disable-user')));assert.equal(state.originalEnabled,0);
});
test('journal failure before changes leaves TV untouched; later journal failure does not prevent rollback',async t=>{
 const {replacement,state,calls}=await fixture(t);let plan=await replacement.preview(ID),write=replacement.write.bind(replacement);replacement.write=async()=>{throw Error('Disk full');};await assert.rejects(replacement.apply(ID,plan.id),/Disk full/);assert.deepEqual(writes(calls),[]);
 replacement.write=write;plan=await replacement.preview(ID);let saved=0;replacement.write=async j=>{if(++saved>=3)throw Error('Disk full');return write(j);};await assert.rejects(replacement.apply(ID,plan.id),/Disk full/);assert.equal(state.originalEnabled,0);assert(same(state.role,GOOGLE));
});
test('recovery refuses an identity mismatch or tampered journal',async t=>{
 const {replacement,adb,state,dir}=await fixture(t);const plan=await replacement.preview(ID);await replacement.apply(ID,plan.id);const info=await adb.inspect(ID),file=path.join(dir,'launcher-replacement',info.identity+'.json'),saved=JSON.parse(await fs.readFile(file,'utf8'));
 state.firmware='changed-build';await assert.rejects(replacement.restore(ID));assert.equal(state.originalEnabled,3);state.firmware=saved.firmware;
 for(const change of [{identity:'f'.repeat(64)},{package:'com.android.systemui'},{original:'x/.Activity'},{before:{...saved.before,package:{...saved.before.package,enabled:3}}}]){await fs.writeFile(file,JSON.stringify({...saved,...change}));await assert.rejects(replacement.restore(ID));assert.equal(state.originalEnabled,3);}
});

test('legacy Android empty accessibility list supports replacement and complete recovery',async t=>{
  const {adb,replacement,state,calls}=await fixture(t,{services:[],stock:'com.google.android.tvlauncher/.HomeScreen'});
  const runner=adb.runner;
  adb.runner=async(...args)=>{if(args[0].includes('delete'))throw Error('--user not supported for delete and list.');return runner(...args);};
  const plan=await replacement.preview(ID);
  await replacement.apply(ID,plan.id);
  assert.equal(state.originalEnabled,3);
  assert(same(state.active,HOME));
  await replacement.restore(ID);
  assert.equal(state.originalEnabled,0);
  assert(same(state.active,state.stock));
  assert.deepEqual(state.services,[]);
  assert(!calls.some(c=>c.includes('delete')));
});
