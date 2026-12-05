/* UI copy is translated at its source; provider data and protocol values are unchanged. */
var tr = (key,...values) => globalThis.ThuisI18n ? globalThis.ThuisI18n.t(key,...values) : key.replace(/\{(\d+)\}/g,(_,i)=>String(values[+i]??""));
/* Home focus owns the preview. No stream URLs or account tokens enter this document. */
(function(){'use strict';
 function create(env){
  const {state,setup,native,request,renderHero}=env,$=id=>document.getElementById(id);
  let selected=null,timer,settle,quietTimer,swallowEnter=false,playing=false,transitioning=false,serial=0,requestId='',lastApp='',suspended=false;
  let descriptionFrame=0,descriptionSince=0,descriptionPrevious=0,descriptionPosition=0;
  if(native)document.documentElement.classList.add('native-preview');
  function measure(){const n=$('appShelf');n.style.setProperty('--app-height',n.offsetHeight+'px');}
  const observer=new ResizeObserver(measure);observer.observe($('appShelf'));window.addEventListener('resize',measure);measure();
  function resetDescription(){cancelAnimationFrame(descriptionFrame);descriptionFrame=0;descriptionSince=descriptionPrevious=descriptionPosition=0;$('heroSummary').scrollTop=0;}
  function expandDescription(){resetDescription();const summary=$('heroSummary');if(!$('screen').classList.contains('preview-quiet'))return;
   const actions=document.querySelector('.hero-actions'),space=Math.max(0,window.innerHeight-summary.getBoundingClientRect().top-actions.offsetHeight-window.innerWidth*.05);
   summary.style.setProperty('--preview-description-space',space+'px');
   // No marquee for ordinary paragraphs. Only exceptionally long descriptions need a reading viewport.
   if(summary.scrollHeight<=summary.clientHeight+2||!env.motionEnabled())return;
   const step=now=>{if(!$('screen').classList.contains('preview-quiet')||!playing||!permitted())return;if(!descriptionSince)descriptionSince=now;
    if(now-descriptionSince>5000&&descriptionPrevious){const line=parseFloat(getComputedStyle(summary).lineHeight);descriptionPosition+=Math.min(100,now-descriptionPrevious)*line/2400;summary.scrollTop=descriptionPosition;}
    descriptionPrevious=now;if(summary.scrollTop+summary.clientHeight<summary.scrollHeight-1)descriptionFrame=requestAnimationFrame(step);
   };descriptionFrame=requestAnimationFrame(step);
  }
  new MutationObserver(()=>{if($('screen').classList.contains('preview-quiet'))expandDescription();}).observe($('heroSummary'),{childList:true,characterData:true,subtree:true});
  window.addEventListener('resize',()=>{if($('screen').classList.contains('preview-quiet'))expandDescription();});
  function quietLater(){clearTimeout(quietTimer);if(playing&&permitted())quietTimer=setTimeout(()=>{if(playing&&permitted()&&document.activeElement?.closest('#continueRow,#recentRow,#nowRow,#todayRow')){$('screen').classList.add('preview-quiet');expandDescription();}},1800);}
  function reveal(){const hidden=$('screen').classList.contains('preview-quiet');$('screen').classList.remove('preview-quiet');resetDescription();quietLater();return hidden;}
  function status(value,text=''){playing=value==='playing';const n=$('heroPreviewStatus');n.dataset.status=value;n.textContent=text;n.hidden=!text;$('screen').classList.toggle('preview-visible',playing);reveal();}
  function stop(){clearTimeout(timer);timer=null;if(requestId)request('stopPreview',{requestId});requestId='';status('idle');}
  function collapse(on){const shelves=env.homeLayout().sections(),app=$('appShelf'),selectedShelf=document.activeElement?.closest('.shelf');on=!!(on&&!app.hidden&&selectedShelf&&shelves.indexOf(selectedShelf)>shelves.indexOf(app));measure();if($('screen').classList.contains('cinema-mode')!==on){clearTimeout(settle);transitioning=env.motionEnabled();env.resetScroll();settle=setTimeout(()=>{transitioning=false;env.revealFocus(document.activeElement);},transitioning?460:0);}$('screen').classList.toggle('cinema-mode',on);$('appShelf').inert=on;if(on)$('appShelf').setAttribute('aria-hidden','true');else $('appShelf').removeAttribute('aria-hidden');}
  function permitted(){return !suspended&&!document.hidden&&state.view==='home'&&!state.modal&&!state.moving&&setup.layout().slider.enabled&&state.display?.previews!==false&&!state.display?.memorySaving&&!state.display?.lowRam;}
  function schedule(){stop();if(!selected||!permitted())return;const selection=selected;
   timer=setTimeout(()=>{timer=null;if(selected!==selection||!permitted()||!document.activeElement?.closest('#continueRow,#recentRow,#nowRow,#todayRow'))return;
    if(!native||state.demo){status('unavailable',tr("Voorbeeldbibliotheek · videovoorbeelden gebruiken je gekoppelde mediadienst"));return;}
    requestId='preview_'+(++serial);status('loading',selection.kind==='now'?tr('Loading live television…'):selection.kind==='continue'?tr("Terugblik laden…"):tr("Trailer laden…"));
    if(selection.kind==='now'){request('startLivePreview',{requestId,programmeId:selection.item.id,sourceId:selection.item.sourceId,channelId:selection.item.channelId,categoryId:selection.item.categoryId||''});return;}
    if(selection.kind==='today'){const linked=[...state.recent,...state.continuing].find(m=>m.title?.toLocaleLowerCase()===selection.item.title?.toLocaleLowerCase());if(linked){request('startPreview',{requestId,provider:linked.provider||'plex',id:linked.nativeId||linked.id,itemId:linked.id,kind:'recent'});}else status('unavailable',selection.item.trailer?tr('Open programme details to watch the trailer'):tr('No trailer available'));return;}
    request('startPreview',{requestId,provider:selection.item.provider||'plex',id:selection.item.nativeId||selection.item.id,itemId:selection.item.id,kind:selection.kind});
   },700);
  }
  function refresh(){if(!selected)return;const items=selected.kind==='now'?state.tvNow:selected.kind==='today'?state.tvToday:selected.kind==='continue'?state.continuing:state.recent,item=items.find(m=>m.id===selected.item.id);if(!item||!setup.layout().slider.enabled){reset();return;}selected.item=item;state.focusedHero={...item,source:selected.kind};}
  function reset(){stop();selected=null;state.focusedHero=null;collapse(false);renderHero();}
  function focus(target){
   if(state.view!=='home'){if(selected||$('screen').classList.contains('cinema-mode'))reset();return;}
   if(target?.closest('#appShelf')){lastApp=target.dataset.package||lastApp;if(selected||$('screen').classList.contains('cinema-mode'))reset();return;}
   const row=target?.closest('#continueRow,#recentRow,#nowRow,#todayRow');
   if(!row||state.modal){stop();return;}
   const kind=({continueRow:'continue',recentRow:'recent',nowRow:'now',todayRow:'today'})[row.id],item=(kind==='now'?state.tvNow:kind==='today'?state.tvToday:kind==='continue'?state.continuing:state.recent).find(m=>m.id===target.dataset.id);
   if(!item||!setup.layout().slider.enabled){if(selected)reset();return;}
   const same=selected?.item.id===item.id&&selected.kind===kind;
   selected=same?Object.assign(selected,{item}):{item,kind};state.focusedHero={...item,source:kind};collapse(true);renderHero();
   if(!same||!requestId&&!timer)schedule();
  }
  function closest(row,from){const origin=from.getBoundingClientRect(),x=origin.left+origin.width/2;let best,distance=Infinity;for(const n of row.querySelectorAll('.focusable')){if(n.disabled)continue;const r=n.getBoundingClientRect();if(!r.width||!r.height)continue;const next=Math.abs(r.left+r.width/2-x);if(next<distance){best=n;distance=next;}}return best;}
  const remembered=new Map();
  document.addEventListener('focusin',e=>{const shelf=e.target.closest('#homeRows .shelf');if(shelf&&e.target.closest('.app-row,.media-row'))remembered.set(shelf,e.target);});
  function navigate(key){
   if(state.view!=='home'||state.modal||state.moving||!['ArrowUp','ArrowDown'].includes(key))return false;
   const active=document.activeElement,shelf=active?.closest('#homeRows .shelf');if(!shelf)return false;
   const shelves=env.homeLayout().sections().filter(s=>!s.hidden&&s.querySelector('.app-row .focusable,.media-row .focusable'));
   const index=shelves.indexOf(shelf),next=shelves[index+(key==='ArrowDown'?1:-1)];
   if(active.closest('.section-heading')&&key==='ArrowDown'){shelf.querySelector('.app-row .focusable,.media-row .focusable')?.focus({preventScroll:true});return true;}
   if(next){if(next.id==='appShelf')collapse(false);const saved=remembered.get(next),row=next.querySelector('.app-row,.media-row');
    const target=saved?.isConnected&&!saved.disabled?saved:closest(row,active);target?.focus({preventScroll:true});return true;}
   return key==='ArrowDown';
  }
  function receive(data){if(!requestId||data.requestId!==requestId||!selected||!permitted())return;
   if(data.status==='stopped'){requestId='';status('idle');return;}
   const texts=selected.kind==='now'?{playing:tr('Live now'),ended:tr('Live preview ended'),unavailable:tr('Live preview is unavailable. Open the channel to watch.'),error:tr('Live preview is unavailable. Open the channel to watch.')}:{playing:selected.kind==='continue'?tr("Terugblik · tot je opgeslagen kijkpositie"):tr("Trailer"),ended:selected.kind==='continue'?tr("Je bent weer bij · open de titel om verder te kijken"):tr("Trailer afgelopen"),unavailable:selected.kind==='continue'?tr("Geen terugblik beschikbaar"):tr("Geen trailer beschikbaar"),error:tr("Videovoorbeeld niet beschikbaar")};
   if(texts[data.status])status(data.status,texts[data.status]);
  }
  function pause(){suspended=true;stop();}
  function resume(){suspended=false;focus(document.activeElement);}
  function optionsChanged(){if(!setup.layout().slider.enabled){if(selected)reset();return;}if(selected)schedule();}
  document.addEventListener('visibilitychange',()=>document.hidden?pause():resume());
  document.addEventListener('keydown',e=>{if(e.key==='Enter'&&swallowEnter){e.preventDefault();e.stopImmediatePropagation();return;}const wasHidden=reveal();if(wasHidden&&['Enter','Escape','BrowserBack'].includes(e.key)&&!(e.key==='Enter'&&selected?.kind==='now')){swallowEnter=e.key==='Enter';e.preventDefault();e.stopImmediatePropagation();}},true);
  document.addEventListener('keyup',e=>{if(e.key==='Enter'&&swallowEnter){swallowEnter=false;e.preventDefault();e.stopImmediatePropagation();}},true);
  document.addEventListener('click',e=>{if(reveal()&&selected?.kind!=='now'){e.preventDefault();e.stopImmediatePropagation();}},true);
  document.addEventListener('pointermove',()=>{if(playing)reveal();});
  return {layoutChanged(){if(selected&&$(selected.kind+'Shelf')?.hidden){reset();return;}if(selected)collapse(true);else measure();},focus,navigate,receive,pause,resume,stop,reset,refresh,optionsChanged,reveal,hidden:n=>!!n.closest('#appShelf')&&$('screen').classList.contains('cinema-mode'),get pending(){return !!timer||!!requestId;},get active(){return !!selected;},get transitioning(){return transitioning;}};
 }
 window.ThuisHomeCinema={create};
})();
