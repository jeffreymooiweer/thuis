'use strict';
const test=require('node:test'),assert=require('node:assert/strict');
const fs=require('node:fs/promises'),os=require('node:os'),path=require('node:path');
const {GoogleServices,catalog}=require('../src/google-services.cjs');
const {classify,packageState}=require('../src/debloat.cjs');
const {HOME,PACKAGE,BRIDGE,GOOGLE,same}=require('../src/adb.cjs');
const ID='test-tv:5555',SETUP='com.google.android.tungsten.setupwraith',GMS='com.google.android.gms',GSF='com.google.android.gsf',STORE='com.android.vending',CAST='com.google.android.apps.mediashell';
const STOCK='com.google.android.apps.tv.launcherx',RECOVERY=SETUP+'/.RecoveryActivity',OTHER='com.example.keys/.Service',SETTINGS='com.android.tv.settings/.MainSettings';
async function fixture(t,overrides={}){
 const dir=await fs.mkdtemp(path.join(os.tmpdir(),'home-google-'));t.after(()=>fs.rm(dir,{recursive:true,force:true}));
 const state={identity:'a'.repeat(64),user:'0',firmware:'example/tv:12/test:user/release',installed:true,role:HOME,services:[OTHER,BRIDGE],active:HOME,connected:true,protocol:2,bridgeConnected:true,stockEnabled:false,...overrides};
 const packages=new Map(catalog.map((c,i)=>[c.package,{installed:true,enabled:0,version:'100',uid:10100+i,shared:c.package===GMS||c.package===GSF}]));
 packages.set(PACKAGE,{installed:true,enabled:0,version:'42',uid:10200,shared:false});
 const calls=[];
 const check=id=>{assert.equal(id,ID);if(!state.connected)throw Error('TV disconnected.');};
 const resolved=()=>state.resolver|| (state.stockEnabled?GOOGLE:packages.get(SETUP)?.enabled<2?RECOVERY:HOME);
 const adb={dataDir:dir,progress:()=>{},wait:async()=>{},busy:false,
  async exclusive(fn){if(this.busy)throw Error('Busy');this.busy=true;try{return await fn();}finally{this.busy=false;}},
  assertCompatible:info=>{if(!info.compatible)throw Error('Unsupported TV');},
  async inspect(id){check(id);return {identity:state.identity,serial:id,user:state.user,manufacturer:'Example',model:'TV',compatible:true,installed:state.installed,home:resolved(),roleHome:state.role,services:[...state.services],homes:[HOME]};},
  async homeBridgeStatus(id){check(id);return {protocol:state.protocol,enabled:state.services.includes(BRIDGE),connected:state.bridgeConnected,ownsHome:same(state.role,HOME)};},
  async resolveHome(id){check(id);return resolved();},
  async bridge(id,user,on){check(id);assert.equal(user,state.user);calls.push(['bridge',on]);state.services=state.services.filter(s=>s!==BRIDGE);if(on)state.services.push(BRIDGE);},
  async setHome(id,user,component){check(id);assert.equal(user,state.user);calls.push(['setHome',component]);state.role=component;},
  async launch(id){check(id);calls.push(['launch']);state.active=state.crashHome?SETTINGS:HOME;if(state.updateOnLaunch)packages.get(GMS).version='101';},
  async pressHome(id){check(id);calls.push(['pressHome']);if(!state.consumeHome)state.active=state.services.includes(BRIDGE)?HOME:resolved();return state.active;},
  async shell(id,...args){check(id);calls.push(args);const s=args.join(' ');
   if(s==='getprop ro.build.fingerprint')return state.firmware;
   if(s==='dumpsys wifi')return state.wifi??'NetworkConfig cname=android.uid.system';
   if(args[0]==='pm'&&args[1]==='list'){
    const pkgs=[...packages].filter(([,p])=>p.installed&&(!args.includes('-e')||p.enabled<2)&&(!args.includes('-d')||p.enabled>=2)).map(([pkg])=>pkg);
    if(state.stockEnabled&&!args.includes('-d'))pkgs.push(STOCK);
    return pkgs.map(p=>'package:'+p).join('\n');
   }
   if(args[0]==='dumpsys'&&args[1]==='package'){
    const p=packages.get(args[2]);if(!p)return 'Unable to find package: '+args[2];
    return 'Packages:\n  Package ['+args[2]+'] (current):\n    userId='+p.uid+'\n    versionCode='+p.version+'\n'+(p.shared?'    sharedUser=SharedUserSetting{apps/google}\n':'')+'    User '+state.user+': installed='+p.installed+' hidden=false enabled='+p.enabled+'\nHidden system packages:\n  Package ['+args[2]+'] (factory):\n    userId='+p.uid+'\n    versionCode=1\n    User '+state.user+': installed=true enabled=0\n';
   }
   if(args[0]==='pm'&&['disable-user','default-state','enable'].includes(args[1])){
    assert.equal(args[2],'--user');assert.equal(args[3],state.user);assert(catalog.some(c=>c.package===args[4]));
    if(state.refuse===args[4]&&args[1]==='disable-user')return 'Error: protected package';
    packages.get(args[4]).enabled=args[1]==='disable-user'?3:args[1]==='enable'?1:0;
    if(state.timeout===args[4]&&args[1]==='disable-user'){state.timeout=null;throw Error('ADB timed out.');}
    if(state.disconnect===args[4]&&args[1]==='disable-user'){state.connected=false;throw Error('TV disconnected.');}
    if(state.restoreTimeout===args[4]&&args[1]!=='disable-user'){state.restoreTimeout=null;throw Error('ADB timed out.');}
    return 'new state: '+args[1];
   }
   if(args[0]==='am'&&args[1]==='start'){assert(args.includes('android.settings.SETTINGS'));state.active=SETTINGS;return 'Status: ok';}
   if(s==='dumpsys activity activities')return 'mResumedActivity: ActivityRecord{abc u'+state.user+' '+state.active+' t1}';
   throw Error('Unexpected command: '+s);
  }
 };
 return {dir,state,packages,calls,adb,google:new GoogleServices(adb)};
}
const mutations=calls=>calls.filter(c=>['bridge','setHome','launch','pressHome','am'].includes(c[0])||c[0]==='pm'&&['disable-user','default-state','enable'].includes(c[1]));

test('scan and review never mutate; only installed exact choices appear; presets still protect core',async t=>{
 const {google,calls,packages,adb}=await fixture(t);packages.delete(CAST);packages.get(STORE).enabled=3;
 const result=await google.inventory(ID);assert(!result.rows.some(r=>r.package===CAST));assert(result.rows.find(r=>r.package===STORE).disabled);assert.equal(result.session,null);
 const plan=await google.preview(ID,[GMS,SETUP]);assert.equal(plan.core,true);assert.equal(plan.setup,true);assert.deepEqual(mutations(calls),[]);
 const info=await adb.inspect(ID);for(const pkg of [SETUP,GMS,GSF,STORE]){const row=classify({package:pkg,system:true},info,[],[],{preset:'custom',allowUnreviewed:true});assert(row.blocked);assert(row.googleManaged);}
 google.discard(plan.id);await assert.rejects(google.apply(ID,plan.id),/expired/);assert.deepEqual(mutations(calls),[]);
});
test('setup, shared application-UID Google services and optional apps disable and restore across restart',async t=>{
 const {google,packages,state,adb,calls}=await fixture(t,{user:'10'});packages.get(GSF).enabled=1;packages.get(STORE).enabled=3;
 const plan=await google.preview(ID,[GMS,GSF,SETUP,CAST]);await google.apply(ID,plan.id);
 for(const pkg of [GMS,GSF,SETUP,CAST])assert.equal(packages.get(pkg).enabled,3);
 assert.equal(await adb.resolveHome(ID),'nl.thuis.launcher/.MainActivity');assert.deepEqual(state.services,[OTHER,BRIDGE]);
 const next=new GoogleServices(adb);assert.equal((await next.inventory(ID)).session.status,'active');await next.restore(ID);
 assert.equal(packages.get(GSF).enabled,1);for(const pkg of [GMS,SETUP,CAST])assert.equal(packages.get(pkg).enabled,0);
 assert.equal(packages.get(STORE).enabled,3,'Previously disabled app stays disabled');assert.deepEqual(state.services,[OTHER,BRIDGE]);assert(same(state.active,HOME));
 const restored=calls.filter(c=>c[0]==='pm'&&['default-state','enable'].includes(c[1]));assert.equal(restored.at(-1).at(-1),SETUP);
 assert(calls.filter(c=>c[0]==='pm'&&['disable-user','enable','default-state'].includes(c[1])).every(c=>c.includes('10')));
 assert(!calls.some(c=>c.some(x=>['uninstall','clear','reboot'].includes(x))));assert.equal((await next.inventory(ID)).session,null);
});
test('ordinary Google apps can be disabled without replacing the launcher or changing its helper',async t=>{
 const {google,state,calls}=await fixture(t,{role:GOOGLE,stockEnabled:true,services:[OTHER],installed:false,protocol:1});
 const plan=await google.preview(ID,[STORE,CAST]);assert.equal(plan.core,false);await google.apply(ID,plan.id);await google.restore(ID);
 assert.equal(state.role,GOOGLE);assert.deepEqual(state.services,[OTHER]);assert(!calls.some(c=>['bridge','setHome','launch','pressHome','am'].includes(c[0])));
});
test('core choices require working Home role, disabled stock launcher and modern startup helper',async t=>{
 for(const bad of [{role:GOOGLE},{stockEnabled:true},{installed:false},{protocol:1}]){
  const {google,calls}=await fixture(t,bad);await assert.rejects(google.preview(ID,[GMS]));assert.deepEqual(mutations(calls),[]);
 }
});
test('unknown, critical, duplicate, missing, already-disabled and system-UID choices are refused',async t=>{
 const {google,packages,calls}=await fixture(t);
 for(const selection of [[],[GMS,GMS],['com.google.android.webview'],['com.google.android.inputmethod.latin'],['android'],['x;reboot'],[STOCK],null])await assert.rejects(google.preview(ID,selection));
 packages.delete(CAST);await assert.rejects(google.preview(ID,[CAST]));packages.get(STORE).enabled=3;await assert.rejects(google.preview(ID,[STORE]));
 for(const uid of [1000,9999,null]){packages.get(GMS).uid=uid;await assert.rejects(google.preview(ID,[GMS]));}
 assert.deepEqual(mutations(calls),[]);
});
test('preview expires, is single-use, belongs to one TV and pins observed state',async t=>{
 for(const mutate of [f=>{f.state.identity='b'.repeat(64);},f=>{f.state.user='10';},f=>{f.state.firmware='new';},f=>{f.state.role=GOOGLE;},f=>{f.packages.get(GMS).version='101';},f=>{f.packages.get(PACKAGE).version='43';},f=>{f.state.services=[OTHER];},f=>{f.google.now=()=>Date.now()+900001;}]){
  const f=await fixture(t),plan=await f.google.preview(ID,[GMS]);mutate(f);await assert.rejects(f.google.apply(ID,plan.id));assert.deepEqual(mutations(f.calls),[]);
 }
 const {google,calls}=await fixture(t),plan=await google.preview(ID,[GMS]);await assert.rejects(google.apply('other-tv',plan.id),/expired/);await assert.rejects(google.apply(ID,plan.id),/expired/);assert.deepEqual(mutations(calls),[]);
});
test('timeout after disable and a later refusal both roll back confirmed or uncertain changes',async t=>{
 for(const failure of [{timeout:GMS},{refuse:GMS},{resolver:RECOVERY},{consumeHome:true}]){
  const {google,state,packages}=await fixture(t,failure),plan=await google.preview(ID,[SETUP,GMS]);
  await assert.rejects(google.apply(ID,plan.id));assert.equal(packages.get(SETUP).enabled,0);assert.equal(packages.get(GMS).enabled,0);assert.deepEqual(state.services,[OTHER,BRIDGE]);
 }
});
test('a mapper cannot conceal failed native Home after Setup is disabled',async t=>{
 const {google,packages}=await fixture(t,{resolver:RECOVERY}),plan=await google.preview(ID,[SETUP]);
 await assert.rejects(google.apply(ID,plan.id),/rolled back/);assert.equal(packages.get(SETUP).enabled,0);
});
test('failed helper or crashed Home prevents package changes',async t=>{
 for(const options of [{bridgeConnected:false},{crashHome:true},{updateOnLaunch:true}]){
  const {google,calls}=await fixture(t,options),plan=await google.preview(ID,[GMS]);await assert.rejects(google.apply(ID,plan.id));assert(!calls.some(c=>c.includes('disable-user')));
 }
});
test('disconnect after mutation survives process restart and restores only attempted changes',async t=>{
 const {google,packages,adb,state}=await fixture(t,{disconnect:GMS}),plan=await google.preview(ID,[SETUP,GMS,CAST]);
 await assert.rejects(google.apply(ID,plan.id),/recovery is incomplete/);assert.equal(packages.get(SETUP).enabled,3);assert.equal(packages.get(GMS).enabled,3);assert.equal(packages.get(CAST).enabled,0);
 state.connected=true;const recovered=new GoogleServices(adb);assert.equal((await recovered.inventory(ID)).session.status,'needsReview');await recovered.restore(ID);
 for(const pkg of [SETUP,GMS,CAST])assert.equal(packages.get(pkg).enabled,0);
});
test('an interrupted restore reconciles an enable command that already took effect',async t=>{
 const {google,packages,adb,state}=await fixture(t),plan=await google.preview(ID,[SETUP,GMS]);await google.apply(ID,plan.id);
 state.restoreTimeout=GMS;await assert.rejects(google.restore(ID),/recovery is incomplete/);assert.equal(packages.get(GMS).enabled,0);
 await new GoogleServices(adb).restore(ID);assert.equal(packages.get(SETUP).enabled,0);
});
test('saved session blocks a new selection and launcher restoration until Google settings are restored',async t=>{
 const {google}=await fixture(t),plan=await google.preview(ID,[SETUP]);await google.apply(ID,plan.id);
 await assert.rejects(google.preview(ID,[CAST]),/Restore this/);await assert.rejects(google.assertLauncherChangeAllowed(ID),/Restore your Google/);
 await google.restore(ID);await google.assertLauncherChangeAllowed(ID);assert((await google.preview(ID,[CAST])).id);
});
test('restoration keeps the helper if Setup reclaims Home, preserving unrelated accessibility',async t=>{
 const {google,state,adb}=await fixture(t,{services:[OTHER]}),plan=await google.preview(ID,[SETUP]);
 await google.apply(ID,plan.id);assert.deepEqual(state.services,[OTHER,BRIDGE]);await google.restore(ID);
 assert.equal(await adb.resolveHome(ID),RECOVERY);assert.deepEqual(state.services,[OTHER,BRIDGE]);assert.equal(state.active,HOME);
});
test('package and Home app updates do not prevent restoring enabled states',async t=>{
 const {google,packages}=await fixture(t),plan=await google.preview(ID,[GMS]);await google.apply(ID,plan.id);
 packages.get(GMS).version='102';packages.get(PACKAGE).version='43';await google.restore(ID);assert.equal(packages.get(GMS).enabled,0);assert.equal(packages.get(GMS).version,'102');
});
test('firmware re-enabling the stock launcher cannot deadlock Google and original-launcher recovery',async t=>{
 const {google,state,packages}=await fixture(t),plan=await google.preview(ID,[SETUP,GMS]);await google.apply(ID,plan.id);
 state.stockEnabled=true;state.role=GOOGLE;
 const result=await google.restore(ID);assert.match(result.message,/services were restored, but/);
 assert.equal(packages.get(SETUP).enabled,0);assert.equal(packages.get(GMS).enabled,0);await google.assertLauncherChangeAllowed(ID);
 assert.equal((await google.inventory(ID)).session,null);
});
test('firmware changes, UID changes and tampered recovery files stop restoration',async t=>{
 const {google,state,packages,dir}=await fixture(t),plan=await google.preview(ID,[GMS]);await google.apply(ID,plan.id);
 state.firmware='different';await assert.rejects(google.restore(ID));assert.equal(packages.get(GMS).enabled,3);state.firmware='example/tv:12/test:user/release';
 const uid=packages.get(GMS).uid;packages.get(GMS).uid=19999;await assert.rejects(google.restore(ID));packages.get(GMS).uid=uid;
 const file=path.join(dir,'google-services',state.identity+'.json'),saved=JSON.parse(await fs.readFile(file,'utf8'));
 for(const edit of [j=>j.changes[0].package='com.android.systemui',j=>j.changes[0].before.uid=1000,j=>j.changes.push(j.changes[0]),j=>j.identity='b'.repeat(64)]){
  const changed=structuredClone(saved);edit(changed);await fs.writeFile(file,JSON.stringify(changed));await assert.rejects(google.restore(ID));assert.equal(packages.get(GMS).enabled,3);
 }
});
test('journal failures never leave an unrecorded disable and do not prevent in-flight rollback',async t=>{
 const {google,packages,calls}=await fixture(t),plan=await google.preview(ID,[GMS]),write=google.write.bind(google);
 google.write=async()=>{throw Error('Disk full');};await assert.rejects(google.apply(ID,plan.id),/Disk full/);assert.deepEqual(mutations(calls),[]);
 google.write=write;const next=await google.preview(ID,[GMS]);let count=0;google.write=async j=>{if(++count>=3)throw Error('Disk full');return write(j);};await assert.rejects(google.apply(ID,next.id),/Disk full/);assert.equal(packages.get(GMS).enabled,0);
});
test('UID parsing remains opt-in and isolates active packages from factory copies',()=>{
 const text='Packages:\n  Package [com.google.android.gms] (active):\n    appId=10123\n    versionCode=200\n    sharedUser=SharedUserSetting{google}\n    User 0: installed=true enabled=0\nHidden system packages:\n  Package [com.google.android.gms] (factory):\n    userId=10123\n    versionCode=1\n    User 0: installed=true enabled=0\n';
 assert.equal(packageState(text,'0',GMS).uid,undefined);assert.equal(packageState(text,'0',GMS,{includeUid:true}).uid,10123);assert.equal(packageState(text,'0',GMS,{includeUid:true}).shared,true);
});
test('Setup-owned Wi-Fi is blocked and checked again before mutation without storing network details',async t=>{
 const {google,state,calls,dir}=await fixture(t,{wifi:'SSID: private-name cname=com.google.android.tungsten.setupwraith'});
 await assert.rejects(google.preview(ID,[SETUP]),/owns saved Wi-Fi/);assert.deepEqual(mutations(calls),[]);
 state.wifi='cname=android.uid.system';const plan=await google.preview(ID,[SETUP]);assert.equal(plan.network,'checked');
 state.wifi='SSID: private-name cname=com.google.android.tungsten.setupwraith';await assert.rejects(google.apply(ID,plan.id),/owns saved Wi-Fi/);assert(!calls.some(c=>c.includes('disable-user')));
 const journal=await fs.readFile(path.join(dir,'google-services',state.identity+'.json'),'utf8');assert(!journal.includes('private-name'));assert(!journal.includes('cname='));
 state.wifi='unsupported format';assert.equal((await google.preview(ID,[SETUP])).network,'unknown');
});
