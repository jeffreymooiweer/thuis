/* Offline, illustrative walkthrough. It never invokes ADB or changes a TV setting. */
(()=>{
'use strict';
const dialog=$('guideDialog'),stage=$('guideStage'),menu=$('lessonMenu'),remote=stage.querySelector('.lesson-remote');
const reduced=window.matchMedia('(prefers-reduced-motion: reduce)');
let step=0,elapsed=0,lastTime=0,raf=0,paused=false,opener=null,lastFrame='';
const duration=[3600,5200,3400,3400,3200];
const el=(tag,text,cls)=>{const n=document.createElement(tag);if(text!==undefined)n.textContent=text;if(cls)n.className=cls;return n;};
const path=(...keys)=>keys.map(k=>tr(k)).join(' › ');
function config(){
  const system=$('guideSystem').value,method=$('guideMethod').value;
  const group=system==='google'?'System':system==='android'?'Device preferences':'Instellingen';
  const build=system==='mi'?'Product model':system==='google'?'Android TV OS build':'Build';
  const debugGroup=system==='mi'?'Account & security':group;
  const toggle=method==='pair'?'Wireless debugging':method==='usb'?'USB debugging':system==='mi'?'ADB debugging':'Network debugging';
  return {system,method,group,build,debugGroup,toggle};
}
function renderCopy(){
  const c=config();const data=[
    ['Instellingen','Open Settings on your TV.',c.system==='mi'?path('Instellingen','About'):path('Instellingen',c.group,'About'),'Choose the menus shown on your TV.'],
    ['Developer options','Select the highlighted item and press OK seven times.',path('About',c.build),''],
    [c.toggle,'Go back and enable debugging.',path(c.debugGroup,c.system==='mi'?'ADB debugging':'Developer options',c.system==='mi'?'Aan':c.toggle),c.method==='network'?'USB debugging alone does not enable network access on every TV.':'Use the connection method your TV provides.'],
    ['Connect your TV',c.method==='pair'?'Use the pairing address and code first. Then connect above using the connection address, which often has a different port.':c.method==='usb'?'USB devices appear here when ADB recognises them.':'Find the IP address in Network settings or About → Status.',c.method==='pair'?path('Wireless debugging','Pair using pairing code'):c.method==='usb'?'USB':path('About','Status','IP address'),c.method==='usb'?'Use the connection method your TV provides.':'Use the same network for your TV and computer.'],
    ['Allow on the TV','Connect in the desktop app, then approve this computer on your TV.','',c.method==='pair'?'Use the pairing address and code first. Then connect above using the connection address, which often has a different port.':'']
  ][step];
  $('guideStepLabel').textContent=tr('Step {0} of {1}',step+1,5);$('lessonTitle').textContent=tr(data[0]);$('lessonText').textContent=tr(data[1]);$('lessonPath').textContent=data[2];$('lessonPath').hidden=!data[2];$('lessonNote').textContent=data[3]?tr(data[3]):'';
  $('nextGuide').textContent=step===4?tr('Connect'):tr('Volgende');sync();
}
function row(text,current=false,toggle=false){const n=el('div',tr(text),'lesson-item'+(current?' current':''));if(toggle)n.append(el('i',undefined,'fake-toggle'));return n;}
function draw(ms){
  const c=config(),press=step===1?Math.max(0,Math.min(7,Math.floor((ms-350)/620)+1)):0;
  const phase=step===0?(ms>2200?2:ms>1000?1:0):step===2?(ms>1300?1:0):step===3?(ms>1500?1:0):step===4?(ms>1500?1:0):press;
  const pressed=step===1&&press>0&&press<=7&&ms<4700&&(ms-350)%620<210;
  remote.classList.toggle('pressed',pressed||(step===2&&ms>1300&&ms<1550)||(step===4&&ms>1500&&ms<1750));
  stage.dataset.pressCount=String(press);$('pressCounter').textContent=step===1?press+' / 7':'';
  const key=[step,phase,c.system,c.method].join(':');if(key===lastFrame)return;lastFrame=key;
  menu.replaceChildren();menu.classList.remove('enter');void menu.offsetWidth;if(step===0)menu.classList.add('enter');
  $('lessonToast').classList.remove('visible');$('lessonToast').textContent='';
  if(step===0){
    menu.append(el('h4',tr(phase===2?c.group:'Instellingen')));
    if(phase===2)menu.append(row('About',true),row('Developer options'));
    else menu.append(row('Instellingen'),row(c.group,phase===1),row('About',phase===0));
  }else if(step===1){
    menu.append(el('h4',tr('About')),row('Android TV'),row(c.build,true));
    if(press===7){$('lessonToast').textContent=tr('Developer options')+' ✓';$('lessonToast').classList.add('visible');}
  }else if(step===2){
    menu.append(el('h4',tr(c.system==='mi'?'Account & security':'Developer options')));
    const n=row(c.toggle,true,true);n.classList.toggle('enabled',phase===1);menu.append(n,row(phase===1?'Aan':'Uit'));
  }else if(step===3){
    menu.append(el('h4',tr(c.method==='pair'?'Wireless debugging':c.method==='usb'?'USB':'IP address')));
    if(c.method==='pair'){menu.append(row(phase===0?'Pairing address':'TV IP address or hostname'));menu.append(row(phase===0?'192.0.2.10:40001':'192.0.2.10:45001',true));if(phase===0)menu.append(row('123456'));}
    else if(c.method==='usb')menu.append(row('USB debugging',true,true),row('Available devices'));
    else menu.append(row('192.0.2.10',true),row('Connect'));
  }else{
    menu.append(el('h4',tr('Allow on the TV')),row('Connect your TV'));
    menu.append(row('Allow on the TV',true));
    if(phase){$('lessonToast').textContent=tr('Connected')+' ✓';$('lessonToast').classList.add('visible');}
  }
}
function sync(){
  $('previousGuide').disabled=busy||step===0;$('pauseGuide').disabled=busy||reduced.matches||elapsed>=duration[step];$('replayGuide').disabled=busy||reduced.matches;
  $('pauseGuide').textContent=paused?tr('Afspelen'):tr('Pauzeren');stage.classList.toggle('paused',paused);
}
window.syncGuideControls=sync;
function tick(now){
  if(!dialog.open)return;if(!lastTime)lastTime=now;
  if(!paused)elapsed=Math.min(duration[step],elapsed+now-lastTime);lastTime=now;draw(elapsed);
  if(elapsed<duration[step])raf=requestAnimationFrame(tick);else{raf=0;sync();}
}
function restart(){cancelAnimationFrame(raf);raf=0;elapsed=reduced.matches?duration[step]:0;paused=false;lastTime=0;lastFrame='';renderCopy();draw(elapsed);if(!reduced.matches&&dialog.open)raf=requestAnimationFrame(tick);}
function open(){opener=document.activeElement;step=0;dialog.showModal();restart();$('guideSystem').focus();}
function close(){cancelAnimationFrame(raf);raf=0;dialog.close();opener?.focus();}
$('openGuide').onclick=open;$('startGuide').onclick=open;$('closeGuide').onclick=close;
// Escape and the close button share cleanup and return keyboard focus to the opener.
dialog.addEventListener('cancel',e=>{e.preventDefault();close();});dialog.addEventListener('close',()=>{cancelAnimationFrame(raf);raf=0;});
$('guideSystem').onchange=restart;$('guideMethod').onchange=restart;
$('previousGuide').onclick=()=>{if(step>0){step--;restart();}};
$('nextGuide').onclick=()=>{if(step<4){step++;restart();}else{const method=config().method;close();showPane('device');$('connectionDetails').open=true;if(method==='pair'){$('pairDetails').open=true;$('pairAddress').focus();}else $(method==='usb'?'device':'address').focus();}};
$('pauseGuide').onclick=()=>{paused=!paused;sync();};$('replayGuide').onclick=restart;
reduced.addEventListener('change',()=>{if(dialog.open)restart();});
})();
