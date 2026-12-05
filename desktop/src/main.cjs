'use strict';
const {app, BrowserWindow, ipcMain, dialog, shell, session} = require('electron');
const path = require('node:path');
const {pathToFileURL} = require('node:url');
const {installer} = require('./installer.cjs');
const {t:tr} = require('./locale.cjs');
let window;
const uiFile = path.join(__dirname, 'ui', 'index.html');
const uiUrl = pathToFileURL(uiFile).href;
if (!app.requestSingleInstanceLock()) app.quit();
else {
  app.on('second-instance', () => {if (window) {if (window.isMinimized()) window.restore(); window.focus();}});
  app.whenReady().then(async () => {
    const dataDir = app.getPath('userData');
    const backend = await installer({dataDir, version:app.getVersion(), systemLanguages:app.getPreferredSystemLanguages?.()||[app.getSystemLocale?.()||'en'],
      payloadDir:app.isPackaged ? path.join(process.resourcesPath,'payload') : path.join(__dirname,'..','payload'),
      title(name){app.setName(name); if(window&&!window.isDestroyed())window.setTitle(name);},
      reload(){if(window&&!window.isDestroyed())window.webContents.reload();},
      progress(message){if(window&&!window.isDestroyed())window.webContents.send('progress',message);},
      openDialog:options=>dialog.showOpenDialog(window,options), saveDialog:options=>dialog.showSaveDialog(window,options),
      question:options=>dialog.showMessageBox(window,options), external:url=>shell.openExternal(url)});
    for (const method of backend.methods) ipcMain.handle(method,async(event,...args)=>{
      if (!window || event.sender !== window.webContents || event.senderFrame !== window.webContents.mainFrame || event.senderFrame.url !== uiUrl) return {ok:false,error:tr('Unknown sender.')};
      try {return {ok:true,value:await backend.invoke(method,...args)};} catch(error){return {ok:false,error:String(error.message||tr('That did not work.')).slice(0,2000)};}
    });
    // No arbitrary command, filesystem, URL or ipcRenderer access crosses the bridge.
    session.defaultSession.setPermissionRequestHandler((_wc,_permission,callback) => callback(false));
    session.defaultSession.setPermissionCheckHandler(() => false);
    function createWindow() {
      window = new BrowserWindow({width:1180,height:840,minWidth:900,minHeight:680,backgroundColor:'#101214',title:tr("Thuis Installer"),autoHideMenuBar:true,webPreferences:{preload:path.join(__dirname,'preload.cjs'),nodeIntegration:false,contextIsolation:true,sandbox:true,webSecurity:true}});
      window.webContents.setWindowOpenHandler(() => ({action:'deny'}));
      window.webContents.on('will-navigate', event => event.preventDefault());
      window.webContents.on('will-attach-webview', event => event.preventDefault());
      window.on('close', event => {if (backend.busy()) {event.preventDefault(); window.webContents.send('progress',tr("Wait for installation or recovery to finish before closing."));}});
      window.loadFile(uiFile);
    }
    createWindow();
    app.on('activate', () => {if (BrowserWindow.getAllWindows().length === 0) createWindow();});
  });
  app.on('window-all-closed', () => {if (process.platform !== 'darwin') app.quit();});
}
