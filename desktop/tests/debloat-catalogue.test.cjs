'use strict';
const {test}=require('node:test'),assert=require('node:assert/strict'),{classify}=require('../src/debloat.cjs'),catalogue=require('../src/debloat-rules.json');
const info=(manufacturer='Sony')=>({manufacturer,homes:['nl.thuis.launcher/.MainActivity'],services:[]});
const classifyPackage=(pkg,manufacturer='Sony',preserve=[],options={},system=true)=>classify({package:pkg,system,disabled:false},info(manufacturer),preserve,[],options);
test('Sony Help Guide is optional, not part of the broadcast tuner',()=>{
 const row=classifyPackage('com.sony.dtv.helpguidecontents','Sony',['liveTV','google','cast','voice']);
 assert.equal(row.blocked,false);assert.equal(row.category,'optional');assert.match(row.description,/manual/);
 assert(classifyPackage('com.sony.dtv.settings','Sony',[],{preset:'custom',allowUnreviewed:true}).blocked);
});
test('catch-up shortcut is a feature choice, not a launcher replacement',()=>{
 const kept=classifyPackage('com.sony.dtv.my5launcher','Sony',['liveTV']);assert.equal(kept.reasonCode,'feature');assert.deepEqual(kept.retained,['liveTV']);
 const removable=classifyPackage('com.sony.dtv.my5launcher');assert(!removable.blocked);assert(!removable.launcher);
});
test('optional Google apps are separate from Google platform services',()=>{
 assert(!classifyPackage('com.google.android.play.games','Sony',['google']).blocked);
 assert(!classifyPackage('com.google.android.youtube.tv','Sony',['google']).blocked);
 assert(classifyPackage('com.google.android.gms','Sony',[],{preset:'custom',allowUnreviewed:true}).blocked);
 assert.equal(classifyPackage('com.google.android.katniss','Sony',['voice']).reasonCode,'feature');
 assert(!classifyPackage('com.google.android.katniss').blocked);
});
test('manual system access must be explicitly enabled and only in Custom',()=>{
 for(const opts of [{},{preset:'custom'},{preset:'light',allowUnreviewed:true},{preset:'advanced',allowUnreviewed:true},{preset:'custom',allowUnreviewed:'true'}])assert(classifyPackage('com.vendor.undocumented','Other',[],opts).blocked);
 const row=classifyPackage('com.vendor.undocumented','Other',[],{preset:'custom',allowUnreviewed:true});assert(!row.blocked);assert(row.disableOnly&&row.unreviewed);assert.equal(row.source,null);
 assert(classifyPackage('com.vendor.drmservice','Other',[],{preset:'custom',allowUnreviewed:true}).blocked);
 // A user-installed app does not become a system dependency because its name contains "remote".
 assert(!classifyPackage('com.example.remoteskins','Other',[],{},false).blocked);
});
test('active HOME and accessibility protection overrides the catalogue',()=>{
 for(const key of ['homes','services']){const device=info();device[key]=['com.plexapp.android/.Example'];assert.equal(classify({package:'com.plexapp.android',system:true},device).reasonCode,'active');}
});
test('cross-brand optional packages match ODM-manufactured TVs by exact package identity',()=>{
 for(const [manufacturer,pkg] of [['TCL','com.tcl.ocean.instructions'],['Xiaomi','com.miui.tv.analytics'],['TP Vision','org.droidtv.demome'],['Sharp','fusion.android.tv.demo'],['Expressluck','tv.anoki.acr.anokiacroptin'],['Hisense','com.hisense.app.logreport'],['NVIDIA','com.nvidia.stats'],['Skyworth','com.Smartdevice.emanual']]){
  const row=classifyPackage(pkg,manufacturer,['liveTV','google']);assert(row.rule,pkg);assert(!row.blocked,pkg);assert(row.description&&row.impact&&row.source);
 }
});
test('mixed-purpose vendor components and SHIELD recommendation service stay protected',()=>{
 for(const [manufacturer,pkg] of [['TCL','com.tcl.ttvs'],['TCL','com.tcl.partnercustomizer'],['Philips','org.droidtv.xtv'],['Hisense','com.hisense.tv.smartsense'],['Sharp','com.mediatek.tvinput'],['Thomson','com.express.at.factory.factorymanager'],['NVIDIA','com.google.android.tvrecommendations']])assert(classifyPackage(pkg,manufacturer,[],{preset:'custom',allowUnreviewed:true}).blocked,pkg);
});
test('catalogue has unique exact identities and traceable independently authored descriptions',()=>{
 assert(catalogue.rules.length>=200);assert.equal(new Set(catalogue.rules.map(r=>r.package)).size,catalogue.rules.length);
 for(const r of catalogue.rules){assert(/^(android|[A-Za-z][\w]*(?:\.[\w]+)+)$/.test(r.package),r.package);assert(r.name&&r.description&&r.impact,r.package);assert(/^https:\/\/(github.com|source.android.com|play.google.com)\//.test(r.source),r.package);assert(['documentation','community'].includes(r.evidence));assert(['light','balanced','advanced','manual',null].includes(r.level));if(r.protected)assert.equal(r.level,null);}
});
test('automatic presets never include streaming apps or uncertain mixed-purpose services',()=>{
 for(const pkg of ['com.netflix.ninja','com.plexapp.android','com.google.android.youtube.tv','com.google.android.tvrecommendations','org.droidtv.candeebug','tv.samba.ssm.ui','tv.anoki.acr.anokiacroptin'])assert.equal(catalogue.rules.find(r=>r.package===pkg).level,'manual',pkg);
});
