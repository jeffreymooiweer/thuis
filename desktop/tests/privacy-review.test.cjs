'use strict';
const test=require('node:test'),assert=require('node:assert/strict'),{privacyReview}=require('../src/privacy-review.cjs');
const review=(rows,manufacturer='Sony')=>privacyReview(rows,{manufacturer});
test('recognition service enablement, disabled state and missing packages are distinct',()=>{
 for(const [rows,state] of [[[],'absent'],[[{package:'tv.samba.ssm',disabled:false}],'enabled'],[[{package:'tv.samba.ssm',disabled:true}],'disabled']]){
   const a=review(rows).find(a=>a.id==='samba');assert.equal(a.state,state);assert.equal(a.matchedPackages.length,rows.length);
 }
});
test('a consent screen alone never establishes recognition enablement',()=>{
 for(const disabled of [true,false]){const a=review([{package:'tv.samba.ssm.ui',disabled}]).find(a=>a.id==='samba');assert.equal(a.state,'consent');assert.deepEqual(a.matchedPackages,[]);}
});
test('exact Anoki components work on ODM brands without reporting them on every TV',()=>{
 assert(!review([],'Expressluck').some(a=>a.id==='anoki'));
 const a=review([{package:'tv.anoki.acr.anokiacroptin',disabled:false}],'Expressluck').find(a=>a.id==='anoki');assert.equal(a.state,'consent');
 assert(!review([{package:'tv.anoki.acr.anokiacroptin.fake',disabled:false}],'Expressluck').some(a=>a.id==='anoki'));
});
test('TCL settings are scoped by manufacturer or brand; firmware and permissions stay manual',()=>{
 assert(!review([],'Sony').some(a=>a.id==='tcl-privacy'));
 assert(privacyReview([],{manufacturer:'ODM',brand:'TCL'}).some(a=>a.id==='tcl-privacy'));
 for(const a of review([]).filter(a=>['badbox','voice-permissions','lg-context'].includes(a.id)))assert.equal(a.state,'manual');
});
