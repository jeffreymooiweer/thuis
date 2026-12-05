/* Load only English plus the selected local pack, then start the existing UI. */
(async function(){
 'use strict';
 const I=window.ThuisI18n,desktop=document.documentElement.dataset.app==='desktop';let info={preference:'auto',systemLanguages:navigator.languages?.length?navigator.languages:[navigator.language||'en']};
 try{if(desktop&&window.thuis?.language)info=await window.thuis.language();else if(window.ThuisAndroid?.language)info=JSON.parse(window.ThuisAndroid.language());else info.preference=localStorage.getItem('thuis-language')||'auto';}catch{}
 const selected=I.configure(info.preference,info.systemLanguages);
 function load(path){return new Promise((resolve,reject)=>{const s=document.createElement('script');s.async=false;s.src=path;s.onload=resolve;s.onerror=reject;document.head.append(s);});}
 try{await load('i18n/en.js');if(selected!=='en')await load('i18n/'+selected+'.js');}catch{I.configure('en',info.systemLanguages);}
 I.applyDocument(document);
 I.select=async function(value){if(!I.valid(value))return false;try{if(desktop&&window.thuis?.setLanguage){await window.thuis.setLanguage(value);return true;}else if(window.ThuisAndroid?.request){window.ThuisAndroid.request('setLanguage',JSON.stringify({locale:value}));return true;}else localStorage.setItem('thuis-language',value);location.reload();return true;}catch{return false;}};
 const scripts=desktop?['app.js','manage.js','setup-guide.js','replacement.js','google-services.js']:['text.js','core.js','title-art.js','config.js','setup.js','live-tv-text.js','live-tv.js','guide.js','sports.js','guide-window.js','search-model.js','discovery.js','browse.js','home-layout.js','home-cinema.js','home-tv.js','requests.js','store.js','app.js'];
 try{await Promise.all(scripts.map(load));document.documentElement.classList.add('i18n-ready');window.dispatchEvent(new Event('thuis-language-ready'));}catch{document.documentElement.classList.add('i18n-ready');const msg=document.createElement('p');msg.textContent=I.t('Dat is niet gelukt. Probeer het opnieuw.');document.body.append(msg);if(!desktop&&window.ThuisAndroid)window.ThuisAndroid.request('menuLoadFailed','{}');}
})();
