'use strict';
const {test}=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs/promises'),path=require('node:path'),os=require('node:os');
const {Debloater,packageState,classify,memory,storage,stats}=require('../src/debloat.cjs');
async function fixture(t){const dir=await fs.mkdtemp(path.join(os.tmpdir(),'thuis-debloat-'));t.after(()=>fs.rm(dir,{recursive:true,force:true}));const rows={'com.sony.dtv.sonyselect':{installed:true,enabled:0,system:true,version:'9'},'org.example.player':{installed:true,enabled:1,system:false,version:'3'},'org.example.other':{installed:true,enabled:0,system:false,version:'1'},'com.vendor.unknown':{installed:true,enabled:0,system:true,version:'1'},'com.google.android.gms':{installed:true,enabled:0,system:true,version:'1'}};const info={identity:'a'.repeat(64),manufacturer:'Sony',model:'Test TV',user:'10',compatible:true,homes:['nl.thuis.launcher/.MainActivity'],services:[]};const calls=[];let fail=null;
const adb={dataDir:dir,busy:false,progress(){},wait:async()=>{},assertCompatible(i){assert(i.compatible);},inspect:async()=>({...info}),async exclusive(fn){if(this.busy)throw Error('busy');this.busy=true;try{return await fn();}finally{this.busy=false;}},async shell(serial,...args){calls.push(args);const pkg=args.at(-1);if(args[0]==='getprop')return 'test/fingerprint';if(args[0]==='dumpsys'&&args[1]==='package'){const r=rows[pkg];return r?'Package ['+pkg+']\n versionCode='+r.version+'\n User 0: installed=true enabled=0\n User 10: installed='+r.installed+' enabled='+r.enabled+'\n':'Unable to find package: '+pkg;}if(args.slice(0,3).join(' ')==='pm list packages')return Object.entries(rows).filter(([,r])=>r.installed&&(!args.includes('-s')||r.system)&&(!args.includes('-d')||r.enabled>=2)).map(([p])=>'package:'+p).join('\n');if(args.join(' ')==='cmd package help')return 'install-existing';if(args[0]==='cat')return 'MemTotal: 2000000 kB\nMemAvailable: 700000 kB\n';if(args[0]==='df')return 'Filesystem 1K-blocks Used Available Use% Mounted on\n/dev/data 10000000 8000000 2000000 80% /data';if(args[0]==='dumpsys')return 'mResumedActivity: ActivityRecord{x u10 nl.thuis.launcher/.MainActivity t1}';if(args[0]==='pm'&&args[1]==='path')return 'package:/data/app/org.example.player/base.apk\npackage:/data/app/org.example.player/split_x.apk';if(fail===pkg){fail=null;throw Error('device offline');}if(args[0]==='pm'&&args[1]==='uninstall'){assert(args.includes('-k'));rows[pkg].installed=false;return 'Success';}if(args[0]==='cmd'&&args[2]==='install-existing'){rows[pkg].installed=true;return 'Package installed';}if(args[0]==='pm'){rows[pkg].enabled={'default-state':0,enable:1,disable:2,'disable-user':3,'disable-until-used':4}[args[1]];return 'Package changed';}throw Error('Unexpected '+args.join(' '));},async device(serial,args){calls.push(args);if(args[0]==='pull'){await fs.writeFile(args[2],'fake apk '+args[1]);return 'pulled';}if(args[0]==='install-multiple'){rows['org.example.player'].installed=true;return 'Success';}throw Error('Unexpected device');}};
return {d:new Debloater(adb,{samples:2,interval:0}),adb,rows,info,calls,fail:pkg=>{fail=pkg;}};}
test('parses only the selected Android user and preserves default state',()=>{assert.deepEqual(packageState('versionCode=12\n User 0: installed=true enabled=1\n User 10: installed=true enabled=0','10'),{installed:true,enabled:0,version:'12',shared:false});assert.throws(()=>packageState('User 0: installed=true enabled=0','10'));});
test('unknown readings are unknown, not zero savings',()=>{assert.equal(memory('MemTotal: 12 kB').available,null);assert.equal(storage('permission denied'),null);assert.equal(stats([null,undefined,NaN]),null);assert.equal(stats([10,30]).mean,20);});
test('protects core services, unknown system packages and retained functions',()=>{const info={manufacturer:'Sony',homes:[],services:[]};for(const p of ['com.google.android.gms','com.vendor.unknown','com.vendor.drmservice'])assert(classify({package:p,system:true},info,[]).blocked);assert(classify({package:'com.google.android.apps.mediashell',system:false},info,['cast']).blocked);assert(!classify({package:'com.sony.dtv.sonyselect',system:true},info,['liveTV','google']).blocked);});
test('dedicated launcher actions are separate from cleanup without unprotecting system packages',()=>{
 const info={manufacturer:'Sony',homes:['com.vendor.launcher/.Home'],services:[]},launchers=require('../src/launcher-packages.cjs');
 for(const packageName of Object.keys(launchers)){
  const row=classify({package:packageName,system:true},info,[]);
  assert(row.blocked&&row.launcher);assert.equal(row.name,launchers[packageName]);assert.match(row.reason,/separately/);
 }
 for(const packageName of ['nl.thuis.launcher','com.android.systemui','com.vendor.launcher']){
  const row=classify({package:packageName,system:true},info,[]);assert(row.blocked);assert(!row.launcher);
 }
 assert(!classify({package:'org.example.player',system:false},info,[]).launcher);
});
test('preset scan is read-only and never selects protected packages',async t=>{const f=await fixture(t),scan=await f.d.inventory('tv',{preset:'light'});assert.deepEqual(scan.recommended,['com.sony.dtv.sonyselect']);assert(!f.calls.some(x=>x.includes('disable-user')||x.includes('uninstall')));});
test('preview rejects protected and injected selections',async t=>{const f=await fixture(t);for(const p of ['com.google.android.gms','com.vendor.unknown','org.example.player;reboot'])await assert.rejects(()=>f.d.preview('tv',{},[{package:p,action:'disable'}]));});
test('disable and undo restore enabled=0 instead of forcing enabled=1',async t=>{const f=await fixture(t),p=await f.d.preview('tv',{},[{package:'com.sony.dtv.sonyselect',action:'disable'}]),j=await f.d.apply('tv',p.id);assert.equal(j.status,'completed');assert.equal(f.rows['com.sony.dtv.sonyselect'].enabled,3);assert.equal(j.before.ram.samples,2);assert.equal((await f.d.undo('tv',j.id)).status,'restored');assert.equal(f.rows['com.sony.dtv.sonyselect'].enabled,0);await assert.rejects(()=>f.d.apply('tv',p.id));});
test('cleanup and undo use an updated system app rather than its hidden factory state',async t=>{
 const f=await fixture(t),pkg='com.sony.dtv.sonyselect',read=f.adb.shell.bind(f.adb);
 f.adb.shell=async(serial,...args)=>{
  const result=await read(serial,...args);
  if(args.join(' ')!=='dumpsys package '+pkg)return result;
  return 'Packages:\n'+result.split('\n').map(line=>'  '+line).join('\n')+'\nHidden system packages:\n  Package ['+pkg+'] (factory):\n    versionCode=1\n    User 10: installed=true enabled=0\n';
 };
 const plan=await f.d.preview('tv',{},[{package:pkg,action:'disable'}]);assert.equal(plan.changes[0].before.version,'9');
 const session=await f.d.apply('tv',plan.id);assert.equal(session.status,'completed');assert.equal(f.rows[pkg].enabled,3);
 assert.equal((await f.d.undo('tv',session.id)).status,'restored');assert.equal(f.rows[pkg].enabled,0);assert.equal(f.rows[pkg].version,'9');
});
test('wrong Android user stops execution before any mutation',async t=>{const f=await fixture(t),p=await f.d.preview('tv',{},[{package:'org.example.player',action:'disable'}]);f.info.user='0';await assert.rejects(()=>f.d.apply('tv',p.id),/Android user/);assert.equal(f.rows['org.example.player'].enabled,1);});
test('disconnect stops the batch and reconnect reconciles without replaying',async t=>{const f=await fixture(t),p=await f.d.preview('tv',{},[{package:'com.sony.dtv.sonyselect',action:'disable'},{package:'org.example.player',action:'disable'},{package:'org.example.other',action:'disable'}]);f.fail('org.example.player');const j=await f.d.apply('tv',p.id);assert.equal(j.status,'needsReview');assert.equal(f.rows['org.example.other'].enabled,0);const reconciled=await f.d.reconcile('tv',j.id);assert.equal(reconciled.changes[1].status,'notApplied');assert.equal(f.rows['org.example.player'].enabled,1);const restored=await f.d.undo('tv',j.id);assert.equal(restored.status,'restored');assert.equal(restored.error,undefined);});
test('uninstall keeps data and backs up every split before deleting a user app',async t=>{const f=await fixture(t),p=await f.d.preview('tv',{},[{package:'org.example.player',action:'uninstall'}]),j=await f.d.apply('tv',p.id);assert.equal(j.status,'completed');assert.equal(j.changes[0].backup.length,2);assert.equal(f.calls.filter(a=>a[0]==='pull').length,2);assert.equal(f.rows['org.example.player'].installed,false);const restored=await f.d.undo('tv',j.id);assert.equal(restored.status,'restored');assert(f.rows['org.example.player'].installed);assert.equal(f.rows['org.example.player'].enabled,1);});
test('modified app state is not overwritten by undo',async t=>{const f=await fixture(t),p=await f.d.preview('tv',{},[{package:'org.example.player',action:'disable'}]),j=await f.d.apply('tv',p.id);f.rows['org.example.player'].enabled=2;const result=await f.d.undo('tv',j.id);assert.equal(result.status,'needsReview');assert.equal(f.rows['org.example.player'].enabled,2);});

test('privileged native Android UIDs cannot be treated as ordinary apps',()=>{assert(packageState('userId=1000\nversionCode=1\n User 0: installed=true enabled=0','0').shared);assert(!packageState('userId=10123\nversionCode=1\n User 0: installed=true enabled=0','0').shared);});

test('Android 12 help status 255 does not stop a read-only inventory',async t=>{
 const f=await fixture(t),original=f.adb.shell.bind(f.adb);
 f.adb.shell=async(serial,...args)=>{if(args.join(' ')==='cmd package help')throw Object.assign(Error('help'),{exitCode:255,stdout:'Package manager (package) commands:\n  install-existing [--user USER_ID] PACKAGE',stderr:''});return original(serial,...args);};
 const scan=await f.d.inventory('tv');assert(scan.canRestoreSystem);assert.equal(scan.rows.length,5);assert(!f.calls.some(x=>x.includes('disable-user')||x.includes('uninstall')));
});
test('help command permission errors are not accepted as capability evidence',async t=>{
 const f=await fixture(t),original=f.adb.shell.bind(f.adb);
 f.adb.shell=async(serial,...args)=>{if(args.join(' ')==='cmd package help')throw Object.assign(Error('Permission denied'),{exitCode:255,stdout:'Permission denied',stderr:''});return original(serial,...args);};
 await assert.rejects(f.d.inventory('tv'),/Permission denied/);
});

test('storage reads Sony per-user data mount without inventing free space',()=>{
 const header='Filesystem 1K-blocks Used Available Use% Mounted on\n';
 assert.deepEqual(storage(header+'/dev/block/mmcblk0p50 4277040 3394876 777368 82% /data/user/0'),{total:4277040*1024,free:777368*1024});
 assert.equal(storage(header+'/dev/block/mmcblk0p50 4277040 3394876 777368 82% /data/user_de/10').free,777368*1024);
 assert.equal(storage(header+'/dev/block/mmcblk0p1 4277040 3394876 777368 82% /system'),null);
});

// Real Android 12/Sony output also has user headers in resolver/domain sections.
test('package state ignores resolver and domain headers for the same Android user',()=>{
 const text='Domain verification:\n    User 0:\nPackages:\n    userId=10225\n    versionCode=971050504 minSdk=24\n    User 0: ceDataInode=154535 installed=true hidden=false suspended=false enabled=0 instant=false\nDomain state:\n    User 0:';
 assert.deepEqual(packageState(text,'0'),{installed:true,enabled:0,version:'971050504',shared:false});
 assert.deepEqual(packageState(text+'\n User 0: installed=false enabled=3','0'),packageState(text,'0'));
 assert.throws(()=>packageState(text.replace('Domain state:', '    User 0: installed=false enabled=3\nDomain state:'),'0'),/reliably/);
});

test('manual unknown-system disable has preview, durable recovery and no uninstall bypass',async t=>{
 const f=await fixture(t),options={preset:'custom',allowUnreviewed:true,preserve:[]};
 const scan=await f.d.inventory('tv',options);assert.deepEqual(scan.recommended,[]);
 const row=scan.rows.find(r=>r.package==='com.vendor.unknown');assert(!row.blocked&&row.disableOnly);
 await assert.rejects(()=>f.d.preview('tv',options,[{package:row.package,action:'uninstall'}]),/only be disabled/);
 const p=await f.d.preview('tv',options,[{package:row.package,action:'disable'}]);assert(p.changes[0].unreviewed);
 assert(!f.calls.some(args=>args.includes('disable-user')));
 const session=await f.d.apply('tv',p.id);assert.equal(session.status,'completed');assert.equal((await f.d.undo('tv',session.id)).status,'restored');assert.equal(f.rows[row.package].enabled,0);
});
test('newly enabled accessibility service stops cleanup after a preview',async t=>{
 const f=await fixture(t),p=await f.d.preview('tv',{},[{package:'org.example.player',action:'disable'}]);
 f.info.services=['org.example.player/.Accessibility'];const session=await f.d.apply('tv',p.id);assert.equal(session.status,'needsReview');assert.equal(f.rows['org.example.player'].enabled,1);assert(!f.calls.some(args=>args.includes('disable-user')));
});
test('manual access still rejects shared-UID system packages',async t=>{
 const f=await fixture(t),original=f.adb.shell.bind(f.adb);f.adb.shell=async(serial,...args)=>{const output=await original(serial,...args);return args.join(' ')==='dumpsys package com.vendor.unknown'?output+'\n sharedUserId=android.uid.system':output;};
 await assert.rejects(()=>f.d.preview('tv',{preset:'custom',allowUnreviewed:true,preserve:[]},[{package:'com.vendor.unknown',action:'disable'}]),/separate component/);assert(!f.calls.some(args=>args.includes('disable-user')));
});

async function philipsFixture(t){
 const f=await fixture(t),pkg='org.droidtv.demome',firmware='Philips/PH7M_EU_5596/PH7M_EU_5596:8.0.0/OC/4718:user/release-keys';
 Object.assign(f.info,{manufacturer:'Philips',model:'TPM171E'});
 f.rows[pkg]={installed:true,enabled:0,system:true,version:'5'};
 f.group=['org.droidtv.demome','org.droidtv.eum','org.droidtv.sticker'];f.uid=10030;f.sharedUser='ord.droidtv.eum';f.firmware=firmware;
 const read=f.adb.shell.bind(f.adb);
 f.adb.shell=async(serial,...args)=>{
  if(args.join(' ')==='getprop ro.build.fingerprint')return f.firmware;
  if(args.slice(0,3).join(' ')==='pm list packages'&&args.includes('-U'))return f.group.map(p=>'package:'+p+' uid:'+(1000000+f.uid)).join('\n');
  const text=await read(serial,...args);
  return args.join(' ')==='dumpsys package '+pkg?text+'    userId='+f.uid+'\n    sharedUser=SharedUserSetting{abcdef '+f.sharedUser+'/'+f.uid+'}\n':text;
 };
 return f;
}
test('reviewed Philips demo permits only reversible disable and restores its exact state',async t=>{
 const f=await philipsFixture(t),pkg='org.droidtv.demome',scan=await f.d.inventory('tv');
 assert(scan.rows.find(r=>r.package===pkg).disableOnly);
 await assert.rejects(()=>f.d.preview('tv',{},[{package:pkg,action:'uninstall'}]),/separate component/);
 const plan=await f.d.preview('tv',{},[{package:pkg,action:'disable'}]);
 assert(plan.changes[0].before.shared);assert.equal(plan.changes[0].before.sharedUser,'ord.droidtv.eum');
 const session=await f.d.apply('tv',plan.id);assert.equal(session.status,'completed');assert.equal(f.rows[pkg].enabled,3);
 assert.equal((await f.d.undo('tv',session.id)).status,'restored');assert.equal(f.rows[pkg].enabled,0);
 assert(!f.calls.some(args=>args.includes('uninstall')||args.includes('clear')));
});
test('Philips demo exception rejects other firmware, versions, UIDs, groups and malformed identity',async t=>{
 const cases=[f=>f.firmware+='-other',f=>f.rows['org.droidtv.demome'].version='6',f=>f.uid=1000,f=>f.sharedUser='android.uid.system',f=>f.group.push('org.vendor.unknown'),f=>f.group.pop(),f=>f.info.manufacturer='Sony',f=>f.info.model='Other'];
 for(const change of cases){const f=await philipsFixture(t);change(f);await assert.rejects(()=>f.d.preview('tv',{},[{package:'org.droidtv.demome',action:'disable'}]),/separate component/);assert(!f.calls.some(a=>a.includes('disable-user')));}
 const f=await philipsFixture(t),read=f.adb.shell.bind(f.adb);f.adb.shell=async(s,...a)=>a.includes('-U')?'Permission denied':read(s,...a);
 await assert.rejects(()=>f.d.preview('tv',{},[{package:'org.droidtv.demome',action:'disable'}]),/separate component/);
});
test('a changed Philips shared group stops execution after preview',async t=>{
 const f=await philipsFixture(t),plan=await f.d.preview('tv',{},[{package:'org.droidtv.demome',action:'disable'}]);
 f.group.push('org.vendor.newmember');const session=await f.d.apply('tv',plan.id);
 assert.equal(session.status,'needsReview');assert.equal(f.rows['org.droidtv.demome'].enabled,0);assert(!f.calls.some(a=>a.includes('disable-user')));
});
test('shared identity parsing rejects ambiguous and mismatched shared-user records',()=>{
 const base='Package [org.droidtv.demome]\n userId=10030\n versionCode=5\n User 0: installed=true enabled=0\n',shared=' sharedUser=SharedUserSetting{abc ord.droidtv.eum/10030}\n';
 const parse=text=>packageState(text,'0','org.droidtv.demome',{includeUid:true,includeSharedUser:true});
 assert.equal(parse(base+shared).sharedUser,'ord.droidtv.eum');
 for(const text of [base+shared+shared,base+shared.replace('/10030','/10031'),base+' sharedUserId=ord.droidtv.eum'])assert.throws(()=>parse(text),/reliably/);
});

test('Oreo retained-data package records do not mark an absent APK as still installed',async t=>{
 const f=await fixture(t),pkg='org.example.player',read=f.adb.shell.bind(f.adb);
 f.adb.shell=async(s,...a)=>{
  if(a[0]==='pm'&&a[1]==='path'&&a.at(-1)===pkg&&!f.rows[pkg].installed)throw Object.assign(Error('absent'),{exitCode:1,stdout:'',stderr:''});
  const result=await read(s,...a);
  return a.join(' ')==='dumpsys package '+pkg?result.replace('User 10: installed=false','User 10: installed=true'):result;
 };
 const plan=await f.d.preview('tv',{},[{package:pkg,action:'uninstall'}]),session=await f.d.apply('tv',plan.id);
 assert.equal(session.status,'completed');assert.equal(session.changes[0].after.installed,false);
 assert.equal((await f.d.undo('tv',session.id)).status,'restored');assert(f.rows[pkg].installed);
});
test('conflicting package-list and APK-path readings never confirm an uninstall',async t=>{
 const f=await fixture(t),read=f.adb.shell.bind(f.adb);
 f.adb.shell=async(s,...a)=>a.slice(0,3).join(' ')==='pm list packages'?'':read(s,...a);
 await assert.rejects(()=>f.d.snapshot('tv','org.example.player','10'),/reliably/);
 f.adb.shell=async(s,...a)=>a.slice(0,3).join(' ')==='pm list packages'?'Permission denied':read(s,...a);
 await assert.rejects(()=>f.d.snapshot('tv','org.example.player','10'),/reliably/);
});

test('cleanup inventory excludes recognised loggers that share a privileged system UID',async t=>{
 const f=await fixture(t),pkg='org.droidtv.candeebug';Object.assign(f.info,{manufacturer:'Philips',model:'TPM171E'});f.rows[pkg]={installed:true,enabled:0,system:true,version:'1'};
 const read=f.adb.shell.bind(f.adb);f.adb.shell=async(s,...a)=>a.slice(0,3).join(' ')==='pm list packages'&&a.includes('-U')?'package:'+pkg+' uid:1001000':read(s,...a);
 const scan=await f.d.inventory('tv',{preset:'advanced'}),row=scan.rows.find(r=>r.package===pkg);assert(row.blocked);assert(!scan.recommended.includes(pkg));
 await assert.rejects(()=>f.d.preview('tv',{preset:'custom',allowUnreviewed:true,preserve:[]},[{package:pkg,action:'disable'}]),/separate component/);
 assert(!f.calls.some(a=>a.includes('disable-user')));
});
