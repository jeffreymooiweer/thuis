(function(root,factory){if(typeof module==='object'&&module.exports)module.exports=factory();else root.ThuisConfig=factory();})(typeof window!=='undefined'?window:this,function(){
  'use strict';
  const settingsMenu = [
    ["languageSettings", "Taal / Language", "Taal van de app en de intro"],
    ["homeLayout", "Startscherm en apps", "Uitgelichte titels, inhoudsrijen en je apps"],
    ["services", "Diensten en bibliotheken", "Je films, series en live tv"],
    ["displaySettings", "Beweging en geluid", "Animaties, opstartgeluid en snelheid"],
    ["screensaverSettings", "Schermbeveiliging", "Bestaande schermbeveiliging of eigen afbeeldingen"],
    ["tvSettings", "Tv-instellingen", "Beeld, geluid en netwerk van de tv"],
    ["advancedSettings", "Geavanceerd", "Home-knop, privacy en de desktopapp"],
    ["helpSettings", "Hulp en uitleg", "Bediening, opnieuw instellen en over Thuis"]
  ];
  const providers=['plex','emby','jellyfin'];
  const names={plex:'Plex',emby:'Emby',jellyfin:'Jellyfin'};
  const strings=(v,max=150)=>Array.isArray(v)?[...new Set(v.filter(x=>typeof x==='string'&&x.length<=160))].slice(0,max):[];
  const choice=(v,allowed,fallback)=>allowed.includes(v)?v:fallback;
  const object=v=>v&&typeof v==='object'&&!Array.isArray(v)?v:{};
  const rowIds=['apps','continue','recent','now','today'];
  const rowId=v=>rowIds.includes(v)||/^app:[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z0-9_]+)+$/.test(v);
  function layout(p={}){
    p=object(p);
    const slider=p.slider||{},rows=p.rows||{};
    const libraries={};for(const id of providers)if(Array.isArray(p.libraries?.[id]))libraries[id]=strings(p.libraries[id]);
    return {apps:strings(p.apps),hiddenApps:strings(p.hiddenApps),recommendations:strings(p.recommendations),libraries,
      rowOrder:[...new Set([...strings(p.rowOrder).filter(rowId),...rowIds])],
      slider:{enabled:slider.enabled===true,sources:strings(slider.sources,3).filter(x=>providers.includes(x)),mode:choice(slider.mode,['mix','recent','continue'],'mix'),rotate:slider.rotate!==false},rows:{apps:rows.apps!==false,recent:rows.recent!==false,continue:rows.continue!==false}};
  }
  function normalize(input={}){
    input=object(input);
    // One-time compatibility with backups/settings from before profiles were removed.
    const legacy=input.version!==2&&Array.isArray(input.profiles);
    const list=legacy?input.profiles.slice(0,8).map(object):[];
    const home=legacy?((typeof input.activeProfile==='string'&&input.activeProfile&&list.find(p=>p.id===input.activeProfile))||list[0]):input.home;
    let step=Math.min(6,Math.max(0,Number.isInteger(input.wizard?.step)?input.wizard.step:0));
    if((input.wizard?.revision||1)<2){if(legacy&&step>=5)step--;step=step===0?0:step<=2?1:step===3?5:6;}
    return {version:2,language:(["auto",...["en", "nl", "de", "fr", "es", "it", "pt", "pt-BR", "da", "sv", "nb", "fi", "is", "pl", "cs", "sk", "hu", "ro", "bg", "hr", "sl", "sr", "el", "tr", "ru", "uk", "ar", "he", "fa", "hi", "bn", "ta", "id", "ms", "th", "vi", "ja", "ko", "zh-Hans", "zh-Hant", "et", "lv", "lt", "ca", "af", "sw"]].includes(input.language)?input.language:"auto"),home:layout(home),liveTv:{homeSource:typeof input.liveTv?.homeSource==='string'&&/^(src_|tuner_)[a-f0-9]{32}$/.test(input.liveTv.homeSource)?input.liveTv.homeSource:'',homeNow:input.liveTv?.homeNow!==false,homeToday:input.liveTv?.homeToday!==false,homeMetadata:input.liveTv?.homeMetadata!==false,homePrefetch:input.liveTv?.homePrefetch!==false,providers:strings(input.liveTv?.providers||providers,3).filter(p=>providers.includes(p)),hiddenSources:strings(input.liveTv?.hiddenSources,30),apps:Array.isArray(input.liveTv?.apps)?strings(input.liveTv.apps):null,favorites:strings(input.liveTv?.favorites,500),hiddenChannels:strings(input.liveTv?.hiddenChannels,500),channelOrder:strings(input.liveTv?.channelOrder,500),compactSports:input.liveTv?.compactSports!==false,sportsZap:choice(input.liveTv?.sportsZap,["all","scheduled"],"all"),sportsChannels:Object.fromEntries(Object.entries(object(input.liveTv?.sportsChannels)).filter(([k,v])=>k.length<=160&&["event","regular"].includes(v)).slice(0,500))},
      wizard:{status:choice(input.wizard?.status,['new','inProgress','later','done'],'new'),step,revision:2},
      preserve:strings(input.preserve||['cast','google','voice','liveTV'],4).filter(x=>['cast','google','voice','liveTV'].includes(x)),protectedApps:strings(input.protectedApps),debloatPreset:choice(input.debloatPreset,['light','balanced','advanced','custom'],'light')};
  }
  function migrate(legacy={},existing=false){
    return normalize({version:2,wizard:{status:existing?'done':'new',step:0},home:{apps:legacy.order||[],slider:{enabled:existing,sources:existing?['plex']:[],mode:legacy.mode||'mix',rotate:legacy.rotate!==false}}});
  }
  function fair(lists,limit=24){const out=[],seen=new Set();for(let i=0;out.length<limit&&lists.some(x=>i<x.length);i++)for(const list of lists){const item=list[i];if(item&&!seen.has(item.id)){seen.add(item.id);out.push(item);if(out.length===limit)break;}}return out;}
  function media(config,sources,chooseHero){
    const p=config.home,order=[...p.slider.sources,...providers.filter(x=>!p.slider.sources.includes(x))];
    const filtered=(id,key)=>(sources[id]?.status==='disconnected'?[]:sources[id]?.[key]||[]).filter(x=>!p.libraries[id]?.length||p.libraries[id].includes(x.libraryId));
    return {hero:p.slider.enabled?fair(p.slider.sources.map(id=>chooseHero(filtered(id,'recent'),filtered(id,'continuing'),p.slider.mode)),8):[],recent:p.rows.recent?fair(order.map(id=>filtered(id,'recent'))):[],continuing:p.rows.continue?fair(order.map(id=>filtered(id,'continuing'))):[]};
  }
  function exportConfig(config){return normalize(config);}
  return {settingsMenu,providers,names,normalize,migrate,fair,media,exportConfig};
});
