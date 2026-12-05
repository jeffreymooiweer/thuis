/* Review and apply a dedicated launcher replacement; no automatic debloat. */
'use strict';
(() => {
 let plan=null,selectedDevice='',request=0,wasReplacement=false;
 const dialog=$('replacementDialog');
 function discard(){if(plan?.id)api?.discardLauncherReplacement?.(plan.id).catch(()=>{});plan=null;selectedDevice='';}
 function close(){if(busy)return;request++;discard();dialog.close();$('replaceLauncher').focus();}
 function render(value){plan=value;$('replacementTv').textContent=value.device||$('deviceName').textContent;$('replacementChoiceLabel').hidden=value.candidates.length<=1;
  const choose=$('replacementChoice');choose.replaceChildren(new Option(tr('Choose the launcher to replace.'),''));for(const c of value.candidates)choose.append(new Option(c.name,c.package));choose.value=value.package||'';
  $('replacementDescription').textContent=value.id?tr('{0} will be replaced by Thuis.',value.name)+(value.startupAssist?' '+tr('This TV needs the automatic startup helper. The installer will enable it while keeping Google setup services available.'):''):tr('Choose the launcher to replace.');sync();
 }
 function sync(){const active=selected?.replacement?.status==='active',recover=selected?.replacement?.canRestore;
  $('disableOriginal').disabled=$('keepOriginal').disabled=busy||!!recover||!selected?.installed;
  if(recover)$('disableOriginal').checked=true;else if(wasReplacement)$('keepOriginal').checked=true;wasReplacement=!!recover;
  const disable=$('disableOriginal').checked;
  $('replaceLauncher').hidden=!disable||!!recover;$('activate').hidden=disable||!!recover;
  $('replaceLauncher').disabled||=!!recover||!api?.previewLauncherReplacement;
  $('replacementRestore').hidden=!recover;
  $('cleanupNext').hidden=!active;$('keepLaunchers').hidden=disable||!!recover;
  $('replacementSummary').textContent=active?tr(selected.replacement.startupAssist?'Thuis is ready with automatic startup. The original launcher is disabled.':'Thuis is now the launcher. The original launcher is disabled.'):recover?tr('Restore the original launcher before replacing it again.'):tr('The installer saves your original home screen and checks what the Home button actually opens.');
  $('confirmReplacement').disabled=busy||!plan?.id||selectedDevice!==selected?.serial;
  $('stepHome').classList.toggle('done',!!active);if(active)$('stepHome').classList.remove('active');
 }
 window.syncReplacementControls=sync;
 $('replaceLauncher').onclick=()=>task(async()=>{discard();selectedDevice=id();const sequence=++request,value=await api.previewLauncherReplacement(selectedDevice);if(sequence!==request)return;render(value);dialog.showModal();$('cancelReplacement').focus();});
 $('replacementChoice').onchange=()=>{const choice=$('replacementChoice').value;discard();selectedDevice=id();if(!choice)return sync();task(async()=>{const value=await api.previewLauncherReplacement(selectedDevice,choice);render(value);});};
 $('confirmReplacement').onclick=()=>{if(!plan?.id||selectedDevice!==id())return;const token=plan.id,target=selectedDevice;plan=null;dialog.close();task(async()=>{say(tr('Setting up Thuis and checking the Home button…'));try{const result=await api.applyLauncherReplacement(target,token);showInfo(await api.inspect(target));say(result.message);}catch(e){try{showInfo(await api.inspect(target));}catch{clearDevice();}throw e;}});};
 $('cancelReplacement').onclick=close;dialog.addEventListener('cancel',event=>{event.preventDefault();close();});
 $('cleanupNext').onclick=()=>showPane('apps');
 function changeRoute(){request++;discard();if($('disableOriginal').checked){$('allowBridge').checked=false;$('keepLaunchers').open=false;}controls();}
 $('disableOriginal').onchange=$('keepOriginal').onchange=changeRoute;
 // Opening the dedicated route only changes this form. Preview and confirmation
 // are still required before the desktop app sends any TV mutation.
 document.addEventListener('thuis-launcher-options',()=>{if(busy)return;showPane('device');if(selected?.installed&&selected.compatible){if(!selected.replacement?.canRestore){$('disableOriginal').checked=true;changeRoute();}$('homeCard').scrollIntoView({block:'center',behavior:'instant'});(selected.replacement?.canRestore?$('replacementRestore'):$('replaceLauncher')).focus();}else $('install').focus();});
 $('replacementRestore').onclick=()=>showPane('restore');
 document.addEventListener('thuis-device-changed',()=>{request++;discard();$('keepOriginal').checked=true;dialog.close();});
 sync();
})();
