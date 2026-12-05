'use strict';
const {test}=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path');
const {packageState}=require('../src/debloat.cjs');
const pkg='com.google.android.apps.tv.launcherx';
// Relevant fields from Sony Android 12: a Play Store update and its hidden
// factory APK both report per-user state. Object IDs/inodes are anonymised.
const dump=fs.readFileSync(path.join(__dirname,'fixtures/sony-updated-launcher.txt'),'utf8');
const active=dump.split('Hidden system packages:')[0],factory=dump.slice(active.length);
const expected={installed:true,enabled:0,version:'831927',shared:false};

test('updated Sony launcher reads the installed copy rather than both APK records',()=>{
 assert.deepEqual(packageState(dump,'0',pkg),expected);
 assert.deepEqual(packageState(dump.replace(/\n/g,'\r\n'),'0',pkg),expected);
});
test('disabled current launcher cannot be mistaken for its enabled factory copy',()=>{
 const disabled=active.replace('enabled=0','enabled=3');
 assert.deepEqual(packageState(disabled+factory,'0',pkg),{...expected,enabled:3});
 assert.deepEqual(packageState(active+factory.replace('userId=10168','userId=1000'),'0',pkg),expected);
});
test('factory-only, wrong package and multiple active records remain ambiguous',()=>{
 assert.throws(()=>packageState(factory,'0',pkg),/reliably/);
 assert.throws(()=>packageState(dump,'0','com.example.different'),/reliably/);
 assert.throws(()=>packageState(active+active.replace('Packages:\n','')+factory,'0',pkg),/reliably/);
 const userLine=active.split('\n').find(x=>x.includes('installed='));
 assert.throws(()=>packageState(active+userLine+'\n'+factory,'0',pkg),/reliably/);
});
test('per-user state and privileged/shared UID checks remain scoped to the active copy',()=>{
 const second=active.replace(/User 0:/,'User 10:').replace('enabled=0','enabled=1');
 assert.deepEqual(packageState(second+factory,'10',pkg),{...expected,enabled:1});
 assert.throws(()=>packageState(second+factory,'0',pkg),/reliably/);
 assert(packageState(active.replace('userId=10168','userId=1000')+factory,'0',pkg).shared);
 assert(packageState(active.replace('userId=10168','userId=10168\n    sharedUser=SharedUserSetting{fixture org.example.shared/10168}')+factory,'0',pkg).shared);
});
test('unrelated dump sections do not supply package state or UID metadata',()=>{
 const unrelated='Domain verification:\n    User 0: installed=false enabled=3\n    sharedUserId=android.uid.system\n    versionCode=1\n';
 assert.deepEqual(packageState(unrelated+dump+'\n'+unrelated,'0',pkg),expected);
});
