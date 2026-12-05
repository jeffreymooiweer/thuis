/* UI copy is translated at its source; provider data and protocol values are unchanged. */
var tr = (key,...values) => globalThis.ThuisI18n ? globalThis.ThuisI18n.t(key,...values) : key.replace(/\{(\d+)\}/g,(_,i)=>String(values[+i]??""));
(function(root,factory){if(typeof module==='object'&&module.exports)module.exports=factory();else root.ThuisCore=factory();})(typeof window!=='undefined'?window:this,function(){
  'use strict';
  function unique(items){const seen=new Set();return items.filter(x=>x&&x.id&&!seen.has(x.id)&&seen.add(x.id));}
  function chooseHero(recent,continuing,mode){
    const a=unique(recent||[]),b=unique(continuing||[]);let list=[];
    if(mode==='recent')list=a;else if(mode==='continue')list=b;else{const resuming=new Set(b.map(x=>x.id)),fresh=a.filter(x=>!resuming.has(x.id));for(let i=0;i<Math.max(fresh.length,b.length);i++){if(fresh[i])list.push(fresh[i]);if(b[i])list.push(b[i]);}}
    const withArt=unique(list).filter(x=>x.art||x.thumb);return (withArt.length?withArt:unique(list)).slice(0,8);
  }
  function progress(item){return item.duration>0?Math.min(100,Math.max(0,100*(item.viewOffset||0)/item.duration)):0;}
  function remaining(item){const min=Math.max(0,Math.ceil(((item.duration||0)-(item.viewOffset||0))/60000));return min?tr("{0} min over", min):'';}
  function runtime(ms){const m=Math.round((ms||0)/60000);return m>=60?tr("{0} u {1}", Math.floor(m/60), m%60?tr('{0} min',m%60):''):m?tr("{0} min", m):'';}
  function qualityBadge(value){
    const key=String(value||'').trim().toLowerCase();
    const aliases={'2160':'4k','2160p':'4k','uhd':'4k','4320':'8k','4320p':'8k','1080':'1080p','720':'720p','480':'480p','576':'576p','1440':'1440p','qhd':'1440p'};
    const labels={'8k':['8K','ULTRA HD'],'4k':['4K','ULTRA HD'],'1440p':['1440P','QUAD HD'],'1080p':['1080P','FULL HD'],'1080i':['1080I','FULL HD'],'720p':['720P','HD'],'576p':['576P','SD'],'480p':['480P','SD'],'sd':['SD','VIDEO'],'hd':['HD','VIDEO']};
    const canonical=Object.prototype.hasOwnProperty.call(aliases,key)?aliases[key]:key;
    const pair=Object.prototype.hasOwnProperty.call(labels,canonical)?labels[canonical]:null;return pair?{label:pair[0],detail:pair[1],description:tr("Bronkwaliteit: {0}", pair.join(' '))}:null;
  }
  function orderApps(apps,order){const positions=new Map((order||[]).map((id,i)=>[id,i]));return [...apps].sort((a,b)=>{const pa=positions.has(a.package)?positions.get(a.package):999,pb=positions.has(b.package)?positions.get(b.package):999;return pa-pb||a.name.localeCompare(b.name,globalThis.ThuisI18n?.locale||'nl');});}
  function moveApp(order,id,delta){const a=[...order],i=a.indexOf(id),j=i+delta;if(i>=0&&j>=0&&j<a.length)[a[i],a[j]]=[a[j],a[i]];return a;}
  function search(items,apps,q){q=q.trim().toLocaleLowerCase(globalThis.ThuisI18n?.locale||'nl-NL');if(!q)return[];return [...unique(items).filter(x=>(x.title+' '+(x.subtitle||'')).toLocaleLowerCase(globalThis.ThuisI18n?.locale||'nl-NL').includes(q)).map(x=>({kind:'media',item:x})),...apps.filter(x=>x.name.toLocaleLowerCase(globalThis.ThuisI18n?.locale||'nl-NL').includes(q)).map(x=>({kind:'app',item:x}))].slice(0,20);}
  return{unique,chooseHero,progress,remaining,runtime,qualityBadge,orderApps,moveApp,search};
});
