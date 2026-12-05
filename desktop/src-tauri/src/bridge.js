// Installed before the unchanged desktop UI starts. Only existing management commands are exposed.
(() => {
  if (window !== window.top) return;
  const methods = 'language setLanguage status chooseAdb platformTools devices connect pair inspect install launch previewLauncherReplacement applyLauncherReplacement discardLauncherReplacement activate restore repairManagement readTvPreferences exportSettings importSettings addPhotos restoreScreensaver googleInventory googlePreview googleApply googleRestore googleDiscard inventory debloatPreview debloatApply debloatHistory debloatReconcile debloatUndo measure evidence'.split(' ');
  const api = {};
  for (const method of methods) api[method] = (...args) => window.__TAURI__.core.invoke('operation', {method,args});
  api.onProgress = callback => {
    const subscription = window.__TAURI__.event.listen('progress', event => callback(String(event.payload)));
    return () => subscription.then(remove => remove());
  };
  Object.defineProperty(window, 'thuis', {value:Object.freeze(api)});
})();
