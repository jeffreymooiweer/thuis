'use strict';
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const path = require('node:path');
const os = require('node:os');
const crypto = require('node:crypto');
const {Adb,endpoint,serial,component,devices,dimensions,foreground,same,shellArg,roleDumpHolders,launcherComponent,HOME,BRIDGE,GOOGLE} = require('../src/adb.cjs');
const ID='tv-example.local:5555', OTHER='org.example.reader/.AccessibilityService';

async function fixture(t, overrides={}) {
  const dir=await fs.mkdtemp(path.join(os.tmpdir(),'thuis-installer-test-'));
  t.after(()=>fs.rm(dir,{recursive:true,force:true}));
  const state={home:GOOGLE,role:GOOGLE,active:GOOGLE,services:[OTHER],installed:false,nativeHome:true,authorized:true,tv:true,sdk:31,user:'0',identity:'0123456789abcdef',...overrides};
  const calls=[];
  const runner=async(args, options)=>{
    calls.push({args:[...args],input:options.input});const a=args.slice(2);
    if(a[0]==='devices')return 'List of devices attached\n'+ID+'\t'+(state.authorized?'device':'unauthorized')+' product:tv model:Example_TV transport_id:1\n';
    if(a[0]==='connect')return 'connected to '+a[1];
    if(a[0]==='pair')return 'Successfully paired to '+a[1];
    assert.equal(a[0],'-s');assert.equal(a[1],ID);const cmd=a.slice(2);
    if(cmd[0]==='install'){state.installed=true;return 'Performing Streamed Install\nSuccess';}
    assert.equal(cmd.shift(),'shell');const s=cmd.join(' ');
    if(s==='am get-current-user')return state.user;
    const props={'ro.product.manufacturer':'Example','ro.product.model':'Television','ro.build.version.sdk':String(state.sdk),'ro.build.version.release':'12','ro.serialno':'EXAMPLE-00001'};
    if(cmd[0]==='getprop')return props[cmd[1]];
    if(s===`settings --user ${state.user} get secure android_id`)return state.identity;
    if(s==='pm list features')return state.tv?'feature:android.software.leanback':'feature:android.hardware.touchscreen';
    if(s==='wm size')return 'Physical size: 3840x2160\nOverride size: 1920x1080';
    if(s==='wm density')return 'Physical density: 320';
    if(s.startsWith('cmd package resolve-activity'))return state.home;
    if(s.startsWith('cmd package query-activities'))return [GOOGLE,HOME,state.home,'android/com.android.internal.app.ResolverActivity','com.android.tv.settings/.system.FallbackHome'].join('\n');
    if(s.startsWith('cmd role get-role-holders')){if(state.noRoleCommand)throw new Error('Unknown command: get-role-holders');return state.role.split('/')[0];}
    if(s==='dumpsys role')return roleDump(state.user,state.role.split('/')[0]);
    if(s===`settings --user ${state.user} get secure enabled_accessibility_services`)return state.services.join(':')||'null';
    if(s.startsWith('pm list packages'))return state.installed?'package:nl.thuis.launcher':'';
    if(s.startsWith('am start')){if(!state.installed)throw new Error('Error: Activity does not exist');state.active=HOME;return 'Status: ok';}
    if(s.startsWith('cmd package set-home-activity')){state.role=cmd.at(-1);state.home=state.nativeHome?state.role:GOOGLE;return 'Success';}
    if(s===`settings --user ${state.user} delete secure enabled_accessibility_services`){state.services=[];return 'Deleted 1 rows';}
    if(s.startsWith(`settings --user ${state.user} put secure enabled_accessibility_services `)){state.services=cmd.at(-1)==="''"?[]:cmd.at(-1).split(':');return '';}
    if(s.startsWith(`settings --user ${state.user} put secure accessibility_enabled `))return '';
    if(s==='input keyevent 3'){const bridge=state.services.some(x=>same(x,BRIDGE));const event=!state.bridgeWindowEventsOnly||!same(state.active,state.home);state.active=bridge&&event?HOME:state.home;return '';}
    if(s==='dumpsys activity activities')return 'mResumedActivity: ActivityRecord{00 u'+state.user+' '+state.active+' t1}';
    throw new Error('Unexpected fixture command: '+s);
  };
  const payloadDir=path.join(dir,'payload');await fs.mkdir(payloadDir);
  const content=Buffer.from('fixture apk');const sha=crypto.createHash('sha256').update(content).digest('hex');
  await fs.writeFile(path.join(payloadDir,'Thuis-0.2.0.apk'),content);
  await fs.writeFile(path.join(payloadDir,'release.json'),JSON.stringify({package:'nl.thuis.launcher',version:'0.2.0',file:'Thuis-0.2.0.apk',sha256:sha}));
  const adb=new Adb({dataDir:dir,payloadDir,runner,wait:async()=>{}});
  return {adb,state,calls,dir,payloadDir};
}

function roleDump(user, holder) {
  return `ROLE STATE (dumpsys role):\n{\n  user_states={\n    user_id=${user}\n    version=-1\n    roles=[\n      {\n        name=android.app.role.SYSTEM_WELLBEING\n        holders=com.google.android.apps.tv.launcherx\n      }\n      {\n        name=android.app.role.HOME\n        holders=${holder}\n      }\n    ]\n  }\n}`;
}
test('Android 12 role dump respects the role and user boundaries',()=>{
  assert.deepEqual(roleDumpHolders(roleDump('0','nl.thuis.launcher'),'0'),['nl.thuis.launcher']);
  assert.deepEqual(roleDumpHolders(roleDump('0','nl.thuis.launcher'),'10'),[]);
  const multiple='{\nuser_states=[\n'+roleDump('0','com.example.owner').split('user_states=')[1].slice(0,-2)+'\n'+roleDump('10','com.example.guest').split('user_states=')[1].slice(0,-2)+'\n]\n}';
  assert.deepEqual(roleDumpHolders(multiple,'10'),['com.example.guest']);
  assert.deepEqual(roleDumpHolders(multiple.slice(0,-1),'10'),[]);
  assert.deepEqual(roleDumpHolders('Permission denied','0'),[]);
});
test('unsupported role command falls back and failed activation restores the real prior role',async t=>{
  const {adb,state}=await fixture(t,{noRoleCommand:true,nativeHome:false,installed:true,role:HOME,services:[OTHER,BRIDGE]});
  assert.equal((await adb.inspect(ID)).roleHome,HOME);
  await assert.rejects(adb.activate(ID,false),/needs Google TV Home integration/);
  assert(same(state.role,HOME));assert(same(state.active,HOME));assert.deepEqual(state.services,[OTHER,BRIDGE]);
});
test('system fallback activities are not eligible original launchers',async t=>{
  const fallback='com.android.tv.settings/.system.FallbackHome';
  assert(!launcherComponent(fallback));assert(!launcherComponent('com.android.settings/.FallbackHome'));assert(launcherComponent(GOOGLE));
  const {adb,state}=await fixture(t,{home:fallback,role:fallback,installed:true});
  assert(!(await adb.inspect(ID)).homes.includes(fallback));
  await assert.rejects(adb.activate(ID,true),/unknown/);assert.equal(state.role,fallback);
});

test('network input cannot inject local options or remote shell syntax',()=>{
  for(const bad of ['-a','tv;reboot','tv$(id)','tv`id`','tv:22\nreboot','999.1.1.1','tv:0','tv:65536','tv:1/x'])assert.throws(()=>endpoint(bad));
  assert.equal(endpoint('tv.local'),'tv.local:5555');assert.equal(endpoint('[fd00::12]:37001'),'[fd00::12]:37001');
  assert.throws(()=>endpoint('tv.local',0));assert.throws(()=>serial('tv; rm'));assert.throws(()=>component('app/.Home;am'));
  assert.equal(shellArg('org.example/.Parent$Inner'),"'org.example/.Parent$Inner'");
  assert.equal(shellArg('value; echo no'),"'value; echo no'");
});
test('parsers preserve authorization and distinguish panel/base size from UI override',()=>{
  assert.equal(devices('List of devices attached\na device model:TV\nb unauthorized\nc offline').length,3);
  assert.deepEqual(dimensions('Physical size: 3840x2160\nOverride size: 1920x1080').effective,{width:1920,height:1080});
  assert.equal(foreground('topResumedActivity: ActivityRecord{x u0 a.b/.Home t2}'),'a.b/.Home');
  assert.equal(foreground('no activity'),null);
});
test('unauthorized TV is rejected before shell calls',async t=>{const {adb,calls}=await fixture(t,{authorized:false});await assert.rejects(adb.install(ID),/Allow USB/);assert.equal(calls.length,1);});
test('non-TV and old Android devices cannot receive an installation',async t=>{
  for(const overrides of [{tv:false},{sdk:25}]){const {adb,calls}=await fixture(t,overrides);await assert.rejects(adb.install(ID),/does not meet/);assert(!calls.some(c=>c.args.includes('install')));}
});
test('installation validates payload before modifying device and backup survives repeat runs',async t=>{
  const {adb,state,calls,dir}=await fixture(t);
  await adb.install(ID);let info=await adb.inspect(ID);assert.equal(info.backup.originalHome,GOOGLE);
  assert.equal(state.home,GOOGLE);assert.deepEqual(state.services,[OTHER]);
  state.home=HOME;await adb.install(ID);info=await adb.inspect(ID);assert.equal(info.backup.originalHome,GOOGLE);
  assert.equal((await fs.readdir(path.join(dir,'backups'))).length,1);
  assert(!calls.some(c=>c.args.includes('uninstall')||c.args.includes('disable-user')));
});
test('modified APK is rejected without a device write',async t=>{
  const {adb,calls,payloadDir}=await fixture(t);await fs.writeFile(path.join(payloadDir,'Thuis-0.2.0.apk'),'corrupted');
  await assert.rejects(adb.install(ID),/checksum/);assert(!calls.some(c=>c.args.includes('install')));
});
test('native Home devices do not need accessibility and restore the actual previous launcher',async t=>{
  const {adb,state}=await fixture(t);await adb.install(ID);const result=await adb.activate(ID,false);
  assert.equal(result.mode,'native');assert.deepEqual(state.services,[OTHER]);assert(same(state.active,HOME));
  await adb.restore(ID);assert(same(state.active,GOOGLE));assert.deepEqual(state.services,[OTHER]);
});
test('Google priority failure rolls back without silently enabling accessibility',async t=>{
  const {adb,state}=await fixture(t,{nativeHome:false});await adb.install(ID);
  await assert.rejects(adb.activate(ID,false),/needs Google TV Home integration/);assert(same(state.role,GOOGLE));assert.deepEqual(state.services,[OTHER]);
});
test('explicit compatibility bridge preserves old and newly added accessibility services',async t=>{
  const {adb,state}=await fixture(t,{nativeHome:false});await adb.install(ID);
  assert.equal((await adb.activate(ID,true)).mode,'bridge');assert(state.services.includes(OTHER));assert(same(state.active,HOME));
  state.services.push('org.example.newreader/.Service');await adb.restore(ID);
  assert.deepEqual(state.services,[OTHER,'org.example.newreader/.Service']);assert(same(state.active,GOOGLE));
});
test('bridge activation verifies a Home transition when a key mapper consumes Home',async t=>{
  const {adb,state}=await fixture(t,{nativeHome:false,bridgeWindowEventsOnly:true});await adb.install(ID);
  assert.equal((await adb.activate(ID,true)).mode,'bridge');assert(same(state.active,HOME));
});
test('unrecognized OEM Home refuses bridge and restores prior role',async t=>{
  const OEM='com.example.oem/.Home';const {adb,state}=await fixture(t,{home:OEM,role:OEM,nativeHome:false});await adb.install(ID);
  await assert.rejects(adb.activate(ID,true),/manufacturer/);assert.equal(state.role,OEM);assert.deepEqual(state.services,[OTHER]);
});
test('active Android profile is used rather than hard-coded owner 0',async t=>{
  const {adb,calls}=await fixture(t,{user:'10'});await adb.install(ID);await adb.activate(ID);
  const install=calls.find(c=>c.args.includes('install')).args;assert(install.includes('10'));
  assert(calls.filter(c=>c.args.includes('settings')).every(c=>c.args.includes('10')));
});
test('device identity protects restoration from a reused network address',async t=>{
  const {adb,state}=await fixture(t);await adb.install(ID);state.identity='fedcba9876543210';await assert.rejects(adb.restore(ID),/No original home screen/);
});
test('unknown original default does not get guessed or overwritten',async t=>{
  const {adb,state}=await fixture(t,{home:HOME,role:HOME,installed:true});await assert.rejects(adb.activate(ID),/unknown/);assert.equal(state.home,HOME);
});
test('pairing code is passed on stdin, never as a command argument',async t=>{
  const {adb,calls}=await fixture(t);await adb.pair('tv.local:37001','123456');const call=calls.at(-1);assert.equal(call.input,'123456\n');assert(!call.args.join(' ').includes('123456'));
});
test('concurrent device mutations are refused',async t=>{
  const {adb}=await fixture(t);let finish;const work=adb.exclusive(()=>new Promise(resolve=>{finish=resolve;}));
  await assert.rejects(adb.install(ID),/Wait/);finish();await work;
});

test('development payload names are version-bound and cannot traverse directories',async t=>{const {adb,payloadDir}=await fixture(t);const old=JSON.parse(await fs.readFile(path.join(payloadDir,'release.json'),'utf8'));await fs.rename(path.join(payloadDir,old.file),path.join(payloadDir,'Thuis-0.5.0-dev1.apk'));await fs.writeFile(path.join(payloadDir,'release.json'),JSON.stringify({...old,version:'0.5.0-dev1',file:'Thuis-0.5.0-dev1.apk'}));assert.equal((await adb.payload()).version,'0.5.0-dev1');for(const file of ['../Thuis-0.5.0-dev1.apk','Thuis-0.5.1.apk']){await fs.writeFile(path.join(payloadDir,'release.json'),JSON.stringify({...old,version:'0.5.0-dev1',file}));await assert.rejects(()=>adb.payload(),/release/);}});

// Android 12 TV reports successful package-manager help with exit status 255.
test('process failures retain exit status and complete stdout for narrow capability probes',async()=>{
  const {execute}=require('../src/adb.cjs');
  await assert.rejects(execute(process.execPath,['-e',"process.stdout.write('Package manager (package) commands:\\n  install-existing\\n');process.exitCode=255"]),e=>e.exitCode===255&&e.stdout.includes('install-existing')&&e.stderr==='');
  await assert.rejects(execute(process.execPath,['-e',"process.stderr.write('device offline');process.exitCode=1"]),e=>e.exitCode===1&&e.stderr==='device offline');
});

test('clearing our last accessibility service on legacy Android uses a per-user empty value',async t=>{
  for(const user of ['0','10']){
    const {adb,state,calls}=await fixture(t,{user,services:[BRIDGE],sdk:26});
    await adb.bridge(ID,user,false);
    assert.deepEqual(state.services,[]);
    const settings=calls.map(c=>c.args).filter(a=>a.includes('settings'));
    assert(!settings.some(a=>a.includes('delete')));
    assert(settings.some(a=>a.join(' ').includes(`settings --user ${user} put secure enabled_accessibility_services ''`)));
    assert(settings.every(a=>a[a.indexOf('--user')+1]===user));
  }
});
