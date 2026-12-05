/* Shared offline message runtime. Only authored UI messages are translated. */
(function(root,factory){if(typeof module==='object'&&module.exports)module.exports=factory(require('./languages.json'));else root.ThuisI18n=factory(root.ThuisLanguages);})(typeof globalThis!=='undefined'?globalThis:this,function(languages){
 'use strict';
 const packs=new Map(),byCode=new Map(languages.map(l=>[l.code,l]));let active='en',preference='auto',systems=['en'];
 function resolve(tags){for(let tag of (Array.isArray(tags)?tags:[tags])){if(typeof tag!=='string')continue;tag=tag.replace(/_/g,'-');let canonical;try{canonical=Intl.getCanonicalLocales(tag)[0];}catch{continue;}
   if(/^zh(?:-|$)/i.test(canonical))return /Hant|-(TW|HK|MO)(?:-|$)/i.test(canonical)?'zh-Hant':'zh-Hans';
   if(/^pt-BR(?:-|$)/i.test(canonical))return 'pt-BR';if(/^no(?:-|$)/i.test(canonical))return 'nb';if(byCode.has(canonical))return canonical;const base=canonical.split('-')[0];if(byCode.has(base))return base;
 }return 'en';}
 function valid(value){return value==='auto'||byCode.has(value);}
 function configure(value='auto',system=['en']){systems=Array.isArray(system)&&system.length?system:['en'];preference=valid(value)?value:'auto';active=preference==='auto'?resolve(systems):preference;return active;}
 function register(code,messages){if(byCode.has(code)&&messages&&typeof messages==='object'&&!Array.isArray(messages))packs.set(code,Object.freeze(messages));}
 function format(value,...args){return String(value).replace(/\{(\d+)\}/g,(_,i)=>{const v=args[+i];return v==null?'':typeof v==='number'?number(v):String(v);});}
 function lookup(key){const a=packs.get(active),en=packs.get('en');return a&&Object.hasOwn(a,key)?a[key]:en&&Object.hasOwn(en,key)?en[key]:key;}
 function t(key,...args){if(typeof key!=='string')return key==null?'':String(key);let value=lookup(key);if(typeof value==='object')value=value.other||key;return format(value,...args);}
 function plural(key,count,...args){let value=lookup(key);if(value&&typeof value==='object'){const form=new Intl.PluralRules(active).select(count);value=value[form]||value.other||key;}return format(value,number(count),...args);}
 function formatLocale(){for(const tag of systems){if((byCode.has(String(tag).split(/[-_]/)[0])||/^(zh|no)(?:[-_]|$)/i.test(tag))&&resolve([tag])===active){try{return Intl.getCanonicalLocales(tag)[0];}catch{}}}return active;}
 function number(value,options){return new Intl.NumberFormat(formatLocale(),options).format(value);}
 function date(value,options){return new Intl.DateTimeFormat(formatLocale(),options).format(value);}
 function metadata(){return byCode.get(active);}
 function brand(style='title'){const text=metadata().intro;return style==='wordmark'?text:text.charAt(0).toLocaleUpperCase(active)+text.slice(1);}
 const brandDocuments=new WeakSet();
 function fitWordmarks(doc){for(const box of doc.querySelectorAll('[data-brand="wordmark"]')){box.style.removeProperty('font-size');if(!box.clientWidth)continue;const needed=Math.max(box.scrollWidth,[...box.children].reduce((w,n)=>w+n.getBoundingClientRect().width,0));if(needed>box.clientWidth+1){const size=parseFloat(doc.defaultView.getComputedStyle(box).fontSize);box.style.fontSize=(size*box.clientWidth/needed*.98)+'px';}}}
 function wordmarks(doc){const info=metadata();for(const box of doc.querySelectorAll('[data-brand="wordmark"]')){const text=box.querySelector('[data-brand-text]');if(!text)continue;text.textContent=brand('wordmark');box.dir=info.dir;box.classList.toggle('joined-script',info.joined);box.style.setProperty('--brand-scale',Math.min(1,5.8/graphemes(info.intro).length));if(box.hasAttribute('aria-label'))box.setAttribute('aria-label',brand());}fitWordmarks(doc);
  if(!brandDocuments.has(doc)){brandDocuments.add(doc);let frame=0;const view=doc.defaultView,fit=()=>{if(frame)view.cancelAnimationFrame(frame);frame=view.requestAnimationFrame(()=>{frame=0;fitWordmarks(doc);});};view.addEventListener('resize',fit);if(doc.fonts)doc.fonts.ready.then(fit);if(view.ResizeObserver){const observer=new view.ResizeObserver(fit);for(const box of doc.querySelectorAll('[data-brand="wordmark"]'))observer.observe(box.parentElement);}}
 }
 function graphemes(text){try{return [...new Intl.Segmenter(active,{granularity:'grapheme'}).segment(text)].map(x=>x.segment);}catch{return Array.from(text).reduce((a,c)=>{if(/\p{Mark}/u.test(c)&&a.length)a[a.length-1]+=c;else a.push(c);return a;},[]);}}
 function staticText(root){if(!root)return;const doc=root.ownerDocument||root,walker=doc.createTreeWalker(root,4),texts=[];while(walker.nextNode())texts.push(walker.currentNode);for(const n of texts){if(n.parentElement?.closest('script,style,svg,.startup,.wordmark,[data-brand],[data-no-i18n]'))continue;const raw=n.nodeValue,key=raw.trim();if(!key)continue;const value=t(key);if(value!==key)n.nodeValue=raw.slice(0,raw.indexOf(key))+value+raw.slice(raw.indexOf(key)+key.length);}
  for(const n of root.querySelectorAll('[aria-label],[placeholder],[title]'))for(const a of ['aria-label','placeholder','title'])if(n.hasAttribute(a))n.setAttribute(a,t(n.getAttribute(a)));
 }
 function intro(doc){const box=doc.querySelector('.startup-letters');if(!box)return;const info=metadata(),letters=info.joined?[info.intro]:graphemes(info.intro);box.replaceChildren();box.dir=info.dir;box.closest('.startup-wordmark').dir=info.dir;box.classList.toggle('joined-script',info.joined);box.closest('.startup-wordmark').style.setProperty('--intro-size',Math.min(12,84/Math.max(7,graphemes(info.intro).length))+'vw');letters.forEach((letter,i)=>{const span=doc.createElement('span');span.textContent=letter;span.style.animationDelay=(160+Math.min(600,i*100))+'ms';box.append(span);});}
 function applyDocument(doc){doc.documentElement.lang=active;doc.documentElement.dir=metadata().dir;staticText(doc);wordmarks(doc);intro(doc);}
 return {languages,valid,resolve,configure,register,t,plural,number,date,metadata,brand,graphemes,staticText,wordmarks,intro,applyDocument,get locale(){return active},get formatLocale(){return formatLocale()},get preference(){return preference},get systemLanguages(){return [...systems]},get rtl(){return metadata().dir==='rtl'},hasPack:code=>packs.has(code)};
});
