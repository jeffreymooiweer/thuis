/* APKMirror catalogue UI. Source data stays text-only; downloads require deliberate actions. */
(function(){
 'use strict';
 window.ThuisStore={create(ctx){
  const {state,native,request,el,modal,modalButton,setting,focusModal,closeModal,setView,focusContent,preserveFocus,revealFocus,toast}=ctx;
  const root=document.getElementById('storeView');let seq=0,pending='',lastRequest=null,detail=null,detailUrl='',selectedUrl='',query='',tv=true,previews=false,page=1,hasMore=false,items=[],popular=[],loaded=false,loading=false,warning='',savedAt=0,cached=false,mode='discover',savedScroll=0,transfer={status:'idle'};
  let body,toolbar,status,transferBox,searchDraft='';
  try{const prefs=JSON.parse(localStorage.getItem('home-store-options')||'{}');tv=prefs.tv!==false;previews=prefs.previews===true;}catch{}
  const button=(label,action,cls='')=>{const b=el('button','text-button focusable '+cls,label);b.dataset.action='store:'+action;return b;};
  const isOpen=()=>state.view==='store';
  const localImage=url=>typeof url==='string'&&url.startsWith('https://thuis.local/store-art/')?url:'';
  const errorText=code=>({blocked:tr('APKMirror is temporarily limiting access. Try again later or open its website.'),offline:tr('APKMirror is not reachable. Your saved apps are still available.'),changed:tr('This APKMirror page could not be read. You can open the original page.'),unavailable:tr('This download is no longer available on APKMirror.'),browser:tr('No browser is installed on this TV.'),integrity:tr('The file did not match the APKMirror checksum. It was deleted.'),incompatible:tr('This file is not compatible with your TV.'),large:tr('This file is too large for the built-in downloader (256 MB).'),space:tr('There is not enough free storage on the TV.'),installer:tr('The Android installer could not complete the installation.'),installInterrupted:tr('The installation was interrupted. Open the app details and try again.'),archive:tr('This app package is incomplete or damaged.'),conflict:tr('Android rejected this update because it conflicts with the installed app.'),installBlocked:tr('Android blocked the installation. Check the installation permission in Settings.'),installTimeout:tr('The installation timed out. Please try again.'),reopen:tr('Open the app details again before downloading.'),busy:tr('Another download is already in progress.'),cancelled:tr('Download cancelled.'),query:tr('Use a shorter search term.')})[code]||tr('APKMirror is not reachable. Your saved apps are still available.');
  function shell(){
   root.replaceChildren();const head=el('div','store-heading');head.append(el('div','store-brandline','APKMirror'),el('h1','',tr('Make your TV your own.')),el('p','',tr('Find new apps. Keep everything in one place.')));
   toolbar=el('div','store-toolbar');toolbar.dataset.zone='storeToolbar';toolbar.dataset.navBand='storeToolbar';
   body=el('div','store-scroll');body.id='storeContent';status=el('div','store-status');status.setAttribute('role','status');status.setAttribute('aria-live','polite');
   transferBox=el('div','store-transfer');transferBox.hidden=true;transferBox.dataset.zone='storeTransfer';
   root.append(head,toolbar,status,body,transferBox);controls();
  }
  function controls(){
   root.classList.toggle('store-detail-open',!!detailUrl);
   toolbar.replaceChildren();if(detailUrl)toolbar.append(button(tr('Back to apps'),'back'));
   else{toolbar.append(button(query?tr('Search: {0}',query):tr('Search apps'),'search','store-search-button'));const filter=button(tv?tr('TV apps'):tr('All Android apps'),'options');filter.setAttribute('aria-label',tr('App filters'));toolbar.append(filter);if(mode!=='discover')toolbar.append(button(tr('Discover'),'discover'));}
   if(ctx.setupActive?.())toolbar.append(button(tr('Back to setup'),'setup'));toolbar.append(button(tr('Refresh'),'refresh'));const source=button(tr('About this store'),'about','store-about');toolbar.append(source);
  }
  function open(){if(state.modal)closeModal(true);setView('store');if(!body)shell();controls();if(!loaded&&!loading)loadList(false);else render();focusContent();request('store',{op:'status'});}
  function send(data){pending='store_'+(++seq);lastRequest={...data};loading=true;warning='';renderStatus();request('store',{...data,requestId:pending});if(!native){loading=false;warning='preview';render();}return pending;}
  function loadList(refresh=false,append=false){if(!append){page=1;if(!refresh){items=[];popular=[];loaded=false;}}detail=null;detailUrl='';controls();send({op:'list',query,tv,previews,page,refresh});render();}
  function details(url){selectedUrl=url;savedScroll=body.scrollTop;detailUrl=url;detail=null;controls();send({op:'detail',url});render();body.scrollTop=0;toolbar.querySelector('button')?.focus({preventScroll:true});}
  function renderStatus(){if(!status)return;const notes=[];if(loading)notes.push(tr('Loading apps…'));if(cached&&savedAt)notes.push(tr('Saved on {0}',new Intl.DateTimeFormat(globalThis.ThuisI18n?.formatLocale||'en',{day:'numeric',month:'short',hour:'2-digit',minute:'2-digit'}).format(new Date(savedAt))));if(warning)notes.push(warning==='preview'?tr('The TV app loads the live APKMirror catalogue.'):errorText(warning));status.textContent=notes.join(' · ');status.classList.toggle('store-warning',!!warning);}
  function picture(url,name,cls){const box=el('div',cls);const fallback=el('span','store-image-fallback','▦');fallback.setAttribute('aria-hidden','true');box.append(fallback);url=localImage(url);if(url){const img=el('img');img.src=url;img.alt=name;img.loading='lazy';img.decoding='async';img.addEventListener('load',()=>{fallback.hidden=true;});img.addEventListener('error',()=>img.remove(),{once:true});box.append(img);}return box;}
  function card(item){const b=button('','detail','store-card');b.dataset.url=item.url;b.dataset.id=item.appUrl||item.url;b.setAttribute('aria-label',item.title||item.name);b.append(picture(item.image,item.name||item.title,'store-icon'),el('strong','',item.name||item.title),el('span','store-publisher',item.developer||'APKMirror'),el('small','',item.version||''));return b;}
  function shelf(title,subtitle,data,id){if(!data.length)return;const section=el('section','store-shelf'),heading=el('div','store-section-heading');heading.append(el('h2','',title));if(subtitle)heading.append(el('span','',subtitle));const row=el('div','store-row');row.dataset.zone=id;for(const item of data)row.append(card(item));section.append(heading,row);body.append(section);}
  function empty(){const box=el('div','store-empty');box.append(el('h2','',loading?tr('Finding your next app…'):warning?tr('Apps are not available right now'):tr('No apps found')),el('p','',loading?tr('App details and images are saved on this TV for next time.'):query?tr('Try a different name or include all Android apps.'):tr('You can retry or visit APKMirror.')));if(loading){const skeleton=el('div','store-skeletons');skeleton.setAttribute('aria-hidden','true');for(let i=0;i<6;i++)skeleton.append(el('div'));box.append(skeleton);}else{const actions=el('div','store-actions');actions.dataset.zone='storeEmpty';actions.append(button(tr('Search apps'),'search'),button(tr('Try again'),'refresh'),button(tr('Open APKMirror'),'source'));box.append(actions);}body.append(box);}
  function render(){if(!body)return;const scroll=body.scrollTop,rows=[...body.querySelectorAll('.store-row,.store-gallery')].map(n=>[n.dataset.zone,n.scrollLeft]);preserveFocus(()=>{
   body.replaceChildren();renderStatus();
   if(detailUrl){if(detail)renderDetail();else empty();renderTransfer();return;}
   if(!items.length&&!popular.length){empty();renderTransfer();return;}
   if(mode==='discover'){
    shelf(tv?tr('New for TV'):tr('New on APKMirror'),tr('Latest releases · one tile per app'),items,'storeNew');
    if(hasMore){const more=button(tr('More new apps'),'more');more.dataset.zone='storeMore';body.append(more);}
    shelf(tr('Popular on APKMirror'),tr('All Android apps · last 7 days'),popular,'storePopular');
   }else{body.append(el('h2','store-results-title',query?tr('Results for “{0}”',query):tv?tr('New for TV'):tr('New on APKMirror')));if(!tv)body.append(el('p','store-note',tr('Phone apps may need touch controls and may not work on TV.')));const grid=el('div','store-grid');grid.dataset.zone='storeResults';items.forEach(item=>grid.append(card(item)));body.append(grid);if(hasMore){const more=button(loading?tr('Loading apps…'):tr('Load more apps'),'more');more.disabled=loading;more.dataset.zone='storeMore';body.append(more);}}
   body.append(el('p','store-attribution',tr('App information and downloads: APKMirror. Not affiliated with APKMirror.')));renderTransfer();
  });body.scrollTop=scroll;for(const [zone,x]of rows){const row=[...body.querySelectorAll('[data-zone]')].find(n=>n.dataset.zone===zone);if(row)row.scrollLeft=x;}}
  function bestVariant(data){return [...(data.variants||[])].filter(v=>v.compatible).sort((a,b)=>(a.bundle?1:0)-(b.bundle?1:0)||(a.dpi==='nodpi'?-1:0)-(b.dpi==='nodpi'?-1:0))[0];}
  function renderDetail(){
   const d=detail,hero=el('section','store-detail-hero'),copy=el('div');hero.append(picture(d.image,d.title,'store-detail-icon'));copy.append(el('span','store-brandline',d.developer||'APKMirror'),el('h1','',d.title),el('p','store-detail-meta',[d.category,d.tv?tr('TV support listed by APKMirror'):tr('TV support not confirmed'),d.installedVersion?tr('Installed: {0}',d.installedVersion):''].filter(Boolean).join(' · ')));hero.append(copy);body.append(hero);
   const actions=el('div','store-actions');actions.dataset.zone='storeDetailActions';const best=bestVariant(d);
   if(d.canOpen){const open=button(tr('Open app'),'openApp','store-primary');open.dataset.package=d.package;actions.append(open);}
   if(best){const get=button(tr('Install'),'download','store-primary');get.dataset.url=best.url;get.disabled=['preparing','downloading','installing','confirm'].includes(transfer.status);actions.append(get);if(d.variants.filter(v=>v.compatible).length>1)actions.append(button(tr('Other versions'),'variants'));}
   else if(d.releases?.length){const next=button(tr('View latest release'),'release','store-primary');next.dataset.url=d.releases[0].url;actions.append(next);}
   actions.append(button(tr('View on APKMirror'),'source'));body.append(actions);
   if(best)body.append(el('p','store-note',best.bundle?tr('Home installs all parts of this app together. Android asks you to confirm.'):tr('The download is checked against APKMirror’s checksum. Android asks you to confirm installation.')));
   else if(d.variants?.length)body.append(el('p','store-note',tr('No compatible download was found for this TV. Check other releases on APKMirror.')));
   if(!d.tv)body.append(el('p','store-note',tr('Phone apps may need touch controls and may not work on TV.')));
   const gallery=el('div','store-gallery');gallery.dataset.zone='storeGallery';(d.screenshots||[]).filter(localImage).forEach((url,i)=>{const b=button('','screenshot','store-shot');b.dataset.image=url;b.dataset.index=i;b.setAttribute('aria-label',tr('Screenshot {0}',i+1));b.append(picture(url,'','store-shot-image'));gallery.append(b);});if(gallery.childNodes.length)body.append(gallery);
   if(d.description){body.append(el('h2','',tr('About this app')));const summary=el('p','store-description focusable',d.description);summary.tabIndex=0;summary.dataset.zone='storeDescription';body.append(summary);}
   body.append(el('p','store-attribution',tr('Descriptions are provided by the publisher. Availability, subscriptions and Google services requirements vary by app.')));
  }
  function options(){const m=modal(tr('App filters'),tr('Filter new releases and search results. The popular list covers all Android apps.'));m.append(setting(tr('TV apps only'),tr('Uses APKMirror’s Android TV filter.'),tv,'store:tv'),setting(tr('Preview releases'),tr('Include beta, alpha and nightly versions.'),previews,'store:previews'),modalButton(tr('Done'),'close'));focusModal();}
  function keyboard(){searchDraft=query;const m=modal(tr('Search apps'),tr('Search APKMirror by app name or developer.'));m.classList.add('store-keyboard-modal');
   const input=el('input','store-query focusable');input.id='storeQuery';input.type='text';input.inputMode='none';input.maxLength=100;input.value=searchDraft;input.setAttribute('aria-label',tr('App name'));input.dataset.zone='storeQuery';input.addEventListener('input',()=>searchDraft=input.value);m.append(input);
   const grid=el('div','store-keyboard');grid.dir='ltr';grid.dataset.zone='storeKeyboard';for(const key of 'abcdefghijklmnopqrstuvwxyz0123456789'){const b=button(key,'key','keyboard-key');b.dataset.key=key;grid.append(b);}m.append(grid);
   const tools=el('div','store-actions');tools.dataset.zone='storeKeys';tools.append(button(tr('Space'),'space'),button(tr('Delete'),'delete'),button(tr('Clear'),'clear'));m.append(tools);
   const actions=el('div','modal-actions');actions.append(modalButton(tr('Search'),'store:submit',true),modalButton(tr('Cancel'),'close'));m.append(actions);focusModal('store:key');
  }
  function updateDraft(){const input=document.getElementById('storeQuery');if(input)input.value=searchDraft;}
  function about(){const m=modal(tr('Apps from APKMirror'),tr('Browse APKMirror in the style of your launcher. No account is required.'));m.append(el('p','',tr('Pages and images are cached locally. Searching and downloading contact APKMirror directly. Website scripts and advertising are not loaded.')),el('p','',tr('The built-in installer supports APK and APKM files. You choose each installation and Android asks for confirmation.')),el('p','',tr('Some apps require Google Play, a subscription or a different Android version. A download does not guarantee TV support.')),modalButton(tr('Done'),'close'));focusModal();}
  function versions(){const m=modal(tr('Choose a download'),tr('Compatible variants are listed first.'));[...(detail.variants||[])].sort((a,b)=>Number(b.compatible)-Number(a.compatible)).forEach(v=>{const b=setting(v.version,[v.arch,v.android,v.dpi,v.bundle?'APKM':'APK'].join(' · '),v.compatible?tr('Compatible'):tr('Not compatible'),'store:download');b.dataset.url=v.url;b.disabled=!v.compatible;m.append(b);});m.append(modalButton(tr('Back'),'close'));focusModal();}
  function confirmDownload(url){const variant=(detail?.variants||[]).find(v=>v.url===url&&v.compatible);if(!variant)return;const m=modal(tr('Install {0}?',detail.title),tr('Source: APKMirror'));m.append(el('p','',tr('The app will be downloaded, checked and prepared. Confirm the installation in Android when prompted.')));const actions=el('div','modal-actions'),b=modalButton(tr('Download and install'),'store:confirmDownload',true);b.dataset.url=url;actions.append(b,modalButton(tr('Cancel'),'close'));m.append(actions);focusModal();}
  function renderTransfer(){if(!transferBox)return;for(const b of body.querySelectorAll('[data-action="store:download"]'))b.disabled=['preparing','downloading','installing','confirm'].includes(transfer.status);transferBox.replaceChildren();transferBox.hidden=transfer.status==='idle';if(transferBox.hidden)return;
   const t=transfer,copy=el('div'),titles={preparing:tr('Preparing download…'),downloading:tr('Downloading…'),ready:tr('Ready to install'),installing:tr('Preparing installation…'),permission:tr('Allow installation from Home in Android settings, then return to continue.'),confirm:tr('Confirm the installation in Android.'),installed:tr('App installed'),cancelled:tr('Download cancelled.'),error:errorText(t.error)};copy.append(el('strong','',titles[t.status]||tr('Download')));
   if(t.status==='downloading'||t.status==='installing'){const progress=el('progress');progress.max=100;if(t.percent>=0)progress.value=t.percent;progress.setAttribute('aria-label',tr('Download progress'));copy.append(progress);}
   if(t.title)copy.append(el('span','store-transfer-title',t.title));transferBox.append(copy);
   if(['preparing','downloading'].includes(t.status))transferBox.append(button(tr('Cancel'),'cancelDownload'));
   else if(['ready','permission'].includes(t.status))transferBox.append(button(t.status==='permission'?tr('Open Android settings'):tr('Install'),'install','store-primary'));
   else if(['installing','confirm'].includes(t.status)){}
   else{if(t.status==='installed'&&t.package){const open=button(tr('Open app'),'openApp','store-primary');open.dataset.package=t.package;transferBox.append(open);}if(t.status==='error'){const source=button(tr('View on APKMirror'),'source');source.dataset.url=t.url||detailUrl;transferBox.append(source);}transferBox.append(button(tr('Dismiss'),'dismissTransfer'));}
  }
  function back(){if(!isOpen()||state.modal)return false;if(detailUrl){detail=null;detailUrl='';pending='';loading=false;warning='';controls();render();body.scrollTop=savedScroll;[...body.querySelectorAll('.store-card')].find(n=>n.dataset.url===selectedUrl)?.focus({preventScroll:true});return true;}if(mode!=='discover'){query='';mode='discover';loadList(false);toolbar.querySelector('button')?.focus();return true;}return ctx.returnToSetup?.()||false;}
  function handle(action,node){if(action==='store'){open();return true;}if(!action.startsWith('store:'))return false;const name=action.slice(6);if(name==='setup'){ctx.returnToSetup?.();return true;}
   if(name==='search')keyboard();else if(name==='about')about();else if(name==='options')options();else if(name==='tv'||name==='previews'){if(name==='tv')tv=!tv;else previews=!previews;try{localStorage.setItem('home-store-options',JSON.stringify({tv,previews}));}catch{}loadList(false);options();focusModal('store:'+name);}
   else if(name==='submit'){query=searchDraft.trim().slice(0,100);mode=query?'search':'discover';closeModal(true);loadList(false);focusContent();}
   else if(name==='key'||['space','delete','clear'].includes(name)){searchDraft=name==='clear'?'':name==='delete'?searchDraft.slice(0,-1):(searchDraft+(name==='space'?' ':node.dataset.key)).slice(0,100);updateDraft();}
   else if(name==='openApp')request('launchApp',{package:node.dataset.package});else if(name==='detail')details(node.dataset.url);else if(name==='release'){detailUrl=node.dataset.url;detail=null;send({op:'detail',url:detailUrl});render();}
   else if(name==='back')back();else if(name==='discover'){query='';mode='discover';loadList(false);focusContent();}
   else if(name==='more'&&!loading){mode='search';page++;controls();send({op:'list',query,tv,previews,page});}
   else if(name==='refresh'){if(detailUrl)send({op:'detail',url:detailUrl,refresh:true});else loadList(true);}
   else if(name==='source')request('store',{op:'source',url:node?.dataset.url||detailUrl||'https://www.apkmirror.com/',requestId:'source'});
   else if(name==='variants')versions();else if(name==='download')confirmDownload(node.dataset.url);
   else if(name==='confirmDownload'){closeModal(true);transfer={status:'preparing',title:detail?.title,url:node.dataset.url};renderTransfer();request('store',{op:'download',url:node.dataset.url,install:true});}
   else if(name==='cancelDownload')request('store',{op:'cancel'});else if(name==='install')request('store',{op:'install'});
   else if(name==='dismissTransfer'){transfer={status:'idle'};renderTransfer();toolbar.querySelector('button')?.focus({preventScroll:true});}
   else if(name==='screenshot'){const m=modal(tr('Screenshot {0}',Number(node.dataset.index)+1),'');m.classList.add('store-screenshot-modal');m.append(picture(node.dataset.image,'','store-large-shot'),modalButton(tr('Back'),'close'));focusModal();}
   return true;
  }
  function receive(type,payload){if(type==='storeTransfer'){const before=transfer.status;transfer={...transfer,...payload};if(isOpen()){preserveFocus(renderTransfer);if(payload.status==='installed'&&before!=='installed'){if(detailUrl)send({op:'detail',url:detailUrl});transferBox.querySelector('button')?.focus({preventScroll:true});}}return;}if(payload.requestId==='source'){if(payload.error)toast(errorText(payload.error));return;}if(payload.requestId!==pending)return;
   loading=!!payload.refreshing;warning=payload.error||payload.warning||'';cached=!!payload.cached;savedAt=payload.savedAt||0;
   if(!payload.error){if(payload.op==='detail')detail=payload;else{const list=payload.items||[];if((payload.page||1)===1){items=list;popular=payload.popular||[];}else{const seen=new Set(items.map(i=>i.appUrl||i.url));for(const item of list)if(!seen.has(item.appUrl||item.url)){items.push(item);seen.add(item.appUrl||item.url);}}hasMore=!!payload.hasMore&&page<100&&items.length<160;loaded=true;}}
   if(isOpen())render();
  }
  function navigate(key){if(!isOpen()||state.modal)return false;const active=document.activeElement;if(active?.matches('.store-description')&&(key==='ArrowUp'||key==='ArrowDown')){const max=active.scrollHeight-active.clientHeight,dir=key==='ArrowDown'?1:-1;if(dir>0&&active.scrollTop<max-1||dir<0&&active.scrollTop>0){active.scrollTop+=dir*active.clientHeight*.7;return true;}}return false;}
  function resume(){if(isOpen()&&detailUrl)send({op:'detail',url:detailUrl});}
  return{open,handle,receive,back,navigate,resume,snapshot:()=>({pending,lastRequest,query,tv,previews,page,mode,detailUrl,loading,items:items.length})};
 }};
})();
