/* UI copy is translated at its source; provider data and protocol values are unchanged. */
var tr = (key,...values) => globalThis.ThuisI18n ? globalThis.ThuisI18n.t(key,...values) : key.replace(/\{(\d+)\}/g,(_,i)=>String(values[+i]??""));
/* Optional requests. Credentials and one-use submission tickets stay native. */
window.ThuisRequests={create(ctx){
 'use strict';
 const {native,request,el,modal,setting,modalButton,focusModal,toast,choice}=ctx;
 const names={overseerr:'Overseerr',ombi:'Ombi'},pending=new Map();let serial=0,provider='overseerr',services=[],integration=null;
 const $=id=>document.getElementById(id);
 const button=(label,action,data={},description='')=>{const n=setting(label,description,'›',action);Object.assign(n.dataset,data);return n;};
 const page=(key,render,title,copy)=>ctx.sheetPage(key,render,title,copy);
 function call(op,data,cb){const requestId='requests_'+(++serial),timer=setTimeout(()=>{pending.delete(requestId);cb({error:tr("De aanvraagdienst reageert niet. Controleer de status voordat je opnieuw aanvraagt.")});},60000);pending.set(requestId,{cb,timer});if(native)request('mediaRequests',{op,provider,...data,requestId});else setTimeout(()=>receive({requestId,...(op==='list'?{services:[{id:'overseerr',connected:false},{id:'ombi',connected:false}]}:{error:tr("Koppel een aanvraagdienst in de tv-app.")})}),20);}
 function receive(data){const p=pending.get(data.requestId);if(!p)return;clearTimeout(p.timer);pending.delete(data.requestId);p.cb(data);}
 function busy(m,op,data,cb){const anchor=m.firstElementChild,status=el('p','setup-note',tr("Laden…"));status.setAttribute('role','status');m.append(status);const controls=[...m.querySelectorAll('button')].filter(n=>!['close','sheetBack','requests:open','requestsSettings','requests:return'].includes(n.dataset.action));for(const n of controls)n.disabled=true;call(op,data,r=>{if(m.firstElementChild!==anchor||$('modalScrim').hidden)return;for(const n of controls)n.disabled=false;status.textContent=r.error||'';if(!r.error)cb(r);});}
 function settings(data){integration=null;const m=page('requestsSettings',settings,tr("Films en series aanvragen"),tr("Koppel Overseerr of Ombi. Daarna vraag je ontbrekende titels aan via Zoeken."));
  if(data){services=data.services||[];const list=el('div','settings-list');for(const s of services)list.append(button(names[s.id],s.connected?'requests:open':'requests:connectForm',{provider:s.id},s.connected?tr("Gekoppeld · status en verbinding"):tr("Nog niet gekoppeld")));m.append(list);}else busy(m,'list',{},settings);
  m.append(modalButton(tr("Terug"),'close'));focusModal();
 }
 function manage(){integration=null;const current=provider,m=page('requests:open:'+provider,()=>{provider=current;manage();},names[provider],tr("Aanvragen doe je bij een film of serie in Zoeken."));const list=el('div','settings-list');list.append(button(tr("Een film of serie zoeken"),'search',{},tr("Open de gezamenlijke zoekfunctie van Thuis")),button(tr("Mijn aanvragen"),'requests:status',{},tr("Bekijk de voortgang van je aanvragen")),button(tr("Verbinding verbreken"),'requests:disconnect',{},tr("Ontkoppel deze aanvraagdienst van Thuis")));m.append(list,modalButton(tr("Terug"),'close'));focusModal();}
 function connectForm(){const current=provider,m=page('requests:connectForm:'+provider,()=>{provider=current;connectForm();},tr("Koppelen: {0}", names[provider]),provider==='overseerr'?tr("Vul het serveradres en je lokale Overseerr-account in."):tr("Vul het serveradres en je Ombi-account in."));
  const field=(id,label,type,parent)=>{const l=el('label','',label),i=el('input','search-input focusable');i.id='request-'+id;i.type=type;i.maxLength=1024;i.autocomplete='off';if(id==='server')i.placeholder='https://requests.example.com';l.append(i);parent.append(l);};
  field('server',tr("Serveradres"),'url',m);const account=el('div','connection-options');account.id='requestAccount';field('user',provider==='overseerr'?tr("E-mailadres"):tr("Gebruikersnaam"),'text',account);field('password',tr("Wachtwoord"),'password',account);m.append(account);
  const api=el('div','connection-options');api.id='requestApi';api.hidden=true;field('apiKey',tr("API-sleutel"),'password',api);api.append(el('p','setup-note',tr("Een API-sleutel kan beheerdersrechten geven. Gebruik deze alleen als je weet waarvoor hij bedoeld is.")));m.append(api);
  const mode=button(tr("Inloggen met een API-sleutel"),'requests:loginMode');mode.setAttribute('aria-expanded','false');m.append(mode,modalButton(tr("Koppelen"),'requests:connect',true),modalButton(tr("Terug"),'close'));focusModal();
 }
 function detail(id,inspect=false){if(integration)integration.step='detail';const m=modal(tr("Titelgegevens"),tr("Beschikbaarheid controleren…"));busy(m,inspect?'inspect':'detail',{id},item=>{const heading=el('h2','',item.title);heading.id='modalTitle';m.replaceChildren(heading,el('p','',item.summary||''),el('p','setup-note',ThuisText.requestStatus(item.status)));
   if(!['Available','Requested','Processing'].includes(item.status)){if(item.type==='tv'){const options=(item.seasons||[]).map(n=>[String(n),tr("Seizoen {0}", n)]);if(options.length){options.push(['-1',tr("Alle getoonde seizoenen")]);m.append(choice('request-season',tr("Aanvragen voor"),options,options[0][0]));}else m.append(el('p','setup-note',tr("Er zijn geen seizoenen gevonden. Kies afleveringen in de aanvraagdienst.")));}if(item.type!=='tv'||item.seasons?.length)m.append(button(tr("Aanvraag controleren"),'requests:prepare',{id}));}
   m.append(modalButton(tr("Terug"),integration?'requests:return':'requests:open'));focusModal();});m.append(modalButton(tr("Terug"),integration?'requests:return':'requests:open'));focusModal();
 }
 function openTitle(service,id,onBack){if(!names[service]||!/^(movie|tv):[1-9]\d{0,9}$/.test(id))return;provider=service;integration={id,onBack,step:'detail'};detail(id,true);}
 function leave(){const previous=integration;integration=null;previous?.onBack();}
 function back(){if(!integration||$('modalScrim').hidden)return false;if(integration.step==='review')detail(integration.id,true);else leave();return true;}
 function status(){const current=provider,m=page('requests:status:'+provider,()=>{provider=current;status();},tr("Mijn aanvragen"),names[provider]);busy(m,'requests',{},r=>{for(const item of r.items||[])m.append(el('p','',item.title+' · '+ThuisText.requestStatus(item.status)));if(!r.items?.length)m.append(el('p','',tr("Je hebt nog geen aanvragen. Zoek een film of serie om te beginnen.")));m.append(modalButton(tr("Zoeken"),'search'));focusModal('close');});m.append(modalButton(tr("Terug"),'close'));focusModal();}
 function handle(action,node){if(action==='requestsSettings'){settings();return true;}if(['home','apps','settings','search','library','close','discoverySettings'].includes(action))integration=null;if(!action.startsWith('requests:'))return false;const d=node?.dataset||{};if(d.provider)provider=d.provider;
  switch(action){
   case'requests:connectForm':connectForm();break;
   case'requests:loginMode':{const api=$('requestApi'),account=$('requestAccount');api.hidden=!api.hidden;account.hidden=!api.hidden;node.querySelector('span').textContent=api.hidden?tr("Inloggen met een API-sleutel"):tr("Inloggen met een account");node.setAttribute('aria-expanded',String(!api.hidden));for(const id of ['apiKey','password'])$('request-'+id).value='';(api.hidden?$('request-user'):$('request-apiKey')).focus();break;}
   case'requests:connect':{const data={},api=!$('requestApi').hidden;for(const key of ['server','user','password','apiKey']){const i=$('request-'+key);data[key]=key==='server'||(api?key==='apiKey':key!=='apiKey')?i.value:'';if(['password','apiKey'].includes(key))i.value='';}if(!data.server.trim()||!(api?data.apiKey:data.user&&data.password)){toast(tr("Vul het serveradres en je {0} in.", api?tr('API-sleutel'):'accountgegevens'));break;}busy($('modal'),'connect',data,manage);break;}
   case'requests:open':manage();break;case'requests:return':leave();break;case'requests:reviewBack':if(integration)detail(integration.id,true);else manage();break;
   case'requests:detail':detail(d.id);break;
   case'requests:prepare':{const season=Number($('request-season')?.value||0);busy($('modal'),'prepare',{id:d.id,season},data=>{if(integration)integration.step='review';const m=modal(tr("Deze aanvraag versturen?"),data.title+' · '+ThuisText.scope(data.scope));m.append(el('p','setup-note',tr("Je server bepaalt of goedkeuring nodig is. Versturen kan een download starten als automatische goedkeuring is ingeschakeld.")),modalButton(tr("Annuleren"),integration?'requests:reviewBack':'requests:open'));const b=modalButton(tr("Aanvraag versturen"),'requests:submit');b.dataset.ticket=data.ticket;m.append(b);focusModal();});break;}
   case'requests:submit':busy($('modal'),'submit',{ticket:d.ticket},r=>{if(integration)leave();else manage();toast(r.message);});break;
   case'requests:status':status();break;
   case'requests:disconnect':{const current=provider,m=page('requests:disconnect:'+provider,()=>{provider=current;handle('requests:disconnect');},tr("Ontkoppelen: {0}?", names[provider]),tr("Alleen de opgeslagen koppeling in Thuis wordt verwijderd."));m.append(modalButton(tr("Annuleren"),'close'),modalButton(tr("Ontkoppelen"),'requests:disconnectConfirmed'));focusModal('close');break;}
   case'requests:disconnectConfirmed':busy($('modal'),'disconnect',{},()=>settings());break;
  }return true;
 }
 return{handle,receive,settings,openTitle,back};
}};
