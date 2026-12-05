/* An explicit Google-services choice, separate from the ordinary cleanup presets. */
'use strict';
(() => {
 const dialog=$('googleDialog'), choices=new Set();
 const node=(tag,text,cls)=>{const el=document.createElement(tag);if(text!==undefined)el.textContent=text;if(cls)el.className=cls;return el;};
 let inventory=null,plan=null,target='',mode='select',origin=null;
 function discard(){if(plan?.id)api?.googleDiscard?.(plan.id).catch(()=>{});plan=null;}
 function close(){if(busy)return;discard();dialog.close();origin?.focus();}
 function feedback(message){$('googleFeedback').textContent=message;$('googleFeedback').hidden=!message;}
 function render(){
  const session=inventory?.session,review=mode==='review',restore=mode==='restore';
  $('googleTitle').textContent=tr(review?'Review Google services':restore?'Restore Google services':'Manage Google services');
  $('googleDevice').textContent=inventory?.device||'';
  $('googleIntro').textContent=tr(restore?'Restore the services changed in this session. Apps already disabled before this session stay as they were.':review?'Only the services below will be disabled for this TV user. Their files and data are kept.':session?'Your changes are saved on this computer. Restore this session before choosing different services.':'Choose the Google features you want to turn off. Nothing is selected automatically.');
  $('googleBoundary').hidden=!!session||review||restore;
  $('googleSelectAll').hidden=!!session||review||restore||!inventory?.rows.length;
  $('googlePrerequisite').hidden=!!session||review||restore;
  $('googleCoreNotice').hidden=!(review&&plan?.core);
  $('googleSetupNotice').hidden=!(review&&plan?.setup);
  $('googleNetworkNotice').hidden=!(review&&plan?.network==='unknown');
  $('googleRecoveryNotice').hidden=!(review||restore||session);
  $('googleReviewBack').hidden=!review&&!restore;
  $('googleContinue').hidden=!!session||review||restore;
  $('googleApply').hidden=!review;
  $('googleRestoreReview').hidden=!session||restore;
  $('googleRestoreApply').hidden=!restore;
  const body=$('googleList');body.replaceChildren();
  if(review||restore||session){
   const list=node('ul',undefined,'google-review-list');
   for(const c of (review?plan.changes:session.changes)){const li=node('li');li.append(node('strong',c.name));if(review)li.append(node('span',c.impact));list.append(li);}body.append(list);
   if(session?.status==='needsReview')body.prepend(node('p',tr('The last operation did not finish. Restore this session to recover the saved settings.'),'google-warning'));
  }else if(!inventory?.rows.length)body.append(node('p',tr('No supported Google services were found on this TV.')));
  else{
   for(const [group,title] of [['core','Core Google services'],['features','Google features'],['apps','Google apps']]){
    const rows=inventory.rows.filter(r=>r.group===group);if(!rows.length)continue;
    const section=node('fieldset',undefined,'google-group');section.append(node('legend',tr(title)));
    for(const row of rows){
     const label=node('label',undefined,'google-service-row'),input=document.createElement('input'),copy=node('span');
     input.type='checkbox';input.value=row.package;input.checked=choices.has(row.package);input.dataset.locked=String(row.disabled);input.disabled=row.disabled;input.setAttribute('aria-label',row.name);
     input.onchange=()=>{input.checked?choices.add(row.package):choices.delete(row.package);sync();};
     copy.append(node('strong',row.name),node('small',row.impact));label.append(input,copy);
     if(row.disabled)label.append(node('span',tr('Already disabled'),'google-disabled'));
     section.append(label);
    }body.append(section);
   }
  }
  sync();
 }
 function sync(){
  const saved=selected?.googleServices;
  $('googleRestoreCard').hidden=!saved?.canRestore;
  $('googleSavedStatus').textContent=saved?.status==='needsReview'?tr('Review needed'):saved?tr('{0} services in this session',saved.count):'';
  $('googleStatus').textContent=saved?tr('{0} services in this session',saved.count):tr('Your choice');
  $('googleContinue').disabled=busy||!choices.size||target!==selected?.serial;
  $('googleContinue').textContent=choices.size?tr('Review {0} services',choices.size):tr('Review your selection');
  $('googleApply').disabled=busy||!plan?.id||target!==selected?.serial;
  for(const key of ['googleRestoreReview','googleRestoreApply'])$(key).disabled=busy||!inventory?.session||target!==selected?.serial;
  $('googleSelectAll').disabled=busy||!inventory?.rows.some(r=>!r.disabled);
  for(const input of $('googleList').querySelectorAll('input'))input.disabled=busy||input.dataset.locked==='true';
  // Explain the required order directly beside the original-launcher action.
  $('googleRestoreFirst').hidden=!saved?.core;
  if(saved?.core){$('restore').disabled=true;$('activate').disabled=true;$('replaceLauncher').disabled=true;}
 }
 window.syncGoogleControls=sync;
 async function open(from){await task(async()=>{
  origin=from;discard();choices.clear();feedback('');target=id();
  inventory=await api.googleInventory(target);mode='select';render();dialog.showModal();
 });if(dialog.open)$('closeGoogle').focus();}
 $('openGoogle').onclick=()=>open($('openGoogle'));
 $('openGoogleRestore').onclick=()=>open($('openGoogleRestore'));
 $('googleRestoreFirst').onclick=()=>open($('googleRestoreFirst'));
 document.addEventListener('thuis-google-options',()=>{if(!busy){showPane('apps');open($('openGoogle'));}});
 $('closeGoogle').onclick=close;dialog.addEventListener('cancel',e=>{e.preventDefault();close();});
 $('googleSelectAll').onclick=()=>{const all=inventory.rows.filter(r=>!r.disabled);if(all.every(r=>choices.has(r.package)))choices.clear();else for(const r of all)choices.add(r.package);render();};
 $('googlePrerequisite').onclick=()=>{close();document.dispatchEvent(new Event('thuis-launcher-options'));};
 $('googleContinue').onclick=async()=>{await task(async()=>{
  discard();feedback('');try{plan=await api.googlePreview(target,[...choices]);mode='review';render();$('googleScroll').scrollTop=0;}catch(e){feedback(e.message);throw e;}
 });if(mode==='review')$('googleReviewBack').focus();};
 $('googleReviewBack').onclick=()=>{discard();feedback('');mode='select';render();$('googleScroll').scrollTop=0;};
 $('googleRestoreReview').onclick=()=>{mode='restore';feedback('');render();$('googleScroll').scrollTop=0;$('googleReviewBack').focus();};
 async function perform(restore){
  const token=plan?.id,serial=target;if(!restore&&!token)return;
  plan=null;feedback('');
  return task(async()=>{
   try{
    const result=restore?await api.googleRestore(serial):await api.googleApply(serial,token);
    showInfo(await api.inspect(serial));inventory=await api.googleInventory(serial);choices.clear();mode='select';render();say(result.message);feedback(result.message);
   }catch(e){
    // Keep recovery reachable after a disconnect, rather than dismissing the
    // dialog or retrying a potentially successful package command.
    try{showInfo(await api.inspect(serial));inventory=await api.googleInventory(serial);}catch{}
    mode='select';render();feedback(e.message);throw e;
   }
  });
 }
 $('googleApply').onclick=()=>perform(false);$('googleRestoreApply').onclick=()=>perform(true);
 document.addEventListener('thuis-device-changed',()=>{discard();choices.clear();inventory=null;target='';dialog.close();sync();});
 sync();
})();
