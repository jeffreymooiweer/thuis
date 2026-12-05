/* One ordered list owns Home shelves and their settings. Disconnected sources keep their preferences. */
window.ThuisHomeLayout={create(ctx){
 'use strict';
 const {state,setup,el,setting,modalButton,focusModal}=ctx,$=id=>document.getElementById(id);
 let moving='',draft=null,swallowEnter=false;const disabled=new Map();
 const labels=()=>({apps:tr('Je apps'),continue:tr('Verder kijken'),recent:tr('Recent toegevoegd'),now:tr('Now'),today:tr('Today')});
 function available(){
  const media=state.demo||Object.values(setup.sources).some(s=>s.status==='connected'||s.status!=='disconnected'&&s.libraries?.length);
  const manager=ctx.browse()?.liveManager,tv=!!manager?.options().some(s=>manager.own(s.id));
  const apps=new Set(state.apps.map(a=>a.package));
  const recommendations=[...new Set([...(state.recommendations?.available||[]),...setup.layout().recommendations])].filter(p=>apps.has(p));
  return ['apps',...(media?['continue','recent']:[]),...(tv?['now','today']:[]),...recommendations.map(p=>'app:'+p)];
 }
 function order(){return [...new Set([...(draft||setup.layout().rowOrder),...available()])];}
 function rows(){const active=new Set(available());return order().filter(id=>active.has(id));}
 function name(id){return labels()[id]||state.apps.find(a=>a.package===id.slice(4))?.name||id.slice(4);}
 function enabled(id){if(id==='now'||id==='today')return setup.config.liveTv[id==='now'?'homeNow':'homeToday']!==false;if(id.startsWith('app:'))return setup.layout().recommendations.includes(id.slice(4));return setup.layout().rows[id]!==false;}
 function sections(){return [...$('homeRows').querySelectorAll('.shelf')].sort((a,b)=>Number(a.style.order)-Number(b.style.order));}
 function apply(){
  const ids=order(),active=new Set(available());
  if(moving&&!active.has(moving)){finishMove(false);return;}
  for(const section of $('homeRows').querySelectorAll('.shelf')){
   const id=section.dataset.homeRow||section.id.replace(/Shelf$/,'').replace(/^app$/,'apps');section.dataset.homeRow=id;
   section.style.order=String(Math.max(0,ids.indexOf(id)));
   const items=section.querySelector('.app-row,.media-row');
   section.hidden=!active.has(id)||!enabled(id)||!items?.querySelector('.focusable');
  }
  $('homeEmpty').hidden=sections().some(s=>!s.hidden);
  ctx.cinema()?.layoutChanged();
 }
 function rowNode(id){return [...($('homeRowList')?.children||[])].find(n=>n.dataset.rowId===id);}
 function focusHandle(id){const handle=rowNode(id)?.querySelector('[data-action="rows:grab"]');if(handle){handle.focus({preventScroll:true});ctx.revealFocus(handle);}}
 function unlock(){for(const [node,value]of disabled)node.disabled=value;disabled.clear();}
 function paintList(animate=false,focusId=''){
  const list=$('homeRowList');if(!list)return;
  const nodes=new Map([...list.children].map(n=>[n.dataset.rowId,n])),before=new Map();
  for(const n of nodes.values()){before.set(n,n.getBoundingClientRect().top);n.getAnimations().forEach(a=>a.cancel());}
  unlock();let previous=null;
  for(const id of rows()){
   const row=nodes.get(id)||makeRow(id);nodes.delete(id);
   const position=previous?previous.nextSibling:list.firstChild;if(position!==row)list.insertBefore(row,position);previous=row;
   row.classList.toggle('is-moving',moving===id);
   const toggle=row.querySelector('[role="switch"]');toggle.setAttribute('aria-checked',String(enabled(id)));
   row.querySelector('[data-action="rows:grab"]').setAttribute('aria-pressed',String(moving===id));
  }
  for(const n of nodes.values())n.remove();
  const help=$('homeRowHelp');help.classList.toggle('moving',!!moving);help.textContent=moving?tr('Up / Down to move · OK to save · Back to cancel'):tr('Rows appear here when their service is connected. Empty rows stay hidden on Home.');
  if(moving)for(const n of $('modal').querySelectorAll('.focusable')){disabled.set(n,n.disabled);n.disabled=n!==rowNode(moving)?.querySelector('[data-action="rows:grab"]');}
  if(focusId)focusHandle(focusId);
  if(animate&&ctx.motionEnabled())for(const n of list.children){const old=before.get(n);if(old!==undefined){const delta=old-n.getBoundingClientRect().top;if(Math.abs(delta)>1)n.animate([{transform:'translateY('+delta+'px)'},{transform:'translateY(0)'}],{duration:220,easing:'cubic-bezier(.22,1,.36,1)'});}}
 }
 function makeRow(id){
  const row=el('div','home-row-setting');row.dataset.rowId=id;row.dataset.zone='row-setting-'+id;
  const b=setting(name(id),'',enabled(id),'rows:toggle');b.dataset.id=id;row.append(b);
  const handle=modalButton('⋮','rows:grab');handle.classList.add('row-grip');handle.dataset.id=id;handle.setAttribute('aria-label',tr('Move {0}',name(id)));handle.setAttribute('aria-describedby','homeRowHelp');row.append(handle);return row;
 }
 function settings(){
  leave();const m=ctx.sheetPage('homeRowsSettings',settings,tr('Manage Home rows'),tr('Turn rows on or off. Select ⋮ to move a row.'));
  const list=el('div','home-row-list');list.id='homeRowList';const help=el('p','setup-note');help.id='homeRowHelp';help.setAttribute('role','status');help.setAttribute('aria-live','polite');
  m.append(list,help,modalButton(tr('Diensten en bibliotheken'),'services'),modalButton(tr('Gereed'),'close',true));paintList();focusModal();
 }
 function startMove(id){draft=order().slice();moving=id;swallowEnter=ctx.isKeyDown('Enter');paintList(false,id);}
 function finishMove(save,closing=false){
  if(!moving)return;const id=moving,next=draft;moving='';draft=null;unlock();
  if(save){setup.layout().rowOrder=next;setup.save();}else apply();
  if(!closing)paintList(true,id);
 }
 function leave(){finishMove(false,true);}
 function navigate(key){
  if(!moving||!key.startsWith('Arrow'))return false;
  if(key==='ArrowUp'||key==='ArrowDown'){
   const ids=rows(),index=ids.indexOf(moving),next=ids[index+(key==='ArrowUp'?-1:1)];
   if(next){const a=draft.indexOf(moving),b=draft.indexOf(next);[draft[a],draft[b]]=[draft[b],draft[a]];apply();paintList(true,moving);}
  }return true;
 }
 function handle(action,node){
  if(action==='homeRowsSettings'){settings();return true;}
  if(!action.startsWith('rows:'))return false;
  const id=node.dataset.id;if(!rows().includes(id))return true;
  if(action==='rows:grab'){if(moving===id)finishMove(true);else startMove(id);return true;}
  if(action==='rows:toggle'&&!moving){
   const on=!enabled(id);
   if(id==='now'||id==='today')setup.config.liveTv[id==='now'?'homeNow':'homeToday']=on;
   else if(id.startsWith('app:')){const pkg=id.slice(4);setup.layout().recommendations=on?[...new Set([...setup.layout().recommendations,pkg])]:setup.layout().recommendations.filter(p=>p!==pkg);}
   else setup.layout().rows[id]=on;
   setup.save();ctx.homeTv()?.refresh();apply();paintList();rowNode(id)?.querySelector('[role="switch"]')?.focus({preventScroll:true});
  }return true;
 }
 // Enter picks up/drops once per physical press. Its release cannot toggle the newly moved row.
 document.addEventListener('keydown',e=>{if(e.key==='Enter'&&(moving||swallowEnter)){e.preventDefault();e.stopImmediatePropagation();if(moving&&!swallowEnter&&!ctx.isRepeated(e)){finishMove(true);swallowEnter=true;}}},true);
 document.addEventListener('keyup',e=>{if(e.key==='Enter'&&swallowEnter){swallowEnter=false;e.preventDefault();e.stopImmediatePropagation();}},true);
 const empty=el('div','home-empty');empty.id='homeEmpty';empty.hidden=true;empty.style.order='1000';empty.append(el('p','',tr('Your Home rows are hidden.')),
  modalButton(tr('Manage Home rows'),'homeRowsSettings'),modalButton(tr('Je apps'),'apps'));$('homeRows').append(empty);
 return {apply,settings,handle,rows,sections,enabled,navigate,leave,back(){if(!moving)return false;finishMove(false);return true;},get moving(){return moving;}};
}};
