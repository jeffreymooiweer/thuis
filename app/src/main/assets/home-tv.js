/* TV discovery and recording are separate from library playback. Stream addresses stay native. */
var tr=(key,...v)=>globalThis.ThuisI18n?ThuisI18n.t(key,...v):key.replace(/\{(\d+)\}/g,(_,i)=>v[+i]??'');
window.ThuisHomeTv={create(ctx){
 'use strict';
 const {state,setup,request,native,el,modal,modalButton,setting,focusModal,toast,preserveFocus,renderHero}=ctx,$=id=>document.getElementById(id);
 const pending=new Map();let serial=0,feedId='',loaded=0,stamp='',recordState=null,recordPage=false,recordSelection=null,enrichQueue=[],enriching=0,epoch=0;
 const artwork=new Map(),artQueue=[];let artLoading=0,boundaryTimer;
 const sampled=new Map(),enrichingIds=new Set();let backgroundJob=null,backgroundSerial=0,lastInput=Date.now(),backgroundPaused=false;
 state.tvNow=[];state.tvToday=[];
 const time=value=>new Intl.DateTimeFormat(ThuisI18n.formatLocale,{hour:'2-digit',minute:'2-digit'}).format(value);
 const config=()=>setup.config.liveTv;
 const sources=()=>ctx.browse().liveManager.options().filter(s=>ctx.browse().liveManager.own(s.id));
 const item=id=>[...state.tvNow,...state.tvToday].find(p=>p.id===id);
 const fields=p=>({sourceId:p.sourceId,channelId:p.channelId,categoryId:p.categoryId||'',start:p.start});
 function button(label,action,description='',data={},checked){const b=setting(label,description,typeof checked==='boolean'?checked:'›',action);b.classList.add('television-setting');Object.assign(b.dataset,data);return b;}
 function call(action,q,callback=()=>{}){const id='home_tv_'+(++serial),timer=setTimeout(()=>{const p=pending.get(id);pending.delete(id);if(p)p.callback({error:tr('The TV source is taking too long. Try again.')} );},100000);pending.set(id,{callback,timer});request(action,{...q,requestId:id});return id;}
 function receive(type,data){if(type==='backgroundThumbnail'){if(backgroundJob?.requestId===data.requestId){sampled.set(backgroundJob.id,Date.now()+(data.status==='busy'?120000:600000));backgroundJob=null;}return;}
  if(type==='homeTvThumbnail'){const p=item(data.id);if(p?.source==='now'&&p.sourceId===data.sourceId&&p.channelId===data.channelId&&p.start===data.start&&p.end===data.end&&p.end>Date.now()&&/^https:\/\/thuis\.local\/live-thumbnail\/[a-f0-9]{32}$/.test(data.thumbnail)){p.thumbnail=data.thumbnail;checkArt(p.thumbnail,true);updateArtwork();}return;}
  if(type==='recordings'&&!data.error){recordState=data;if(recordPage&&state.modal===tr('Recordings'))recordings(false);if(state.modal===tr('Recording settings'))settings(false);}
  const p=pending.get(data.requestId);if(p){clearTimeout(p.timer);pending.delete(data.requestId);p.callback(data);}else if(data.error)toast(tr(data.error));
 }
 for(const [id,title]of [['now',tr('Now')],['today',tr('Today')]]){const section=el('section','shelf television-shelf');section.id=id+'Shelf';section.hidden=true;const head=el('div','section-heading');head.append(el('h2','',title));const link=el('button','text-button focusable',id==='now'?tr('TV guide'):tr('How highlights are chosen'));link.dataset.action=id==='now'?'tvhome:guide':'tvhome:settings';head.append(link);const row=el('div','media-row');row.id=id+'Row';row.dataset.zone=id+'Row';section.append(head,row);$('contentShelves').append(section);}
 function card(p){const b=el('button','media-card focusable television-card');b.dataset.action='tvhome:open';b.dataset.id=p.id;b.setAttribute('aria-label',[p.title,p.channelTitle,time(p.start),time(p.end)].join(' · '));
  const poster=el('div','poster');paintArt(poster,p);
  const flag=el('span','television-badge',p.source==='now'?tr('LIVE'):time(p.start));poster.append(flag);if(p.channelLogo){const logo=el('img','television-logo');logo.src=p.channelLogo;logo.alt='';poster.append(logo);}else poster.append(el('span','television-channel',p.channelTitle));
  if(p.source==='now'){const bar=el('div','progress'),fill=el('i');fill.style.width=Math.max(0,Math.min(100,100*(Date.now()-p.start)/(p.end-p.start)))+'%';bar.append(fill);poster.append(bar);}
  const copy=el('div','card-copy');copy.append(el('div','card-title',p.title),el('div','card-info',p.channelTitle+' · '+time(p.start)+' – '+time(p.end)));b.append(poster,copy);return b;
 }
 // Validate the actual image before exposing a tile. Hidden Today cards cannot lazy-load themselves.
 function checkArt(url,priority=false){if(!url||artwork.has(url))return;artwork.set(url,'loading');if(priority)artQueue.unshift(url);else artQueue.push(url);loadArt();}
 function loadArt(){while(artLoading<3&&artQueue.length){const url=artQueue.shift(),img=new Image();artLoading++;let done=false;
   const finish=valid=>{if(done)return;done=true;clearTimeout(timeout);img.onload=img.onerror=null;artLoading--;artwork.set(url,valid?'ready':'rejected');if(artwork.size>160){const used=new Set([...state.tvNow,...state.tvToday].flatMap(p=>[...(p._artCandidates||[]),p.thumbnail]));for(const key of artwork.keys())if(!used.has(key)&&artwork.get(key)!=='loading')artwork.delete(key);}updateArtwork();loadArt();};
   const timeout=setTimeout(()=>finish(false),15000);img.onload=()=>finish(img.naturalWidth>=320&&img.naturalHeight>=160&&img.naturalWidth/img.naturalHeight>=1.3&&img.naturalWidth/img.naturalHeight<=2.5);img.onerror=()=>finish(false);img.src=url;
  }}
 function prepare(p,data){const candidates=[data.artKind==='poster'?'':data.art,data.artFallback].filter(Boolean);Object.assign(p,data);p._artCandidates=[...new Set(candidates)];p.art='';for(const url of [...p._artCandidates,p.source==='now'?p.thumbnail:''])checkArt(url);chooseArt(p);return p;}
 function chooseArt(p){const candidates=[...(p._artCandidates||[]),p.source==='now'&&p.end>Date.now()?p.thumbnail:''].filter(Boolean);p.art=candidates.find(url=>artwork.get(url)==='ready')||'';if(p.art)p.artKind=p.art===p.thumbnail?'live-frame':'programme';}
 function retryArt(p){if(p.art||p.artRetried||!p.metadataChecked||config()?.homeMetadata===false||!p._artCandidates?.some(url=>artwork.get(url)==='rejected'))return;p.artRetried=true;enrichQueue.unshift({id:p.id,version:epoch,artFailed:true});}
 function updateArtwork(){for(const p of [...state.tvNow,...state.tvToday]){const before=p.art;chooseArt(p);retryArt(p);if(before!==p.art&&state.focusedHero?.id===p.id){state.focusedHero={...p};renderHero();}}syncRows();enrichNext();}
 function programmeBoundary(){clearTimeout(boundaryTimer);const now=Date.now(),times=[...state.tvNow.map(p=>p.end),...state.tvToday.map(p=>p.start)].filter(t=>t>now);if(times.length)boundaryTimer=setTimeout(()=>{const now=Date.now();state.tvNow=state.tvNow.filter(p=>p.end>now);state.tvToday=state.tvToday.filter(p=>p.start>now);render();refresh(true);},Math.min(2147483647,Math.min(...times)-now+30));}
 function paintArt(poster,p){const old=poster.querySelector('.programme-art');if(old?.dataset.source===p.art)return;old?.remove();poster.classList.toggle('programme-no-art',!p.art);if(!p.art)return;const url=p.art,art=el('img','programme-art');art.dataset.source=url;art.alt='';art.addEventListener('error',()=>{artwork.set(url,'rejected');updateArtwork();});art.src=url;poster.prepend(art);}
 function syncRows(){for(const [id,all,enabled]of [['now',state.tvNow,config()?.homeNow!==false],['today',state.tvToday,config()?.homeToday!==false]]){const row=$(id+'Row'),list=id==='today'?all.filter(p=>p.art):all,nodes=new Map([...row.children].map(n=>[n.dataset.id,n])),active=document.activeElement,anchor=row.contains(active)?active:null,left=anchor?.getBoundingClientRect().left;
   let previous=null;for(const p of list){const node=nodes.get(p.id)||card(p);nodes.delete(p.id);paintArt(node.querySelector('.poster'),p);const position=previous?previous.nextSibling:row.firstChild;if(position!==node)row.insertBefore(node,position);previous=node;}
   for(const node of nodes.values())node.remove();$(id+'Shelf').hidden=!enabled||!list.length;
   if(anchor?.isConnected)row.scrollLeft+=anchor.getBoundingClientRect().left-left;else if(anchor){(row.querySelector('.focusable')||$('nowRow').querySelector('.focusable')||$('appRow').querySelector('.focusable'))?.focus({preventScroll:true});}
  }ctx.homeLayout()?.apply();}
 function render(){preserveFocus(syncRows);}
 function refresh(force=false){if(!config()||!native)return;const available=sources(),choice=config().homeSource,selected=choice?available.filter(s=>s.id===choice):available.slice(0,1),key=JSON.stringify([selected.map(s=>s.id),config().hiddenChannels,config().favorites,config().homeNow,config().homeToday]);
  if(!force&&stamp===key&&Date.now()-loaded<180000)return;cancelBackground();stamp=key;loaded=Date.now();const version=++epoch;enrichQueue=[];
  if(!selected.length||config().homeNow===false&&config().homeToday===false){clearTimeout(boundaryTimer);state.tvNow=[];state.tvToday=[];render();return;}
  feedId=call('homeTv',{op:'feed',sources:selected.map(s=>s.id),config:config()},data=>{if(version!==epoch)return;if(data.error){toast(tr(data.error));return;}state.tvNow=(data.now||[]).filter(p=>p.end>Date.now()).map(p=>prepare({},p));state.tvToday=(data.today||[]).filter(p=>p.start>Date.now()).map(p=>prepare({},p));render();programmeBoundary();
   if(config().homeMetadata!==false){const ordered=[];for(let i=0;i<Math.max(state.tvNow.length,state.tvToday.length);i++){if(state.tvNow[i])ordered.push(state.tvNow[i]);if(state.tvToday[i])ordered.push(state.tvToday[i]);}enrichQueue=ordered.filter(p=>!p.metadataChecked).map(p=>({id:p.id,version}));enrichNext();}
  });
 }
 function enrichNext(){
  while(enriching<2&&enrichQueue.length&&!document.hidden){const q=enrichQueue.shift();if(q.version!==epoch)continue;enriching++;const job=q.version+':'+q.id;enrichingIds.add(job);
   call('homeTv',{op:'enrich',id:q.id,artFailed:!!q.artFailed},data=>{enriching--;enrichingIds.delete(job);if(q.version===epoch){const p=item(q.id);if(p){p._metadataAttempted=true;if(data.item){const thumbnail=p.thumbnail;prepare(p,data.item);if(!p.thumbnail)p.thumbnail=thumbnail;updateArtwork();if(state.focusedHero?.id===p.id){state.focusedHero={...p};renderHero();}}}}enrichNext();});
  }
 }
 function backgroundAllowed(){const d=state.display||{};return native&&!state.demo&&!backgroundPaused&&!document.hidden&&state.view==='home'&&!state.modal&&!state.moving&&config()?.homeNow!==false&&config()?.homePrefetch!==false&&!d.memorySaving&&!d.lowRam&&!ctx.cinema()?.pending&&!pending.has(feedId);}
 function cancelBackground(){lastInput=Date.now();if(backgroundJob){request('stopBackgroundThumbnail');sampled.set(backgroundJob.id,Date.now()+30000);backgroundJob=null;}}
 function backgroundTick(){
  if(!backgroundAllowed()){cancelBackground();return;}
  if(backgroundJob){if(Date.now()-backgroundJob.started>20000)cancelBackground();return;}
  if(Date.now()-lastInput<8000)return;
  const choices=sources(),selected=config().homeSource?choices.filter(s=>s.id===config().homeSource):choices.slice(0,1);
  const known=new Set(selected.filter(s=>s.type==='xtream').map(s=>s.id));
  for(const [id,until]of sampled)if(until<Date.now()||!state.tvNow.some(p=>p.id===id))sampled.delete(id);
  const p=state.tvNow.find(p=>known.has(p.sourceId)&&p.canPlay&&!p.art&&!p.thumbnail&&p.end>Date.now()+15000&&!sampled.has(p.id)
   &&(config().homeMetadata===false||p.metadataChecked||p._metadataAttempted)&&!enrichingIds.has(epoch+':'+p.id)&&!enrichQueue.some(q=>q.id===p.id&&q.version===epoch)
   &&!(p._artCandidates||[]).some(url=>artwork.get(url)==='loading'));
  if(!p)return;
  const requestId='thumbnail_'+(++backgroundSerial);backgroundJob={requestId,id:p.id,started:Date.now()};
  request('backgroundThumbnail',{requestId,programmeId:p.id,...fields(p)});
 }
 for(const event of ['keydown','pointerdown','wheel'])document.addEventListener(event,cancelBackground,true);
 document.addEventListener('visibilitychange',()=>{if(document.hidden)cancelBackground();else lastInput=Date.now();});
 setInterval(backgroundTick,3000);
 document.addEventListener('focusin',event=>{const id=event.target.closest('.television-card')?.dataset.id,index=enrichQueue.findIndex(q=>q.id===id&&q.version===epoch);if(index>0)enrichQueue.unshift(enrichQueue.splice(index,1)[0]);enrichNext();});
 document.addEventListener('visibilitychange',()=>{if(!document.hidden)enrichNext();});
 function open(p,details=false){if(!p)return;if(p.source==='now'&&p.end<=Date.now()){refresh(true);toast(tr('This programme has ended. The guide is being refreshed.'));return;}
  if(p.source==='now'&&!details&&p.canPlay){request('playLive',fields(p));return;}
  const m=modal(p.title,p.channelTitle+' · '+time(p.start)+' – '+time(p.end));m.classList.add('programme-sheet');if(p.art){const img=el('img','programme-detail-art'+(p.artKind==='poster'?' programme-detail-portrait':''));img.src=p.art;img.alt='';m.append(img);}m.append(el('p','',p.summary||tr('Programme details are not available from this source.')));if(p.people?.length)m.append(el('p','programme-credit',p.people.slice(0,5).map(person=>person.title||person.name).filter(Boolean).join(' · ')));
  if(p.start>Date.now())m.append(el('p','setup-note',tr('Starts later today. Watching the channel opens its current broadcast.')));
  if(p.canPlay)m.append(button(tr('Watch channel'),p.source==='now'?'tvhome:watch':'tvhome:watch',p.channelTitle,{id:p.id}));
  m.append(recordButton(p));if(p.trailer)m.append(button(tr('Watch trailer'), 'tvhome:trailer',tr('Opens the official trailer in YouTube'),{trailer:p.trailer}));
  if(p.metadataSource){const credit=el('button','text-button focusable programme-credit',p.metadataSource);credit.dataset.action='tvhome:attribution';credit.dataset.url=p.metadataUrl;m.append(credit);}m.append(modalButton(tr('Back'),'close'));focusModal();
 }
 function recordButton(p){const b=button(tr('Record programme'),'tvhome:record',p.start>Date.now()?tr('Schedule this broadcast'):tr('Record from now until the programme ends'));b.dataset.programme=JSON.stringify(p);return b;}
 function plan(p){recordPage=false;recordSelection=p;const m=modal(tr('Record programme'),p.title+' · '+p.channelTitle);m.append(el('p','',time(p.start)+' – '+time(p.end)),el('p','setup-note',p.start<=Date.now()?tr('Only the remaining part will be recorded.'):tr('Keep the TV available at the scheduled time.')));
  const status=el('p','setup-note',tr('Checking recording settings…'));m.append(status);focusModal();call('recordings',{op:'status'},data=>{if(!status.isConnected)return;if(data.error){status.textContent=tr(data.error);return;}recordState=data;status.textContent=tr('Recording uses one stream connection. Other apps and devices using your subscription can affect availability.');
   m.append(button(tr('Recording settings'),'tvhome:recordSettings',data.storage==='none'?tr('Choose where recordings are saved'):data.storage==='internal'?tr('TV storage'):tr('Selected folder')));
   if(!data.exactAlarms&&p.start>Date.now())m.append(button(tr('Allow scheduled recordings'),'tvhome:alarms',tr('Allow alarms in the Android settings')));
   else if(data.storage!=='none'||p.sourceId?.startsWith('tuner_'))m.append(button(tr('Confirm recording'),'tvhome:confirm',tr('Save this recording schedule')));
   m.append(modalButton(tr('Cancel'),'close'));focusModal();
  });
 }
 function recordings(load=true){recordPage=true;const m=modal(tr('Recordings'),tr('Scheduled broadcasts and saved recordings'));m.append(button(tr('Recording settings'),'tvhome:recordSettings'));
  const list=el('div','settings-list');m.append(list);const states={scheduled:tr('Scheduled'),recording:tr('Recording'),completed:tr('Completed'),partial:tr('Partly recorded'),failed:tr('Failed'),missed:tr('Missed'),interrupted:tr('Interrupted'),cancelled:tr('Cancelled'),stopped:tr('Stopped')};
  for(const r of [...(recordState?.items||[])].reverse()){const box=el('div','recording-row');box.append(el('h3','',r.title),el('p','',r.channelTitle+' · '+new Intl.DateTimeFormat(ThuisI18n.formatLocale,{dateStyle:'short',timeStyle:'short'}).format(r.start)),el('span','recording-state',states[r.status]||r.status));
   if(r.message)box.append(el('p','setup-note',tr(r.message)));if(['scheduled','recording'].includes(r.status))box.append(button(r.status==='recording'?tr('Stop recording'):tr('Cancel recording'),'tvhome:cancel','',{id:r.id}));else if(r.hasVideo||r.bytes>0||r.status==='completed')box.append(button(tr('Play recording'),'tvhome:playRecording','',{id:r.id}));if(!['scheduled','recording'].includes(r.status)&&!r.tuner)box.append(button(tr('Delete recording'),'tvhome:deleteConfirm','',{id:r.id}));list.append(box);
  }if(!list.children.length)list.append(el('p','setup-note',tr('Choose a programme in Today or the TV guide to schedule your first recording.')));m.append(modalButton(tr('Back'),'close'));focusModal();if(load)call('recordings',{op:'status'},d=>{if(d.error)toast(tr(d.error));});
 }
 function settings(load=true){recordPage=false;const m=modal(tr('Recording settings'),tr('Choose storage and the number of streams your subscription allows.'));m.append(button(tr('Choose a folder or USB drive'),'tvhome:folder',recordState?.storage==='folder'?tr('Selected folder'):tr('Choose a writable folder on this TV')),
  button(tr('Use TV storage'),'tvhome:internal',recordState?tr('{0} GB available',((recordState.freeBytes||0)/1073741824).toFixed(1)):''));
  const standby=button(tr('Try recording in standby'),'tvhome:standby',tr('Experimental: the TV must keep Android and its network running. Deep standby and power-off cannot be guaranteed.'),{enabled:String(!recordState?.standby)},!!recordState?.standby);m.append(standby);
  for(const s of recordState?.sources||[])if(s.type!=='builtin')m.append(ctx.browse().liveManager.choice('record-connections-'+s.id,s.name+' · '+tr('Stream connections'),[1,2,3,4,5,6,7,8].map(n=>[String(n),String(n)]),String(s.recordingConnections||1),value=>call('recordings',{op:'connections',sourceId:s.id,count:Number(value)},d=>{if(d.error)toast(tr(d.error));})));
  m.append(el('p','setup-note',tr('Use the limit in your subscription. Home also checks the provider limit when an IPTV account exposes it. Streams in other apps cannot always be detected.')),el('p','setup-note',tr('Built-in tuner recordings use the TV input service and its own storage. Encrypted streams cannot be copied.')),
   button(tr('My recordings'),'tvhome:recordings'),modalButton(tr('Back'),recordSelection?'tvhome:backToPlan':'close'));focusModal();if(load)call('recordings',{op:'status'},d=>{if(d.error)toast(tr(d.error));});
 }
 function homeSettings(){recordPage=false;const m=modal(tr('Television on Home'),tr('Now shows up to ten channels. Today chooses up to twelve upcoming highlights, with no more than two per channel. Favourites and evening programmes have priority.'));
  m.append(button(tr('Manage Home rows'),'homeRowsSettings',tr('Choose rows and change their order')));
  const list=sources();m.append(ctx.browse().liveManager.choice('home-tv-source',tr('TV source'),[['',tr('First connected source')],...list.map(s=>[s.id,s.name])],config().homeSource||'',value=>{config().homeSource=value;save();homeSettings();}));
  for(const [key,label,description]of [['homeMetadata',tr('Extra programme artwork'),tr('Finds programme pictures in your catalogue, TVmaze and Dutch programme pages. Times and channels come from your guide.')],['homePrefetch',tr('Preload live pictures'),tr('Fills missing Now pictures while Home is idle. Only if your provider reports no active streams. Stops when you watch or record.')]]){const b=button(label,'tvhome:toggle',description,{key},config()[key]!==false);m.append(b);}
  m.append(el('p','setup-note',tr('Programme photos need no stream connection. Background snapshots currently require a provider with Xtream connection status and are skipped in memory-saving mode.')));
  m.append(el('p','setup-note',tr('Uses the country and channel order selected in your TV source. The first 24 available channels are checked; guide coverage depends on the provider.')),
   el('p','programme-credit',tr('Sources: TMDB, TVmaze (CC BY-SA), NPO Start, KIJK and TVgids.nl. The picture source appears in programme information.')),
   button(tr('Channels and countries'),'liveSettings'),button(tr('Recording settings'),'tvhome:recordSettings'),modalButton(tr('Back'),'close'));focusModal();
 }
 function save(){setup.save();refresh(true);}
 function handle(action,node){if(!action.startsWith('tvhome:'))return false;const d=node?.dataset||{};
  switch(action){case'tvhome:open':open(item(d.id));break;case'tvhome:watch':{const p=item(d.id);if(p)request('playLive',fields(p));break;}case'tvhome:guide':ctx.browse().openLive();break;case'tvhome:settings':homeSettings();break;
   case'tvhome:attribution':request('tvMetadataSource',{url:d.url});break;case'tvhome:toggle':config()[d.key]=config()[d.key]===false;save();homeSettings();break;case'tvhome:record':try{plan(JSON.parse(d.programme));}catch{}break;
   case'tvhome:confirm':{if(!recordSelection)break;node.disabled=true;call('recordings',{op:'schedule',...fields(recordSelection)},data=>{if(data.error){node.disabled=false;toast(tr(data.error));return;}recordState=data;toast(tr('Recording scheduled'));recordings(false);});break;}
   case'tvhome:backToPlan':if(recordSelection)plan(recordSelection);break;case'tvhome:recordings':recordSelection=null;recordings();break;case'tvhome:recordSettings':settings();break;case'tvhome:folder':request('recordingFolder');break;case'tvhome:alarms':request('recordingAlarms');break;
   case'tvhome:internal':call('recordings',{op:'internal'},data=>{if(data.error)toast(tr(data.error));});break;case'tvhome:standby':call('recordings',{op:'standby',enabled:d.enabled==='true'},data=>{if(data.error)toast(tr(data.error));});break;
   case'tvhome:deleteConfirm':{const m=modal(tr('Delete recording?'),tr('The saved video and its list entry will be removed.'));m.append(button(tr('Delete recording'),'tvhome:delete','',{id:d.id}),modalButton(tr('Cancel'),'tvhome:recordings'));focusModal();break;}case'tvhome:delete':call('recordings',{op:'delete',id:d.id},data=>{if(data.error)toast(tr(data.error));else{recordState=data;recordings(false);}});break;case'tvhome:cancel':call('recordings',{op:'cancel',id:d.id},data=>{if(data.error)toast(tr(data.error));});break;case'tvhome:playRecording':request('playRecording',{id:d.id});break;case'tvhome:trailer':request('tvTrailer',{id:d.trailer});break;
  }return true;
 }
 setInterval(()=>{if(!document.hidden&&state.view==='home')refresh();if(recordPage&&state.modal===tr('Recordings'))call('recordings',{op:'status'});},30000);
 return {receive,refresh,render,handle,item,open,recordButton,homeSettings,recordings,cancelBackground,pause(){backgroundPaused=true;cancelBackground();},resume(){backgroundPaused=false;lastInput=Date.now();}};
}};
