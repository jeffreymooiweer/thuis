/* UI copy is translated at its source; provider data and protocol values are unchanged. */
var tr = (key,...values) => globalThis.ThuisI18n ? globalThis.ThuisI18n.t(key,...values) : key.replace(/\{(\d+)\}/g,(_,i)=>String(values[+i]??""));
/* A shared, read-only browser for personal media servers. Credentials stay native. */
window.ThuisBrowse={create(ctx){
  'use strict';
  const {state,setup,native,el,request,card,detailBase,modal,modalButton,setting,focusModal,closeModal,setView,focusContent,preserveFocus,toast,revealFocus}=ctx;
  const liveManager=ThuisLiveTv.create(ctx),TV=window.ThuisLiveText;
  const $=id=>document.getElementById(id),names=ThuisConfig.names,providers=ThuisConfig.providers,C=ThuisCore;
  const media=new Map(),pending=new Map(),lanes=new Map();let serial=0,lib=null,libStamp='',detail=null,detailTrail=[],detailEpoch=0,detailRestore=null,searchTimer,searchEpoch=0,searchReturn=null;
  let searchState={query:'',filter:'all',provider:'all',items:[],catalogue:[],debouncing:false,catalogNext:-1,catalogLoading:false,catalogNotice:'',errors:[],loading:0},live={provider:'all',offset:0,hours:0,tab:'guide',data:null,pages:{},categories:{},epoch:0,query:'',group:'',favoritesOnly:false};
  let watchlist=readStorage('thuis-watchlist',[]),history=readStorage('thuis-search-history',[]);
  if(!Array.isArray(watchlist))watchlist=[];watchlist=watchlist.filter(m=>m&&typeof m.id==='string'&&providers.includes(m.provider)).slice(0,200);
  if(!Array.isArray(history))history=[];history=history.filter(s=>typeof s==='string'&&s.length<=120).slice(0,8);
  function readStorage(key,fallback){try{return JSON.parse(localStorage.getItem(key)||JSON.stringify(fallback));}catch(e){return fallback;}}
  function saveStorage(key,value){try{localStorage.setItem(key,JSON.stringify(value));return true;}catch(e){toast(tr("Opslaan is niet gelukt. De opslag van je tv is mogelijk vol."));return false;}}
  function button(label,action,data={},cls='text-button'){const b=el('button',cls+' focusable',label);b.dataset.action=action;Object.assign(b.dataset,data);return b;}
  function zone(tag,cls,id){const n=el(tag,cls);if(id){n.id=id;n.dataset.zone=id;}return n;}
  function img(src,cls=''){const i=el('img',cls);i.src=src;i.alt='';i.loading='lazy';return i;}
  function remember(items){for(const m of items||[])media.set(m.id,m);if(media.size>3000){const keep=new Set([...(lib?.items||[]),...searchState.items,...watchlist,...state.recent,...state.continuing].map(m=>m.id));for(const id of media.keys())if(!keep.has(id)){media.delete(id);if(media.size<=2200)break;}}}
  function catalogId(m){return (m.provider||'plex')==='plex'?(m.ratingKey||(m.nativeId||m.id||'').split(':').pop()):(m.nativeId||m.id);}
  function item(id){return media.get(id)||watchlist.find(m=>m.id===id);}
  function available(){const out=[];for(const p of providers){const s=setup.sources[p];if(s?.status!=='disconnected'&&(s?.status==='connected'||s?.libraries?.length)){const selected=setup.layout().libraries[p];for(const l of s.libraries||[])if(!selected?.length||selected.includes(l.id))out.push({...l,provider:p});}}return out;}
  function connected(){return providers.filter(p=>setup.sources[p]?.status!=='disconnected'&&(setup.sources[p]?.status==='connected'||setup.sources[p]?.libraries?.length));}
  function query(provider,op,params,lane,callback){
    const id='browse_'+(++serial);lanes.set(lane,id);const timer=setTimeout(()=>{const p=pending.get(id);pending.delete(id);if(p&&lanes.get(lane)===id)callback({error:op==='live'?tr("De server reageert niet. Probeer het opnieuw."):tr("De server reageert niet op tijd. Probeer het opnieuw.")});},op==='live'?100000:30000);
    pending.set(id,{callback,lane,timer});request('catalog',{provider,op,...params,requestId:id,lane});
    return id;
  }
  function receive(data){const p=pending.get(data.requestId);if(!p)return;clearTimeout(p.timer);pending.delete(data.requestId);if(lanes.get(p.lane)!==data.requestId)return;remember(data.items);p.callback(p.lane.startsWith('live-')?TV.response(data):data);}
  function stale(lane){lanes.delete(lane);}
  function status(root,title,description,action,label){const box=el('div','catalog-empty');box.append(el('h2','',title),el('p','',description||''));if(action)box.append(button(label||tr("Opnieuw proberen"),action));root.append(box);}
  function saveFocus(root){const a=document.activeElement;return {id:a?.dataset.id,action:a?.dataset.action,key:a?.dataset.key,scroll:root.scrollTop};}
  function restoreFocus(root,saved){requestAnimationFrame(()=>{root.scrollTop=saved.scroll;const all=[...root.querySelectorAll('.focusable')],n=all.find(n=>saved.id?n.dataset.id===saved.id:n.dataset.action===saved.action&&(!saved.key||n.dataset.key===saved.key))||(saved.key?all.find(n=>n.dataset.key===saved.key):null);n?.focus({preventScroll:true});});}
  function libraryParams(){return {libraryId:lib.libraryId,id:lib.id||'',offset:lib.offset||0,sort:lib.sort,descending:!!lib.descending,filter:lib.op==='browse'?lib.filter:'all',genre:lib.op==='browse'?(lib.genre||''):'',year:lib.op==='browse'?(lib.year||''):''};}
  function initLibrary(){if($('catalogTabs'))return;const head=$('libraryView').querySelector('.page-title');head.classList.add('catalog-heading');head.querySelector('h1').textContent=tr("Bibliotheek");head.querySelector('p').textContent='';
    const source=button(tr("Kies een bibliotheek"),'browse:sources');source.id='catalogSource';head.append(source);
    const tabs=zone('div','catalog-tabs','catalogTabs');for(const [key,title]of [['browse',tr("Alle titels")],['collections',tr("Collecties")]])tabs.append(button(title,'browse:tab',{tab:key}));head.after(tabs);
    const tools=zone('div','catalog-tools','catalogTools');tools.append(button(tr("Alles"),'browse:filter'),button(tr("Titel ↑"),'browse:sort'),button(tr("Meer ···"),'browse:libraryMore'));$('libraryToolbar').prepend(tools);
    const crumb=zone('div','catalog-breadcrumb','catalogCrumb');tabs.after(crumb);$('libraryView').classList.add('catalog-scroll');
  }
  function refreshLibrary(){initLibrary();const libs=available(),stamp=JSON.stringify(libs.map(l=>[l.provider,l.id,l.name]));
    if(stamp!==libStamp){libStamp=stamp;renderRail(libs);if(lib&&!libs.some(l=>l.provider===lib.provider&&l.id===lib.libraryId)&&!state.demo){lib=null;stale('library');if(state.view==='library')openLibrary(null,!!state.modal);}}
    if(!lib){renderDemoLibrary();return true;}return true;
  }
  function renderRail(){ $('railLibraries').replaceChildren(); }
  function renderDemoLibrary(){if(lib)return;const all=C.unique([...state.continuing,...state.recent]);remember(all);const hits=all.filter(m=>state.libraryFilter==='all'||(state.libraryFilter==='movies'?m.type==='movie':['episode','show','series','season'].includes(m.type)));
    $('libraryGrid').replaceChildren(...hits.map(m=>card(m,true)));$('libraryCount').textContent=tr("{0} titels", hits.length);$('catalogSource').textContent=state.demo?tr("Voorbeeldbibliotheek"):tr("Kies een bibliotheek");$('catalogTabs').hidden=!available().length;$('catalogTools').hidden=true;$('catalogCrumb').hidden=true;$('libraryToolbar').querySelector('.library-filters').hidden=false;
    document.querySelectorAll('[data-action=libraryFilter]').forEach(b=>{b.classList.toggle('selected',b.dataset.filter===state.libraryFilter);b.setAttribute('aria-pressed',String(b.dataset.filter===state.libraryFilter));});
    if(!hits.length)status($('libraryGrid'),tr("Je bibliotheek"),tr("Koppel Plex, Emby of Jellyfin om hier door je films en series te bladeren."),'services',tr("Mediadiensten"));
  }
  function openLibrary(selection,keepDialog=false){if(state.modal&&!keepDialog)closeModal(true);detail=null;detailTrail=[];setView('library');initLibrary();const libs=available();
    if(selection||(!lib&&libs.length)){const chosen=selection||libs[0];lib={provider:chosen.provider,libraryId:chosen.id,name:chosen.name,op:'browse',sort:'title',filter:'all',genre:'',year:'',items:[],offset:0,next:-1,total:0,trail:[]};loadLibrary();}
    else if(lib)paintLibrary();else renderDemoLibrary();if(!keepDialog){focusContent();if(lib)$('catalogTabs').querySelector('.selected')?.focus({preventScroll:true});}
  }
  function loadLibrary(append=false){
    if(!lib)return;const current=lib,fromGrid=$('libraryGrid').contains(document.activeElement),saved=saveFocus($('libraryView'));
    lib.loading=true;lib.error='';if(!append)lib.items=[];paintLibrary();
    const anchor=$('catalogCrumb').querySelector('.focusable')||$('catalogSource');
    if(fromGrid&&!append)anchor.focus({preventScroll:true});
    query(lib.provider,lib.op,libraryParams(),'library',data=>{
      if(lib!==current)return;const restore=fromGrid&&!append&&document.activeElement===anchor&&state.view==='library'&&!state.modal;
      lib.loading=false;lib.error=data.error||'';lib.items=append?C.unique([...lib.items,...(data.items||[])]):data.items||[];lib.next=data.next??-1;lib.total=data.total||lib.items.length;paintLibrary();
      if(restore){const nodes=[...$('libraryGrid').querySelectorAll('.focusable')];(nodes.find(n=>n.dataset.id===saved.id)||nodes[0]||anchor).focus({preventScroll:true});}
    });
  }
  function tile(m){if(m.type==='folder'||m.type==='genre'){const b=button(m.title,'browse:entry',{id:m.id},'directory-card');if(m.type==='folder'){const symbol=el('span','folder-symbol','▱');symbol.setAttribute('aria-hidden','true');b.prepend(symbol);}else b.classList.add('genre-card');return b;}
    const b=card(m,true);b.dataset.action=['collection','boxset'].includes(m.type)?'browse:entry':'media';if(m.watched){const tick=el('span','watched-mark','✓');tick.setAttribute('aria-label',tr("Bekeken"));b.querySelector('.poster').append(tick);}return b;
  }
  function paintLibrary(){if(!lib)return;preserveFocus(()=>{const source=$('catalogSource');source.textContent=lib.name+'  ·  '+names[lib.provider]+'  ⌄';source.setAttribute('aria-label',tr("Bibliotheek kiezen: {0} · {1}", lib.name, names[lib.provider]));$('catalogTabs').hidden=false;$('catalogCrumb').hidden=false;$('catalogTools').hidden=!['browse','children'].includes(lib.op);$('libraryToolbar').querySelector('.library-filters').hidden=true;
    $('catalogTabs').querySelectorAll('button').forEach(b=>{b.classList.toggle('selected',b.dataset.tab===lib.op||(lib.trail[0]?.op===b.dataset.tab));b.setAttribute('aria-pressed',String(b.classList.contains('selected')));});
    const crumb=$('catalogCrumb');crumb.replaceChildren();if(lib.trail.length){crumb.append(button('‹ '+lib.trail[lib.trail.length-1].name,'browse:up'));crumb.append(el('span','',lib.pathTitle||''));}
    const sortNames={title:tr("Titel"),recent:tr("Toegevoegd"),year:tr("Jaar"),rating:tr("Beoordeling")};const buttons=$('catalogTools').children;buttons[0].textContent=([lib.filter==='unwatched'?tr("Niet bekeken"):tr("Alles"),lib.genreName,lib.year].filter(Boolean)).join(' · ')+' ⌄';buttons[1].textContent=sortNames[lib.sort]+((lib.sort==='title')!==!!lib.descending?' ↑':' ↓');
    $('libraryCount').textContent=lib.loading?tr("Laden…"):lib.error?tr("Niet bereikbaar"):lib.total+' '+(lib.total===1?'titel':'titels');
    const grid=$('libraryGrid');grid.classList.toggle('directories',lib.op==='genres');grid.replaceChildren(...lib.items.map(tile));
    if(lib.loading&&!lib.items.length){const skeleton=el('div','catalog-skeleton');skeleton.setAttribute('role','status');skeleton.setAttribute('aria-label',tr("Bibliotheek laden"));for(let i=0;i<6;i++)skeleton.append(el('i'));grid.append(skeleton);}
    if(lib.error)status(grid,tr("Bibliotheek niet bereikbaar"),lib.error,'browse:reload');else if(!lib.loading&&!lib.items.length){const filtered=lib.filter!=='all'||lib.genre||lib.year,special=['collections','folders','children'].includes(lib.op);status(grid,filtered?tr("Geen titels bij deze filters"):special?tr("Hier staan nog geen titels"):tr("Deze bibliotheek is leeg"),filtered?tr("Probeer het zonder filters."):special?tr("Ga terug naar alle titels of kies een andere bibliotheek."):tr("Kies een andere bibliotheek of voeg titels toe via je mediadienst."),filtered?'browse:reset':special?'browse:all':'browse:sources',filtered?tr("Filters wissen"):special?tr("Alle titels"):tr("Andere bibliotheek"));}
    if(lib.next>=0&&!lib.loading)grid.append(button(tr("Meer laden"),'browse:more',{},'load-more'));
  });}
  function sourcePicker(){const m=modal(tr("Bibliotheek kiezen"),tr("Je gekoppelde bibliotheken staan hier bij elkaar."));const list=el('div','settings-list');for(const l of available())list.append(settingButton(l.name,names[l.provider],'browse:source',{provider:l.provider,id:l.id}));if(!list.children.length)list.append(settingButton(tr("Mediadienst koppelen"),tr("Plex, Emby of Jellyfin"),'services'));m.append(list,settingButton(tr("Diensten beheren"),tr("Bibliotheken toevoegen of aanpassen"),'services'),button(tr("Terug"),'close'));focusModal();}
  function libraryMore(){const m=modal(tr("Meer bibliotheekopties"),lib?.name||tr("Je bibliotheek"));m.append(settingButton(tr("Mappen bekijken"),tr("Blader volgens de mappen op je server"),'browse:folders'),settingButton(tr("Vernieuwen"),tr("Haal wijzigingen op uit deze bibliotheek"),'browse:refreshMenu'),settingButton(tr("Diensten beheren"),tr("Koppelingen en bibliotheken aanpassen"),'services'),button(tr("Terug"),'close'));focusModal();}
  function settingButton(label,description,action,data={}){const b=setting(label,description,'›',action);Object.assign(b.dataset,data);return b;}
  function filterPicker(){if(!lib)return;if(!state.modal)lib.filterFocus=saveFocus($('libraryView'));const m=modal(tr("Filter"),tr("Kies wat je wilt zien."));m.append(settingButton(tr("Alles"),tr("Alle bekeken en niet-bekeken titels"),'browse:setFilter',{value:'all'}),settingButton(tr("Niet bekeken"),tr("Titels die je nog niet hebt bekeken"),'browse:setFilter',{value:'unwatched'}),settingButton(tr("Genre"),lib.genreName||tr("Alle genres"),'browse:genres'),settingButton(tr("Jaar"),lib.year||tr("Alle jaren"),'browse:year'),settingButton(tr("Filters wissen"),'','browse:reset'),button(tr("Terug"),'close'));focusModal();}
  function sortPicker(){if(!lib)return;const m=modal(tr("Sorteren"),'');for(const [key,label]of [['title',tr("Titel")],['recent',tr("Recent toegevoegd")],['year',tr("Jaar")],['rating',tr("Beoordeling")]])m.append(settingButton(label,lib.sort===key?tr("Geselecteerd · druk om de volgorde om te keren"):'','browse:setSort',{value:key}));m.append(button(tr("Terug"),'close'));focusModal();}
  function yearPicker(){const m=modal(tr("Jaar"),tr("Laat leeg om alle jaren te tonen."));const input=el('input','search-input focusable');input.type='number';input.id='catalogYear';input.min='1880';input.max='2200';input.value=lib.year||'';input.setAttribute('aria-label',tr("Jaar"));m.append(input,button(tr("Toepassen"),'browse:applyYear'),button(tr("Terug"),'browse:filter'));focusModal();}
  function enter(m){if(!m||!lib)return;lib.trail.push({...lib,items:lib.items.slice(),trail:lib.trail.slice(),focus:saveFocus($('libraryView'))});lib.offset=0;lib.items=[];lib.pathTitle=m.title;
    if(m.type==='genre'){lib.op='browse';lib.genre=m.id;lib.genreName=m.title;lib.id='';}else {lib.op=m.type==='folder'?'folders':'children';lib.id=catalogId(m);}loadLibrary();$('libraryView').scrollTop=0;}
  function up(){if(!lib?.trail.length)return false;const previous=lib.trail[lib.trail.length-1];lib=previous;paintLibrary();restoreFocus($('libraryView'),previous.focus||{});return true;}
  function returnPoint(){if(!detail||!$('modal').classList.contains('details-modal'))return null;const saved=detail,trail=detailTrail.slice(),focus=saveFocus($('modal'));return()=>{details(saved);detailTrail=trail;detailRestore={epoch:detailEpoch,saved:focus};restoreFocus($('modal'),focus);};}
  function details(m,push=false){if(!m)return;detailRestore=null;remember([m]);if(!push)detailTrail=[];else if(detail)detailTrail.push({item:detail,focus:saveFocus($('modal'))});detail=m;const epoch=++detailEpoch;detailBase(m);augmentDetail(m);if(!native||state.demo)return;
    query(m.provider||'plex','detail',{id:catalogId(m),itemId:m.id,libraryId:m.libraryId||''},'detail',data=>{if(epoch!==detailEpoch||!state.modal||!$('modal').classList.contains('details-modal'))return;if(data.items?.[0]){detail={...m,...data.items[0]};remember([detail]);ThuisTitleArt.render($('modalTitle'),detail);const summary=$('modal').querySelector('.detail-summary');summary.textContent=detail.summary||summary.textContent;updateDetailExtras(detail);}else if(data.error)$('detailExtraStatus').textContent=tr("Aanvullende informatie is momenteel niet beschikbaar.");});
  }
  function augmentDetail(m){const actions=$('modal').querySelector('.modal-actions'),save=button(watchlist.some(x=>x.id===m.id)?tr("✓ Op je kijklijst"):tr("+ Kijklijst"),'browse:save',{id:m.id},'pill secondary');save.setAttribute('aria-pressed',String(watchlist.some(x=>x.id===m.id)));actions.insertBefore(save,actions.lastChild);actions.insertBefore(button(tr("Meer"),'browse:detailMore',{id:m.id},'pill secondary'),actions.lastChild);
    const extra=el('div','detail-extra');extra.id='detailExtraStatus';$('modal').querySelector('.detail-content').append(extra);
    if(['show','series','season'].includes(m.type)){const shelf=el('section','detail-children');shelf.id='detailChildren';shelf.append(el('h3','',m.type==='season'?tr("Afleveringen"):tr("Seizoenen")));const row=zone('div','media-row','detailChildRow');shelf.append(row);$('modal').append(shelf);$('modal').classList.add('has-children');if(native&&!state.demo){row.append(el('p','',tr("Laden…")));const epoch=detailEpoch;query(m.provider||'plex','children',{id:catalogId(m),itemId:m.id,libraryId:m.libraryId||''},'children',data=>{if(detailEpoch!==epoch||!$('detailChildRow'))return;renderChildren(data,m);});}else status(row,tr("Geen afleveringen in dit voorbeeld"),tr("Op de tv verschijnen hier seizoenen en afleveringen van je server."));}
    updateDetailExtras(m);
  }
  function renderChildren(data,parent){const row=$('detailChildRow');row.replaceChildren();for(const child of data.items||[]){const b=card({...child,title:child.itemTitle||child.subtitle||child.title,cardArt:child.type==='episode'?(child.thumb||child.cardArt):child.cardArt},child.type!=='episode');b.dataset.action='browse:child';b.classList.toggle('child-poster',child.type!=='episode');row.append(b);}if(data.error)status(row,tr("Afleveringen niet beschikbaar"),data.error,'browse:retryChildren');else if(!row.children.length)status(row,tr("Geen afleveringen"),tr("Deze titel heeft nog geen beschikbare seizoenen of afleveringen."));if(data.next>=0)row.append(button(tr("Meer laden"),'browse:moreChildren',{offset:data.next,id:catalogId(parent),provider:parent.provider||'plex'}));if(detailRestore?.epoch===detailEpoch){restoreFocus($('modal'),detailRestore.saved);detailRestore=null;}}
  function updateDetailExtras(m){const root=$('detailExtraStatus');if(!root)return;root.replaceChildren();const meta=[m.contentRating,m.rating?'★ '+Number(m.rating).toFixed(1):'',m.watched?tr("Bekeken"):''].filter(Boolean);if(meta.length)root.append(el('div','detail-facts',meta.join('  ·  ')));if(m.cast?.length)root.append(el('p','detail-cast',m.cast.slice(0,5).map(x=>x.name).join('  ·  ')));}
  function detailMore(m){const previous=m;const sheet=modal(tr("Meer over {0}", m.title),'');sheet.append(settingButton(tr("Cast en makers"),tr("De mensen achter deze titel"),'browse:cast',{id:m.id}),settingButton(tr("Media-informatie"),tr("Beschikbare beeld- en geluidsversies"),'browse:versions',{id:m.id}),button(tr("Terug naar titel"),'browse:detailReturn',{id:previous.id}));focusModal();}
  function toggleSave(m){if(!m)return;const exists=watchlist.some(x=>x.id===m.id);const next=exists?watchlist.filter(x=>x.id!==m.id):[{...m,provider:m.provider||'plex'},...watchlist].slice(0,200);if(!saveStorage('thuis-watchlist',next))return;watchlist=next;const b=$('modal').querySelector('[data-action="browse:save"]');if(b){b.textContent=exists?tr("+ Kijklijst"):tr("✓ Op je kijklijst");b.setAttribute('aria-pressed',String(!exists));}if(state.view==='watchlist')paintWatchlist();toast(exists?tr("Van je kijklijst verwijderd"):tr("Aan je kijklijst toegevoegd"));}
  function openWatchlist(){detail=null;detailTrail=[];if(state.modal)closeModal(true);setView('watchlist');paintWatchlist();focusContent();}
  function paintWatchlist(){const root=$('watchlistView');root.replaceChildren();const h=el('div','catalog-heading');h.append(el('h1','',tr("Mijn kijklijst")),el('p','',tr("Films en series voor later. Opgeslagen op deze tv.")));root.append(h);const grid=zone('div','library-grid','watchlistGrid');remember(watchlist);for(const m of watchlist)grid.append(card(m,true));root.append(grid);if(!watchlist.length)status(grid,tr("Bewaar voor later"),tr("Kies + Kijklijst bij een film of serie om die hier te bewaren."),'library',tr("Naar de bibliotheek"));}
  function search(){detail=null;detailTrail=[];searchReturn=null;if(state.modal)closeModal(true);setView('search');buildSearch();paintSearch();$('tvKeyboard').firstChild.focus({preventScroll:true});}
  function buildSearch(){if($('searchKeyboard'))return;const root=$('searchView');root.replaceChildren();const column=zone('div','keyboard-column','searchKeyboard');column.dataset.navColumn='keyboard';const top=zone('div','search-entry','searchEntry');top.dataset.navBand='searchHeading';const input=el('input','focusable');input.id='searchInput';input.type='search';input.inputMode='none';input.addEventListener('blur',()=>input.inputMode='none');input.autocomplete='off';input.maxLength=120;input.placeholder=tr("Titel, acteur of regisseur");input.setAttribute('aria-label',tr("Zoek een film, serie, persoon of app"));input.value=searchState.query;input.addEventListener('input',()=>searchChanged(input.value));const options=button('','browse:searchSources',{},'search-options');options.setAttribute('aria-label',tr("Zoekopties en bronnen"));options.innerHTML='<svg viewBox="0 0 24 24"><path d="M3 6h9m5 0h4M3 18h4m5 0h9"/><circle cx="14" cy="6" r="3"/><circle cx="10" cy="18" r="3"/></svg>';top.append(input,options);column.append(top);
    const keys=zone('div','tv-keyboard','tvKeyboard');for(const ch of 'abcdefghijklmnopqrstuvwxyz1234567890')keys.append(button(ch,'browse:key',{key:ch},'keyboard-key'));column.append(keys);const controls=zone('div','keyboard-controls','keyboardControls');controls.append(button(tr("Spatie"),'browse:key',{key:' '},'keyboard-key'),button('⌫','browse:key',{key:'backspace'},'keyboard-key'),button(tr("Wissen"),'browse:key',{key:'clear'},'keyboard-key'));column.append(controls,button(tr('Ander toetsenbord'),'browse:systemKeyboard',{},'text-button system-keyboard'));
    const historyNode=zone('div','search-history','searchHistory');column.append(historyNode);root.append(column);const results=el('div','search-stage');results.dataset.navColumn='results';const tabs=zone('div','catalog-tabs','searchTabs');tabs.dataset.navBand='searchHeading';for(const [value,title]of [['all',tr("Alles")],['movie',tr("Films")],['series',tr("Series")],['episode',tr("Afleveringen")],['person',tr("Personen")],['app',tr("Apps")]])tabs.append(button(title,'browse:searchFilter',{value}));results.append(tabs);const statusNode=el('p','search-status');statusNode.id='searchStatus';statusNode.setAttribute('role','status');const grid=zone('div','search-grid','searchResults');const reset=button(tr("Wis filters"),'browse:resetSearch');reset.id='searchReset';reset.hidden=true;results.append(statusNode,reset,grid);root.append(results);renderHistory();}
  function renderHistory(){const root=$('searchHistory');if(!root)return;root.replaceChildren();for(const term of history)root.append(button('↶  '+term,'browse:history',{query:term}));if(history.length)root.append(button(tr("Zoekgeschiedenis wissen"),'browse:clearHistory'));}
  function searchChanged(value){searchState.query=value.slice(0,120);$('searchInput').value=searchState.query;clearTimeout(searchTimer);searchEpoch++;for(const p of providers)stale('search-'+p);ctx.discovery()?.cancelSearch();searchState.items=[];searchState.catalogue=[];searchState.catalogNext=-1;searchState.catalogLoading=false;searchState.catalogNotice='';searchState.errors=[];searchState.loading=0;
    searchState.debouncing=!!searchState.query.trim() && searchState.filter!=='app';paintSearch();
    if(searchState.debouncing)searchTimer=setTimeout(runSearch,250);
  }
  function catalogueSearch(page=1){if(searchState.catalogLoading)return;const term=searchState.query.trim(),epoch=searchEpoch;if(term.length<2||!['all','catalogue'].includes(searchState.provider))return;searchState.catalogLoading=true;paintSearch();ctx.discovery()?.search(term,page,data=>{if(epoch!==searchEpoch)return;searchState.catalogLoading=false;if(data.error){searchState.errors.push(tr("Catalogus"));searchState.catalogNotice=data.error;}else{searchState.catalogue=page>1?C.unique([...searchState.catalogue,...data.items||[]]):data.items||[];searchState.catalogNext=data.next??-1;searchState.catalogNotice=data.unconfigured?(data.mode==='off'?tr("Zoeken in de catalogus staat uit. Je ziet alleen je bibliotheken."):tr("Koppel een catalogus om films, series en personen buiten je bibliotheken te vinden.")):data.limited?tr("Ombi geeft een beperkt aantal resultaten terug. Verfijn je zoekopdracht voor gerichtere resultaten."):'';}paintSearch();});}
  function runSearch(){searchState.debouncing=false;const term=searchState.query.trim(),epoch=searchEpoch;if(!term)return;const sources=connected().filter(p=>searchState.provider==='all'||searchState.provider===p);if(!native||state.demo){searchState.items=C.unique([...state.recent,...state.continuing]).filter(m=>[m.title,m.subtitle,...m.genres||[]].join(' ').toLowerCase().includes(term.toLowerCase()));paintSearch();catalogueSearch();return;}
    searchState.loading=sources.length;paintSearch();catalogueSearch();for(const p of sources)query(p,'search',{query:term,libraryIds:setup.layout().libraries[p]||[]},'search-'+p,data=>{if(epoch!==searchEpoch)return;searchState.loading--;if(data.error)searchState.errors.push(names[p]);else {const selected=setup.layout().libraries[p];searchState.items=C.unique([...searchState.items,...(data.items||[]).filter(m=>!selected?.length||selected.includes(m.libraryId))]);}paintSearch();});}
  function paintSearch(){if(!$('searchResults'))return;const results=$('searchResults'),current=saveFocus(results),focused=results.contains(document.activeElement),q=searchState.query.trim().toLowerCase();let items=searchState.items;
    if(!q)items=C.unique([...state.continuing,...state.recent]).slice(0,12);
    items=items.filter(m=>searchState.provider==='all'||(m.provider||'plex')===searchState.provider);
    const merged=ThuisSearchModel.merge(items,['all','catalogue'].includes(searchState.provider)?searchState.catalogue:[]),type=m=>['show','series','season','tv'].includes(m.type)?'series':m.type;
    const list=merged.filter(m=>searchState.filter==='all'||type(m)===searchState.filter),apps=state.apps.filter(a=>q?a.name.toLowerCase().includes(q):!setup.layout().hiddenApps.includes(a.package));
    results.replaceChildren();remember(list);ctx.discovery()?.remember(list);for(const m of list){if(m.catalogKey){results.append(ctx.discovery().tile(m));continue;}const b=button('','media',{id:m.id,key:ThuisSearchModel.key(m)},'search-result');if(m.posterArt||m.art||m.thumb)b.append(img(m.type==='episode'?(m.thumb||m.cardArt||m.art):(m.posterArt||m.art||m.thumb)));else b.append(el('div','search-image-placeholder','▷'));const copy=el('div');copy.append(el('strong','',m.type==='episode'?m.itemTitle||m.title:m.title),el('span','',[m.subtitle,m.year].filter(Boolean).join(' · ')),el('small','',(m.libraryCopies||[m]).map(m=>names[m.provider||'plex']).filter((v,i,a)=>a.indexOf(v)===i).join(' · ')));b.append(copy);results.append(b);}
    if(searchState.provider==='all'&&['all','app'].includes(searchState.filter))for(const a of (q?apps:apps.slice(0,4))){const b=button('','app',{package:a.package},'search-result app-result');if(a.icon)b.append(img(a.icon));else b.append(el('div','search-image-placeholder',a.name.slice(0,1)));const copy=el('div');copy.append(el('strong','',a.name),el('span','',tr("App")));b.append(copy);results.append(b);}
    const n=list.length+(searchState.provider==='all'&&['all','app'].includes(searchState.filter)?(q?apps.length:Math.min(apps.length,4)):0),loading=searchState.filter!=='app'&&(searchState.debouncing||searchState.loading||searchState.catalogLoading);
    $('searchStatus').textContent=loading?tr("Bibliotheken en catalogus doorzoeken…"):!q?tr("Zoek een titel, acteur, regisseur of app"):tr("{0} resultaten{1}", n, searchState.errors.length?' · '+tr('{0} niet beschikbaar',[...new Set(searchState.errors)].join(', ')):'');
    $('searchTabs').querySelectorAll('button').forEach(b=>{const selected=b.dataset.value===searchState.filter;b.classList.toggle('selected',selected);b.setAttribute('aria-pressed',String(selected));});const filtered=searchState.provider!=='all'||searchState.filter!=='all';$('searchReset').hidden=!filtered;if(filtered)$('searchStatus').textContent+=' · '+(searchState.provider==='catalogue'?tr("Buiten je bibliotheken"):names[searchState.provider]||tr("Alle bronnen"))+(['all'].includes(searchState.filter)?'':' · '+({movie:tr("Films"),series:tr("Series"),episode:tr("Afleveringen"),person:tr("Personen"),app:tr("Apps")})[searchState.filter]);
    if(searchState.catalogNext>=0) {const more=button(tr("Meer catalogusresultaten"),'browse:catalogueMore',{},'load-more');more.disabled=searchState.catalogLoading;results.append(more);}
    if(q&&searchState.catalogNotice){const note=el('div','search-catalogue-note');note.append(el('p','',searchState.catalogNotice),button(tr("Catalogusinstellingen"),'discoverySettings'));results.append(note);}
    if(!n&&!loading)status(results,tr("Geen resultaten"),searchState.errors.length?tr("Een of meer bronnen zijn niet bereikbaar."):tr("Probeer een andere titel, persoon of filter."),searchState.errors.length?'browse:searchRetry':filtered?'browse:resetSearch':null,searchState.errors.length?tr("Opnieuw proberen"):tr("Wis filters"));
    if(focused)restoreFocus(results,current);
  }
  function searchSources(){const m=modal(tr("Zoekopties"),tr("Kies waar je zoekt of gebruik een ander toetsenbord."));for(const p of ['all','catalogue',...connected()])m.append(settingButton(p==='all'?tr("Alle bronnen"):p==='catalogue'?tr("Buiten je bibliotheken"):names[p],p===searchState.provider?tr("Geselecteerd"):'','browse:setSearchSource',{provider:p}));m.append(settingButton(tr("Zoeken buiten je bibliotheken instellen"),tr("Koppel een bron om meer titels en personen te vinden"),'discoverySettings'),settingButton(tr("Systeemtoetsenbord"),tr("Gebruik het toetsenbord van Android TV"),'browse:systemKeyboard'),settingButton(tr("Zoeken met Google"),tr("Gebruik Google of de microfoon op je afstandsbediening"),'voice'),button(tr("Terug"),'close'));focusModal();}
  function rememberSearch(){const term=searchState.query.trim();if(state.view!=='search'||!term)return;history=[term,...history.filter(x=>x!==term)].slice(0,8);saveStorage('thuis-search-history',history);renderHistory();}
  function openLive(){detail=null;detailTrail=[];if(state.modal)closeModal(true);setView('live');const sources=liveManager.options();if(live.provider!=='all'&&!sources.some(s=>s.id===live.provider))live.provider='all';buildLive();loadLive();focusContent();}
  let liveDialogBack=null,programmeContext=null;
  function liveDialog(title,description,back){const m=modal(title,description);m.dataset.liveDialog='true';m.lang=ThuisI18n.locale;liveDialogBack=back||null;return m;}
  function returnLiveFocus(render,action){render();setTimeout(()=>document.querySelector('#modal [data-action="'+action+'"]')?.focus(),25);}
  let liveHeaderReturn=null,guideReturn=null,guideWindow=null,guideHeader=null,guideFooter=null,guideRows=[],guideMode='',guideReset=true,indexBusy=false,epgBusy=false,guideTimer=0,visibleGuide=[],guideChecked=new Map(),expandedSports=new Set(),sportFilters={status:'all'},sportResult=null,guideFilterDraft=null,sportNetworks=new Map();
  function buildLive(){guideWindow?.destroy();guideWindow=null;guideReturn=null;liveHeaderReturn=null;guideReset=true;const root=$('liveView');root.replaceChildren();root.lang=ThuisI18n.locale;
    const heading=el('div','live-heading'),tabs=zone('div','catalog-tabs','liveTabs');heading.dataset.navBand='liveHeading';tabs.setAttribute('aria-label',tr("Live-tv-weergave"));
    for(const [value,label]of [['guide',tr("Tv-gids")],['sports',tr("Sport")]]){const b=button(label,'browse:liveTab',{value});tabs.append(b);}
    const tools=zone('div','live-tools','liveTools');tools.append(button(tr("Zoeken"),'browse:liveFilter'),button(tr("Zenders ▾"),'browse:liveSource'),button(tr("Meer ···"),'browse:liveMoreMenu'));heading.append(tabs,tools);root.append(heading);
    const context=el('div','live-context'),scope=el('span','live-scope');context.dataset.navBand='liveContext';scope.id='liveScope';const reset=button(tr("Wis filters"),'browse:clearLiveFilter');reset.id='liveClearFilters';context.append(scope,reset);
    const sony=button('Sony · '+tr('TV guide'),'browse:sonyGuide');
    sony.id='sonyGuide';sony.hidden=true;context.append(sony);
    const time=zone('div','live-time-controls','liveTime');time.append(button(tr("‹ Eerder"),'browse:liveEarlier'),button(tr("Nu"),'browse:liveNow'),button(tr("Later ›"),'browse:liveLater'));context.append(time);root.append(context);
    const copy=el('div','live-copy');copy.id='liveCopy';copy.append(el('h1','',tr("Wat wil je kijken?")),el('p','',tr("Kies een zender of programma in de gids.")));root.append(copy,zone('div','guide-scroll','guideBody'));
  }
  const guideLocale=globalThis.ThuisI18n?.formatLocale||'nl-NL';
  const clock=new Intl.DateTimeFormat(guideLocale,{hour:'2-digit',minute:'2-digit'}).format;
  const guideDate=new Intl.DateTimeFormat(guideLocale,{weekday:'short',day:'numeric',month:'short'}).format;
  function guideSources(){return liveManager.options().filter(s=>live.provider==='all'||s.id===live.provider);}
  function sonyGuideSource(){
    const candidates=guideSources().filter(s=>s.id.startsWith('tuner_')&&(s.hasSystemGuide||live.pages[s.id]?.hasSystemGuide));
    const visible=new Set(visibleGuide.filter(r=>r.channel).map(r=>r.channel.sourceId));
    return candidates.find(s=>visible.has(s.id))||candidates.find(s=>live.pages[s.id]?.channels.length)||candidates[0];
  }
  function scheduleGuide(){clearTimeout(guideTimer);guideTimer=setTimeout(pumpGuide,90);}
  function paintCombined(){live.data=ThuisGuide.select(ThuisGuide.merge(live.pages),liveManager.config(),{query:live.query,group:live.group,favoritesOnly:live.favoritesOnly});const pages=Object.values(live.pages),usablePages=pages.filter(p=>!p.needsPermission&&!p.openSystem);live.data.message=[...new Set((usablePages.length?usablePages:pages).map(p=>p.message||'').filter(Boolean))].join(' ');live.offset=0;preserveFocus(paintLive);}
  function loadCombined(refresh=false){loadLive(refresh);}
  function loadLive(refresh=false){clearTimeout(guideTimer);live.epoch++;indexBusy=false;epgBusy=false;guideChecked.clear();visibleGuide=[];live.pages={};live.loading=false;live.error='';guideReset=true;const preview=$('liveCopy');if(preview)preview.replaceChildren(el('h1','',tr("Wat wil je kijken?")),el('p','',tr("Kies een zender of programma in de gids.")));
    if(!native||state.demo){live.data={channels:[],programs:[],message:tr("Voeg een tv-bron toe om je gids te vullen.")};paintLive();return;}
    for(const source of guideSources())live.pages[source.id]={sourceName:source.name,channels:[],programs:[],next:0,total:0,refresh};live.loading=guideSources().length>0;paintCombined();scheduleGuide();
  }
  function needsChannelIndex(source){const page=live.pages[source.id];if(!page?.channels.length||page.rescan)return true;
    if(live.query||live.group||live.favoritesOnly||live.tab==='sports')return true;
    if(!guideRows.length)return true;const last=visibleGuide.at(-1);return !last||guideRows.findIndex(r=>r.key===last.key)>=guideRows.length-6;
  }
  function pumpGuide(){if(state.view!=='live'||document.hidden)return;const epoch=live.epoch;
    if(!indexBusy){const source=guideSources().find(s=>live.pages[s.id]?.next>=0&&!live.pages[s.id].indexError&&needsChannelIndex(s));if(source){const page=live.pages[source.id],offset=page.next,rescan=page.rescan;indexBusy=true;query(source.id,'live',{offset,limit:48,indexOnly:true,incremental:true,hours:live.hours,refresh:!!page.refresh&&offset===0,categoryId:live.categories[source.id]||''},'live-index-'+source.id,data=>{
      if(epoch!==live.epoch)return;indexBusy=false;if(rescan!==page.rescan){scheduleGuide();return;}if(data.error){page.indexError=data.error;page.warning=data.error;}else{const next=Number.isInteger(data.next)?data.next:-1;data.next=next;if(next>=0&&next<=offset){data.next=-1;data.warning=tr("De bron geeft dezelfde zenders terug. Vernieuw de gids om het opnieuw te proberen.");}if(rescan){
        for(const c of data.channels||[])rescan.seen.add(c.id);
        if(data.next<0||rescan.seen.size>=rescan.target){
          data.removedChannels=page.channels.filter(c=>!rescan.seen.has(c.id)).map(c=>c.id);page.rescan=null;
        }
      }
      live.pages[source.id]=ThuisGuide.append(page,{...data,sourceName:source.name,refresh:false});const loaded=Object.values(live.pages).reduce((n,p)=>n+p.channels.length,0);if(live.pages[source.id].channels.length>=20000||loaded>=50000){live.pages[source.id].next=-1;live.pages[source.id].warning=tr("Het maximumaantal zenders is bereikt. Kies een kleiner land of een andere bron.");}if(data.programs?.length)for(const c of data.channels||[])guideChecked.set(source.id+'|'+c.id,Date.now());}
      live.loading=Object.values(live.pages).every(p=>!p.channels.length&&!p.indexError)&&Object.values(live.pages).some(p=>p.next>=0);paintCombined();scheduleGuide();});}}
    if(epgBusy)return;const all=ThuisGuide.select(ThuisGuide.merge(live.pages),liveManager.config()),byId=new Map(all.channels.map(c=>[c.id,c]));let wanted=visibleGuide.flatMap(r=>r.channel?[r.channel]:r.status?r.channels:[]).map(c=>byId.get(c.id)).filter(Boolean);
    if(live.tab==='sports'||live.query){const info=ThuisSports.classify(all.channels,liveManager.config());wanted=wanted.concat(all.channels.filter(c=>live.query||info.get(c.id).sports));}
    const time=Date.now(),seen=new Set();wanted=wanted.filter(c=>{const key=c.sourceId+'|'+(c.nativeId||c.id);if(seen.has(key)||time-(guideChecked.get(key)||0)<300000)return false;seen.add(key);return true;});if(!wanted.length)return;
    const sourceId=wanted[0].sourceId,batch=wanted.filter(c=>c.sourceId===sourceId).slice(0,12);epgBusy=true;for(const c of batch)guideChecked.set(sourceId+'|'+(c.nativeId||c.id),time);
    query(sourceId,'live',{offset:0,limit:24,channelIds:batch.map(c=>c.nativeId||c.id),hours:live.hours,categoryId:live.categories[sourceId]||''},'live-programs-'+sourceId,data=>{
      if(epoch!==live.epoch)return;epgBusy=false;const page=live.pages[sourceId];if(!page)return;if(data.error||data.warning){page.guideWarning=data.error||data.warning;for(const c of batch)guideChecked.set(sourceId+'|'+(c.nativeId||c.id),Date.now()-270000);}else page.guideWarning='';
      if(sourceId.startsWith('tuner_')){page.guideStatus=data.guideStatus||'';page.hasSystemGuide=!!data.hasSystemGuide;page.openSystem=!!data.openSystem;}
      if(!data.error){
        if(sourceId.startsWith('tuner_') && data.guideStatus && data.guideStatus!=='error' && data.guideStatus!=='partial'){
          const ids=new Set(batch.map(c=>c.nativeId||c.id));page.programs=page.programs.filter(p=>!ids.has(p.channel)||p.end<=data.start||p.start>=data.end);
        }
        const updated=ThuisGuide.append(page,{programs:data.programs||[]});page.programs=updated.programs.slice(-12000);}
      paintCombined();scheduleGuide();
    });
  }
  function tunerListingsChanged(change={}){
    for(const [id,page] of Object.entries(live.pages))if(id.startsWith('tuner_')){
      for(const key of guideChecked.keys())if(key.startsWith(id+'|'))guideChecked.delete(key);
      if(change.channels){page.next=0;page.indexError='';page.rescan={seen:new Set(),target:page.channels.length};}
    }
    if(state.view==='live')scheduleGuide();
  }
  function liveFilter(){const m=liveDialog(tr("Zoeken in live tv"),tr("Zoek een zender of programma. Programma’s verschijnen zodra hun gidsinformatie is geladen."));const input=el('input','search-input focusable');input.id='guideQuery';input.type='search';input.value=live.query;input.placeholder=tr("Zender of programma");input.maxLength=120;input.setAttribute('aria-label',tr("Zender of programma"));input.addEventListener('keydown',e=>{if(e.key==='Enter'){e.preventDefault();e.stopPropagation();handle('browse:liveApplyFilter');}});m.append(input,button(tr("Zoeken"),'browse:liveApplyFilter'),button(tr("Annuleren"),'close'));focusModal();}
  function sportsFilter(){guideFilterDraft={sport:{...sportFilters}};const m=liveDialog(tr("Sport kiezen"),tr("Kies wat je in Sport wilt zien."),liveSource),a=sportResult?.available||{};
    for(const [field,label,values]of [['status',tr("Wanneer"),[['all',tr("Alle evenementen")],['now',tr("Nu volgens de gids")],['soon',tr("Straks")],['unknown',tr("Programma onbekend")]]],['sport',tr("Sport"),[['',tr("Alle sporten")],...[...(a.sports||[])].sort().map(x=>[x,TV.sport(x)])]],['competition',tr("Competitie"),[['',tr("Alle competities")],...[...(a.competitions||[])].sort().map(x=>[x,TV.sport(x)])]],['brand',tr("Netwerk"),[['',tr("Alle netwerken")],...[...(a.brands||[])].sort().map(x=>[x,TV.sport(x)])]]])m.append(liveManager.choice('sportsFilter-'+field,label,values,sportFilters[field]||'',value=>{guideFilterDraft.sport[field]=value;}));
    m.append(button(tr("Toepassen"),'browse:applySportFilter'),button(tr("Terug"),'browse:liveDialogBack'));focusModal();
  }
  function liveApps(){const m=liveDialog(tr("Tv-apps"),tr("Open een tv-app die op je televisie is geïnstalleerd."),liveMoreMenu),list=zone('div','live-apps','liveApps');for(const a of state.apps.filter(a=>liveManager.selectedApps().includes(a.package)))list.append(settingButton(a.name,'','app',{package:a.package}));m.append(list);if(!list.children.length)m.append(el('p','setup-note',tr("Je hebt nog geen tv-apps gekozen. Voeg ze toe via Meer → Instellingen.")));m.append(button(tr("Terug"),'browse:liveDialogBack'));focusModal();}
  function liveMoreMenu(){const m=liveDialog(tr("Meer"),tr("Live tv"));m.append(settingButton(tr("Tv-apps"),tr("Open bijvoorbeeld NLZIET of de app van je aanbieder"),'browse:liveApps'),settingButton(tr("Gids vernieuwen"),tr("Haal de zenders en programma’s opnieuw op"),'browse:liveReload'),settingButton(tr("Instellingen"),tr("Bronnen, landen en voorkeuren"),'liveSettings'),button(tr("Sluiten"),'close'));focusModal();}
  function networkCard(r){const b=button('','browse:sportBundle',{id:r.bundle},'sport-network-card');b.setAttribute('aria-haspopup','dialog');
    const mark=el('span','sport-network-mark'),logo=r.channels.find(c=>c.logo)?.logo;if(logo){const image=img(logo,'');image.addEventListener('error',()=>{image.remove();mark.textContent=r.title.slice(0,2).toUpperCase();});mark.append(image);}else mark.textContent=r.title.slice(0,2).toUpperCase();
    const copy=el('span','sport-network-copy');copy.append(el('strong','',TV.sport(r.title)),el('small','',[TV.country(r.country),tr('{0} channels',r.channels.length)].filter(Boolean).join(' · ')));
    b.append(mark,copy,el('span','sport-network-open',tr('Browse channels')));return b;
  }
  function sportChannels(key){const network=sportNetworks.get(key);if(!network)return;const m=liveDialog(TV.sport(network.title),tr('Choose a channel. Programme details appear when available.')),search=el('input','search-input focusable'),list=el('div','sport-network-channels'),more=button(tr('Meer zenders'),'browse:networkMore');let limit=40;
    search.type='search';search.placeholder=tr('Zoek een zender');search.setAttribute('aria-label',search.placeholder);search.id='sportNetworkSearch';m.append(search,list,more,button(tr('Terug'),'close'));
    function render(){list.replaceChildren();const term=search.value.toLocaleLowerCase(),channels=network.channels.filter(c=>[c.title,...(live.data.byChannel?.get(c.id)||[]).map(p=>p.title)].join(' ').toLocaleLowerCase().includes(term));for(const c of channels.slice(0,limit)){const p=ThuisSports.state(live.data.byChannel?.get(c.id),Date.now()).program,b=button('','browse:networkChannel',{id:p?.id||'',channel:c.id,network:key},'sport-channel-card');if(c.logo){const image=img(c.logo,'sport-channel-logo');image.addEventListener('error',()=>image.remove());b.append(image);}const copy=el('span');copy.append(el('strong','',c.title),el('small','',p?clock(p.start)+' · '+p.title:tr('Live kijken')));b.append(copy);list.append(b);}if(!channels.length)list.append(el('p','setup-note',tr('Geen zenders gevonden.')));more.hidden=channels.length<=limit;}
    search.addEventListener('input',()=>{limit=40;render();});more.addEventListener('click',()=>{limit+=40;render();list.querySelectorAll('button')[limit-40]?.focus();});render();focusModal();
  }
  function renderGuideRow(r){
    if(r.networks){const row=zone('div','sport-network-row',r.key);for(const network of r.networks)row.append(networkCard(network));return row;}
    if(r.bundle){const row=zone('div','sport-network-row single',r.key);row.append(networkCard(r));return row;}
    if(r.status){const row=zone('div','sport-event-row','event-'+encodeURIComponent(r.key)),b=button('','browse:sportEvent',{id:r.key},'sport-event');const badge=el('span','sport-event-badge',TV.sport(r.brand)),copy=el('span','sport-event-copy');const logo=r.channels.find(c=>c.logo)?.logo;if(logo){const image=img(logo,'sport-event-logo');image.addEventListener('error',()=>image.remove());badge.replaceChildren(image,el('small','',TV.sport(r.brand)));}copy.append(el('small','sport-status '+r.status,r.status==='now'?tr("NU · VOLGENS DE GIDS"):r.status==='soon'?clock(r.program.start):tr("PROGRAMMA ONBEKEND")),el('strong','',r.title),el('span','',[TV.sport(r.sport),TV.sport(r.competition),TV.country(r.country),r.program?clock(r.program.start)+' – '+clock(r.program.end):'',r.channels.length>1?tr("{0} uitzendingen", r.channels.length):r.channels[0]?.title].filter(Boolean).join(' · ')));b.append(badge,copy);row.append(b);return row;}
    const ch=r.channel,programs=live.data?.byChannel?.get(ch.id)||[],start=Math.floor((live.data?.start||Date.now())/1800000)*1800000,end=start+10800000,row=zone('div','guide-row','channel-'+encodeURIComponent(ch.id));
    const label=button(ch.number+'  '+ch.title,'browse:channel',{id:ch.id},'guide-channel');if(ch.logo){const logo=img(ch.logo,'channel-logo');logo.addEventListener('error',()=>logo.remove());label.prepend(logo);}row.append(label);const track=el('div','guide-track');for(const p of programs.filter(p=>p.end>start&&p.start<end)){const a=Math.max(start,p.start),b=Math.min(end,p.end),node=button('','browse:program',{id:p.id,channel:ch.id},'guide-program');node.dataset.start=a;node.dataset.end=b;node.style.left=((a-start)/(end-start)*100)+'%';node.style.width=((b-a)/(end-start)*100)+'%';node.append(el('strong','',p.title),el('small','',clock(p.start)+' – '+clock(p.end)));node.setAttribute('aria-label',tr("{0} tot {1}", ch.title+', '+p.title+', '+clock(p.start), clock(p.end)));node.addEventListener('focus',()=>programPreview(p,ch));track.append(node);}if(!track.children.length)track.append(el('span','guide-missing',tr("Geen programma-informatie")));const now=Date.now();if(now>=start&&now<end){const line=el('i','guide-now');line.style.left=((now-start)/(end-start)*100)+'%';track.append(line);}row.append(track);return row;
  }
  function paintLive(){if(!$('guideBody'))return;const root=$('guideBody');$('liveTabs').querySelectorAll('button').forEach(b=>{const active=b.dataset.value===live.tab;b.classList.toggle('selected',active);b.setAttribute('aria-pressed',String(active));});
    const sony=sonyGuideSource(),guideButton=$('sonyGuide');
    guideButton.hidden=live.tab!=='guide'||!sony;
    if(sony)guideButton.dataset.sourceId=sony.id;
    const time=$('liveTime');time.hidden=live.tab==='sports';time.children[0].disabled=live.hours<=0;time.children[1].classList.toggle('selected',live.hours===0);time.children[2].disabled=live.hours>=48;
    const scopes=guideSources().filter(s=>live.provider!=='all'||!live.pages[s.id]?.needsPermission&&!live.pages[s.id]?.openSystem||live.pages[s.id]?.channels?.length).map(s=>{const page=live.pages[s.id],selection=live.categories[s.id]||page?.categoryId||'';return selection.startsWith('country:')?TV.country(selection.slice(8)):selection==='all'?tr("Alle landen"):page?.categoryName||s.name;});
    const filters=[live.favoritesOnly?tr("★ Favorieten"):'',live.query?'“'+live.query+'”':'',live.group,live.tab==='sports'?Object.entries(sportFilters).filter(([k,v])=>v&&v!=='all').map(([k,v])=>k==='status'?({now:tr("Nu"),soon:tr("Straks"),unknown:tr("Programma onbekend")})[v]:TV.sport(v)).join(' · '):''].filter(Boolean);
    $('liveScope').textContent=[...new Set(scopes),...filters].filter(Boolean).join(' · ')||tr("Je eigen zenders");$('liveClearFilters').hidden=!filters.length;
    const d=live.data||{},config=liveManager.config();if(live.tab==='sports'){sportResult=ThuisSports.events(d,config,sportFilters);guideRows=sportResult.rows;if(['all','unknown'].includes(sportFilters.status||'all')){const unknown=new Map(),out=[];for(const event of guideRows){if(event.status!=='unknown'){out.push(event);continue;}const c=event.channels[0],key='unknown|'+c.sourceId+'|'+event.country+'|'+event.brand;let group=unknown.get(key);if(!group){group={key:'bundle:'+key,bundle:key,title:event.brand,country:event.country,sourceName:c.sourceName||'',channels:[],events:[],unknown:true};unknown.set(key,group);out.push(group);}group.channels.push(...event.channels);group.events.push(event);}guideRows=out;}}else guideRows=ThuisSports.rows(d,live.favoritesOnly?{...config,compactSports:false}:config,expandedSports);
    sportNetworks=new Map(guideRows.filter(r=>r.bundle).map(r=>[r.bundle,r]));
    if(live.tab==='sports'){const events=guideRows.filter(r=>!r.bundle),networks=guideRows.filter(r=>r.bundle);guideRows=events;for(let i=0;i<networks.length;i+=2)guideRows.push({key:'networks:'+networks[i].bundle,networks:networks.slice(i,i+2)});
      const preview=$('liveCopy');preview.replaceChildren(el('h1','',tr('Your sports, together')),el('p','',sportResult.rows.some(r=>r.status!=='unknown')?tr('Live and upcoming programmes. Choose a network to explore its channels.'):tr('Choose a network to watch. Programme information is still loading or unavailable.')));
    }
    // Programmes can change without changing row identity; the virtual view preserves the selected button.
    for(const r of guideRows)r.signature=JSON.stringify([live.tab,r.channel||r.title,r.status,r.program,r.channels?.length,r.networks?.map(n=>[n.bundle,n.channels.length,n.channels[0]?.logo]),r.channel&&(d.byChannel?.get(r.channel.id)||[])]);
    if(!guideWindow||guideMode!==live.tab){guideWindow?.destroy();guideMode=live.tab;guideHeader=el('div','guide-timebar');guideFooter=el('div','guide-load-status');guideFooter.setAttribute('role','status');guideWindow=ThuisGuideWindow.create({root,render:renderGuideRow,header:guideHeader,footer:guideFooter,onBoundary(key){const target=key==='ArrowUp'?(usable(guideReturn)?guideReturn:$('liveTabs').querySelector('.selected')):[...guideFooter.querySelectorAll('.focusable')].find(usable);target?.focus({preventScroll:true});},onVisible(rows){visibleGuide=rows;scheduleGuide();}});guideReset=true;}
    const start=Math.floor((d.start||Date.now())/1800000)*1800000;guideHeader.replaceChildren();guideHeader.hidden=live.tab==='sports';if(live.tab==='guide'){guideHeader.append(el('span','',guideDate(start)));const cells=el('div','guide-timecells');for(let i=0;i<6;i++)cells.append(el('span','',clock(start+i*1800000)));guideHeader.append(cells);}else{guideHeader.append(el('span','',''),el('span','',live.tab==='sports'?tr("Nu · Straks · Programma onbekend"):tr("Je zenders")));}
    const pages=Object.values(live.pages),count=pages.reduce((n,p)=>n+(p.channels?.length||0),0),total=pages.reduce((n,p)=>n+(p.total||0),0),loading=indexBusy,warning=pages.map(p=>p.indexError||p.guideWarning||p.warning).filter(Boolean);
    let status;
    if(loading)status=tr("Zenders laden · {0}{1}",count,total?' / '+total:'');
    else if(live.tab==='sports')status=tr('{0} programmes · {1} networks',sportResult?.rows.filter(r=>r.status!=='unknown').length||0,sportNetworks.size);
    else if(pages.some(page=>page.next>=0&&!page.indexError))status=tr("{0} zenders · meer zenders laden tijdens het scrollen",count);
    else if(count)status=tr('Zenders')+' · '+count;
    guideFooter.replaceChildren();
    if(status)guideFooter.append(el('span','',status));
    if(!guideRows.length){guideFooter.prepend(el('p','',live.loading?tr("Je zenders laden…"):d.message||(live.favoritesOnly?tr("Je hebt nog geen favorieten in deze selectie. Open een zender en kies Bewaar favoriet."):(live.query||live.group||live.tab==='sports')?tr("Nog geen resultaten in de geladen gids."):guideSources().length?tr("Deze bron deelt nog geen zenders. Controleer de broninstellingen."):tr("Voeg een bron toe om televisie te kijken."))));if(!live.loading){if(live.query||live.group||live.favoritesOnly||live.tab==='sports')guideFooter.append(button(tr("Alle zenders tonen"),'browse:showAllChannels'));else if(!guideSources().length)guideFooter.append(button(tr("Bron toevoegen"),'live:addMenu'));}}
    const attention=pages.filter(p=>p.needsPermission||(p.openSystem&&!p.guideStatus)).length;
    if(attention)guideFooter.append(button(tr('Manage TV sources'),'liveSettings'));
    const tunerIssue=Object.entries(live.pages).find(([id,p])=>id.startsWith('tuner_')&&p.guideWarning);
    if(tunerIssue)guideFooter.append(button(tunerIssue[1].hasSystemGuide?tr('Open TV guide'):tr('Open TV app'),'browse:openSystem',{sourceId:tunerIssue[0]}),button(tr('Additional guide'),'live:tunerGuide',{id:tunerIssue[0],fromGuide:'true'}));
    if(warning.length){const note=el('span','catalog-warning',tunerIssue?TV.message(tunerIssue[1].guideWarning):tr('Some programme information is unavailable.'));note.title=[...new Set(warning)].map(w=>TV.message(w)).join(' ');guideFooter.append(note,button(tr("Opnieuw proberen"),'browse:liveReload'));}
    guideWindow.update(guideRows,innerWidth*(live.tab==='guide'?.049:.065),guideReset);guideReset=false;
  }
  function sportEvent(key){const event=sportResult?.rows.find(e=>e.key===key);if(!event)return;if(event.channels.length===1){const c=event.channels[0],p=ThuisSports.state(live.data.byChannel.get(c.id),Date.now()).program;program(p?.id||'',c.id);return;}const m=modal(event.title,tr("Kies een uitzending. Talen en camera’s blijven apart."));for(const c of event.channels){const p=ThuisSports.state(live.data.byChannel.get(c.id),Date.now()).program;m.append(settingButton(c.title,[c.language,c.sourceName,tr("{0} versies", c.variantCount||1)].filter(Boolean).join(' · '),'browse:eventFeed',{id:p?.id||'',channel:c.id}));}m.append(button(tr("Terug"),'close'));focusModal();}
  window.addEventListener('resize',()=>{if(state.view==='live')paintCombined();});
  setInterval(()=>{if(state.view==='live'&&!document.hidden){paintCombined();scheduleGuide();}},60000);
  function programPreview(p,ch){const root=$('liveCopy');root.replaceChildren(el('h1','',p.title),el('div','live-meta',ch.title+' · '+clock(p.start)+' – '+clock(p.end)),el('p','',p.summary||p.subtitle||''));}
  function program(id,channel,back=null){const all=ThuisGuide.merge(live.pages),p=all.programs?.find(x=>x.id===id),ch=all.channels?.find(c=>c.id===(p?.channel||channel));if(!ch)return;programmeContext={id,channel:ch.id,back};const m=liveDialog(p?.title||ch.title||tr("Live tv"),[ch.title,p?clock(p.start)+' – '+clock(p.end):''].filter(Boolean).join(' · '),back);m.classList.add('live-programme');m.append(el('p','live-programme-summary',p?.summary||tr("Voor dit programma is geen beschrijving beschikbaar.")));
    if(p?.guideSource)m.append(el('p','setup-note',tr('Guide from {0}',p.guideSource)));
    const channelSource=ch.sourceId||live.provider,upcoming=p?.start>Date.now(),ended=p?.end<=Date.now();if(upcoming||ended)m.append(el('p','setup-note',upcoming?tr("Dit programma begint later. Je kunt nu wel live naar deze zender kijken."):tr("Dit programma is afgelopen. Je kunt live naar deze zender kijken.")));
    if(liveManager.own(channelSource)){if(ch.canPlay)m.append(settingButton(tr("Nu kijken"),upcoming||ended?tr("Live naar {0}", ch.title):tr("Afspelen in Thuis"),'browse:playLive',{id:ch.nativeId||ch.id,sourceId:channelSource,categoryId:ch.categoryId||''}));else m.append(el('p','setup-note',ch.drm?tr("Deze bron ondersteunt de beveiligde weergave van deze zender niet."):tr("Deze zender kan niet rechtstreeks worden afgespeeld.")));}
    else m.append(settingButton(tr("Openen: {0}", liveManager.name(channelSource)),tr("Kies de zender in de app van deze dienst"),'browse:openLiveApp',{provider:channelSource}));
    if(p&&!ended&&liveManager.own(channelSource)&&ch.canPlay)m.append(ctx.homeTv?.().recordButton({...p,sourceId:channelSource,channelId:ch.nativeId||ch.id,channelTitle:ch.title,categoryId:ch.categoryId||''})||el('span'));
    m.append(settingButton(liveManager.favorite(ch)?tr("Verwijder favoriet"):tr("Bewaar favoriet"),'','browse:favorite',{id:ch.id,program:id}),settingButton(tr("Zenderopties"),tr("Kwaliteit, volgorde en zichtbaarheid"),'browse:channelOptions',{id:ch.id}),button(back?tr("Terug"):tr("Terug naar gids"),back?'browse:liveDialogBack':'close'));focusModal();
  }
  function channelOptions(id){const ch=ThuisGuide.merge(live.pages).channels?.find(c=>c.id===id);if(!ch)return;const context={...(programmeContext||{id:'',channel:id})},m=liveDialog(tr("Zenderopties"),ch.title,()=>returnLiveFocus(()=>program(context.id,context.channel,context.back),'browse:channelOptions')),source=ch.sourceId||live.provider;
    if(liveManager.sources.some(s=>s.id===source&&['xtream','iptv'].includes(s.type)))m.append(settingButton(tr("Afspeelkwaliteit"),tr("{0} beschikbare versie(s)", ch.variantCount||1),'browse:streams',{id:ch.nativeId||ch.id,sourceId:source,categoryId:ch.categoryId||'',channel:id}));
    const pinned=(liveManager.config().channelOrder||[]).includes(ch.id);m.append(settingButton(pinned?tr("Niet meer bovenaan"):tr("Zet bovenaan"),'','browse:channelTop',{id}),settingButton(tr("Zender verbergen"),tr("Herstel verborgen zenders via Instellingen → Zenders en zappen"),'browse:channelHide',{id}),settingButton(tr("Indeling als sportkanaal"),tr("Alleen aanpassen als de automatische indeling niet klopt"),'browse:sportClassify',{id}),button(tr("Terug"),'browse:liveDialogBack'));focusModal();
  }
  function liveSource(){const m=liveDialog(tr("Zenders kiezen"),tr("Bepaal welke zenders in de gids en Sport verschijnen."));
    m.append(liveManager.choice('guideSource',tr("Bron"),[['all',tr("Alle bronnen")],...liveManager.options().map(s=>[s.id,s.name])],live.provider,value=>{live.provider=value;live.group='';loadLive();liveSource();setTimeout(()=>$('guideSource')?.focus(),25);}));
    m.append(setting(tr("Alleen favorieten"),tr("Bewaar favorieten door een zender te openen"),!!live.favoritesOnly,'browse:toggleFavorites'));
    for(const source of guideSources().filter(s=>['xtream','iptv'].includes(s.type))){const data=live.pages[source.id],selected=live.categories[source.id]||data?.categoryId||'',label=selected.startsWith('country:')?TV.country(selected.slice(8)):selected==='all'?tr("Alle landen"):data?.categoryName||tr("Kies een land");m.append(settingButton(tr("Land · {0}", source.name),label,'browse:liveCategory',{sourceId:source.id}));}
    if(live.tab==='sports')m.append(settingButton(tr("Sport kiezen"),tr("Wanneer, sport, competitie of netwerk"),'browse:sportsFilter'));
    const groups=live.data?.groups||[];if(groups.length){const more=el('details','live-advanced'),summary=el('summary','focusable',tr("Extra filter"));more.append(summary,liveManager.choice('guideGroup',tr("Categorie"),[['',tr("Alle categorieën")],...groups.map(g=>[g,g])],live.group,value=>{live.group=value;guideReset=true;paintCombined();scheduleGuide();}));m.append(more);}
    m.append(button(tr("Gereed"),'close'));focusModal();
  }
  function providerApp(p){const pkg=p==='plex'?'com.plexapp.android':p==='jellyfin'?'org.jellyfin.androidtv':state.apps.some(a=>a.package==='tv.emby.embyatv')?'tv.emby.embyatv':'com.mb.android';request('launchApp',{package:pkg});if(!native)toast(tr("{0} wordt op de tv geopend.", names[p]));}
  function handle(action,node){const d=node?.dataset||{};if(action==='liveSettings'||action.startsWith('live:')){detail=null;detailTrail=[];detailEpoch++;}if(liveManager.handle(action,node))return true;
    if(action==='library'){openLibrary();return true;}if(action==='search'){search();return true;}if(action==='watchlist'){openWatchlist();return true;}if(action==='live'){openLive();return true;}
    if(action==='close'){detail=null;detailTrail=[];detailEpoch++;}if(['home','apps','settings','services'].includes(action)){detail=null;detailTrail=[];detailEpoch++;}if(action==='media'||action==='app')rememberSearch();if(!action.startsWith('browse:'))return false;
    switch(action){
      case'browse:sources':sourcePicker();break;case'browse:libraryMore':libraryMore();break;case'browse:folders':closeModal(true);if(lib){lib.trail.push({...lib,items:lib.items.slice(),trail:lib.trail.slice(),focus:saveFocus($('libraryView'))});lib.op='folders';lib.id='';lib.pathTitle=tr("Mappen");lib.offset=0;loadLibrary();}break;case'browse:refreshMenu':closeModal(true);if(lib){lib.offset=0;loadLibrary();}break;
      case'browse:source':{const l=available().find(l=>l.provider===d.provider&&l.id===d.id);if(l)openLibrary(l);break;}
      case'browse:all':if(lib){lib.op='browse';lib.trail=[];lib.id='';lib.offset=0;lib.filter='all';lib.genre='';lib.genreName='';lib.year='';loadLibrary();}break;case'browse:tab':if(lib){lib.op=d.tab;lib.trail=[];lib.id='';lib.offset=0;lib.genre='';lib.genreName='';lib.pathTitle='';loadLibrary();}break;
      case'browse:reload':if(lib){lib.offset=0;loadLibrary();}else openLibrary();break;
      case'browse:more':if(lib?.next>=0&&!lib.loading){lib.offset=lib.next;loadLibrary(true);}break;
      case'browse:filter':filterPicker();break;case'browse:sort':sortPicker();break;case'browse:year':yearPicker();break;
      case'browse:applyYear':{const year=$('catalogYear').value.trim();if(year&&!/^\d{4}$/.test(year)){toast(tr("Voer een jaartal van vier cijfers in."));break;}lib.year=year;closeModal();lib.offset=0;loadLibrary();break;}
      case'browse:setFilter':lib.filter=d.value;lib.offset=0;closeModal();loadLibrary();break;
      case'browse:setSort':lib.descending=lib.sort===d.value?!lib.descending:false;lib.sort=d.value;lib.offset=0;closeModal();loadLibrary();break;
      case'browse:genres':closeModal();lib.trail.push({...lib,items:lib.items.slice(),trail:lib.trail.slice(),focus:lib.filterFocus||saveFocus($('libraryView'))});lib.op='genres';lib.pathTitle=tr("Genres");lib.offset=0;loadLibrary();break;
      case'browse:reset':if(state.modal)closeModal();if(lib){lib.filter='all';lib.genre='';lib.genreName='';lib.year='';lib.offset=0;loadLibrary();}break;
      case'browse:entry':enter(lib?.items.find(m=>m.id===d.id));break;case'browse:up':up();break;
      case'browse:child':details(item(d.id),true);break;
      case'browse:retryChildren':details(detail);break;
      case'browse:moreChildren':{node.disabled=true;const epoch=detailEpoch;query(d.provider,'children',{id:d.id,offset:Number(d.offset)},'children',data=>{if(detailEpoch!==epoch||!node.isConnected)return;if(data.error){node.disabled=false;toast(data.error);return;}for(const child of data.items||[]){const b=card({...child,title:child.itemTitle||child.title,cardArt:child.type==='episode'?(child.thumb||child.cardArt):child.cardArt},child.type!=='episode');b.dataset.action='browse:child';b.classList.toggle('child-poster',child.type!=='episode');node.before(b);}if(data.next>=0){node.dataset.offset=data.next;node.disabled=false;}else {const prev=node.previousElementSibling;node.remove();prev?.focus({preventScroll:true});}});break;}
      case'browse:save':toggleSave(item(d.id)||detail);break;
      case'browse:detailMore':detailMore(detail);break;
      case'browse:detailReturn':{const trail=detailTrail.slice();details(item(d.id)||detail);detailTrail=trail;break;}
      case'browse:cast':case'browse:versions':{const m=item(d.id)||detail,root=modal(action.endsWith('cast')?tr("Cast en makers"):tr("Media-informatie"),m.title);const lines=action.endsWith('cast')?(m.cast||[]).map(a=>a.name+(a.role?' · '+ThuisText.credit(a.role):'')):m.versions||[];for(const line of lines)root.append(el('p','',line));if(!lines.length)root.append(el('p','',tr("Je mediadienst heeft hiervoor geen informatie aangeleverd.")));root.append(button(tr("Terug naar titel"),'browse:detailReturn',{id:m.id}));focusModal();break;}
      case'browse:key':{let text=searchState.query;if(d.key==='clear')text='';else if(d.key==='backspace')text=[...text].slice(0,-1).join('');else text+=d.key;searchChanged(text);break;}
      case'browse:history':searchChanged(d.query);break;case'browse:clearHistory':history=[];saveStorage('thuis-search-history',history);renderHistory();$('tvKeyboard').firstChild.focus({preventScroll:true});break;
      case'browse:searchFilter':{const wasApps=searchState.filter==='app';searchState.filter=d.value;if(d.value==='app')searchState.provider='all';if(wasApps||d.value==='app')searchChanged(searchState.query);else paintSearch();break;}case'browse:searchSources':searchSources();break;
      case'browse:setSearchSource':searchState.provider=d.provider;closeModal();searchChanged(searchState.query);break;
      case'browse:systemKeyboard':if(state.modal)closeModal();$('searchInput').inputMode='search';$('searchInput').focus();if(native)request('showKeyboard');break;
      case'browse:resetSearch':searchState.provider='all';searchState.filter='all';searchChanged(searchState.query);$('searchInput').focus();break;case'browse:searchRetry':searchChanged(searchState.query);break;case'browse:catalogueMore':if(searchState.catalogNext>=0)catalogueSearch(searchState.catalogNext);break;
      case'browse:liveTab':{live.tab=d.value;guideReset=true;if(live.tab==='sports'&&live.hours){live.hours=0;loadLive();}else if(!Object.keys(live.pages).length)loadLive();else{paintCombined();scheduleGuide();}break;}
      case'browse:liveFilter':liveFilter();break;
      case'browse:liveMoreMenu':liveMoreMenu();break;case'browse:liveDialogBack':if(liveDialogBack)liveDialogBack();else closeModal();break;
      case'browse:sportsFilter':sportsFilter();break;
      case'browse:applySportFilter':sportFilters=guideFilterDraft?.sport||{status:'all'};closeModal();guideReset=true;paintCombined();scheduleGuide();break;
      case'browse:toggleFavorites':live.favoritesOnly=!live.favoritesOnly;guideReset=true;paintCombined();scheduleGuide();returnLiveFocus(liveSource,'browse:toggleFavorites');break;
      case'browse:showAllChannels':live.tab='guide';live.query='';live.group='';live.favoritesOnly=false;sportFilters={status:'all'};guideReset=true;paintCombined();scheduleGuide();break;
      case'browse:channelOptions':channelOptions(d.id);break;
      case'browse:liveApplyFilter':live.query=$('guideQuery').value.trim();closeModal();guideReset=true;paintCombined();scheduleGuide();break;
      case'browse:clearLiveFilter':live.query='';live.group='';live.favoritesOnly=false;sportFilters={status:'all'};if(state.modal)closeModal();guideReset=true;paintCombined();scheduleGuide();break;
      case'browse:compactSports':liveManager.config().compactSports=liveManager.config().compactSports===false;setup.save();paintCombined();break;
      case'browse:sportBundle':sportChannels(d.id);break;
      case'browse:networkChannel':program(d.id,d.channel,()=>sportChannels(d.network));break;
      case'browse:sportNetwork':sportFilters={status:'all',brand:d.brand,country:d.country,source:d.source};live.tab='sports';guideReset=true;if(live.hours){live.hours=0;loadLive();}else{paintCombined();scheduleGuide();}break;
      case'browse:sportEvent':sportEvent(d.id);break;
      case'browse:eventFeed':program(d.id,d.channel);break;
      case'browse:sportClassify':{const c=live.data?.channels.find(c=>c.id===d.id);if(!c)break;const m=liveDialog(tr("Indeling als sportkanaal"),c.title,()=>channelOptions(d.id));for(const [value,label]of [['',tr("Automatisch")],['regular',tr("Als gewone zender tonen")],['event',tr("In een sportbundel plaatsen")]])m.append(settingButton(label,'','browse:sportClassified',{id:d.id,value}));m.append(button(tr("Terug"),'browse:liveDialogBack'));focusModal();break;}
      case'browse:sportClassified':{const cfg=liveManager.config();cfg.sportsChannels=cfg.sportsChannels||{};if(d.value)cfg.sportsChannels[d.id]=d.value;else delete cfg.sportsChannels[d.id];setup.save();paintCombined();channelOptions(d.id);break;}
      case'browse:channelTop':{const c=liveManager.config();const ch=live.data?.channels?.find(c=>c.id===d.id),ids=[d.id,...(ch?.aliases||[])];c.channelOrder=(c.channelOrder||[]).includes(d.id)?c.channelOrder.filter(x=>!ids.includes(x)):[...new Set([...ids,...(c.channelOrder||[])])].slice(0,500);setup.save();closeModal();paintCombined();break;}case'browse:channelHide':{const c=liveManager.config();const ch=live.data?.channels?.find(c=>c.id===d.id);c.hiddenChannels=[...new Set([...(c.hiddenChannels||[]),d.id,...(ch?.aliases||[])])].slice(0,500);setup.save();closeModal();paintCombined();break;}
      case'browse:liveCategory':liveManager.browseCategories(d.sourceId,c=>{live.categories[d.sourceId]=c.id;live.offset=0;live.query='';live.group='';loadLive();},liveSource);break;
      case'browse:liveSource':liveSource();break;
      case'browse:setLiveSource':live.provider=d.provider;live.offset=0;closeModal();loadLive();break;
      case'browse:liveApps':liveApps();break;
      case'browse:liveReload':if(state.modal)closeModal();loadLive(true);break;
      case'browse:playLive':{const data=ThuisGuide.select(ThuisGuide.merge(live.pages),liveManager.config()),skip=new Set(ThuisSports.zapExcluded(data,liveManager.config()));request('playLive',{sourceId:d.sourceId||live.provider,channelId:d.id,categoryId:d.categoryId||'',skipChannels:data.channels.filter(c=>c.sourceId===(d.sourceId||live.provider)&&skip.has(c.id)).map(c=>c.nativeId||c.id).slice(0,4000)});}if(!native)toast(tr("Live tv wordt op de televisie geopend."));break;
      case'browse:streams':liveManager.streams({id:d.sourceId,channelId:d.id,categoryId:d.categoryId||''},()=>channelOptions(d.channel));break;
      case'browse:favorite':liveManager.setFavorite(live.data?.channels?.find(c=>c.id===d.id)||d.id);program(d.program,d.id);break;
      case'browse:openSystem':request(live.pages[d.sourceId]?.hasSystemGuide?'openSystemGuide':'openSystemTv',{sourceId:d.sourceId||live.provider});break;
      case'browse:sonyGuide':request('openSystemGuide',{sourceId:d.sourceId});break;
      case'browse:liveEarlier':live.hours=Math.max(0,live.hours-3);loadLive();break;
      case'browse:liveLater':live.hours=Math.min(48,live.hours+3);loadLive();break;
      case'browse:liveNow':live.hours=0;loadLive();break;

      case'browse:program':program(d.id,d.channel);break;case'browse:channel':program('',d.id);break;
      case'browse:openLiveApp':providerApp(d.provider||live.provider);break;
    }return true;
  }
  function back(){if(state.modal===tr("Jaar")&&lib){filterPicker();focusModal('browse:year');return true;}if(state.modal&&$('modal').dataset.liveDialog&&liveDialogBack){liveDialogBack();return true;}if(state.modal&&detail){if([tr("Cast en makers"),tr("Media-informatie")].includes(state.modal)){const action=state.modal===tr("Cast en makers")?'browse:cast':'browse:versions';detailMore(detail);focusModal(action);return true;}if(!$('modal').classList.contains('details-modal')){const trail=detailTrail.slice();details(detail);detailTrail=trail;return true;}if(detailTrail.length){const prev=detailTrail.pop(),trail=detailTrail.slice();details(prev.item);detailTrail=trail;detailRestore={epoch:detailEpoch,saved:prev.focus};restoreFocus($('modal'),prev.focus);return true;}detail=null;detailEpoch++;return false;}if(state.modal)return false;if(document.activeElement.closest('#sideNav'))return false;if(state.view==='library'&&up())return true;return false;}
  const usable=n=>!!(n?.isConnected&&n.offsetWidth&&n.offsetHeight&&!n.disabled);
  function nearest(nodes,active,axis='x'){const r=active.getBoundingClientRect(),centre=axis==='x'?r.left+r.width/2:r.top+r.height/2;return [...nodes].filter(usable).sort((a,b)=>{const x=a.getBoundingClientRect(),y=b.getBoundingClientRect();return Math.abs((axis==='x'?x.left+x.width/2:x.top+x.height/2)-centre)-Math.abs((axis==='x'?y.left+y.width/2:y.top+y.height/2)-centre);})[0];}
  function enterResults(active){const target=nearest($('searchResults').querySelectorAll('.focusable'),active,'y');if(target){searchReturn=active;target.focus({preventScroll:true});}}
  function navigate(key,repeat=false){
    detailRestore=null;if(state.modal)return false;const active=document.activeElement;
    if(state.view==='live'){
      if(guideWindow?.navigate(key))return true;
      if(key==='ArrowDown'&&active?.closest('.live-heading,.live-context')){
        if(active.closest('.live-heading')){
          const times=[...$('liveTime').querySelectorAll('.focusable')].filter(usable),clear=$('liveClearFilters');
          const target=active.closest('#liveTools')&&times.length?nearest(times,active):usable(clear)?clear:null;
          if(target){liveHeaderReturn=active;target.focus({preventScroll:true});return true;}
        }
        guideReturn=active;if(!guideWindow?.focusEdge(false,active))guideFooter?.querySelector('.focusable')?.focus({preventScroll:true});return true;
      }
      if(key==='ArrowUp'&&active?.closest('.guide-load-status')){if(!guideWindow?.focusEdge(true,active))(usable(guideReturn)?guideReturn:$('liveTabs').querySelector('.selected'))?.focus({preventScroll:true});return true;}
      if(key==='ArrowUp'&&active?.closest('.live-context')){(usable(liveHeaderReturn)?liveHeaderReturn:nearest($('liveView').querySelectorAll('.live-heading .focusable'),active))?.focus({preventScroll:true});return true;}
      return false;
    }
    if(state.view!=='search')return false;
    const outward=globalThis.ThuisI18n?.rtl?'ArrowRight':'ArrowLeft',inward=globalThis.ThuisI18n?.rtl?'ArrowLeft':'ArrowRight';
    if(active?.closest('#tvKeyboard')){
      const nodes=[...$('tvKeyboard').children],i=nodes.indexOf(active),col=i%6,row=Math.floor(i/6);
      const edge=globalThis.ThuisI18n?.rtl?0:5;
      if(key===inward&&col===edge){if(!repeat)enterResults(active);return true;}
      if(key==='ArrowDown'&&row===5){nearest($('keyboardControls').children,active)?.focus({preventScroll:true});return true;}
      if(key==='ArrowUp'&&row===0){$('searchInput').focus({preventScroll:true});return true;}
      // Latin keys remain physically left-to-right even in an RTL interface.
      const j=i+(key==='ArrowRight'?1:key==='ArrowLeft'?-1:key==='ArrowDown'?6:-6);
      if(key===outward&&col===(globalThis.ThuisI18n?.rtl?5:0))return false;nodes[j]?.focus({preventScroll:true});return true;
    }
    // The input is controlled by the onscreen keyboard until Android's keyboard
    // is explicitly requested. Its horizontal arrows therefore navigate normally.
    if(key===outward&&active?.closest('#searchTabs')){const r=active.getBoundingClientRect(),before=[...$('searchTabs').children].some(n=>{const b=n.getBoundingClientRect();return n!==active&&Math.abs(b.top-r.top)<r.height*.5&&(globalThis.ThuisI18n?.rtl?b.right>r.right+2:b.left<r.left-2);});if(!before){if(!repeat)$('searchEntry').lastElementChild.focus({preventScroll:true});return true;}}
    if(key===inward&&active===$('searchEntry').lastElementChild){if(!repeat)$('searchTabs').firstElementChild.focus({preventScroll:true});return true;}
    if(key===outward&&active?.id==='searchReset'){if(!repeat)$('searchInput').focus({preventScroll:true});return true;}
    if(key===outward&&active?.closest('#searchResults')){
      const box=active.getBoundingClientRect(),peers=[...$('searchResults').querySelectorAll('.focusable')].filter(usable);
      const hasBefore=peers.some(n=>{const r=n.getBoundingClientRect();return n!==active&&Math.min(box.bottom,r.bottom)-Math.max(box.top,r.top)>Math.min(box.height,r.height)*.4&&(globalThis.ThuisI18n?.rtl?r.right>box.right+2:r.left<box.left-2);});
      if(!hasBefore){if(!repeat)(usable(searchReturn)?searchReturn:nearest([...$('tvKeyboard').children].filter((_,i)=>i%6===(globalThis.ThuisI18n?.rtl?0:5)),active,'y'))?.focus({preventScroll:true});return true;}
    }
    if(key===inward&&active?.closest('#keyboardControls,#searchHistory,.system-keyboard')){
      const row=active.closest('#keyboardControls,#searchHistory,.system-keyboard'),last=row.matches('.focusable')?row:[...row.querySelectorAll('.focusable')].filter(usable).at(-1);
      if(active===last){if(!repeat)enterResults(active);return true;}
    }
    return false;
  }
  liveManager.onChange(refresh=>{if(refresh==='tunerGuide'){tunerListingsChanged();ctx.homeTv?.()?.refresh?.(true);return;}if(refresh===true)live.categories={};if(state.view!=='live')return;const options=liveManager.options();if(live.provider!=='all'&&!options.some(s=>s.id===live.provider)){live.provider='all';live.offset=0;loadLive();}else if(refresh||(live.provider==='all'&&options.map(s=>s.id).sort().join('|')!==Object.keys(live.pages).sort().join('|')))loadLive(!!refresh);else paintCombined();});
  return{tunerListingsChanged,returnPoint,connected,rememberSearch,refreshSearch(){if(state.view==='search')searchChanged(searchState.query);},liveManager,handle,receive,refreshLibrary,item,details,back,navigate,query,openLibrary,search,openLive,get library(){return lib;},get live(){return live;},get guideWindow(){return guideWindow;},get searchState(){return searchState;}};
}};
