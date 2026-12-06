/* UI copy is translated at its source; provider data and protocol values are unchanged. */
var tr = (key,...values) => globalThis.ThuisI18n ? globalThis.ThuisI18n.t(key,...values) : key.replace(/\{(\d+)\}/g,(_,i)=>String(values[+i]??""));
/* Thuis: local-only UI. Account tokens never enter this document. */
(function(){
  'use strict';
  const C=window.ThuisCore,$=id=>document.getElementById(id);
  const native=!!(window.ThuisAndroid&&window.ThuisAndroid.request);
  const state={apps:[],recent:[],continuing:[],hero:[],slide:0,view:'home',libraryFilter:'all',connected:false,server:'',mode:'mix',rotate:true,demo:!native,order:[],busy:false,modal:null,moving:null,homeBridgeEnabled:false,display:null};
  let store=null,setup=null,browse=null,cinema=null,requests=null,discovery=null,homeTv=null,homeLayout=null;
  const sheetFrames=[];let activeSheet=false,sheetRestore=null;
  let navReturnFocus=null,previousFocus=null,preservingFocus=false,backdrop=0,backdropUrl=null,backdropPoster=false,toastTimer,rotateTimer,lastInteraction=Date.now(),lastRefresh=0,pressTimer,holdTriggered=false,enterApp=null;
  const reducedMotion=matchMedia('(prefers-reduced-motion: reduce)');
  const scrollJobs=new Map();let startupUsed=false,startupActive=false,startupTimer,startupDotTimer,startupExitTimer,backdropTimer,paused=false;
  const startupAudio=[];
  // Some TV WebViews omit KeyboardEvent.repeat. A physical key must be released before crossing a row boundary.
  const heldKeys=new Set(),repeatedKeys=new WeakMap(),zoneFocus=new WeakMap();let pendingSwitch=null;
  document.addEventListener('keydown',e=>{const repeat=e.repeat||heldKeys.has(e.key);repeatedKeys.set(e,repeat);heldKeys.add(e.key);if(e.key==='Enter'&&repeat&&document.activeElement?.matches('.setting[role="switch"],.setting[role="checkbox"]')){e.preventDefault();e.stopImmediatePropagation();}},true);
  document.addEventListener('keyup',e=>heldKeys.delete(e.key),true);
  window.addEventListener('blur',()=>heldKeys.clear());
  document.addEventListener('visibilitychange',()=>{if(document.hidden)heldKeys.clear();});
  const focusZone=n=>n?.closest('.catalog-tabs,.library-filters,.modal-actions,[data-zone]');
  // Controls on the same visible toolbar can live in separate DOM groups.
  const horizontalBand=n=>n?.closest('[data-nav-band]')?.dataset.navBand||focusZone(n);
  const editingInput=n=>n?.tagName==='INPUT'&&n.inputMode!=='none';
  function motionEnabled(){return state.display?.animations!==false&&!state.display?.memorySaving&&!state.display?.lowRam&&!state.display?.systemReducedMotion&&!reducedMotion.matches;}
  function applyVisualOptions(){document.documentElement.classList.toggle('motion-off',!motionEnabled());document.documentElement.classList.toggle('low-memory',state.display?.memorySaving===true||state.display?.lowRam===true);if(!motionEnabled()){document.querySelectorAll('.switch-track,.switch-thumb').forEach(n=>n.getAnimations().forEach(a=>a.cancel()));for(const [node,job] of scrollJobs){cancelAnimationFrame(job.frame);node.scrollLeft=job.x;node.scrollTop=job.y;}scrollJobs.clear();finishStartup();}restartRotation();cinema?.optionsChanged();}
  reducedMotion.addEventListener('change',applyVisualOptions);
  function startupCue(cue,preview){
    if(state.display?.startupSound===false)return;
    if(native)request('playStartupSound',{cue,preview:!!preview});
    else{const audio=new Audio('audio/'+(cue==='dot'?'startup_dot':'startup')+'.wav');audio.volume=.6;startupAudio.push(audio);audio.play().catch(()=>{});}
  }
  function finishStartup(){
    clearTimeout(startupTimer);clearTimeout(startupDotTimer);clearTimeout(startupExitTimer);
    $('startup').hidden=true;$('startup').classList.remove('startup-dot-on','startup-leaving');
    startupAudio.splice(0).forEach(audio=>{audio.pause();audio.currentTime=0;});
    if(startupActive)request('stopStartupSound');startupActive=false;
  }
  function startup(preview=false){
    if(startupUsed&&!preview)return;finishStartup();startupUsed=true;startupActive=true;
    const overlay=$('startup');
    // Flush the hidden state so an intentional preview can replay the CSS entrance.
    void overlay.offsetWidth;overlay.hidden=!motionEnabled();startupCue('reveal',preview);
    startupDotTimer=setTimeout(()=>{if(!startupActive)return;overlay.classList.add('startup-dot-on');startupCue('dot');},2000);
    startupExitTimer=setTimeout(()=>overlay.classList.add('startup-leaving'),3600);
    startupTimer=setTimeout(finishStartup,4100);
  }
  const defaultOrder=['com.plexapp.android','com.netflix.ninja','com.google.android.youtube.tv','com.disney.disneyplus','com.amazon.amazonvideo.livingroom','com.videoland','com.formulaone.production','com.apple.atve.androidtv.appletv','com.spotify.tv.android','com.ziggo.tv'];
  const demoMovies=[
    {id:'charge',title:'Charge',year:'2022',genres:[tr("Sciencefiction"),tr("Animatie")],summary:tr("In een wereld die draait om energie riskeert een vader alles voor zijn zoon. Een laatste kans, diep in een geautomatiseerde fabriek."),duration:258000,viewOffset:72000,art:'art/charge.webp',thumb:'art/charge.webp',quality:'4K',type:'movie'},
    {id:'spring',title:'Spring',year:'2019',genres:[tr("Avontuur"),tr("Animatie")],summary:tr("Een jonge herderin en haar hond ontmoeten oude geesten en brengen een bevroren vallei weer tot leven."),duration:464000,viewOffset:188000,art:'art/spring.webp',thumb:'art/spring.webp',quality:'4K',type:'movie'},
    {id:'sprite-fright',title:'Sprite Fright',year:'2021',genres:[tr("Komedie"),tr("Animatie")],summary:tr("Een groep tieners trekt een afgelegen bos in. Een onschuldig uitstapje neemt een onverwachte wending."),duration:640000,viewOffset:360000,art:'art/sprite-fright.webp',thumb:'art/sprite-fright.webp',quality:'4K',type:'movie'},
    {id:'wing-it',title:'Wing It!',year:'2023',genres:[tr("Komedie"),tr("Animatie")],summary:tr("Een vastberaden uitvinder bouwt een raket voor een reis naar de maan. Zijn hond heeft zo zijn eigen ideeën over het avontuur."),duration:300000,viewOffset:60000,art:'art/wing-it.webp',thumb:'art/wing-it.webp',type:'movie'},
    {id:'cosmos-laundromat',title:'Cosmos Laundromat',year:'2015',genres:[tr("Fantasie"),tr("Animatie")],summary:tr("Op een verlaten eiland krijgt een schaap onverwacht een tweede kans. Een mysterieuze bezoeker zet zijn wereld op zijn kop."),duration:720000,viewOffset:260000,art:'art/cosmos-laundromat.webp',thumb:'art/cosmos-laundromat.webp',type:'movie'},
    {id:'coffee-run',title:'Coffee Run',year:'2020',genres:[tr("Animatie")],summary:tr("Een vrouw herbeleeft de bepalende momenten uit haar leven. Een korte reis door herinneringen, keuzes en koffie."),duration:180000,viewOffset:0,art:'art/coffee-run.webp',thumb:'art/coffee-run.webp',type:'movie'}
  ];
  const demoApps=[['com.plexapp.android','Plex','plex','›'],['com.netflix.ninja','Netflix','netflix','N'],['com.google.android.youtube.tv','YouTube','youtube',''],['com.disney.disneyplus','Disney+','disney','Disney+'],['com.amazon.amazonvideo.livingroom','Prime Video','prime','prime<br>video'],['com.videoland','Videoland','videoland','V'],['com.formulaone.production','F1 TV','f1','F1'],['com.apple.atve.androidtv.appletv','Apple TV','apple','tv'],['com.spotify.tv.android','Spotify','spotify','≋'],['com.ziggo.tv','Ziggo GO','ziggo','Z']].map(a=>({package:a[0],name:a[1],demoClass:a[2],demoMark:a[3]}));
  function el(tag,cls,text){const n=document.createElement(tag);if(cls)n.className=cls;if(text!==undefined)n.textContent=text;return n;}
  function request(action,data){if((handingBack || nativeSheet()) && ['startPreview','startLivePreview','backgroundThumbnail'].includes(action))return;if(native)window.ThuisAndroid.request(action,JSON.stringify(data||{}));}
  function toast(message){clearTimeout(toastTimer);$('toast').textContent=message;$('toast').hidden=false;toastTimer=setTimeout(()=>$('toast').hidden=true,4200);}
  function useDemo(){state.demo=true;state.connected=false;state.server=tr("Voorbeeldbibliotheek");state.recent=demoMovies.map(x=>({...x,source:'recent'}));state.continuing=demoMovies.slice(1,5).map(x=>({...x,source:'continue'}));if(!native)state.apps=demoApps;renderAll();}
  function preserveFocus(update){
    function remember(node){if(!node||node===document.body)return null;const root=node.parentElement?.closest('[id]');return{node,root:root?.id,scope:node.closest('main,#modal')?.id,identity:{...node.dataset},index:root?[...root.querySelectorAll('.focusable')].indexOf(node):-1};}
    function resolve(saved){if(!saved)return null;if(saved.node.isConnected&&visible(saved.node))return saved.node;const nodes=saved.root?[...($(saved.root)?.querySelectorAll('.focusable')||[])].filter(visible):[];return nodes.find(n=>Object.entries(saved.identity).every(([k,v])=>n.dataset[k]===v))||nodes[Math.max(0,Math.min(saved.index,nodes.length-1))]||[...($(saved.scope)?.querySelectorAll('.focusable')||[])].find(visible)||(state.modal?$('modal'):contentFocus());}
    const focused=remember(document.activeElement),remembered=remember(previousFocus),navRemembered=remember(navReturnFocus);
    const scroll=['homeRows','continueRow','recentRow','appRow','appGrid','libraryGrid','nowRow','todayRow'].map(id=>$(id)).filter(Boolean).map(n=>[n,n.scrollLeft,n.scrollTop]);
    update();previousFocus=resolve(remembered);navReturnFocus=resolve(navRemembered);const target=resolve(focused);
    if(target&&visible(target)&&(!state.modal||target.closest('#modal'))){preservingFocus=true;target.focus({preventScroll:true});preservingFocus=false;}
    scroll.forEach(([n,x,y])=>{n.scrollLeft=x;n.scrollTop=y;});
  }
  function renderAll(){preserveFocus(()=>{if(setup?.loaded||!native){if(!state.demo){const media=setup.aggregate();state.recent=media.recent;state.continuing=media.continuing;state.hero=media.hero;}else state.hero=setup.layout().slider.enabled?C.chooseHero(state.recent,state.continuing,state.mode):[];}else state.hero=[];state.slide=Math.min(state.slide,Math.max(0,state.hero.length-1));if(nativeSheet())return;cinema?.refresh();renderHero();renderMedia();renderApps();renderStatus();homeLayout?.apply();restartRotation();});}
  function renderStatus(){
    $('previewLabel').hidden=!state.demo;
    $('serverLabel').textContent=Object.entries(setup?.sources||{}).filter(([id,s])=>s.status==='connected').map(([id,s])=>ThuisConfig.names[id]+(s.name?' · '+s.name:'')).join(' / ')||state.server||tr("Je bibliotheken");
  }
  function setBackdrop(url,poster=false){url=url||'';if(url===backdropUrl&&poster===backdropPoster)return;backdropUrl=url;backdropPoster=poster;clearTimeout(backdropTimer);const next=backdrop?$('backdropA'):$('backdropB'),old=backdrop?$('backdropB'):$('backdropA');next.style.backgroundSize=poster?'auto 100%':'';next.style.backgroundPosition=poster?'right center':'';next.style.backgroundRepeat='no-repeat';next.style.backgroundImage=url?'url('+JSON.stringify(url)+')':'none';next.classList.add('active');old.classList.remove('active');if(motionEnabled())backdropTimer=setTimeout(()=>old.style.backgroundImage='none',700);else old.style.backgroundImage='none';backdrop=backdrop?0:1;}
  function fitHeroTitle(){const title=$('heroTitle');title.classList.remove('compact');if(title.classList.contains('title-logo-ready'))return;const text=title.querySelector('.title-text')||title,line=parseFloat(getComputedStyle(title).lineHeight);if(text.scrollHeight>line*1.5)title.classList.add('compact');}
  window.addEventListener('resize',fitHeroTitle);
  function renderHero(){
    const m=state.focusedHero||state.hero[state.slide];
    const show=!!m;document.querySelector('.hero').hidden=!show;$('screen').classList.toggle('no-hero',!show);
    if(!show){ThuisTitleArt.render($('heroTitle'),null);setBackdrop('');$('slideDots').replaceChildren();document.querySelector('.slider-controls').hidden=true;return;}
    const provider=m.provider||'plex';document.querySelector('.hero .plex-word').hidden=provider!=='plex';$('heroProvider').textContent=provider==='television'?m.channelTitle:provider==='plex'?'':ThuisConfig.names[provider]||provider;
    if(!m){
      $('heroTitle').textContent=state.connected?tr("Je filmavond begint hier."):tr("Jouw verhalen. Jouw thuis.");fitHeroTitle();
      $('heroMeta').textContent=state.connected?tr("Je apps staan klaar."):tr("Films, series en Verder kijken. Op jouw manier.");
      $('heroSummary').textContent=state.connected?tr("Er zijn nog geen titels om te tonen. Open Plex of vernieuw je bibliotheek."):tr("Koppel Plex en maak van dit startscherm je eigen filmavond.");
      $('heroLabel').textContent=tr("Je eigen bibliotheek");$('heroOpen').querySelector('span').textContent=state.connected?tr("Plex openen"):tr("Plex koppelen");$('heroDetails').hidden=true;
      setBackdrop('');$('slideDots').replaceChildren();document.querySelector('.slider-controls').hidden=true;return;
    }
    if(provider==='television'){ThuisTitleArt.render($('heroTitle'),m,fitHeroTitle);fitHeroTitle();const clock=n=>new Intl.DateTimeFormat(ThuisI18n.formatLocale,{hour:'2-digit',minute:'2-digit'}).format(n);$('heroLabel').textContent=m.source==='now'?tr('Live now'):tr('Later today');$('heroMeta').textContent=[clock(m.start)+' – '+clock(m.end),m.episode,m.category,...(m.genres||[]).slice(0,2)].filter(Boolean).join(' · ');$('heroSummary').textContent=m.summary||'';$('heroOpen').querySelector('span').textContent=m.source==='now'?tr('Watch live'):tr('Programme details');$('heroDetails').hidden=false;setBackdrop(m.art||'',m.artKind==='poster');document.querySelector('.slider-controls').hidden=true;return;}
    ThuisTitleArt.render($('heroTitle'),m,fitHeroTitle);fitHeroTitle();$('heroLabel').textContent=m.source==='continue'?tr("Verder kijken"):tr("Nieuw in je bibliotheek");
    const meta=[m.subtitle,m.year,...(m.genres||[]).slice(0,2),C.runtime(m.duration)].filter(Boolean);$('heroMeta').replaceChildren(el('span','hero-meta-copy',meta.join('  ·  ')));
    const quality=C.qualityBadge(m.quality);if(quality)$('heroMeta').appendChild(el('span','quality',quality.label));
    $('heroSummary').textContent=m.summary||'';$('heroOpen').querySelector('span').textContent=tr("Openen in {0}", ThuisConfig.names[m.provider||'plex']||'mediadienst');$('heroDetails').hidden=false;
    setBackdrop(m.art||m.thumb);document.querySelector('.slider-controls').hidden=state.hero.length<2;
    $('slideDots').replaceChildren();state.hero.forEach((item,i)=>{const b=el('button','slide-dot focusable'+(i===state.slide?' active':''));b.dataset.action='slide';b.dataset.index=i;b.setAttribute('aria-label',item.title);b.setAttribute('aria-current',i===state.slide?'true':'false');$('slideDots').appendChild(b);});
  }
  function changeSlide(delta){if(!state.hero.length)return;const f=document.activeElement;state.slide=(state.slide+delta+state.hero.length)%state.hero.length;renderHero();if(motionEnabled()){$('heroCopy').getAnimations().forEach(a=>a.cancel());$('heroCopy').animate([{opacity:.4,transform:'translateY(.4vw)'},{opacity:1,transform:'translateY(0)'}],{duration:260,easing:'cubic-bezier(.2,.8,.2,1)'});}if(f&&f.classList.contains('slide-dot'))$('slideDots').children[state.slide].focus({preventScroll:true});}
  function restartRotation(){clearInterval(rotateTimer);if(!nativeEntry&&state.hero.length>1&&state.rotate&&!paused&&!state.display?.memorySaving&&!state.display?.lowRam)rotateTimer=setInterval(()=>{if(!document.hidden&&!paused&&!state.modal&&!state.moving&&!state.focusedHero&&state.view==='home'&&Date.now()-lastInteraction>14000)changeSlide(1);},10000);}
  function card(m,portrait=false){
    const b=el('button','media-card focusable');b.dataset.action='media';b.dataset.id=m.id;b.setAttribute('aria-label',m.title+(m.subtitle?', '+m.subtitle:''));
    const poster=el('div','poster'+(portrait&&!m.posterArt?' poster-fallback':''));const artwork=portrait?(m.posterArt||m.cardArt||m.art||m.thumb):(m.cardArt||m.art||m.thumb);if(artwork){const img=el('img');img.alt='';img.src=artwork;img.loading='lazy';img.decoding='async';poster.appendChild(img);}poster.appendChild(el('div','card-image-title',m.title));
    const quality=C.qualityBadge(m.quality);
    const provider=m.provider||'plex';
    if(ThuisConfig.providers.includes(provider)){const badge=el('span','provider-badge'),icon=el('img');icon.src='art/'+provider+'-icon.svg';icon.alt=ThuisConfig.names[provider];badge.dataset.provider=provider;badge.append(icon);poster.appendChild(badge);}
    b.setAttribute('aria-label',[m.title,m.subtitle,ThuisConfig.names[provider],quality?.description].filter(Boolean).join(', '));
    if(m.source==='continue'&&m.duration){const p=el('div','progress'),i=el('i');i.style.width=C.progress(m)+'%';p.appendChild(i);poster.appendChild(p);}
    b.appendChild(poster);const copy=el('div','card-copy');copy.appendChild(el('div','card-title',m.title));const info=el('div','card-info');info.appendChild(el('span','',m.subtitle||(portrait?m.year:m.genres&&m.genres[0])||m.year||(ThuisConfig.names[m.provider||'plex']||tr("Bibliotheek"))));info.appendChild(el('small','',m.source==='continue'?C.remaining(m):m.year||''));copy.appendChild(info);b.appendChild(copy);return b;
  }
  function renderMedia(){
    for(const [row,items,shelf] of [['continueRow',state.continuing,'continueShelf'],['recentRow',state.recent,'recentShelf']]){const node=$(row);node.replaceChildren();items.forEach(m=>node.appendChild(card(m)));$(shelf).hidden=!items.length;}
    renderLibrary();
  }
  function renderLibrary(){
    if(browse?.refreshLibrary())return;
    $('libraryGrid').replaceChildren();const all=C.unique([...state.continuing,...state.recent]);const items=all.filter(m=>state.libraryFilter==='all'||(state.libraryFilter==='movies'?m.type==='movie':['episode','show','series','season'].includes(m.type)));items.forEach(m=>$('libraryGrid').appendChild(card(m,true)));
    $('libraryCount').textContent=items.length+' '+(items.length===1?'titel':'titels');
    document.querySelectorAll('[data-action=libraryFilter]').forEach(b=>{const selected=b.dataset.filter===state.libraryFilter;b.classList.toggle('selected',selected);b.setAttribute('aria-pressed',String(selected));});
    if(!items.length){const empty=el('div','empty-card',all.length?tr("Geen titels in deze selectie. Kies een ander filter."):tr("Koppel een mediadienst om hier je eigen films en series te zien."));const b=el('button','pill primary focusable',tr("Mediadiensten"));b.dataset.action='services';if(!all.length)empty.appendChild(b);$('libraryGrid').appendChild(empty);}
  }
  function appTile(a){
    const b=el('button','app-tile focusable'+(state.moving===a.package?' moving':''));b.dataset.action='app';b.dataset.package=a.package;b.setAttribute('aria-label',a.name);
    const icon=el('div','app-icon'+(a.demoClass?' demo-icon '+a.demoClass:''));
    if(a.package==='com.android.vending')icon.classList.add('play-store');
    if(a.icon){const img=el('img');img.src=a.icon;img.alt='';img.loading='lazy';icon.appendChild(img);}else if(a.demoClass==='youtube')icon.appendChild(el('span','youtube-mark'));else if(a.demoClass==='prime'){icon.appendChild(el('span','', 'prime video'));}else if(a.demoClass)icon.textContent=a.demoMark;else icon.textContent=a.name.slice(0,1);
    b.append(icon,el('span','app-label',a.name));return b;
  }
  function sortedApps(all=false){return C.orderApps(state.apps.filter(a=>all||!setup?.layout().hiddenApps.includes(a.package)),state.order.length?state.order:defaultOrder);}
  function renderApps(){if(nativeSheet())return;preserveFocus(()=>{const apps=sortedApps();$('appRow').replaceChildren();$('appGrid').replaceChildren();apps.forEach(a=>$('appRow').appendChild(appTile(a)));sortedApps(true).forEach(a=>$('appGrid').appendChild(appTile(a)));
    if(!apps.length){const box=el('div','home-empty');box.append(el('p','',state.apps.length?tr("Je apps zijn verborgen op Start."):tr("Er zijn nog geen tv-apps gevonden.")));const b=modalButton(state.apps.length?tr("Apps kiezen"):tr("Apps vernieuwen"),state.apps.length?'visibleApps':'reloadApps');box.append(b);$('appRow').append(box);}
    if(!state.apps.length){const box=el('div','catalog-empty');box.append(el('h2','',tr("Nog geen apps")),el('p','',tr("Ontdek nieuwe apps in de app store.")),modalButton(tr("App store"),'store'),modalButton(tr("Opnieuw laden"),'reloadApps'));$('appGrid').append(box);}
  });}
  // The Android home owns these routes. The full-screen sheets retain the existing DOM and focus model.
  let nativeEntry = false, handingBack = false, returnFrame = 0;
  function nativeSheet() { return nativeEntry && state.view === 'home'; }
  function updateNativeBackdrop() {
    const show = nativeSheet();
    if (document.documentElement.classList.contains('native-sheet') === show) return;
    document.documentElement.classList.toggle('native-sheet',show);
    if(nativeEntry) request('nativeBackdrop',{show});
  }
  function beginNativePage() {
    cancelAnimationFrame(returnFrame);
    nativeEntry = true;
    handingBack = false;
    paused = false;
    updateNativeBackdrop();
  }
  function suspendNativePage() {
    cancelAnimationFrame(returnFrame);
    nativeEntry = false;
    handingBack = true;
    window.onNativeEvent('paused',{});
    if (state.modal) closeModal(true);
    browse.handle('close');
    $('modal').replaceChildren();
    if (state.view !== 'home') setView('home');
    updateNativeBackdrop();
    clearTimeout(pressTimer);
    enterApp = null;
    holdTriggered = false;
    previousFocus = navReturnFocus = null;
  }
  function resumeNative(screen) {
    if (!nativeEntry || handingBack) return;
    handingBack = true;
    request('nativeHome', {screen:screen || ''});
  }
  function checkNativeReturn() {
    if (!nativeEntry || handingBack) return;
    cancelAnimationFrame(returnFrame);
    returnFrame = requestAnimationFrame(() => {
      if (state.view === 'home' && !state.modal && !setup.wizardActive) resumeNative();
    });
  }
  function openNativePage(name, payload) {
    if(!nativeEntry || handingBack) beginNativePage();
    if (name === 'nativeDetail') browse.details(payload);
    else if (name === 'programme') homeTv.open(payload, true);
    else if (name !== 'onboarding') {
      const trigger = document.createElement('button');
      Object.assign(trigger.dataset, payload || {});
      if (payload?.settingsParent === true) {
        sheetFrames.length = 0;
        sheetRestore = null;
        sheetFrames.push({key:'native-settings',title:tr('Instellingen'),render:()=>resumeNative()});
      }
      action(name, trigger);
    }
    homeTv?.resume();
    cinema?.resume();
    updateNativeBackdrop();
    return nativeSheet();
  }
  function focusNativePage(){
    if(!nativeEntry||handingBack)return;
    if(state.modal){if(!$('modal').contains(document.activeElement))focusModal();return;}
    const view=$(state.view+'View');
    if(!view||view.contains(document.activeElement))return;
    if(state.view==='search')$('tvKeyboard')?.firstElementChild?.focus({preventScroll:true});
    else focusContent();
  }
  function setView(view){
    if(nativeEntry&&!setup?.wizardActive&&['home','apps','library'].includes(view)){resumeNative(view);return;}
    const previousView=state.view;
    homeTv?.cancelBackground();cinema?.reset();state.view=view;state.moving=null;$('moveHint').hidden=true;
    updateNativeBackdrop();
    for(const v of ['home','apps','library','search','live','watchlist','store']){const root=$(v+'View');if(root)root.hidden=view!==v;$('screen').classList.toggle(v+'-open',view===v);}
    for(const [id,v] of [['navHome','home'],['navApps','apps'],['navLibrary','library'],['navSearch','search'],['navLive','live'],['navWatchlist','watchlist'],['navStore','store']]){const n=$(id);if(!n)continue;const selected=view===v;n.classList.toggle('selected',selected);if(selected)n.setAttribute('aria-current','page');else n.removeAttribute('aria-current');}
    $('viewLabel').textContent=({home:tr("Start"),apps:tr("Apps"),library:tr("Bibliotheek"),search:tr("Zoeken"),live:tr("Live tv"),watchlist:tr("Mijn kijklijst"),store:tr("App store")})[view]||tr('Thuis');
    if(view==='home'){homeTv?.refresh();$('homeRows').scrollTop=0;fitHeroTitle();if(previousView==='store'&&setup?.wizardActive)setTimeout(()=>{if(state.view==='home'&&!state.modal)setup.returnFromStore();},0);}
  }
  function contentFocus(){
    if(state.view==='home'){const first=homeLayout?.sections().find(s=>!s.hidden);const tile=first?.querySelector('.app-row .focusable,.media-row .focusable');if(tile&&visible(tile))return tile;}
    const root=$(state.view==='apps'?'appGrid':state.view+'View')||$('homeView');
    return [...root.querySelectorAll('.focusable')].find(visible)||$('homeView');
  }
  function focusContent(restore=false){
    const target=restore&&navReturnFocus?.isConnected&&visible(navReturnFocus)&&!navReturnFocus.closest('#sideNav')?navReturnFocus:contentFocus();
    $('screen').classList.remove('nav-open');target.focus({preventScroll:true});revealFocus(target);
  }
  function openNav(){
    if(state.modal||state.moving)return;
    if(document.activeElement.closest('main'))navReturnFocus=document.activeElement;
    $('sideNav').querySelector('.selected')?.focus({preventScroll:true});
  }
  function modal(title,description,wide){
    if(pendingSwitch?.title!==title)pendingSwitch=null;
    setup?.toggleUpdates(false);homeLayout?.leave();activeSheet=false;
    delete $('modal').dataset.liveManager;delete $('modal').dataset.liveDialog;$('modal').removeAttribute('lang');
    browse?.liveManager.dismissChoice?.();
    homeTv?.cancelBackground();cinema?.stop();if(!state.modal)previousFocus=document.activeElement;
    $('screen').classList.remove('nav-open');state.modal=title;$('modal').scrollTop=0;$('modal').className='modal'+(wide?' wide':'');$('modal').replaceChildren(el('div','eyebrow',tr('Thuis').toLocaleUpperCase(ThuisI18n.locale)));const h=el('h2','',title);h.id='modalTitle';$('modal').appendChild(h);if(description)$('modal').appendChild(el('p','',description));$('modalScrim').hidden=false;return $('modal');
  }
  // Settings remember render routes and focus identities, never form contents or credentials.
  function sheetPage(key,render,title,description){
    if(!state.modal && sheetFrames[0]?.key!=='native-settings'){sheetFrames.length=0;sheetRestore=null;}
    else if(!activeSheet&&$('modal').classList.contains('details-modal')){const restore=discovery?.returnPoint()||browse?.returnPoint();if(restore){sheetFrames.length=0;sheetFrames.push({key:'return-to-title',render:restore,title:state.modal});}}
    const prior=sheetFrames[sheetFrames.length-1],index=sheetFrames.findIndex(f=>f.key===key);
    if(prior&&activeSheet&&sheetRestore!==prior){prior.focus={...document.activeElement?.dataset};prior.focusId=document.activeElement?.id||'';prior.scroll=$('modal').scrollTop;if(prior.key===key&&!sheetRestore)sheetRestore=prior;}
    if(index>=0)sheetFrames.splice(index+1);else sheetFrames.push({key,render,title});
    const frame=sheetFrames[sheetFrames.length-1];frame.render=render;frame.title=title;
    const m=modal(title,description);activeSheet=true;m.classList.add('settings-sheet');
    if(sheetFrames.length>1){const parent=sheetFrames[sheetFrames.length-2],back=modalButton('‹ '+parent.title,'sheetBack');back.className='sheet-back text-button focusable';back.setAttribute('aria-label',tr("Terug naar {0}", parent.title));m.prepend(back);}
    return m;
  }
  function sheetBack(){
    if(!activeSheet||sheetFrames.length<2)return false;
    if(state.modal===tr("Plex koppelen"))request('cancelPin');
    sheetFrames.pop();const parent=sheetFrames[sheetFrames.length-1];sheetRestore=parent;parent.render();if(!activeSheet)sheetRestore=null;return true;
  }
  function focusModal(prefer){const sheet=activeSheet&&sheetFrames[sheetFrames.length-1],heading=$('modalTitle');setTimeout(()=>{
    if(!state.modal||!heading?.isConnected||document.querySelector('.live-choice-scrim')||(sheet&&(!activeSheet||sheetFrames[sheetFrames.length-1]!==sheet)))return;
    const editing=document.activeElement;
    if(!prefer&&$('modal').contains(editing)&&editing.matches('input:not([type=checkbox]),textarea')&&visible(editing))return;
    const controls=[...$('modal').querySelectorAll('.focusable,input')].filter(visible),saved=sheetRestore===sheet?sheetRestore:null;
    const restored=saved&&controls.find(n=>saved.focusId?n.id===saved.focusId:Object.entries(saved.focus||{}).length&&Object.entries(saved.focus).every(([k,v])=>n.dataset[k]===v));
    const switched=restoreSwitch(controls);
    const b=restored||controls.find(n=>prefer&&n.dataset.action===prefer)||switched||controls.find(n=>n.dataset.action!=='sheetBack')||controls[0];
    (b||$('modal')).focus({preventScroll:true});if(saved){$('modal').scrollTop=saved.scroll||0;const loading=$('modal').querySelector('[role=status]')&&controls.every(n=>['close','sheetBack'].includes(n.dataset.action));if(restored||!loading)sheetRestore=null;}if(b)revealFocus(b);
    if(activeSheet&&sheetFrames.length>1)for(const n of $('modal').querySelectorAll('[data-action="close"]'))if([tr("Gereed"),tr("Sluiten")].includes(n.textContent))n.textContent=tr("Terug");
  },0);}
  function modalButton(label,action,primary){const b=el('button','pill '+(primary?'primary':'secondary')+' focusable',label);b.dataset.action=action;return b;}
  function closeModal(force=false){setup?.toggleUpdates(false);homeLayout?.leave();browse?.liveManager.dismissChoice?.();if(!force&&setup?.wizardStepVisible&&setup.back())return;if(!force&&sheetBack())return;if(!force&&setup?.wizardActive&&setup.back())return;if(state.modal===tr("Plex koppelen"))request('cancelPin');state.modal=null;activeSheet=false;sheetFrames.length=0;sheetRestore=null;$('modalScrim').hidden=true;const target=previousFocus&&previousFocus.isConnected&&visible(previousFocus)?previousFocus:contentFocus();target.focus({preventScroll:true});checkNativeReturn();}
  function setting(label,description,value,action){const b=el('button','setting focusable');b.dataset.action=action;const copy=el('span','',label);if(description)copy.appendChild(el('small','',description));b.append(copy);
    if(typeof value==='boolean'){b.setAttribute('role','switch');b.setAttribute('aria-checked',String(value));const track=el('span','switch-track');track.setAttribute('aria-hidden','true');track.append(el('span','switch-thumb'));b.append(track);}
    else b.append(el('span','setting-value'+(!value||value==='›'?' setting-chevron':''),value||'›'));
    return b;}
  // Native saves may rebuild a sheet. Animate only its confirmed state, never an optimistic request.
  const switchKey=node=>JSON.stringify(Object.entries(node.dataset).filter(([key])=>key!=='enabled').sort(([a],[b])=>a.localeCompare(b)));
  function rememberSwitch(node){
    const track=node?.querySelector('.switch-track'),thumb=track?.firstElementChild;
    pendingSwitch=thumb?{node,key:switchKey(node),title:state.modal,time:Date.now(),checked:node.getAttribute('aria-checked'),background:getComputedStyle(track).backgroundColor,transform:getComputedStyle(thumb).transform}:null;
  }
  function restoreSwitch(controls){
    const saved=pendingSwitch;if(!saved||saved.title!==state.modal||Date.now()-saved.time>3000){pendingSwitch=null;return null;}
    const node=controls.find(n=>n.querySelector('.switch-track')&&switchKey(n)===saved.key);if(!node)return null;
    pendingSwitch=null;
    if(node!==saved.node&&node.getAttribute('aria-checked')!==saved.checked&&motionEnabled()){
      const track=node.querySelector('.switch-track'),thumb=track.firstElementChild,options={duration:220,easing:'cubic-bezier(.22,1,.36,1)'};
      track.animate([{backgroundColor:saved.background},{backgroundColor:getComputedStyle(track).backgroundColor}],options);
      thumb.animate([{transform:saved.transform},{transform:getComputedStyle(thumb).transform}],options);
    }
    return node;
  }
  function settings(){setup.settings();}
  function previewDisplay(){return{lowRam:false,memorySaving:false,animations:true,startupSound:true,previews:true,previewSound:true,...state.display};}
  function switchSetting(label,description,key,checked,disabled){const b=setting(label,description,!!checked,key);b.disabled=!!disabled;return b;}
  function displaySettings(focusAction){
    const d=state.display||(native?{}:previewDisplay());
    const m=sheetPage("displaySettings",displaySettings,tr("Beweging en geluid"),tr("Animaties, opstartgeluid en snelheid van Thuis."));m.classList.add('display-modal');
    const list=el('div','settings-list display-options');
    list.appendChild(switchSetting(tr("Geheugen besparen"),tr("Kleinere afbeeldingen en minder effecten."),'memorySaving',d.memorySaving===true||d.lowRam===true));
    const reduced=d.memorySaving||d.lowRam||d.systemReducedMotion||reducedMotion.matches;
    list.appendChild(switchSetting(tr("Animaties"),reduced?tr("Uitgeschakeld door geheugenbesparing of je bewegingsvoorkeur."):tr("Vloeiend scrollen en zachte overgangen."),'animations',!reduced&&d.animations!==false, reduced));
    list.appendChild(switchSetting(tr("Opstartgeluid"),tr("Een filmische intro met daarna de klik van de stip."),'startupSound',d.startupSound!==false));
    list.appendChild(setting(tr("Intro bekijken"),tr("Speel de opstartanimatie en het geluid opnieuw af."),'›','previewStartup'));
    m.appendChild(list);
    const a=el('div','modal-actions');a.appendChild(modalButton(tr("Gereed"),'close',true));m.appendChild(a);focusModal(focusAction);
  }
  window.thuisDisplay=()=>{displaySettings();request('displayInfo');};
  function homeBridge(){const m=sheetPage("homeBridge",homeBridge,tr("Je Home-knop"),state.homeBridgeEnabled?tr("De Home-knop opent Thuis. Google TV blijft bereikbaar via Instellingen."):tr("Schakel Thuis — Home-knop in bij de toegankelijkheidsinstellingen van je tv."));m.appendChild(el('p','',tr("De koppeling verwerkt de Home-knop en herkent het Google-startscherm. Scherminhoud en toetsaanslagen worden niet opgeslagen.")));const a=el('div','modal-actions');a.appendChild(modalButton(tr("Gereed"),'close',true));if(state.homeBridgeEnabled)a.appendChild(modalButton(tr("Koppeling uitschakelen"),'disableHomeBridge'));else a.appendChild(modalButton(tr("Instellen op de tv"),'homeSettings'));m.appendChild(a);focusModal();}
  function connect(){
    if(state.connected){const m=sheetPage("plex",connect,"Plex",tr("Gekoppeld aan {0}.", state.server));const a=el('div','modal-actions');const library=modalButton(tr("Bibliotheken"),'libraries');library.dataset.provider='plex';a.append(modalButton(tr("Vernieuwen"),'refresh',true),library,modalButton(tr("Andere server"),'servers'),modalButton(tr("Ontkoppelen"),'disconnect'),modalButton(tr("Sluiten"),'close'));m.appendChild(a);focusModal();return;}
    const m=sheetPage("plex",connect,tr("Plex koppelen"),tr("Open Plex op je telefoon of computer en koppel je account aan deze tv."));
    if(!native){m.appendChild(el('p','link-address',tr("De echte koppelcode verschijnt in de tv-app. Deze voorvertoning gebruikt alleen voorbeeldfilms.")));const a=el('div','modal-actions');a.append(modalButton(tr("Voorbeeld bekijken"),'demo',true),modalButton(tr("Sluiten"),'close'));m.appendChild(a);focusModal();return;}
    m.appendChild(el('p','link-address',tr("Ga naar plex.tv/link")));const code=el('div','pin-code','····');code.id='pinCode';m.appendChild(code);const status=el('div','modal-status',tr("Koppelcode ophalen…"));status.id='pinStatus';m.appendChild(status);const a=el('div','modal-actions');a.append(modalButton(tr("Annuleren"),'close'));m.appendChild(a);focusModal();request('startPin');
  }
  function showServers(servers){const m=sheetPage("plexServers",()=>showServers(servers),tr("Kies je Plex-server"),tr("Deze servers horen bij je Plex-account. Alleen hun eigen bibliotheken verschijnen in Thuis."));const list=el('div','settings-list');servers.forEach(s=>{const b=setting(s.name,s.owned?tr("Je eigen server"):tr("Met jou gedeeld"),'›','server');b.dataset.id=s.id;list.appendChild(b);});if(!servers.length)m.appendChild(el('p','',tr("Geen beschikbare Plex Media Server gevonden. Controleer of je server aanstaat en aan je account is gekoppeld.")));m.appendChild(list);const a=el('div','modal-actions');a.append(modalButton(tr("Opnieuw zoeken"),'servers'),modalButton(tr("Sluiten"),'close'));m.appendChild(a);focusModal();}
  function showInputs(inputs){const m=modal(tr("Ingangen"),tr("Kies het apparaat dat je wilt gebruiken."));const list=el('div','settings-list');inputs.forEach(input=>{const b=setting(input.name,'','›','selectInput');b.dataset.id=input.id;list.appendChild(b);});m.appendChild(list);const a=el('div','modal-actions');a.appendChild(modalButton(tr("Sluiten"),'close'));m.appendChild(a);focusModal();}
  function mediaById(id){return browse?.item(id)||[...state.continuing,...state.recent].find(m=>m.id===id);}
  function details(item){if(browse){browse.details(item);return;}detailBase(item);}
  function detailBase(item,focus=true){
    if(!item)return;
    const m=modal(item.title,'');m.classList.add('details-modal');m.replaceChildren();
    const background=el('div','detail-background');if(item.art||item.thumb)background.style.backgroundImage='url('+JSON.stringify(item.art||item.thumb)+')';m.append(background);
    const copy=el('div','detail-content'),provider=item.provider||'plex',source=el('div','detail-provider');
    if(ThuisConfig.providers.includes(provider)){const icon=el('img');icon.src='art/'+provider+'-icon.svg';icon.alt='';source.append(icon);}
    source.append(el('span','',ThuisConfig.names[provider]||tr("Je bibliotheek")));copy.append(source);
    const title=el('h2','',item.title);title.id='modalTitle';copy.append(title);ThuisTitleArt.render(title,item);
    const meta=el('div','details-meta',[item.subtitle,item.year,...(item.genres||[]),C.runtime(item.duration)].filter(Boolean).join(' · '));
    const quality=C.qualityBadge(item.quality);if(quality)meta.append(el('span','detail-quality',quality.label));copy.append(meta);
    const summary=el('p','detail-summary focusable',item.summary||tr("Voor deze titel is nog geen beschrijving beschikbaar."));summary.tabIndex=0;summary.setAttribute('role','region');summary.setAttribute('aria-label',tr("Beschrijving. Gebruik omhoog en omlaag om verder te lezen."));copy.append(summary);const hint=el('div','detail-read-hint',tr("↑ ↓ Verder lezen"));hint.setAttribute('aria-hidden','true');copy.append(hint);
    if(item.viewOffset){const progress=el('div','details-progress'),bar=el('i');bar.style.width=C.progress(item)+'%';progress.append(bar);copy.append(progress,el('div','details-meta',C.remaining(item)));}
    const actions=el('div','modal-actions'),open=modalButton(tr("Openen in {0}", ThuisConfig.names[provider]||'mediadienst'),'openMedia',true);open.dataset.id=item.id;actions.append(open,modalButton(tr("Terug"),'close'));copy.append(actions);m.append(copy);requestAnimationFrame(()=>{hint.hidden=summary.scrollHeight<=summary.clientHeight+1;});if(focus)focusModal('openMedia');
  }
  function openMedia(item){if(!item)return;if(item.provider==='television'){homeTv.open(item);return;}cinema?.stop();if(state.demo){toast(tr("Voorbeeldtitel. Op je tv opent dit de titel uit je eigen Plex-bibliotheek."));return;}request('openMedia',{id:item.nativeId||item.id,provider:item.provider||'plex'});}
  function search(){const m=modal(tr("Wat wil je kijken?"),tr("Zoek in je geladen titels en apps."),true);const input=el('input','search-input focusable');input.id='searchInput';input.placeholder=tr("Zoek een film, serie of app");input.setAttribute('aria-label',tr("Zoeken"));input.type='search';input.autocomplete='off';const results=el('div','search-results');results.id='searchResults';m.append(input,results);input.addEventListener('input',()=>{results.replaceChildren();const hits=C.search([...state.recent,...state.continuing],state.apps,input.value);hits.forEach(hit=>{const b=setting(hit.item.title||hit.item.name,hit.kind==='app'?tr("App"):hit.item.subtitle||(ThuisConfig.names[hit.item.provider||'plex']||tr("Bibliotheek")),'›',hit.kind==='app'?'app':'media');if(hit.kind==='app')b.dataset.package=hit.item.package;else b.dataset.id=hit.item.id;results.appendChild(b);});if(input.value&&!hits.length)results.appendChild(el('p','',tr("Geen resultaten in je geladen titels en apps.")));});const a=el('div','modal-actions');if(native)a.appendChild(modalButton(tr("Zoeken met Google"),'voice'));a.appendChild(modalButton(tr("Sluiten"),'close'));m.appendChild(a);focusModal();}
  function beginMove(pkg){if(!pkg)return;state.moving=pkg;state.savedOrder=state.order.slice();state.order=sortedApps(state.view==='apps').map(a=>a.package);$('moveHint').hidden=false;renderApps();focusApp(pkg);}
  function focusApp(pkg){const root=state.view==='apps'?$('appGrid'):$('appRow');const b=[...root.querySelectorAll('.app-tile')].find(b=>b.dataset.package===pkg);if(b){b.focus({preventScroll:true});revealFocus(b);}}
  function finishMove(cancel){const pkg=state.moving;if(cancel)state.order=state.savedOrder||[];else{setup.persistLayout({apps:state.order});request('savePreferences',{order:state.order,mode:state.mode,rotate:state.rotate});savePreview();}state.moving=null;$('moveHint').hidden=true;renderApps();focusApp(pkg);}
  function savePreview(){if(!native)try{localStorage.setItem('thuis-preview-prefs',JSON.stringify({order:state.order,mode:state.mode,rotate:state.rotate,display:state.display}));}catch(e){}}
  function action(name,node){lastInteraction=Date.now();rememberSwitch(node);if(store?.handle(name,node))return;if(homeLayout?.handle(name,node))return;if(homeTv?.handle(name,node))return;if(requests?.handle(name,node))return;if(discovery?.handle(name,node))return;if(browse?.handle(name,node))return;if(setup?.handle(name,node))return;switch(name){
    case'previewStartup':startup(true);break;case'reloadApps':if(native)request('ready');else toast(tr("Er zijn geen nieuwe apps in dit voorbeeld."));break;
    case'home':case'apps':case'library':closeModalIfOpen();setView(name);navReturnFocus=null;focusContent();break;
    case'libraryFilter':state.libraryFilter=node.dataset.filter;preserveFocus(renderLibrary);break;
    case'next':changeSlide(1);break;case'prev':changeSlide(-1);break;case'slide':state.slide=Number(node.dataset.index);renderHero();$('slideDots').children[state.slide].focus({preventScroll:true});break;
    case'heroOpen':if(state.focusedHero||state.hero.length)openMedia(state.focusedHero||state.hero[state.slide]);else if(state.connected)request('launchApp',{package:'com.plexapp.android'});else connect();break;
    case'heroDetails':if(state.focusedHero?.provider==='television')homeTv.open(state.focusedHero,true);else details(state.focusedHero||state.hero[state.slide]);break;case'media':details(mediaById(node.dataset.id));break;case'openMedia':openMedia(mediaById(node.dataset.id));break;
    case'app':cinema?.stop();if(state.moving){finishMove(false);break;}if(native)request('launchApp',{package:node.dataset.package});else toast(tr("{0} wordt op de tv geopend.", (state.apps.find(x=>x.package===node.dataset.package)||{}).name));break;
    case'sheetBack':sheetBack();break;case'settings':settings();break;case'connect':connect();break;case'close':closeModal();break;case'search':search();break;
    case'cycleMode':state.mode=({mix:'recent',recent:'continue',continue:'mix'})[state.mode];request('savePreferences',{mode:state.mode,rotate:state.rotate,order:state.order});savePreview();renderAll();settings();setTimeout(()=>document.querySelector('[data-action="cycleMode"]').focus({preventScroll:true}),0);break;
    case'toggleRotate':state.rotate=!state.rotate;request('savePreferences',{mode:state.mode,rotate:state.rotate,order:state.order});savePreview();restartRotation();settings();setTimeout(()=>document.querySelector('[data-action="toggleRotate"]').focus({preventScroll:true}),0);break;
    case'arrange':closeModal(true);setView('apps');$('appGrid').querySelector('.focusable')?.focus({preventScroll:true});toast(tr("Houd OK ingedrukt op de app die je wilt verplaatsen."));break;
    case'refresh':closeModalIfOpen();if(native){request('refresh');toast(tr("Bibliotheken vernieuwen…"));}else toast(tr("De voorbeeldbibliotheek is al bijgewerkt."));break;
    case'servers':request('listServers');if(!native)toast(tr("Kies een server in de tv-app."));break;
    case'server':request('selectServer',{id:node.dataset.id});modal(tr("Koppelen"),tr("Je Plex-server openen…"));focusModal();break;
    case'selectInput':request('selectInput',{id:node.dataset.id});closeModal();break;
    case'disconnect':{const m=sheetPage("disconnect",()=>action("disconnect"),tr("Plex ontkoppelen?"),tr("De koppeling en opgeslagen bibliotheekgegevens worden uit Thuis verwijderd. Je Plex-server blijft ongewijzigd."));const a=el('div','modal-actions');a.append(modalButton(tr("Annuleren"),'close',true),modalButton(tr("Ontkoppelen"),'confirmDisconnect'));m.appendChild(a);focusModal();break;}
    case'confirmDisconnect':request('disconnect');state.connected=false;state.demo=false;state.recent=[];state.continuing=[];state.server='';closeModal();renderAll();break;
    case'demo':closeModalIfOpen();useDemo();break;case'cancelQuick':request('cancelQuick');closeModalIfOpen();break;
    case'displaySettings':displaySettings();if(native)request('displayInfo');break;
    case'memorySaving':case'animations':case'startupSound':case'previews':case'previewSound':{const d=state.display||previewDisplay();const value=name==='memorySaving'?!(d.memorySaving||d.lowRam):d[name]===false;if(native)request('saveDisplayPreferences',{[name]:value});else{state.display={...d,[name]:value};if(name==='memorySaving')state.display.lowRam=value;savePreview();applyVisualOptions();if(state.modal===tr("Uitgelicht op Start"))setup.displayUpdate(name);else displaySettings(name);}break;}
    case'homeBridge':homeBridge();break;
    case'stockHome':{const m=sheetPage("stockHome",()=>action("stockHome"),tr("Oorspronkelijk startscherm?"),state.homeBridgeEnabled?tr("De Home-koppeling wordt uitgeschakeld en Google TV wordt geopend. Thuis blijft tussen je apps staan."):tr("Kies je oorspronkelijke launcher bij de standaard-apps. Je kunt ook Herstellen in de desktopapp gebruiken."));const a=el('div','modal-actions');a.append(modalButton(tr("Bij Thuis blijven"),'close',true),modalButton(tr("Terugschakelen"),'confirmStockHome'));m.appendChild(a);focusModal();break;}
    case'confirmStockHome':state.homeBridgeEnabled=false;closeModal();request('stockHome');break;
    case'disableHomeBridge':request(name);state.homeBridgeEnabled=false;closeModal();break;
    case'tvSettings':case'inputs':case'voice':case'homeSettings':if(native)request(name);else toast(tr("{0} wordt op de tv geopend.", ({tvSettings:tr("Tv-instellingen"),inputs:tr("Ingangen"),voice:tr("Zoeken met Google"),homeSettings:tr("Instellingen voor het startscherm")})[name]));break;
    case'about':{const m=sheetPage('about',()=>action('about'),tr("Over Thuis"),tr("Een persoonlijk startscherm voor je tv. Jouw apps en je eigen mediadiensten."));m.appendChild(el('p','',tr("Versie 0.7 in ontwikkeling · Geen reclame- of analyseplatforms. Koppelingen en instellingen worden lokaal op de tv opgeslagen.")));m.appendChild(el('p','',tr("Voorbeeldafbeeldingen: Charge, Spring, Sprite Fright, Wing It!, Cosmos Laundromat en Coffee Run — Blender Studio / Blender Foundation, CC BY 4.0.")));const credit=el('div','tmdb-credit'),logo=el('img');logo.src='art/tmdb.svg';logo.alt='TMDB';credit.append(logo,el('p','',tr("Dit product gebruikt de TMDB-API, maar wordt niet door TMDB aanbevolen of gecertificeerd.")));m.append(credit);const a=el('div','modal-actions');a.appendChild(modalButton(tr("Sluiten"),'close',true));m.appendChild(a);focusModal();break;}
  }}
  function closeModalIfOpen(){if(state.modal)closeModal(true);}
  // Keep mouse/touch clicks stable while focus would expand the rail.
  $('sideNav').addEventListener('mousedown',e=>e.preventDefault());
  document.addEventListener('click',e=>{finishStartup();const b=e.target.closest('[data-action]');if(b&&!b.disabled){if(holdTriggered){holdTriggered=false;return;}action(b.dataset.action,b);}});
  document.addEventListener('contextmenu',e=>{const b=e.target.closest('.app-tile');if(b){e.preventDefault();beginMove(b.dataset.package);}});
  function scrollToPosition(node,x,y){
    const extent=Math.max(0,node.scrollWidth-node.clientWidth);x=getComputedStyle(node).direction==='rtl'?Math.max(-extent,Math.min(0,x)):Math.max(0,Math.min(x,extent));y=Math.max(0,Math.min(y,node.scrollHeight-node.clientHeight));
    const old=scrollJobs.get(node);if(old&&old.x===x&&old.y===y)return;if(old)cancelAnimationFrame(old.frame);
    if(Math.abs(node.scrollLeft-x)<.5&&Math.abs(node.scrollTop-y)<.5){scrollJobs.delete(node);return;}
    if(!motionEnabled()){node.scrollLeft=x;node.scrollTop=y;scrollJobs.delete(node);return;}
    const sx=node.scrollLeft,sy=node.scrollTop,start=performance.now(),job={x,y,frame:0};scrollJobs.set(node,job);
    function step(now){const t=Math.min(1,(now-start)/280),e=1-Math.pow(1-t,3);node.scrollLeft=sx+(x-sx)*e;node.scrollTop=sy+(y-sy)*e;if(t<1)job.frame=requestAnimationFrame(step);else scrollJobs.delete(node);}job.frame=requestAnimationFrame(step);
  }
  function revealFocus(target){
    for(let node=target.parentElement;node&&node!==$('screen');node=node.parentElement){
      if(!node.matches('.media-row,.app-row,.home-rows,.apps-view,.library-view,.modal,.wizard-body,.search-results,.detail-summary,.catalog-scroll,.search-grid,.keyboard-column,.guide-scroll,.detail-children,.rail-libraries,.discovery-people,.store-scroll,.store-row,.store-gallery'))continue;
      if(node.matches('.setup-modal')||node.id==='homeRows'&&cinema?.transitioning)continue;
      const r=target.getBoundingClientRect(),box=node.getBoundingClientRect(),pad=innerWidth*.006;let x=node.scrollLeft,y=node.scrollTop;
      const horizontal=node.matches('.media-row,.app-row,.discovery-people,.store-row,.store-gallery');
      if(horizontal){if(r.left<box.left+pad)x+=r.left-box.left-pad;else if(r.right>box.right-pad)x+=r.right-box.right+pad;}
      else{const heading=node.id==='homeRows'?target.closest('.shelf')?.querySelector('.section-heading'):null;const top=heading?Math.min(r.top,heading.getBoundingClientRect().top):r.top;if(top<box.top+pad)y+=top-box.top-pad;else if(r.bottom>box.bottom-pad)y+=r.bottom-box.bottom+pad;}
      scrollToPosition(node,x,y);
    }
  }
  document.addEventListener('focusin',e=>{const zone=focusZone(e.target);if(zone)zoneFocus.set(zone,e.target);const inNav=!!e.target.closest('#sideNav');$('screen').classList.toggle('nav-open',inNav&&!state.modal);if(!inNav&&e.target.closest('main'))navReturnFocus=e.target;cinema?.focus(e.target);if(!preservingFocus)revealFocus(e.target);});
  function visible(n){return!!(n.offsetWidth&&n.offsetHeight)&&!n.disabled&&!cinema?.hidden(n);}
  function navigate(key,repeat=false){
    if(store?.navigate(key,repeat)||homeLayout?.navigate(key)||cinema?.navigate(key)||browse?.navigate(key,repeat))return;
    const active=document.activeElement,scope=state.modal?$('modal'):$('screen');const inNav=!!active?.closest('#sideNav');
    // Home shelves are single flex rows in DOM order. Inactive screens must not
    // participate in each remote key's layout measurements.
    const row=state.view==='home'&&!state.modal&&active?.closest('.app-row,.media-row');
    if(row&&(key==='ArrowLeft'||key==='ArrowRight')){
      const peers=[...row.children].filter(n=>n.matches('.focusable')&&visible(n)),index=peers.indexOf(active);
      if(index>=0){const direction=getComputedStyle(row).direction==='rtl'?-1:1,step=(key==='ArrowRight'?1:-1)*direction,next=peers[index+step];
        if(next)next.focus({preventScroll:true});else if(!repeat&&step<0)openNav();return;
      }
    }
    const candidates=[...scope.querySelectorAll('.focusable')].filter(n=>visible(n)&&(state.modal||inNav||!n.closest('#sideNav')));
    if(inNav&&!state.modal){const nav=[...$('sideNav').querySelectorAll('.focusable')].filter(visible),index=nav.indexOf(active);if(key===(globalThis.ThuisI18n?.rtl?'ArrowLeft':'ArrowRight'))focusContent(true);else if(key==='ArrowUp'||key==='ArrowDown')nav[Math.max(0,Math.min(nav.length-1,index+(key==='ArrowUp'?-1:1)))].focus({preventScroll:true});return;}
    if(!active||!candidates.includes(active)){candidates[0]?.focus({preventScroll:true});return;}
    if(editingInput(active)&&(key==='ArrowLeft'||key==='ArrowRight'))return;
    if(key==='ArrowLeft'||key==='ArrowRight'){
      const zone=horizontalBand(active),r=active.getBoundingClientRect(),sign=key==='ArrowLeft'?-1:1;
      const peers=candidates.filter(n=>n!==active&&horizontalBand(n)===zone).filter(n=>{const b=n.getBoundingClientRect();return Math.min(r.bottom,b.bottom)-Math.max(r.top,b.top)>Math.min(r.height,b.height)*.4;});
      const next=peers.filter(n=>sign*(n.getBoundingClientRect().left+n.offsetWidth/2-r.left-r.width/2)>2)
        .sort((a,b)=>sign*(a.getBoundingClientRect().left-b.getBoundingClientRect().left))[0];
      if(next)next.focus({preventScroll:true});
      else if(!repeat&&!state.modal&&active.closest('main')&&key===(globalThis.ThuisI18n?.rtl?'ArrowRight':'ArrowLeft'))openNav();
      return;
    }
    if(active.classList.contains('detail-summary')&&(key==='ArrowUp'||key==='ArrowDown')){const current=scrollJobs.get(active)?.y??active.scrollTop,max=active.scrollHeight-active.clientHeight;if((key==='ArrowDown'&&current<max-1)||(key==='ArrowUp'&&current>1)){scrollToPosition(active,0,current+(key==='ArrowDown'?1:-1)*active.clientHeight*.7);return;}if(key==='ArrowDown'){$('modal').querySelector('.modal-actions .focusable')?.focus({preventScroll:true});return;}}
    const rect=active.getBoundingClientRect(),x=rect.left+rect.width/2;
    const column=active.closest('[data-nav-column]'),forward=key==='ArrowDown';
    // First choose the adjacent visual row, then the closest column. Centre-only
    // scoring could move sideways on Up, or skip an entire toolbar below a poster.
    const options=candidates.filter(n=>n!==active&&(!column||n.closest('[data-nav-column]')===column)).map(n=>({n,r:n.getBoundingClientRect()})).filter(({r})=>{
      const overlap=Math.min(rect.bottom,r.bottom)-Math.max(rect.top,r.top);
      return (forward?r.top+r.height/2>rect.top+rect.height/2+2:r.top+r.height/2<rect.top+rect.height/2-2)&&overlap<Math.min(rect.height,r.height)*.4;
    }).map(o=>({...o,gap:Math.max(0,forward?o.r.top-rect.bottom:rect.top-o.r.bottom)}));
    const gap=Math.min(...options.map(o=>o.gap)),near=options.filter(o=>o.gap<=gap+innerWidth*.008);
    let best=near.sort((a,b)=>Math.abs(a.r.left+a.r.width/2-x)-Math.abs(b.r.left+b.r.width/2-x))[0]?.n;
    // Return to the tab/toolbar the user left, instead of drifting to a different tab by screen geometry.
    const targetZone=focusZone(best),remembered=targetZone&&zoneFocus.get(targetZone);
    if(targetZone?.matches('.catalog-tabs,.library-filters,.catalog-tools,.live-tools,.live-time-controls')&&remembered?.isConnected&&visible(remembered))best=remembered;
    best?.focus({preventScroll:true});
  }
  window.thuisBack=function(){lastInteraction=Date.now();finishStartup();if(setup?.collapseUpdates())return true;if(store?.back())return true;if(homeLayout?.back())return true;if(cinema?.reveal())return true;if(state.moving){finishMove(true);return true;}if(browse?.liveManager.back())return true;if(requests?.back())return true;if(discovery?.back())return true;if(browse?.back())return true;if(setup?.wizardStepVisible&&setup.back())return true;if(sheetBack())return true;if(state.modal){closeModal();return true;}if(document.activeElement.closest('#sideNav')){focusContent(true);return true;}if(state.view!=='home'){setView('home');focusContent();return true;}if($('homeRows').scrollTop>0){scrollToPosition($('homeRows'),0,0);focusContent();return true;}openNav();return true;};
  window.thuisKey=function(key,down,repeat=false){const e=new KeyboardEvent(down?'keydown':'keyup',{key,repeat,bubbles:true});document.dispatchEvent(e);};
  document.addEventListener('keydown',e=>{
    finishStartup();
    if(e.key==='Escape'||e.key==='BrowserBack'){if(window.thuisBack())e.preventDefault();return;}
    if(e.key==='Tab'){if(state.modal){e.preventDefault();const controls=[...$('modal').querySelectorAll('.focusable,input')].filter(visible),i=controls.indexOf(document.activeElement);controls[(i+(e.shiftKey?-1:1)+controls.length)%controls.length]?.focus({preventScroll:true});}return;}
    if(e.key==='Enter'&&!e.repeat)enterApp=document.activeElement?.classList.contains('app-tile')?document.activeElement.dataset.package:null;
    if(e.key==='Enter'&&document.activeElement?.classList.contains('app-tile')){e.preventDefault();if(!e.repeat&&!state.moving){holdTriggered=false;const pkg=document.activeElement.dataset.package;pressTimer=setTimeout(()=>{holdTriggered=true;beginMove(pkg);},700);}}
    if(e.key.startsWith('Arrow')){lastInteraction=Date.now();if(editingInput(document.activeElement)&&(e.key==='ArrowLeft'||e.key==='ArrowRight'))return;e.preventDefault();if(state.moving){const delta=(e.key==='ArrowLeft'?-1:e.key==='ArrowRight'?1:0)*(globalThis.ThuisI18n?.rtl?-1:1);if(delta){state.order=C.moveApp(state.order,state.moving,delta);renderApps();focusApp(state.moving);}return;}navigate(e.key,repeatedKeys.get(e));}
  });
  document.addEventListener('keyup',e=>{if(e.key==='Enter'){clearTimeout(pressTimer);if(enterApp&&document.activeElement?.classList.contains('app-tile')&&document.activeElement.dataset.package===enterApp){e.preventDefault();if(!holdTriggered)action('app',document.activeElement);}enterApp=null;if(holdTriggered){e.preventDefault();setTimeout(()=>holdTriggered=false,50);}}});
  window.onNativeEvent=function(type,payload){
    if(type==='launcherUpdateState'){setup?.updateState(payload);return;}
    if(type==='store'||type==='storeTransfer'){store?.receive(type,payload);return;}
    if(type==='heroPreview'){cinema?.receive(payload);return;}
    if(type==='previewResume'){cinema?.resume();return;}
    if(type==='catalog'){browse?.receive(payload);return;}
    if(type==='homeTv'||type==='recordings'||type==='homeTvThumbnail'||type==='backgroundThumbnail'){homeTv?.receive(type,payload);return;}
    if(type==='liveTv'){browse?.liveManager.receive(payload);homeTv?.refresh();setup.refreshWizard();return;}
    if(type==='tvListingsChanged'){browse?.tunerListingsChanged(payload);return;}
    if(type==='recommendations'){setup.recommendationsUpdate(payload);return;}
    if(type==='dream'){setup.dreamUpdate(payload);return;}
    if(type==='filter'){setup.filterUpdate(payload);return;}
    if(type==='config'){setup.load(payload);return;}
    if(type==='service'){state.demo=false;setup.source(payload.provider,payload);if(payload.status==='connected'&&(state.modal===tr("Koppelen: {0}", ThuisConfig.names[payload.provider])||state.modal===tr("Snel koppelen · Jellyfin")))closeModal();return;}
    if(type==='quickCode'){const m=modal(tr("Snel koppelen · Jellyfin"),tr("Voer deze code in bij Quick Connect in je Jellyfin-account."));m.appendChild(el('div','pin-code',payload.code));const a=el('div','modal-actions');a.append(modalButton(tr("Annuleren"),'cancelQuick'));m.appendChild(a);focusModal();return;}
    if(type==='display'){
      const focusAction=document.activeElement?.dataset.action;state.display=payload;applyVisualOptions();
      if(state.modal===tr("Beweging en geluid"))displaySettings(focusAction);else setup.displayUpdate?.(focusAction);
    }
    else if(type==='startup')startup();
    else if(type==='paused'){paused=true;heldKeys.clear();homeTv?.pause();cinema?.pause();finishStartup();clearInterval(rotateTimer);for(const job of scrollJobs.values())cancelAnimationFrame(job.frame);scrollJobs.clear();}
    else if(type==='apps'){state.apps=payload.apps||[];state.homeBridgeEnabled=payload.homeBridgeEnabled===true;if(payload.preferences?.config)setup.load(payload.preferences.config);renderApps();homeTv?.refresh();restartRotation();}
    else if(type==='library'){state.connected=true;state.demo=false;state.server=payload.serverName;setup.source('plex',{status:'connected',name:payload.serverName,libraries:payload.libraries||[],recent:(payload.recent||[]).map(x=>({...x,provider:'plex',nativeId:x.id,id:'plex:'+x.id})),continuing:(payload.continuing||[]).map(x=>({...x,provider:'plex',nativeId:x.id,id:'plex:'+x.id}))});$('connectionNote').hidden=!payload.warning;$('connectionNote').textContent=payload.warning||'';if(state.modal===tr("Koppelen")||state.modal===tr("Plex koppelen")||state.modal===tr("Kies je Plex-server"))closeModal();renderAll();}
    else if(type==='pin'){if(state.modal!==tr("Plex koppelen"))return;$('pinCode').textContent=payload.code;$('pinStatus').replaceChildren(el('span','spinner'),document.createTextNode(tr("Wachten op bevestiging…")));}
    else if(type==='pinExpired'){if(state.modal===tr("Plex koppelen")){$('pinStatus').textContent=tr("De code is verlopen. Sluit dit venster en probeer het opnieuw.");}}
    else if(type==='servers'){showServers(payload.servers||[]);}
    else if(type==='inputs'){showInputs(payload.inputs||[]);}
    else if(type==='connected'){state.connected=true;state.demo=false;state.server=payload.serverName||'';renderStatus();}
    else if(type==='error'){toast(payload.message||tr("Dat is niet gelukt. Probeer het opnieuw."));if(state.modal===tr("Plex koppelen")&&$('pinStatus'))$('pinStatus').textContent=payload.message;if(state.modal===tr("Koppelen")){showServers(payload.servers||[]);}}
    else if(type==='disconnected'){state.connected=false;state.demo=false;state.server='';setup.source('plex',{status:'disconnected',libraries:[],recent:[],continuing:[]});renderAll();}
    else if(type==='resumed'){store?.resume();paused=false;homeTv?.resume();cinema?.resume();restartRotation();request('recommendations',{packages:setup.layout().recommendations});if(state.modal===tr("Plex koppelen")){$('pinCode').textContent='····';$('pinStatus').textContent=tr("Nieuwe koppelcode ophalen…");request('startPin');}else if(Object.values(setup.sources).some(s=>s.status==='connected')&&Date.now()-lastRefresh>120000){lastRefresh=Date.now();request('refresh');}}
    else if(type==='mediaRequests')requests?.receive(payload);
    else if(type==='discovery')discovery?.receive(payload);
    else if(type==='toast')toast(payload.message);
  };
  function clock(){$('clock').textContent=new Intl.DateTimeFormat(globalThis.ThuisI18n?.formatLocale||'nl-NL',{hour:'2-digit',minute:'2-digit'}).format(new Date());}clock();setInterval(clock,30000);
  if(!native)try{const p=JSON.parse(localStorage.getItem('thuis-preview-prefs')||'{}');state.order=p.order||[];state.mode=p.mode||'mix';state.rotate=p.rotate!==false;state.display=p.display||previewDisplay();}catch(e){}
  setup=ThuisSetup.create({state,native,el,modal,setting,modalButton,focusModal,request,toast,renderAll,closeModal,connect,preserveFocus,sheetPage,homeLayout:()=>homeLayout,browse:()=>browse,openStore:()=>store.open(),showHome:()=>setView('home'),choice:(...args)=>browse.liveManager.choice(...args)});
  store=ThuisStore.create({state,native,request,el,modal,modalButton,setting,focusModal,closeModal,setView,focusContent,preserveFocus,revealFocus,toast,setupActive:()=>setup.wizardActive,returnToSetup:()=>setup.returnFromStore()});
  browse=ThuisBrowse.create({state,setup,native,el,request,card,detailBase,modal,modalButton,setting,focusModal,closeModal,setView,focusContent,preserveFocus,toast,revealFocus,openMedia,mediaById,sheetPage,discovery:()=>discovery,homeTv:()=>homeTv});
  requests=ThuisRequests.create({native,request,el,modal,setting,modalButton,focusModal,toast,sheetPage,choice:(...args)=>browse.liveManager.choice(...args)});
  discovery=ThuisDiscovery.create({state,setup,native,request,el,modal,modalButton,setting,focusModal,closeModal,detailBase,toast,openMedia,sheetPage,browse:()=>browse,requests:()=>requests,onOpen:()=>browse.rememberSearch(),onSettingsChanged:()=>browse.refreshSearch()});
  homeTv=ThuisHomeTv.create({state,setup,native,request,el,modal,modalButton,setting,focusModal,toast,preserveFocus,renderHero,browse:()=>browse,homeLayout:()=>homeLayout,cinema:()=>cinema});
  homeLayout=ThuisHomeLayout.create({state,setup,el,setting,modalButton,focusModal,sheetPage,revealFocus,motionEnabled,isKeyDown:key=>heldKeys.has(key),isRepeated:e=>repeatedKeys.get(e),browse:()=>browse,homeTv:()=>homeTv,cinema:()=>cinema});
  cinema=ThuisHomeCinema.create({state,setup,native,request,renderHero,motionEnabled,revealFocus,homeLayout:()=>homeLayout,resetScroll(){const node=$('homeRows'),job=scrollJobs.get(node);if(job)cancelAnimationFrame(job.frame);scrollJobs.delete(node);node.scrollTop=0;}});
  if(!native){setup.load(setup.config);if(new URLSearchParams(location.search).has('empty')||new URLSearchParams(location.search).has('setup')){state.demo=false;state.apps=demoApps;renderAll();}else useDemo();applyVisualOptions();if(new URLSearchParams(location.search).has('startup'))startup();}
  setTimeout(()=>{if(!state.modal&&(!document.activeElement||document.activeElement===document.body))focusContent();},100);
  browse.liveManager.refresh();
  window.__thuis={beginNativePage,openNativePage,focusNativePage,suspendNativePage,store,homeLayout,homeTv,state,renderAll,navigate,useDemo,setup,browse,cinema,discovery,requests};
  if(native)request('ready');
})();
