'use strict';
const catalogue=require('./debloat-rules.json');
// Package enablement is observable. Consent, traffic and firmware integrity are not.
function privacyReview(rows,info){
  const brands=[info.manufacturer,info.brand].filter(Boolean).map(x=>x.toLowerCase());
  return catalogue.advisories.filter(a=>{
    const found=rows.some(r=>[...(a.packages||[]),...(a.consentPackages||[])].includes(r.package));
    return found||(!a.manufacturers&&!a.onlyWhenPresent)||a.manufacturers?.some(b=>brands.includes(b));
  }).map(a=>{
    const matches=rows.filter(r=>(a.packages||[]).includes(r.package)),consent=rows.filter(r=>(a.consentPackages||[]).includes(r.package));
    const state=matches.length?(matches.some(r=>!r.disabled)?'enabled':'disabled'):consent.length?'consent':a.packages?.length?'absent':'manual';
    return {...a,state,matchedPackages:matches.map(r=>({package:r.package,disabled:r.disabled})),consentPackagesFound:consent.map(r=>r.package)};
  });
}
module.exports={privacyReview};
