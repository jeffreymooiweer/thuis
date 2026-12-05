'use strict';
const {contextBridge, ipcRenderer} = require('electron');
const invoke = async (method,...args) => {const result = await ipcRenderer.invoke(method,...args); if (!result.ok) throw new Error(result.error); return result.value;};
contextBridge.exposeInMainWorld('thuis', {
  language:()=>invoke('language'), setLanguage:value=>invoke('setLanguage',value),
  status:() => invoke('status'), chooseAdb:() => invoke('chooseAdb'), platformTools:() => invoke('platformTools'),
  devices:() => invoke('devices'), connect:address => invoke('connect',address), pair:(address,code) => invoke('pair',address,code),
  inspect:id => invoke('inspect',id), install:id => invoke('install',id), launch:(id,page) => invoke('launch',id,page),
  previewLauncherReplacement:(id,choice)=>invoke('previewLauncherReplacement',id,choice), applyLauncherReplacement:(id,token)=>invoke('applyLauncherReplacement',id,token), discardLauncherReplacement:token=>invoke('discardLauncherReplacement',token),
  activate:(id,allowBridge) => invoke('activate',id,allowBridge), restore:id => invoke('restore',id),
  repairManagement:id=>invoke('repairManagement',id),readTvPreferences:id=>invoke('readTvPreferences',id),exportSettings:(id,photos)=>invoke('exportSettings',id,photos),importSettings:id=>invoke('importSettings',id),addPhotos:id=>invoke('addPhotos',id),restoreScreensaver:id=>invoke('restoreScreensaver',id),
  googleInventory:id=>invoke('googleInventory',id),googlePreview:(id,selection)=>invoke('googlePreview',id,selection),googleApply:(id,token)=>invoke('googleApply',id,token),googleRestore:id=>invoke('googleRestore',id),googleDiscard:token=>invoke('googleDiscard',token),
  inventory:(id,options)=>invoke('inventory',id,options),debloatPreview:(id,options,selection)=>invoke('debloatPreview',id,options,selection),debloatApply:(id,plan)=>invoke('debloatApply',id,plan),
  debloatHistory:()=>invoke('debloatHistory'),debloatReconcile:(id,session)=>invoke('debloatReconcile',id,session),debloatUndo:(id,session,packages)=>invoke('debloatUndo',id,session,packages),measure:id=>invoke('measure',id),evidence:key=>invoke('evidence',key),
  onProgress:callback => {const handler = (_event,message) => callback(String(message)); ipcRenderer.on('progress',handler); return () => ipcRenderer.removeListener('progress',handler);}
});
