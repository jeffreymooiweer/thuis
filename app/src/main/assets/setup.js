/* UI copy is translated at its source; provider data and protocol values are unchanged. */
var tr = (key,...values) => globalThis.ThuisI18n ? globalThis.ThuisI18n.t(key,...values) : key.replace(/\{(\d+)\}/g,(_,i)=>String(values[+i]??""));
(function(root){
'use strict';
root.ThuisSetup={create(ctx){
  const {state,native,el,modal,setting,modalButton,focusModal,request,toast,choice}=ctx;
  const page=(action,title,copy,data={})=>ctx.sheetPage(action+JSON.stringify(data),()=>handle(action,{dataset:data}),title,copy);
  const M=root.ThuisConfig;
  let config=M.migrate({},false),loaded=false,wizardActive=false,offered=false,offerTimer=0,requestedRecommendations=null;
  const sources={};
  const providerName=id=>M.names[id]||id;
  const layout=()=>config.home;
  const wizardSteps=[0,1,2,3,4,5,6];
  const stepNames=()=>[tr('Welkom bij Thuis'),tr('Je mediadiensten'),tr('Live television'),tr('Find and request'),tr('Your apps'),tr('Je startscherm'),tr('Klaar om te kijken')];
  const wizardVisible=()=>wizardActive&&document.getElementById('modal')?.classList.contains('setup-modal')&&!document.getElementById('modalScrim').hidden;
  function actions(m,buttons){const a=el('div','modal-actions');a.append(...buttons);m.append(a);}
  function toggle(label,description,on,action,data={}){const b=setting(label,description,!!on,action);Object.assign(b.dataset,data);return b;}
  function storePreviewConfig(){try{localStorage.setItem('thuis-config-v2',JSON.stringify(config));localStorage.removeItem('thuis-config-v1');}catch(e){toast(tr("De instellingen konden niet worden opgeslagen."));}}
  function save(){config=M.normalize(config);request('saveConfig',config);if(!native)storePreviewConfig();sync();}
  function sync(){const p=layout();state.order=p.apps;state.mode=p.slider.mode;state.rotate=p.slider.rotate;state.config=config;state.sources=sources;ctx.renderAll();const recommendationKey=JSON.stringify(p.recommendations);if(native&&recommendationKey!==requestedRecommendations){requestedRecommendations=recommendationKey;request('recommendations',{packages:p.recommendations});}renderRecommendations();}
  function offerWizard(delay=1350){
    clearTimeout(offerTimer);
    if(!loaded||offered||wizardActive||!['new','inProgress'].includes(config.wizard.status))return;
    offerTimer=setTimeout(()=>{
      // A slow intro, system permission prompt or background launch must not consume first run.
      if(document.hidden||state.modal||state.view!=='home'||document.getElementById('startup')?.hidden===false){offerWizard(500);return;}
      offered=true;startWizard(false);
    },delay);
  }
  document.addEventListener('visibilitychange',()=>{if(!document.hidden)offerWizard(200);});
  function load(value){config=M.normalize(value);loaded=true;sync();offerWizard();}
  function persistLayout(values){Object.assign(layout(),values);save();}
  function source(id,value){sources[id]={...sources[id],...value};ctx.renderAll();if(state.modal===tr("Diensten en bibliotheken"))services();else if(wizardVisible())refreshWizard();}
  function aggregate(){return M.media(config,sources,root.ThuisCore.chooseHero);}
  function startWizard(reset=true){clearTimeout(offerTimer);offered=true;wizardActive=true;if(reset)config.wizard.step=0;config.wizard.status='inProgress';save();wizard();}
  function listFor(m){const list=el('div','settings-list');m.append(list);return list;}
  function refreshWizard(){if(wizardVisible())ctx.preserveFocus(()=>wizard(false));}
  function wizard(focus=true){
    wizardActive=true;const step=config.wizard.step,index=wizardSteps.indexOf(step),titles=stepNames();
    const descriptions=[
      tr('A home screen that fits you. Connect what you use and skip the rest.'),
      tr('Bring your own films and series together. Your subscriptions stay with their providers.'),
      tr('Choose how you receive television. Your guide, Now and Today use this source.'),
      tr('Search films, series, actors and directors. Request missing titles from your own server.'),
      tr('Keep favourite apps close. Discover more TV apps in the built-in store.'),
      tr('Choose your rows, their order and whether previews play automatically.'),
      tr('You are ready to explore. Every choice stays available in Settings.')
    ];
    const m=page('wizardResume',titles[step],'' );m.classList.add('setup-modal');m.dataset.wizardStep=String(step);
    const rail=el('aside','wizard-rail'),brand=el('div','wizard-brand');brand.append(el('span','',tr('Thuis').toLocaleLowerCase(ThuisI18n.locale)),el('i','','.'));rail.append(brand,el('p','wizard-tagline',tr('Your TV. Your choices.')));
    const progress=el('ol','wizard-steps');progress.setAttribute('aria-label',tr('Voortgang'));
    for(let i=0;i<titles.length;i++){const item=el('li',i===step?'current':i<step?'visited':'');if(i===step)item.setAttribute('aria-current','step');item.append(el('span','wizard-step-number',String(i+1)),el('span','',titles[i]));progress.append(item);}rail.append(progress,el('p','wizard-rail-note',tr('No account required for Thuis.')));
    const body=el('div','wizard-body'),header=el('header','wizard-heading'),title=m.querySelector('h2');header.append(el('div','wizard-kicker',tr('Step {0} of {1}',index+1,titles.length)),title,el('p','',descriptions[step]));body.append(header);
    const list=el('div','wizard-options');body.append(list);
    const note=text=>body.append(el('p','wizard-note',text));
    const add=(label,copy,action,data={},value='›')=>{const row=setting(label,copy,value,action);Object.assign(row.dataset,data);list.append(row);return row;};
    if(step===0){
      add(tr('Taal / Language'),tr('Taal van de app en de intro'),'languageSettings',{},ThuisI18n.metadata().name);
      const welcome=el('div','wizard-welcome');welcome.append(el('div','wizard-tv',''),el('h3','',tr('Everything starts here.')),el('p','',tr('Your apps, your library and television in one place. Choose only the connections you want.')));const screen=welcome.firstChild;screen.setAttribute('aria-hidden','true');screen.append(el('i','wizard-tv-hero'),el('i','wizard-tv-row'),el('i','wizard-tv-row short'));body.append(welcome);
      note(tr('Setup does not replace your launcher or switch off TV services. You choose that separately in the desktop app.'));
    }
    if(step===1){serviceRows(list);note(tr('No media server? Skip this step. Netflix, YouTube and other installed apps work independently.'));}
    if(step===2){
      add(tr('IPTV account or playlist'),tr('Xtream login or an M3U link from your provider'),'wizardIptv');
      add(tr('Antenna, cable or satellite'),tr('Use the tuner built into your TV, including digital TV through a coax cable.'),'wizardTuner');
      add(tr('Network tuner'),tr('Connect HDHomeRun or TVHeadend on your home network.'),'wizardNetwork');
      add(tr('Recording settings'),tr('Choose storage and check how many streams your subscription allows.'),'tvhome:recordSettings');
      const active=ctx.browse()?.liveManager.options().filter(s=>ctx.browse().liveManager.own(s.id)&&!s.needsPermission)||[];
      note(active.length?tr('Available sources: {0}',active.map(s=>s.name).join(', ')):tr('You can add a source later. Programme information depends on what your provider or TV shares.'));
    }
    if(step===3){
      add(tr('Films en series aanvragen'),tr('Connect Overseerr or Ombi. A request is only sent after your confirmation.'),'requestsSettings');
      add(tr('Zoeken buiten je bibliotheken'),tr('Use a connected request service or your own TMDB account for wider search.'),'discoverySettings');
      const flow=el('div','wizard-flow');for(const label of [tr('Search a title'),tr('Read about it'),tr('Review your request')])flow.append(el('span','',label));body.append(flow);
      note(tr('These connections are optional. Your existing libraries remain searchable without them.'));
    }
    if(step===4){
      add(tr('Explore the app store'),tr('Browse APKMirror, search TV apps and review a download before installing.'),'wizardStore');
      add(tr('Apps op Start'),tr('Choose the app icons you want on your home screen.'),'visibleApps');
      note(tr('The store checks available versions for your TV. Android asks for installation permission when it is needed.'));
    }
    if(step===5){
      add(tr('Manage Home rows'),tr('Turn rows on or off. Select ⋮ to move a row.'),'homeRowsSettings');
      add(tr('Uitgelicht aanpassen'),tr('Choose artwork, recaps, trailers and preview sound.'),'heroSettings');
      add(tr('Beweging en geluid'),tr('Set animation, intro sound and options for a slower TV.'),'displaySettings');
      add(tr('Schermbeveiliging'),tr('Use your existing screensaver or choose photos for Thuis.'),'screensaverSettings');
      note(tr('Continue watching and recently added appear with a media library. Now and Today appear with an available TV source.'));
    }
    if(step===6){
      const linked=M.providers.filter(id=>sources[id]?.status==='connected'),summary=el('div','wizard-summary');summary.append(el('strong','',linked.length?tr('Libraries connected: {0}',linked.map(providerName).join(', ')):tr('Start with your installed apps.')),el('p','',tr('Add more services whenever you want. You do not need to complete every step.')));body.append(summary);
      add(tr('Make Thuis your start screen'),tr('Use the desktop app to choose the default launcher, replace the original and manage cleanup.'),'wizardDesktop');
      const tips=el('div','wizard-remote');for(const [key,copy]of [['←',tr('Menu from the first tile')],['OK',tr('Open or select')],[tr('Terug'),tr('One step back')]]){const tip=el('div');tip.append(el('b','',key),el('span','',copy));tips.append(tip);}body.append(tips);
    }
    const footer=el('footer','wizard-footer'),navigation=el('div','wizard-navigation');
    if(index)navigation.append(modalButton(tr('Vorige'),'wizardPrev'));
    navigation.append(modalButton(step===6?tr('Naar mijn startscherm'):tr('Continue'),'wizardNext',true));
    const later=modalButton(tr('Finish setup later'),'wizardLater');later.classList.add('wizard-later');footer.append(later,navigation);
    m.replaceChildren(rail,body,footer);if(focus)focusModal('wizardNext');
  }
  function wizardIptv(){const m=page('wizardIptv',tr('IPTV account or playlist'),tr('Choose the details supplied by your provider.'));for(const [type,label,copy]of [['xtream',tr('IPTV-account'),tr('Inloggen met het adres, de gebruikersnaam en het wachtwoord van je aanbieder')],['iptv',tr('M3U-afspeellijst'),tr('Een link naar je zenderlijst, eventueel met een aparte programmagids')]]){const b=setting(label,copy,'›','live:addForm');b.dataset.type=type;m.append(b);}m.append(modalButton(tr('Terug'),'close'));focusModal();}
  function returnFromLive(type){if(!wizardActive||config.wizard.step!==2)return false;if(type==='builtin')wizardTuner();else if(['xtream','iptv'].includes(type))wizardIptv();else if(['hdhomerun','tvheadend'].includes(type))wizardNetwork();else wizard();return true;}
  function wizardTuner(){const m=page('wizardTuner',tr('Antenna, cable or satellite'),tr('Choose the input you use in the TV’s own channel list.'));
    const tuners=ctx.browse()?.liveManager.sources.filter(s=>s.type==='builtin')||[];const list=listFor(m);
    for(const tuner of tuners){const b=setting(tuner.name,tuner.needsPermission?tr('Allow access to the TV channel list when asked.'):tr('Check channels and guide availability.'),'›','live:source');b.dataset.id=tuner.id;list.append(b);}
    if(!tuners.length)m.append(el('p','setup-note',tr('No shared TV tuner was found. You can still use the manufacturer’s TV app.')));
    m.append(el('p','setup-note',tr('Some TVs share live channels but restrict programme information or recording. Thuis shows the options your TV makes available.')),modalButton(tr('Terug'),'close'));focusModal();
  }
  function wizardNetwork(){const m=page('wizardNetwork',tr('Network tuner'),tr('Use a tuner or TV server already set up on your network.'));for(const [type,label]of [['hdhomerun','HDHomeRun'],['tvheadend','TVHeadend']]){const b=setting(label,tr('Enter the server address'),'›','live:addForm');b.dataset.type=type;m.append(b);}m.append(modalButton(tr('Terug'),'close'));focusModal();}
  function wizardDesktop(){const m=page('wizardDesktop',tr('Make Thuis your start screen'),tr('Continue on your computer with Thuis Desktop.'));const list=el('ol','wizard-desktop-steps');for(const text of [tr('Connect the desktop app to this TV.'),tr('Choose Thuis as the start screen and review whether to disable the original launcher.'),tr('Use a cleanup preset or choose apps manually. Review the changes before applying them.')])list.append(el('li','',text));m.append(list,el('p','setup-note',tr('Availability depends on the TV’s permissions. Recovery of the original launcher is available in the desktop app.')),modalButton(tr('Terug'),'close'));focusModal();}
  function returnFromStore(){if(!wizardActive)return false;ctx.showHome();wizard();return true;}
  function wizardExtras(){const m=page('wizardExtras',tr("Extra voorkeuren"),tr("Je kunt deze opties nu aanpassen of later via Instellingen."));listFor(m).append(setting(tr("Beweging en geluid"),tr("Animaties, opstartgeluid en geheugenbesparing"),'›','displaySettings'),setting(tr("Privacyfilter"),tr("Optioneel filter op deze tv"),'›','privacyFilter'),setting(tr("Opruimen via de computer"),tr("Voorkeuren en functies om te behouden"),'›','debloatPreferences'));actions(m,[modalButton(tr("Terug"),'close')]);focusModal();}
  function serviceRows(list){for(const id of M.providers){const s=sources[id];list.append(setting(providerName(id),s?.name||tr("Je eigen mediabibliotheek"),s?.status==='connected'?tr("Gekoppeld"):s?.status==='error'?tr("Bekijken"):tr("Koppelen"),'service',{provider:id}));list.lastChild.dataset.provider=id;}}
  function recommendationsUpdate(data){state.recommendations=data;renderRecommendations();if(state.modal===tr("App-aanbevelingen"))appRecommendations();}
  function renderRecommendations(){ctx.preserveFocus(()=>{const root=document.getElementById('recommendationRows');root.replaceChildren();for(const pkg of layout().recommendations){const items=(state.recommendations?.rows||[]).filter(x=>x.package===pkg);if(!items.length)continue;const section=el('section','shelf'),heading=el('div','section-heading');section.dataset.homeRow='app:'+pkg;heading.append(el('h2','',state.apps.find(x=>x.package===pkg)?.name||pkg));section.append(heading);const row=el('div','media-row');row.dataset.zone='suggestions-'+pkg;for(const item of items){const b=el('button','media-card focusable');b.dataset.action='openRecommendation';b.dataset.id=item.id;const poster=el('div','poster');if(item.art){const image=el('img');image.src=item.art;image.alt='';image.loading='lazy';poster.append(image);}const copy=el('div','card-copy');copy.append(el('div','card-title',item.title));b.append(poster,copy);b.setAttribute('aria-label',item.title);row.append(b);}section.append(row);root.append(section);}ctx.homeLayout()?.apply();});}
  function appRecommendations(){const m=page("appRecommendations",tr("App-aanbevelingen"),tr("Deze rijen zijn optioneel en staan los van de slider met je eigen bibliotheken."));const list=listFor(m),available=state.recommendations?.available||[];for(const pkg of available){const name=state.apps.find(a=>a.package===pkg)?.name||pkg;list.append(toggle(name,tr("Aanbevelingen die deze app deelt met Android TV"),layout().recommendations.includes(pkg),'toggleRecommendation',{package:pkg}));}if(!available.length)m.append(el('p','setup-note',state.recommendations?.message||tr("De beschikbaarheid wordt op je tv gecontroleerd. Niet elke app of tv deelt deze gegevens.")));actions(m,[modalButton(tr("Gereed"),'close',true)]);focusModal();}
  function dreamUpdate(value){state.dream=value;if(state.modal===tr("Schermbeveiliging"))screensaver();else if(state.modal===tr("Afbeeldingen in Thuis"))dreamOptions();else if(state.modal===tr("Eigen foto’s"))dreamPhotos();}
  function screensaver(){const d=state.dream||{},m=page('screensaverSettings',tr("Schermbeveiliging"),tr("Kies wat je tv laat zien wanneer je even niet kijkt."));const list=listFor(m);
    list.append(setting(tr("Schermbeveiliging kiezen"),tr("Open de tv-instellingen. Kies daar ook Google Foto’s als je tv dit aanbiedt."),d.selected==='thuis'?tr('Thuis'):d.selected==='system'?tr("Bestaande optie"):'›','systemScreensaver'),setting(tr("Foto’s en afbeeldingen in Thuis"),tr("Alleen voor de schermbeveiliging van Thuis"),'›','dreamOptions'));
    m.append(el('p','setup-note',tr("De tv bepaalt wanneer de schermbeveiliging start.")));actions(m,[modalButton(tr("Gereed"),'close',true)]);focusModal();}
  function dreamOptions(){const d=state.dream||{},m=page('dreamOptions',tr("Afbeeldingen in Thuis"),tr("Deze voorkeuren gelden wanneer je Thuis kiest als schermbeveiliging."));const list=listFor(m);
    for(const id of M.providers.filter(id=>sources[id]?.status==='connected'))list.append(toggle(providerName(id),tr("Gebruik afbeeldingen uit deze bibliotheek"),(d.sources||[]).includes(id),'dreamSource',{provider:id}));
    list.append(setting(tr("Eigen foto’s"),tr("{0} foto’s op deze tv", d.photos?.length||0),'›','dreamPhotos'),choice('dreamSeconds',tr("Wisselen na"),[['20',tr("20 seconden")],['30',tr("30 seconden")],['60',tr("1 minuut")],['120',tr("2 minuten")]],String(d.seconds||30),v=>request('saveDream',{seconds:Number(v)})),toggle(tr("Klok"),tr("Gedimd en regelmatig verplaatst"),d.clock!==false,'dreamClock'));
    actions(m,[modalButton(tr("Gereed"),'close',true)]);focusModal();}
  function dreamPhotos(){const m=page("dreamPhotos",tr("Eigen foto’s"),tr("Kies foto’s op de tv of voeg ze toe via de desktopapp. Lokale bestanden worden versleuteld opgeslagen."));const list=listFor(m);for(const [i,photo] of (state.dream?.photos||[]).entries()){const b=setting(tr("Foto {0}", i+1),tr("Van deze tv verwijderen"),tr("Verwijderen"),'removePhoto');b.dataset.id=photo.id;list.append(b);}actions(m,[modalButton(tr("Foto’s toevoegen"),'addPhotos',true),modalButton(tr("Terug"),'screensaverSettings')]);focusModal();}
  function filterUpdate(value){const previous=state.filter||{};state.filter=value;if(state.modal===tr("Privacyfilter")){if(previous.status!==value.status||previous.mode!==value.mode||previous.logging!==value.logging)privacyFilter();else{const counter=document.getElementById('filterCounter');if(counter)counter.textContent=tr("{0} DNS-vragen · {1} geblokkeerd", value.queries||0, value.blocked||0);}}}
  function privacyFilter(){const f=state.filter||{status:'off',mode:'basic'},m=page("privacyFilter",tr("Privacyfilter"),tr("Experimenteel DNS-filter voor deze tv. Gebruikt de VPN-functie van Android en staat standaard uit."));const list=listFor(m);list.append(toggle(tr("Privacyfilter"),f.status==='active'?tr("Actief"):f.status==='paused'?tr("Vijf minuten gepauzeerd"):tr("Uitgeschakeld"),f.status==='active'||f.status==='paused','filterToggle'));if(f.message)m.append(el('p','setup-note',f.message));list.append(setting(tr("Filterstand"),f.mode==='extended'?tr("Ook geselecteerde domeinen voor diagnostiek en analyse"):tr("Bekende reclamedomeinen"),f.mode==='extended'?tr("Uitgebreid"):tr("Basis"),'filterMode'));list.append(setting(tr("Eigen domeinen"),tr("Geblokkeerde domeinen en uitzonderingen; toegestane domeinen gaan voor"),'›','filterDomains'));list.append(toggle(tr("Tijdelijke diagnostiek"),tr("Bewaar domeinnamen maximaal 10 minuten lokaal"),f.logging,'filterLog'));const counter=el('p','setup-note',tr("{0} DNS-vragen · {1} geblokkeerd", f.queries||0, f.blocked||0));counter.id='filterCounter';m.append(counter);m.append(el('p','setup-note',tr("Werkt naast streamingapps. Versleutelde DNS in apps en directe IP-adressen kunnen het filter omzeilen. Een bestaande VPN of actieve privé-DNS blijft behouden.")));if(f.logging&&f.log?.length){const logs=el('div','filter-log');for(const entry of f.log.slice(-8))logs.append(el('div','setup-note',entry.domain+(entry.blocked?tr(" · geblokkeerd"):'')));m.append(logs);}actions(m,[...(f.status==='active'?[modalButton(tr("5 minuten pauzeren"),'pauseFilter')]:[]),modalButton(tr("Gereed"),'close')]);focusModal();}
  function filterDomains(){const m=page("filterDomains",tr("Eigen domeinen"),tr("Voer domeinnamen in, gescheiden door spaties. Laat https:// en paden weg."));for(const [key,label] of [['block',tr("Blokkeren")],['allow',tr("Altijd toestaan")]]){m.append(el('p','',label));const input=el('input','search-input focusable');input.id='filter-'+key;input.value=(state.filter?.[key]||'').replace(/\n/g,' ');input.setAttribute('aria-label',label);input.maxLength=12000;m.append(input);}actions(m,[modalButton(tr("Opslaan"),'saveFilterDomains',true),modalButton(tr("Terug"),'privacyFilter')]);focusModal();}
  function services(){const m=page('services',tr("Diensten en bibliotheken"),tr("Koppel alleen de diensten die je gebruikt."));const list=listFor(m);list.append(el('h3','settings-section',tr("Je films en series")));serviceRows(list);
    list.append(el('h3','settings-section',tr("Meer kijken")),setting(tr("Live tv"),tr("IPTV, tv-ontvangers en zenderinstellingen"),'›','liveSettings'),setting(tr("Films en series aanvragen"),tr("Overseerr of Ombi koppelen en aanvragen volgen"),'›','requestsSettings'),setting(tr("Zoeken buiten je bibliotheken"),tr("Vind ook films, series, acteurs en regisseurs die je nog niet hebt"),'›','discoverySettings'));
    actions(m,[modalButton(tr("Gereed"),'close',true)]);focusModal();}
  function homeRows(list,wizard=false){const p=layout();list.append(toggle(tr("Uitgelichte titels"),tr("Uitgelichte films en series bovenaan Start"),p.slider.enabled,'heroEnabled'));if(p.slider.enabled)list.append(setting(tr("Uitgelicht aanpassen"),tr("Diensten, inhoud en videovoorbeelden"),'›','heroSettings'));
    list.append(setting(tr("Manage Home rows"),tr("Choose rows and change their order"),'›','homeRowsSettings'));
    if(!wizard)list.append(el('h3','settings-section',tr("Je apps")),setting(tr("Apps op Start"),tr("Kies welke apps in de rij staan"),'›','visibleApps'),setting(tr("Apps verplaatsen"),tr("Zet je favoriete apps vooraan"),'›','arrange'));
  }
  function heroSettings(){const p=layout(),m=page('heroSettings',tr("Uitgelicht op Start"),tr("Kies de inhoud en het gedrag van het uitgelichte gedeelte."));const list=listFor(m),connected=M.providers.filter(id=>sources[id]?.status==='connected'||sources[id]?.libraries?.length);
    list.append(toggle(tr("Uitgelichte titels"),tr("Uitgelichte films en series bovenaan Start"),p.slider.enabled,'heroEnabled'));
    if(!connected.length)list.append(setting(tr("Mediadienst koppelen"),tr("Koppel Plex, Emby of Jellyfin om eigen titels te zien"),'›','services'));
    else{list.append(el('h3','settings-section',tr("Diensten in de slider")));for(const id of connected)list.append(toggle(providerName(id),'',p.slider.sources.includes(id),'heroSource',{provider:id}));if(p.slider.sources.length>1)list.append(setting(tr("Volgorde van diensten"),p.slider.sources.map(providerName).join(' · '),'›','sourceOrder'));if(!p.slider.sources.length)m.append(el('p','setup-note',tr("Kies hierboven een dienst om de slider te vullen.")));}
    list.append(choice('heroMode',tr("Inhoud"),[['mix',tr("Recent toegevoegd en Verder kijken")],['recent',tr("Recent toegevoegd")],['continue',tr("Verder kijken")]],p.slider.mode,v=>{layout().slider.mode=v;save();}),toggle(tr("Automatisch wisselen"),tr("Wissel tussen titels wanneer je niets bedient"),p.slider.rotate,'heroRotate'));
    const d=state.display||{},limited=d.memorySaving||d.lowRam,previews=toggle(tr("Videovoorbeelden"),limited?tr("Uitgeschakeld door geheugenbesparing"):tr("Terugblikken bij Verder kijken en trailers bij nieuwe titels"),!limited&&d.previews!==false,'previews');previews.disabled=!!limited;
    const sound=toggle(tr("Geluid bij videovoorbeelden"),tr("Geluid afspelen bij terugblikken en trailers"),!limited&&d.previews!==false&&d.previewSound!==false,'previewSound');sound.disabled=!!limited||d.previews===false;list.append(el('h3','settings-section',tr("Terugblikken en trailers")),previews,sound);
    actions(m,[modalButton(tr("Gereed"),'close',true)]);focusModal();}
  function displayUpdate(action){if(state.modal===tr("Uitgelicht op Start")){heroSettings();focusChoice(action,'action',action);}}
  function sourceOrder(){const m=page("sourceOrder",tr("Volgorde van diensten"),tr("Elke gekozen dienst komt om de beurt in de slider."));const list=listFor(m);for(const [i,provider] of layout().slider.sources.entries()){const row=el('div','setting');row.append(el('span','',providerName(provider)));for(const [delta,mark] of [[-1,'↑'],[1,'↓']]){const button=modalButton(mark,'moveSource');button.dataset.index=i;button.dataset.delta=delta;button.disabled=i+delta<0||i+delta>=layout().slider.sources.length;button.setAttribute('aria-label',providerName(provider)+(delta<0?tr(" omhoog"):tr(" omlaag")));row.append(button);}list.append(row);}actions(m,[modalButton(tr("Gereed"),'close',true)]);focusModal();}
  function homeSettings(){const m=page('homeLayout',tr("Startscherm en apps"),tr("Kies wat je op Start wilt zien. Je wijzigingen worden meteen opgeslagen."));homeRows(listFor(m));actions(m,[modalButton(tr("Gereed"),'close',true)]);focusModal();}
  function languageSettings(){const I=ThuisI18n,m=page('languageSettings',tr('Kies je taal'),tr('Je taal wordt meteen toegepast. Je instellingen blijven bewaard.'));m.classList.add('language-settings');const list=listFor(m);for(const [code,label] of [['auto',tr('Systeemtaal volgen')+' · '+I.languages.find(l=>l.code===I.resolve(I.systemLanguages)).name],...I.languages.map(l=>[l.code,l.name])]){const b=setting(label,'',I.preference===code?'✓':'','selectLanguage');b.dataset.locale=code;b.setAttribute('role','radio');b.setAttribute('aria-checked',String(I.preference===code));b.querySelector('span')?.setAttribute('dir','auto');list.append(b);}list.setAttribute('role','radiogroup');list.setAttribute('aria-label',tr('Taal'));actions(m,[modalButton(tr('Terug'),'close')]);focusModal();const selected=list.querySelector('[aria-checked="true"]');if(selected){selected.focus({preventScroll:true});selected.scrollIntoView({block:'nearest'});}}
  function settings(){const m=page('settings',tr("Instellingen"),tr("Maak Thuis passend voor jou."));m.classList.add('settings-root');const list=listFor(m);for(const [action,title,description] of M.settingsMenu){const value=action==='languageSettings'?ThuisI18n.metadata().name:'›';list.append(setting(tr(title),tr(description),value,action));}actions(m,[modalButton(tr("Sluiten"),'close',true)]);focusModal();}
  function advanced(){const m=page('advancedSettings',tr("Geavanceerd"),tr("Extra mogelijkheden. Voor dagelijks gebruik hoef je hier niets aan te passen."));const list=listFor(m);
    for(const row of [[tr("Home-knop"),tr("Laat de Home-knop Thuis openen"),'›','homeBridge'],[tr("Opruimen via de computer"),tr("Voorkeuren voor de desktopapp"),'›','debloatPreferences'],[tr("Privacyfilter"),tr("Optioneel filter voor reclamedomeinen"),'›','privacyFilter'],[tr("Oorspronkelijk startscherm"),tr("Terugschakelen naar het startscherm van de tv"),'›','stockHome']])list.append(setting(...row));actions(m,[modalButton(tr("Terug"),'close')]);focusModal();}
  function help(expandUpdates=false){const m=page('helpSettings',tr("Hulp en uitleg"),tr("De belangrijkste bediening op een rij."));const list=listFor(m);
    const tips=el('div','help-tips');for(const [key,copy]of [['←',tr("Open het menu vanaf de linkerkant van een rij.")],['OK',tr("Open een app of bekijk een titel.")],[tr("Terug"),tr("Ga één stap terug, met behoud van je selectie.")],[tr("OK vasthouden"),tr("Verplaats een app met links en rechts. Druk OK om te bewaren.")]]){const row=el('p');row.append(el('strong','',key),el('span','',copy));tips.append(row);}m.append(tips);
    if(native){
      const toggle=setting(tr("Launcher updates"),tr("Check for a newer version on GitHub."),'+','launcherUpdates');
      toggle.id='launcherUpdateToggle';
      toggle.setAttribute('aria-controls','launcherUpdateDetails');
      toggle.setAttribute('aria-expanded','false');
      const details=el('div','launcher-update-details');
      details.id='launcherUpdateDetails';details.hidden=true;
      const versions=el('p'),status=el('p'),buttons=el('div','launcher-update-actions');
      versions.id='launcherUpdateVersions';status.id='launcherUpdateStatus';status.setAttribute('role','status');
      const check=modalButton(tr("Check now"),'checkLauncherUpdate'),install=modalButton(tr("Install update"),'installLauncherUpdate',true);
      check.id='launcherUpdateCheck';install.id='launcherUpdateInstall';install.hidden=true;
      const automatic=setting(tr("Check for updates automatically"),tr("Every 6 hours while the launcher is open."),true,'automaticLauncherUpdates');
      automatic.id='launcherAutomaticUpdates';automatic.hidden=true;
      const experimental=setting(tr("Experimental updates"),tr("Choose development or stable releases."),true,'experimentalLauncherUpdates');
      experimental.id='launcherExperimentalUpdates';experimental.hidden=true;
      buttons.append(install,check);details.append(versions,status,buttons,automatic,experimental);list.append(toggle,details);
      if(expandUpdates)toggleUpdates(true);
    }
    list.append(setting(tr("Installatiewizard"),tr('Connect services and personalise your home screen step by step'),'›','wizard'),setting(tr("Over Thuis"),tr("Versie, privacy en bronvermelding"),'›','about'));actions(m,[modalButton(tr("Terug"),'close')]);focusModal();}
  function toggleUpdates(open){
    const details=document.getElementById('launcherUpdateDetails'),toggle=document.getElementById('launcherUpdateToggle');
    if(!details||!toggle)return;
    if(open===undefined)open=details.hidden;
    if(open!==details.hidden)return;
    if(!open&&details.contains(document.activeElement))toggle.focus();
    details.hidden=!open;toggle.setAttribute('aria-expanded',String(open));
    toggle.querySelector('.setting-value').textContent=open?'−':'+';
    if(open){
      document.getElementById('launcherUpdateStatus').textContent='';
      document.getElementById('launcherUpdateInstall').hidden=true;
      document.getElementById('launcherUpdateCheck').setAttribute('aria-disabled','true');
      document.getElementById('launcherAutomaticUpdates').hidden=true;
      document.getElementById('launcherExperimentalUpdates').hidden=true;
    }
    request('launcherUpdates',{op:open?'open':'close'});
  }
  function collapseUpdates(){
    const details=document.getElementById('launcherUpdateDetails');
    if(!details||details.hidden)return false;
    toggleUpdates(false);
    document.getElementById('launcherUpdateToggle').focus();
    return true;
  }
  function updateState(data){
    const details=document.getElementById('launcherUpdateDetails');
    if(!details||details.hidden)return;
    const versions=[tr("Installed version: {0}",data.installed)];
    if(data.available)versions.push(tr("Available version: {0}",data.available));
    document.getElementById('launcherUpdateVersions').textContent=versions.join('\n');
    document.getElementById('launcherUpdateStatus').textContent=data.message;
    const automatic=document.getElementById('launcherAutomaticUpdates');
    automatic.setAttribute('aria-checked',String(data.automaticChecks));
    automatic.hidden=false;
    const experimental=document.getElementById('launcherExperimentalUpdates');
    experimental.setAttribute('aria-checked',String(data.experimentalUpdates));
    experimental.setAttribute('aria-disabled',String(data.installBusy));
    experimental.hidden=false;
    const install=document.getElementById('launcherUpdateInstall'),check=document.getElementById('launcherUpdateCheck');
    if(!data.available&&document.activeElement===install)check.focus();
    install.hidden=!data.available;
    for(const action of [install,check])action.setAttribute('aria-disabled',String(data.busy));
  }
  function appOptions(){const m=page('appOptions',tr("Apps aanpassen"),tr("Alle geïnstalleerde tv-apps blijven in het appoverzicht beschikbaar."));listFor(m).append(setting(tr("Apps op Start"),tr("Kies welke apps in de rij op Start staan"),'›','visibleApps'),setting(tr("Apps verplaatsen"),tr("Zet je favoriete apps vooraan"),'›','arrange'));actions(m,[modalButton(tr("Gereed"),'close')]);focusModal();}
  function preserveSettings(){const m=page('preserveSettings',tr("Functies behouden"),tr("Deze keuzes beschermen functies wanneer je de tv opruimt via de desktopapp."));const list=listFor(m);for(const [id,name,copy]of [['cast',tr("Casten"),tr("Video en muziek vanaf je telefoon")],['google',tr("Google-diensten"),tr("Play Store en Google-functies")],['voice',tr("Spraakbediening"),tr("De microfoonknop op je afstandsbediening")],['liveTV',tr("Tv-zenders"),tr("Tv-ontvanger, gids en ingangen")]])list.append(toggle(name,copy,config.preserve.includes(id),'preserve',{id}));list.append(setting(tr("Apps behouden"),tr("Apps die beschermd blijven bij het opruimen"),'›','protectedApps'));actions(m,[modalButton(tr("Terug"),'close')]);focusModal();}
  function appsList(protect){const m=page(protect?"protectedApps":"visibleApps",protect?tr("Apps behouden"):tr("Apps op Start"),protect?tr("Deze apps blijven beschermd bij het opruimen."):tr("Uitgeschakelde apps blijven bereikbaar via Apps in het menu."));const list=listFor(m);for(const app of root.ThuisCore.orderApps(state.apps,layout().apps)){const selected=protect?config.protectedApps.includes(app.package):!layout().hiddenApps.includes(app.package);list.append(toggle(app.name,'',selected,protect?'protectApp':'visibleApp',{package:app.package}));}actions(m,[modalButton(tr("Gereed"),'close',true)]);focusModal();}
  function presetLabel(){return ({light:tr("Licht"),balanced:tr("Gebalanceerd"),advanced:tr("Uitgebreid"),custom:tr("Aangepast")})[config.debloatPreset];}
  function debloat(){const m=page("debloatPreferences",tr("Opruimen via de computer"),tr("Kies een uitgangspunt. Bekijk en pas wijzigingen via ADB toe in de desktopapp."));const list=listFor(m);list.append(setting(tr("Functies en apps behouden"),tr("Bescherm wat je wilt blijven gebruiken"),'›','preserveSettings'));for(const [id,name,copy] of [['light',tr("Licht"),tr("Optionele promotie-apps")],['balanced',tr("Gebalanceerd"),tr("Ook bekende optionele diensten")],['advanced',tr("Uitgebreid"),tr("Meer onderdelen; bekijk per app welke functies vervallen")],['custom',tr("Aangepast"),tr("Begin met een lege selectie")]]){const b=setting(name,copy,config.debloatPreset===id?'✓':'','preset');b.dataset.id=id;list.append(b);}m.append(el('p','setup-note',tr("Alleen bekende onderdelen worden voorgesteld. Een pakketlijst bewijst niet dat firmware vrij is van spyware. Opslag en werkgeheugen worden gemeten, niet geschat op basis van het aantal apps.")));actions(m,[modalButton(tr("Gereed"),'close',true)]);focusModal();}
  function login(provider){if(provider==='plex'){ctx.connect();return;}const m=page("service",tr("Koppelen: {0}", providerName(provider)),tr("Vul het adres en account van je eigen mediaserver in."),{provider});const form=el('div','service-form');for(const [key,label,type,placeholder] of [['server',tr("Serveradres"),'url','https://media.example.com'],['user',tr("Gebruikersnaam"),'text',''],['password',tr("Wachtwoord"),'password','']]){const l=el('label','',label),input=el('input','search-input focusable');input.id='service-'+key;input.type=type;input.placeholder=placeholder;input.autocomplete='off';input.maxLength=key==='server'?500:160;l.append(input);form.append(l);}m.append(form);const b=modalButton(tr("Koppelen"),'serviceLogin',true);b.dataset.provider=provider;const buttons=[b,modalButton(tr("Terug"),'close')];if(provider==='jellyfin'){const quick=modalButton(tr("Snel koppelen"),'quickConnect');quick.dataset.provider=provider;buttons.unshift(quick);}actions(m,buttons);m.append(el('p','setup-note',tr("Je wachtwoord wordt alleen gebruikt om in te loggen. De sessiesleutel wordt versleuteld op de tv opgeslagen. Gebruik HTTPS; HTTP is alleen toegestaan voor een lokale server.")));focusModal();}
  function service(provider){if(provider==='plex'){ctx.connect();return;}const s=sources[provider];if(s?.status==='connected'){const m=page("service",providerName(provider),s.name||tr("Gekoppeld"),{provider});const list=listFor(m);list.append(setting(tr("Bibliotheken"),tr("Kies de collecties die Thuis gebruikt"),'›','libraries'));list.lastChild.dataset.provider=provider;const disc=modalButton(tr("Ontkoppelen"),'serviceDisconnect');disc.dataset.provider=provider;actions(m,[modalButton(tr("Gereed"),'close',true),disc]);focusModal();}else login(provider);}
  function libraries(provider){const m=page('libraries',tr("Bibliotheken · {0}", providerName(provider)),tr("Kies welke bibliotheken Thuis mag tonen."),{provider});const list=listFor(m),selected=layout().libraries[provider]||[],all=sources[provider]?.libraries||[];
    const every=setting(tr("Alle bibliotheken gebruiken"),tr("Ook nieuwe bibliotheken automatisch meenemen"),!selected.length?tr("Geselecteerd"):tr("Kiezen"),'allLibraries');every.dataset.provider=provider;every.setAttribute('role','radio');every.setAttribute('aria-checked',String(!selected.length));list.append(every);for(const lib of all)list.append(toggle(lib.name,'',!selected.length||selected.includes(lib.id),'libraryToggle',{provider,id:lib.id}));if(!all.length)m.append(el('p','setup-note',tr("Er zijn nog geen bibliotheken ontvangen van deze dienst.")));actions(m,[modalButton(tr("Gereed"),'close',true)]);focusModal();}
  function rerender(action){const focus=document.activeElement?.dataset; if(wizardActive&&wizardVisible())wizard();else if(state.modal===tr("Startscherm en apps"))homeSettings();else if(state.modal===tr("Uitgelicht op Start"))heroSettings();else if(state.modal===tr("Opruimen via de computer"))debloat();else if(state.modal===tr("Functies behouden"))preserveSettings();if(focus)setTimeout(()=>{const buttons=[...document.querySelectorAll('#modal [data-action]')];buttons.find(b=>b.dataset.action===action&&(!focus.id||b.dataset.id===focus.id)&&(!focus.provider||b.dataset.provider===focus.provider))?.focus({preventScroll:true});},0);}
  function focusChoice(action,key,value){setTimeout(()=>{[...document.querySelectorAll('#modal [data-action]')].find(b=>b.dataset.action===action&&b.dataset[key]===value)?.focus({preventScroll:true});},0);}
  function toggleValue(list,id){const index=list.indexOf(id);if(index<0)list.push(id);else list.splice(index,1);}
  function handle(name,node){
    const p=layout(),id=node?.dataset.id,provider=node?.dataset.provider;
    switch(name){
      case 'launcherUpdates':toggleUpdates();return true;
      case 'automaticLauncherUpdates':case 'experimentalLauncherUpdates':
        if(node.getAttribute('aria-disabled')!=='true')
          request('launcherUpdates',{op:name==='automaticLauncherUpdates'?'setAutomatic':'setExperimental',enabled:node.getAttribute('aria-checked')!=='true'});
        return true;
      case 'checkLauncherUpdate':case 'installLauncherUpdate':
        if(node.getAttribute('aria-disabled')!=='true')request('launcherUpdates',{op:name==='checkLauncherUpdate'?'check':'install'});
        return true;
      case 'languageSettings':languageSettings();return true;
      case 'selectLanguage':{ThuisI18n.select(node.dataset.locale).then(ok=>{if(!ok)toast(tr('De taal kon niet worden opgeslagen. Probeer het opnieuw.'));});return true;}
      case 'settings':settings();return true;case 'wizard':startWizard();return true;case 'wizardResume':wizard();return true;case 'wizardIptv':wizardIptv();return true;case 'wizardTuner':wizardTuner();return true;case 'wizardNetwork':wizardNetwork();return true;case 'wizardDesktop':wizardDesktop();return true;case 'wizardStore':ctx.openStore();return true;case 'wizardExtras':wizardExtras();return true;case 'advancedSettings':advanced();return true;case 'helpSettings':help(node?.dataset.updatesExpanded==='true');return true;case 'appOptions':appOptions();return true;case 'preserveSettings':preserveSettings();return true;case 'heroSettings':heroSettings();return true;case 'dreamOptions':dreamOptions();return true;
      case 'wizardPrev':config.wizard.step=wizardSteps[Math.max(0,wizardSteps.indexOf(config.wizard.step)-1)];save();wizard();return true;
      case 'wizardNext':if(config.wizard.step===6){config.wizard.status='done';wizardActive=false;save();ctx.closeModal(true);}else{config.wizard.step=wizardSteps[wizardSteps.indexOf(config.wizard.step)+1];save();wizard();}return true;
      case 'wizardLater':config.wizard.status='later';wizardActive=false;save();ctx.closeModal(true);return true;
      case 'preserve':toggleValue(config.preserve,id);save();rerender(name);return true;
      case 'appRecommendations':appRecommendations();request('recommendations',{packages:p.recommendations});return true;
      case 'toggleRecommendation':toggleValue(p.recommendations,node.dataset.package);save();appRecommendations();return true;
      case 'openRecommendation':request('openRecommendation',{id});return true;
      case 'privacyFilter':privacyFilter();request('filterInfo');return true;
      case 'filterToggle':if(['active','paused'].includes(state.filter?.status)){request('stopFilter');return true;}
      case 'startFilter':request('startFilter');if(!native)toast(tr("Android vraagt op de tv om toestemming."));return true;
      case 'stopFilter':request('stopFilter');return true;case 'pauseFilter':request('pauseFilter');return true;
      case 'filterMode':request('saveFilter',{mode:state.filter?.mode==='extended'?'basic':'extended'});return true;
      case 'filterDomains':filterDomains();return true;
      case 'saveFilterDomains':request('saveFilter',{block:document.getElementById('filter-block').value,allow:document.getElementById('filter-allow').value});privacyFilter();return true;
      case 'filterLog':request('saveFilter',{logging:!state.filter?.logging});return true;
      case 'services':services();return true;case 'service':service(provider);return true;
      case 'sourceOrder':sourceOrder();return true;case 'moveSource':{const i=Number(node.dataset.index),j=i+Number(node.dataset.delta),sources=p.slider.sources;if(j>=0&&j<sources.length)[sources[i],sources[j]]=[sources[j],sources[i]];save();sourceOrder();return true;}
      case 'homeLayout':homeSettings();return true;case 'heroEnabled':p.slider.enabled=!p.slider.enabled;break;
      case 'heroSource':toggleValue(p.slider.sources,provider);break;case 'heroMode':p.slider.mode=({mix:'recent',recent:'continue',continue:'mix'})[p.slider.mode];break;
      case 'heroRotate':p.slider.rotate=!p.slider.rotate;break;case 'rowContinue':p.rows.continue=!p.rows.continue;break;case 'rowRecent':p.rows.recent=!p.rows.recent;break;
      case 'protectedApps':appsList(true);return true;case 'visibleApps':appsList(false);return true;
      case 'protectApp':toggleValue(config.protectedApps,node.dataset.package);save();appsList(true);focusChoice('protectApp','package',node.dataset.package);return true;
      case 'visibleApp':toggleValue(p.hiddenApps,node.dataset.package);save();appsList(false);focusChoice('visibleApp','package',node.dataset.package);return true;
      case 'debloatPreferences':debloat();return true;case 'preset':config.debloatPreset=id;break;
      case 'screensaverSettings':screensaver();request('dreamInfo');return true;
      case 'dreamSource':{const sources=[...(state.dream?.sources||[])];toggleValue(sources,provider);request('saveDream',{sources});return true;}
      case 'dreamClock':request('saveDream',{clock:state.dream?.clock===false});return true;
      case 'dreamSeconds':request('saveDream',{seconds:({20:30,30:60,60:120,120:20})[state.dream?.seconds||30]});return true;
      case 'dreamPhotos':dreamPhotos();return true;
      case 'removePhoto':request('removePhoto',{id});return true;
      case 'addPhotos':case 'systemScreensaver':if(native)request(name);else toast(tr("Deze instelling wordt op de tv geopend."));return true;
      case 'serviceLogin':case 'quickConnect':{const server=document.getElementById('service-server').value.trim(),user=document.getElementById('service-user').value,password=document.getElementById('service-password').value;document.getElementById('service-password').value='';if(!native){toast(tr("Koppel diensten in de tv-app."));return true;}request(name,{provider,server,user,password});toast(tr("Verbinden met {0}…", providerName(provider)));return true;}
      case 'serviceDisconnect':{const m=page("serviceDisconnect",tr("Dienst ontkoppelen?"),tr("De koppeling met deze mediadienst wordt uit Thuis verwijderd. Je server blijft ongewijzigd."),{provider});const b=modalButton(tr("Ontkoppelen"),'confirmServiceDisconnect');b.dataset.provider=provider;actions(m,[modalButton(tr("Annuleren"),'close',true),b]);focusModal();return true;}
      case 'confirmServiceDisconnect':request('serviceDisconnect',{provider});delete sources[provider];services();ctx.renderAll();return true;
      case 'libraries':libraries(provider);return true;case 'allLibraries':p.libraries[provider]=[];save();libraries(provider);return true;case 'libraryToggle':{const all=(sources[provider]?.libraries||[]).map(x=>x.id),selected=p.libraries[provider]?.length?[...p.libraries[provider]]:all.slice();toggleValue(selected,id);if(!selected.length){toast(tr("Laat minstens één bibliotheek aan, of ontkoppel de dienst."));return true;}p.libraries[provider]=selected.length===all.length?[]:selected;save();libraries(provider);focusChoice('libraryToggle','id',id);return true;}
      default:return false;
    }save();rerender(name);return true;
  }
  function back(){if(!wizardActive)return false;if(state.modal===tr("Plex koppelen"))request('cancelPin');if(wizardVisible()){if(config.wizard.step){config.wizard.step=wizardSteps[Math.max(0,wizardSteps.indexOf(config.wizard.step)-1)];save();wizard();}else{wizardActive=false;config.wizard.status='later';save();ctx.closeModal();}return true;}wizard();return true;}
  if(!native){let saved;try{saved=JSON.parse(localStorage.getItem('thuis-config-v2')||localStorage.getItem('thuis-config-v1')||'null');}catch(e){}const fresh=new URLSearchParams(location.search).has('setup')||new URLSearchParams(location.search).has('empty');config=saved?M.normalize(saved):M.migrate({order:state.order,mode:state.mode,rotate:state.rotate},!fresh);if(saved)storePreviewConfig();}
  return {load,save,layout,source,aggregate,handle,back,toggleUpdates,collapseUpdates,updateState,refreshWizard,returnFromStore,returnFromLive,filterUpdate,dreamUpdate,displayUpdate,recommendationsUpdate,persistLayout,settings,get config(){return config;},get loaded(){return loaded;},get wizardActive(){return wizardActive;},get wizardStepVisible(){return wizardActive&&wizardVisible();},get sources(){return sources;}};
}};
})(window);
