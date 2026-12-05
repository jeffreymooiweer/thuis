/* Review-first device management. No mutation is triggered by navigation or scanning. */
(()=>{
'use strict';
const node=(tag,text,cls)=>{const n=document.createElement(tag);if(text!==undefined)n.textContent=text;if(cls)n.className=cls;return n;};
const statusName=s=>({preparing:tr('Preparing'),prepared:tr('Not applied yet'),applying:tr('Working'),running:tr('Applying'),completed:tr('Completed'),done:tr('Applied'),needsReview:tr('Review needed'),restoring:tr('Restoring'),restored:tr('Restored'),partiallyRestored:tr('Partly restored'),notApplied:tr('Not applied'),conflict:tr('State changed')})[s]||tr('Unknown status');
let scan=null,plan=null,session=null;const choices=new Map(),protectedApps=new Set();
const options=()=>({preset:$('debloatPreset').value,preserve:[...$('keepFeatures').querySelectorAll('input:checked')].map(n=>n.value),protectedApps:[...protectedApps],allowUnreviewed:$('allowUnreviewed').checked});
const presetCopy={light:'Promotions and retail demos. Streaming apps are kept.',balanced:'Light plus documented analytics and feedback components.',advanced:'Balanced plus optional help and extras. Review the functions you use.',custom:'Choose apps yourself. Nothing is selected automatically.'};
function selectionState(){
  $('selectionCount').textContent=tr('{0} geselecteerd',choices.size);
  if(scan)$('scanStatus').textContent=choices.size>50?tr('Choose between 1 and 50 apps per session.'):tr('Select apps to disable. Open a name to read the consequences.');
  $('previewDebloat').disabled=busy||!scan||!selected?.compatible||choices.size===0||choices.size>50;
  $('clearSelection').disabled=busy||!choices.size;$('applyDebloat').disabled=busy||!plan;
  $('allowUnreviewed').disabled=busy;$('packageSearch').disabled=busy||!scan;$('packageFilter').disabled=busy||!scan;
}
window.syncManagementControls=selectionState;
function invalidate(){plan=null;scan=null;choices.clear();$('packageList').replaceChildren();$('privacyFindings').replaceChildren();$('scanResults').hidden=true;$('managePrivacy').hidden=true;$('scanStatus').textContent=tr('Settings changed. Scan the TV again.');$('debloatDialog').close();$('itemDialog').close();selectionState();}
function resetDevice(){invalidate();protectedApps.clear();$('allowUnreviewed').checked=false;$('manualSystemOption').hidden=true;$('debloatPreset').value='light';for(const n of $('keepFeatures').querySelectorAll('input'))n.checked=true;$('presetDescription').textContent=tr(presetCopy.light);session=null;$('sessionDetails').replaceChildren();$('sessionList').replaceChildren();$('measurements').hidden=true;$('measurementBars').replaceChildren();}
document.addEventListener('thuis-device-changed',resetDevice);
function presetChanged(){invalidate();$('allowUnreviewed').checked=false;$('manualSystemOption').hidden=$('debloatPreset').value!=='custom';$('presetDescription').textContent=tr(presetCopy[$('debloatPreset').value]);}
$('allowUnreviewed').onchange=invalidate;$('debloatPreset').onchange=presetChanged;$('keepFeatures').onchange=invalidate;presetChanged();
async function scanTv(){await task(async()=>{
  invalidate();say(tr('Inspecting apps and privacy features…'));
  scan=await api.inventory(id(),options());for(const pkg of scan.recommended){const row=scan.rows.find(r=>r.package===pkg);if(row&&!row.blocked&&!row.disabled&&choices.size<50)choices.set(pkg,'disable');}
  $('scanStatus').textContent=tr('Scan complete. Review the impact of each selected app.');
  $('packageFilter').value=$('debloatPreset').value==='custom'?'available':'suggested';$('packageSearch').value='';
  $('scanResults').hidden=false;$('managePrivacy').hidden=false;renderPackages();renderPrivacy();say(tr('Scan complete. Review the impact of each selected app.'));
});}
$('scanApps').onclick=scanTv;
$('readTvPreferences').onclick=()=>task(async()=>{const p=await api.readTvPreferences(id());$('debloatPreset').value=Object.hasOwn(presetCopy,p.debloatPreset)?p.debloatPreset:'light';for(const n of $('keepFeatures').querySelectorAll('input'))n.checked=(p.preserve||[]).includes(n.value);protectedApps.clear();for(const pkg of p.protectedApps||[])protectedApps.add(pkg);presetChanged();say(tr('TV wizard preferences loaded. Scan the TV to create a plan.'));});
for(const action of ['exportSettings','importSettings','addPhotos','restoreScreensaver'])$(action).onclick=()=>task(async()=>{const result=await api[action](id(),$('includePhotos').checked);if(result)say(result.message||tr('Action completed.'));});
const categoryNames={promotions:'Promotional content',retail:'Retail demo',diagnostics:'Diagnostics',privacy:'Content recognition',optional:'Optional app',system:'System function',unknown:'Not documented yet'};
const categoryNotes={promotions:'Cleanup candidate if you do not want these offers.',retail:'Usually unnecessary outside a showroom.',diagnostics:'Privacy choice, not proof of spyware.',privacy:'Review consent as well as the package.',optional:'Useful if you use it; not automatically bloatware.',system:'Required or shared system functionality.',unknown:'No bloatware assessment is available.'};
function rowStatus(row){
  if(row.disabled)return tr('Already disabled');
  if(row.blocked)return row.reasonCode==='feature'?tr(row.reason):tr(row.reasonCode==='unreviewed'?'Not documented yet':'Protected');
  if(choices.has(row.package))return tr(choices.get(row.package)==='uninstall'?'remove for this user':'Disable');
  return tr(categoryNames[row.category]||categoryNames.unknown);
}
function glyph(kind){const n=document.createElementNS('http://www.w3.org/2000/svg','svg');n.setAttribute('aria-hidden','true');const u=document.createElementNS(n.namespaceURI,'use');u.setAttribute('href','#'+kind+'-icon');n.append(u);return n;}
const categoryIcons={promotions:'tag',retail:'tv',diagnostics:'pulse',privacy:'eye',optional:'grid',system:'shield',unknown:'grid'};
let inspectorOrigin=null;
function closeInspector(){ $('itemDialog').close(); }
$('closeItem').onclick=closeInspector;
$('itemDialog').addEventListener('keydown',event=>{
  if(event.key!=='Tab')return;
  const items=[...$('itemDialog').querySelectorAll('button:not(:disabled), select:not(:disabled), input:not(:disabled), a[href], [tabindex="0"]')].filter(n=>n.getClientRects().length);
  if(!items.length){event.preventDefault();return;}
  if(event.shiftKey&&document.activeElement===items[0]){event.preventDefault();items.at(-1).focus();}
  else if(!event.shiftKey&&document.activeElement===items.at(-1)){event.preventDefault();items[0].focus();}
});
$('itemDialog').addEventListener('close',()=>{if(inspectorOrigin?.isConnected)inspectorOrigin.focus();inspectorOrigin=null;});
function inspectItem(title,origin){
  inspectorOrigin=origin;$('itemTitle').textContent=title;$('itemBody').replaceChildren();$('itemActions').replaceChildren();if(!$('itemDialog').open)$('itemDialog').showModal();$('closeItem').focus();return $('itemBody');
}
function showPackage(row,origin){
  const body=inspectItem(row.name,origin),locked=row.blocked||row.disabled;
  body.append(node('span',tr(categoryNames[row.category]||categoryNames.unknown),'detail-category'),node('p',tr(row.description||row.impact||'')));
  const effect=node('section',undefined,'detail-effect');effect.append(node('h3',tr('Effect of disabling')),node('p',tr(row.impact||'')));body.append(effect);
  body.append(node('p',tr(categoryNotes[row.category]||categoryNotes.unknown),'detail-note'));
  if(row.blocked)body.append(node('p',tr(row.reason),'detail-reason'));
  if(row.disabled)body.append(node('p',tr('Already disabled'),'detail-reason'));
  if(row.googleManaged){const b=node('button',tr('Manage Google services'),'secondary');b.onclick=()=>{inspectorOrigin=null;closeInspector();document.dispatchEvent(new Event('thuis-google-options'));};body.append(b);}
  if(row.launcher){const b=node('button',tr('Replace original launcher'),'secondary');b.onclick=()=>{inspectorOrigin=null;closeInspector();document.dispatchEvent(new Event('thuis-launcher-options'));};body.append(b);}
  if(row.reasonCode==='feature'){const b=node('button',tr('Change retained features'),'secondary');b.onclick=()=>{inspectorOrigin=null;closeInspector();$('preserveDetails').open=true;$('preserveDetails').scrollIntoView({block:'center',behavior:'smooth'});$('keepFeatures').querySelector('input[value="'+row.retained[0]+'"]').focus();};body.append(b);}
  const meta=node('div',undefined,'detail-meta');meta.append(node('code',row.package),node('small',(row.system?tr('System app'):tr('User app'))+' · '+tr(row.disabled?'Disabled':'Enabled')));
  if(row.source){meta.append(node('small',tr(row.evidence==='documentation'?'Documented function; not tested on every TV.':'Community reports; effects can differ by model and firmware.')),evidence('package:'+row.package));}
  body.append(meta);
  if(!locked){
    const label=node('label',tr('Action for {0}',row.name)),select=node('select');select.id='itemAction';select.setAttribute('aria-label',tr('Action for {0}',row.name));select.append(new Option(tr('Disable'),'disable'),new Option(tr('remove for this user'),'uninstall'));select.value=choices.get(row.package)||'disable';
    select.lastChild.disabled=!!(row.disableOnly||(row.system&&!scan.canRestoreSystem));label.append(select);
    const add=node('button',tr('Add to selection'),'primary');add.id='chooseItem';add.onclick=()=>{plan=null;choices.set(row.package,select.value);const scroll=$('packageList').scrollTop;renderPackages();$('packageList').scrollTop=scroll;inspectorOrigin=[...$('packageList').querySelectorAll('.package-row')].find(n=>n.dataset.package===row.package)?.querySelector('.package-open');closeInspector();};
    $('itemActions').append(label,add);
  }
}
function renderPackages(){
  const list=$('packageList');list.replaceChildren();if(!scan)return;
  $('scanSummary').replaceChildren();
  for(const [label,count,filter] of [['All apps',scan.rows.length,'available'],['Selectable apps',scan.rows.filter(r=>!r.blocked&&!r.disabled).length,'selectable'],['Already disabled',scan.rows.filter(r=>r.disabled).length,'disabled']]){
    const b=node('button',undefined,'scan-stat');b.append(node('strong',String(count)),node('span',tr(label)));b.onclick=()=>{$('packageFilter').value=filter;$('packageSearch').value='';renderPackages();};$('scanSummary').append(b);
  }
  const q=$('packageSearch').value.trim().toLowerCase(),filter=$('packageFilter').value,recommended=new Set(scan.recommended);
  const rows=scan.rows.filter(r=>(r.package+' '+r.name+' '+tr(r.description||'')).toLowerCase().includes(q)).filter(r=>filter==='selected'?choices.has(r.package):filter==='protected'?r.blocked:filter==='disabled'?r.disabled:filter==='unknown'?!r.rule:filter==='selectable'?!r.blocked&&!r.disabled:filter==='suggested'?recommended.has(r.package):filter==='privacy'?['privacy','diagnostics'].includes(r.category):true);
  const rank=r=>r.disabled?4:r.blocked?3:r.unreviewed?2:0;rows.sort((a,b)=>rank(a)-rank(b)||a.name.localeCompare(b.name,ThuisI18n.locale));
  for(const row of rows){
    const locked=row.blocked||row.disabled,line=node('div',undefined,'package-row'),check=node('input');line.dataset.package=row.package;line.classList.toggle('chosen',choices.has(row.package));
    check.type='checkbox';check.checked=choices.has(row.package);check.disabled=busy||locked;check.dataset.locked=String(locked);check.setAttribute('aria-label',tr('Select {0}',row.name));
    const open=node('button',undefined,'package-open');open.setAttribute('aria-label',tr('Details for {0}',row.name));open.onclick=()=>showPackage(row,open);
    const icon=node('span',undefined,'package-icon');icon.append(glyph(categoryIcons[row.category]||'grid'));
    const copy=node('span',undefined,'package-copy');copy.append(node('strong',row.name),node('small',tr(row.description||row.impact||'')));
    const state=node('span',rowStatus(row),'package-state');state.classList.toggle('muted',locked);state.title=row.blocked?tr(row.reason):rowStatus(row);const arrow=node('span','›','package-arrow');arrow.setAttribute('aria-hidden','true');
    open.append(icon,copy,state,arrow);line.append(check,open);list.append(line);
    check.onchange=()=>{plan=null;if(check.checked)choices.set(row.package,'disable');else choices.delete(row.package);line.classList.toggle('chosen',check.checked);state.textContent=rowStatus(row);selectionState();};
  }
  if(!rows.length){
    list.append(node('p',tr(filter==='suggested'&&!q?'No new suggestions for this preset. Apps may already be disabled or protected by your choices.':'Geen resultaten'),'package-empty'));
    if(filter!=='available'){const all=node('button',tr('All apps'),'secondary');all.onclick=()=>{$('packageFilter').value='available';$('packageSearch').value='';renderPackages();};list.append(all);}
  }
  selectionState();
}
$('packageSearch').oninput=renderPackages;$('packageFilter').onchange=renderPackages;
$('clearSelection').onclick=()=>{plan=null;choices.clear();renderPackages();};
function evidence(key){const b=node('button',tr('View source ↗'),'text-button');b.onclick=()=>task(()=>api.evidence(key));return b;}
const privacyTopics=[
  {id:'recognition',title:'Viewing recognition',icon:'eye',copy:'What you watch, including HDMI.',categories:['privacy']},
  {id:'diagnostics',title:'Usage and advertising',icon:'pulse',copy:'Usage reports and advertising preferences.',categories:['diagnostics']},
  {id:'permissions',title:'Microphone and permissions',icon:'mic',copy:'Review voice control and app access.',categories:[]},
  {id:'firmware',title:'Firmware security',icon:'shield',copy:'Updates, certification and known threats.',categories:[]}
];
const privacyStatus=a=>tr(({enabled:'Package enabled',disabled:'Package disabled',consent:'Consent screen found',absent:'Not detected in this scan',manual:'Check on the TV'})[a.state]||a.status||'Check on the TV');
function renderPrivacy(){
  const root=$('privacyFindings');root.replaceChildren();
  for(const topic of privacyTopics){
    const rows=scan.rows.filter(r=>topic.categories.includes(r.category)),enabled=rows.filter(r=>!r.disabled&&r.rule?.privacyRole!=='consent').length;
    const button=node('button',undefined,'privacy-card'),copy=node('span');copy.append(node('strong',tr(topic.title)),node('small',tr(topic.copy)),node('span',topic.categories.length&&enabled?tr('{0} enabled packages',enabled):tr('Check on the TV'),'privacy-state'));button.append(glyph(topic.icon),copy,node('span','›','package-arrow'));button.onclick=()=>showPrivacy(topic,rows,button);root.append(button);
  }
}
function showPrivacy(topic,rows,origin){
  const body=inspectItem(tr(topic.title),origin);body.append(node('p',tr('This scan checks packages, not consent or network traffic. No result means neither spyware-free nor infected.')));
  const relevant=(scan.advisories||[]).filter(a=>(a.topic||'firmware')===topic.id);
  for(const a of relevant){const part=node('section',undefined,'privacy-advice');part.append(node('h3',tr(a.title)),node('span',privacyStatus(a),'detail-category'),node('p',tr(a.message)));if(a.steps?.length){const steps=node('ol');for(const step of a.steps)steps.append(node('li',tr(step)));part.append(steps);}if(a.source)part.append(evidence(a.id));body.append(part);}
  if(rows.length){
    body.append(node('h3',tr('Apps in this scan')));
    for(const row of rows){const button=node('button',undefined,'privacy-app');button.append(node('strong',row.name),node('small',rowStatus(row)),node('span','›'));button.onclick=()=>showPackage(row,origin);body.append(button);}
  }
}
$('previewDebloat').onclick=async()=>{await task(async()=>{
  if(!scan)throw Error(tr('Scan the TV first.'));if(choices.size<1||choices.size>50)throw Error(tr('Choose between 1 and 50 apps per session.'));
  plan=await api.debloatPreview(id(),options(),[...choices].map(([packageName,action])=>({package:packageName,action})));
  $('previewDevice').textContent=tr('{0} · Android-profiel {1}',plan.device.manufacturer+' '+plan.device.model,plan.device.user);
  const list=$('previewChanges');list.replaceChildren();for(const c of plan.changes){const n=node('div',undefined,'finding');n.append(node('strong',c.name+' — '+(c.action==='disable'?tr('Disable'):tr('remove for this user'))),node('p',tr(c.impact)));list.append(n);}
  $('previewNotice').textContent=tr(plan.storageNotice);$('debloatDialog').showModal();
});if($('debloatDialog').open)$('cancelDebloat').focus();};
function cancelPlan(){plan=null;$('debloatDialog').close();selectionState();}
$('cancelDebloat').onclick=cancelPlan;$('debloatDialog').addEventListener('cancel',cancelPlan);
$('applyDebloat').onclick=()=>task(async()=>{
  if(!plan)throw Error(tr('Review a new plan first.'));const proposal=plan;plan=null;$('debloatDialog').close();
  session=await api.debloatApply(id(),proposal.id);invalidate();renderSession();showMetrics(session);showPane('restore');
  say(session.status==='completed'?tr('Changes verified and recovery file saved.'):tr('Session stopped: {0}',session.error||tr('Check the connection')),session.status!=='completed');
});
async function history(){return task(async()=>{
  const list=$('sessionList');list.replaceChildren();const sessions=await api.debloatHistory();
  if(!sessions.length)list.append(node('p',tr('No saved sessions yet.'),'hint'));
  for(const s of sessions){const row=node('div',undefined,'session-row');row.append(node('strong',s.device.manufacturer+' '+s.device.model+' · '+new Date(s.created).toLocaleString(ThuisI18n.locale)),node('p',tr('{0} wijzigingen · {1}',s.count,statusName(s.status))));const button=node('button',tr('Check status'),'secondary');button.dataset.needs='device';button.onclick=()=>task(async()=>{session=await api.debloatReconcile(id(),s.id);renderSession();showMetrics(session);});row.append(button);list.append(row);}
});}
$('loadHistory').onclick=history;document.addEventListener('thuis-pane-changed',e=>{if(e.detail==='restore'&&selected?.compatible&&!busy)history();});
function renderSession(){
  const root=$('sessionDetails');root.replaceChildren();if(!session)return;root.append(node('h3',tr('Session · {0}',statusName(session.status))));if(session.error)root.append(node('p',session.error));
  for(const c of session.changes){const row=node('div',undefined,'session-row');row.append(node('strong',c.name),node('p',statusName(c.status)));if(c.status==='done'){const b=node('button',tr('Restore this app'),'secondary');b.dataset.needs='device';b.onclick=()=>undo([c.package]);row.append(b);}root.append(row);}
  if(session.changes.some(c=>c.status==='done')){const b=node('button',tr('Restore all confirmed changes'),'primary');b.dataset.needs='device';b.onclick=()=>undo();root.append(b);}
}
function undo(packages){return task(async()=>{session=await api.debloatUndo(id(),session.id,packages);renderSession();$('measurements').hidden=true;say(session.status==='needsReview'?tr('Recovery stopped: {0}',session.error):tr('Original app state verified.'),session.status==='needsReview');});}
const mb=n=>Number.isFinite(n)?ThuisI18n.number(n/1048576,{minimumFractionDigits:1,maximumFractionDigits:1})+' MiB':tr('Unknown');
function showMetrics(s){const root=$('measurementBars');root.replaceChildren();$('measurements').hidden=!s.before;if(!s.before)return;for(const [title,key,total] of [[tr('Available RAM'),'ram',s.before.totalRam],[tr('Available storage'),'storage',s.before.storage?.total]]){const panel=node('div',undefined,'metric');panel.append(node('h3',title));const values=[];for(const [label,measure] of [[tr('Before'),s.before],[tr('After'),s.after]]){const value=key==='ram'?measure?.ram?.mean:measure?.storage?.free;values.push(value);const row=node('label',label);if(Number.isFinite(value)&&total){const p=node('progress');p.max=total;p.value=value;row.append(p);}else row.append(node('span',tr('Not measured')));row.append(node('span',mb(value)));panel.append(row);if(key==='ram'&&measure?.ram)panel.append(node('small',tr('Range {0} – {1} · {2} metingen',mb(measure.ram.min),mb(measure.ram.max),measure.ram.samples)));}if(values.every(Number.isFinite))panel.append(node('p',tr('Available space difference: {0}{1}',values[1]>=values[0]?'+':'',mb(values[1]-values[0]))));root.append(panel);}if(JSON.stringify(s.before.foreground)!==JSON.stringify(s.after?.foreground)||s.before.foreground?.includes(null))root.append(node('p',tr('The foreground app differed or could not be determined. Do not interpret these RAM measurements as savings.')));}
controls();
})();
