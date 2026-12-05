/* Title artwork is served by the existing native media proxies. No server tokens in the DOM. */
(function(){
  'use strict';
  const pending=new WeakMap();
  function allowed(value){
    if(typeof value!=='string'||value.length>2048)return '';
    try{
      const u=new URL(value,location.href);
      if(u.username||u.password||u.search||u.hash)return '';
      if(u.origin==='https://thuis.local'&&/^\/(?:plex-art\/[a-f0-9]{64}|media-art\/(?:emby|jellyfin)\/[a-f0-9]{64})$/.test(u.pathname))return u.href;
      // Local browser fixtures/demo assets; native builds only use the proxies above.
      if(location.hostname!=='thuis.local'&&u.origin===location.origin&&/^\/art\/[A-Za-z0-9_./-]+\.(?:png|webp)$/.test(u.pathname))return u.href;
    }catch(e){}
    return '';
  }
  function render(heading,item,changed){
    if(!heading)return;
    const title=String(item?.title||''),url=allowed(item?.titleLogo),old=pending.get(heading);
    if(old?.url===url&&old?.title===title&&(!old.failedAt||Date.now()-old.failedAt<300000))return;
    if(old?.image){old.image.onload=null;old.image.onerror=null;old.image.removeAttribute('src');}
    const state={url,title};pending.set(heading,state);heading.classList.remove('title-logo-ready');
    heading.classList.toggle('title-artwork',!!url);heading.textContent=title;
    if(!url){if(changed)changed();return;}
    const text=document.createElement('span');text.className='title-text';text.textContent=title;
    const img=document.createElement('img');img.className='title-logo';img.alt='';img.setAttribute('aria-hidden','true');img.decoding='async';
    state.image=img;heading.replaceChildren(text,img);
    img.onload=()=>{
      if(pending.get(heading)!==state||!heading.isConnected||!img.naturalWidth||!img.naturalHeight)return;
      heading.classList.add('title-logo-ready');if(changed)changed();
    };
    img.onerror=()=>{
      if(pending.get(heading)!==state)return;
      state.failedAt=Date.now();
      heading.textContent=title;heading.classList.remove('title-artwork','title-logo-ready');if(changed)changed();
    };
    img.src=url;if(changed)changed();
  }
  window.ThuisTitleArt={render};
})();
