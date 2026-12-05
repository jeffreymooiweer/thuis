const {t:tr} = require('./locale.cjs');
'use strict';
const {spawn} = require('node:child_process');
const fs = require('node:fs/promises');
const path = require('node:path');
const crypto = require('node:crypto');
const net = require('node:net');
const deviceProfile = require('./device-profile.cjs');

const PACKAGE = 'nl.thuis.launcher';
const HOME = PACKAGE + '/.MainActivity';
const BRIDGE = PACKAGE + '/.HomeBridgeService';
const GOOGLE = 'com.google.android.apps.tv.launcherx/.home.HomeActivity';
const digest = value => crypto.createHash('sha256').update(value).digest('hex');
const pause = ms => new Promise(resolve => setTimeout(resolve, ms));
// ADB joins shell arguments on the TV. execFile/spawn alone only protects the host.
const shellArg = value => /^[A-Za-z0-9_./:@%+=,-]+$/.test(String(value)) ? String(value) : "'" + String(value).replace(/'/g, "'\\''") + "'";

function component(value) {
  if (typeof value !== 'string' || !/^[A-Za-z][A-Za-z0-9_.]*\/[A-Za-z.][A-Za-z0-9_.$]*$/.test(value)) throw new Error(tr("Invalid Android component."));
  const [pkg, name] = value.split('/');
  return pkg + '/' + (name.startsWith('.') ? pkg + name : name);
}
const same = (a, b) => {try {return component(a) === component(b);} catch {return false;}};
const ours = value => same(value, BRIDGE);
function serial(value) {
  if (typeof value !== 'string' || !/^[A-Za-z0-9\[][A-Za-z0-9_.:[\]%-]{0,240}$/.test(value)) throw new Error(tr("Choose a valid device from the device list."));
  return value;
}
function endpoint(value, defaultPort = 5555) {
  if (typeof value !== 'string') throw new Error(tr("Enter your TV address."));
  value = value.trim();
  const ipv6 = value.match(/^\[([0-9a-fA-F:]+)\](?::(\d+))?$/);
  let host, port;
  if (ipv6) {if (net.isIP(ipv6[1]) !== 6) throw new Error(tr("Invalid IPv6 address.")); host = '[' + ipv6[1] + ']'; port = ipv6[2];}
  else {
    const match = value.match(/^([A-Za-z0-9](?:[A-Za-z0-9.-]{0,251}[A-Za-z0-9])?)(?::(\d+))?$/);
    if (!match || match[1].includes('..')) throw new Error(tr("Use an IP address or hostname, optionally with :port."));
    host = match[1]; port = match[2];
    if (/^[\d.]+$/.test(host) && net.isIP(host) !== 4) throw new Error(tr("Invalid IPv4 address."));
  }
  port = Number(port || defaultPort);
  if (!Number.isInteger(port) || port < 1 || port > 65535) throw new Error(tr("Enter a port number between 1 and 65535."));
  return host + ':' + port;
}
function devices(text) {
  return text.split(/\r?\n/).flatMap(line => {
    const m = line.match(/^(\S+)\s+(device|offline|unauthorized|no permissions)\b(.*)$/);
    if (!m) return [];
    return [{serial: m[1], state: m[2], model: (m[3].match(/\bmodel:(\S+)/)?.[1] || m[1]).replace(/_/g, ' ')}];
  });
}
function components(text) {
  return text.split(/\r?\n/).map(s => s.trim()).filter(s => {try {component(s); return true;} catch {return false;}});
}
function launcherComponent(value) {
  try {
    const [pkg, activity] = component(value).split('/');
    return pkg !== 'android' && pkg !== 'com.google.android.tungsten.setupwraith' && !activity.endsWith('.FallbackHome');
  } catch {return false;}
}
const packageName = value => /^[A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z0-9_]+)+$/.test(value);
// Android 12 TV may lack `cmd role get-role-holders`. Parse its structured
// dumpsys text without confusing another role or Android user's holders.
function roleDumpHolders(text, user) {
  const root = {children: []}, stack = [root];
  for (const raw of text.split(/\r?\n/)) {
    const line = raw.trim(), open = line.match(/^(?:([a-z_]+)=)?([\[{])$/);
    if (open) {
      const node = {key: open[1], bracket: open[2], fields: {}, children: [], items: []};
      stack.at(-1).children.push(node); stack.push(node);
    } else if (/^[\]}]$/.test(line)) {
      if (stack.length < 2 || (stack.at(-1).bracket === '{' ? '}' : ']') !== line) return [];
      stack.pop();
    } else if (stack.length > 1) {
      const field = line.match(/^([a-z_]+)=(.*)$/), node = stack.at(-1);
      if (field) (node.fields[field[1]] ||= []).push(field[2]);
      else if (line) node.items.push(line);
    }
  }
  if (stack.length !== 1) return [];
  const flatten = node => [node, ...node.children.flatMap(flatten)];
  const users = flatten(root).filter(n => n.key === 'user_states').flatMap(n => n.bracket === '[' ? n.children : [n]);
  const holders = [];
  for (const state of users.filter(n => n.fields.user_id?.[0] === String(user))) {
    const roles = state.children.filter(n => n.key === 'roles').flatMap(n => n.bracket === '[' ? n.children : [n]);
    for (const role of roles.filter(n => n.fields.name?.[0] === 'android.app.role.HOME')) {
      holders.push(...(role.fields.holders || []), ...role.children.filter(n => n.key === 'holders').flatMap(n => n.items));
    }
  }
  return [...new Set(holders.filter(packageName))];
}
function services(text) {
  if (!text || text === 'null') return [];
  const list = text.trim().split(':'); list.forEach(component); return [...new Set(list)];
}
function dimensions(text) {
  const physical = text.match(/Physical size:\s*(\d+)x(\d+)/);
  const override = text.match(/Override size:\s*(\d+)x(\d+)/);
  const pair = m => m ? {width: Number(m[1]), height: Number(m[2])} : null;
  return {physical: pair(physical), override: pair(override), effective: pair(override || physical)};
}
function foreground(text) {
  const lines = text.split(/\r?\n/).filter(x => /(?:mResumedActivity|topResumedActivity|ResumedActivity):/.test(x));
  for (const line of lines) {const found = line.match(/\b([A-Za-z][\w.]*\/[A-Za-z.][\w.$]*)/); if (found) return found[1];}
  return null;
}
function execute(file, args, {env = process.env, timeout = 30000, input = ''} = {}) {
  return new Promise((resolve, reject) => {
    let output = '', error = '', done = false;
    const child = spawn(file, args, {env, shell: false, windowsHide: true, stdio: ['pipe', 'pipe', 'pipe']});
    const finish = (err, value) => {if (done) return; done = true; clearTimeout(timer); err ? reject(err) : resolve(value);};
    const timer = setTimeout(() => {child.kill(); finish(new Error(tr("ADB did not respond in time. Check the TV connection.")));}, timeout);
    child.on('error', e => finish(new Error(e.code === 'ENOENT' ? tr("ADB was not found. Choose the adb executable from Android Platform Tools.") : tr("Could not start ADB: {0}", e.message))));
    child.stdout.on('data', b => {output += b; if (output.length > 4000000) {child.kill(); finish(new Error(tr("The ADB response is too large.")));}});
    child.stderr.on('data', b => {error = (error + b).slice(-16000);});
    child.on('close', code => {
      if (code === 0) return finish(null, output.trim());
      const failure = new Error((error || output || tr("ADB stopped.")).trim().slice(-2000));
      failure.exitCode = code;
      failure.stdout = output.trim();
      failure.stderr = error.trim();
      finish(failure);
    });
    child.stdin.on('error', () => {}); child.stdin.end(input);
  });
}

class Adb {
  constructor({adb = 'adb', dataDir, payloadDir, port = 5039, env = process.env, runner, wait = pause, progress = () => {}}) {
    this.adb = adb; this.dataDir = dataDir; this.payloadDir = payloadDir; this.port = port;
    this.env = {...env, ANDROID_USER_HOME: path.join(dataDir, 'adb')};
    this.runner = runner || ((args, options) => execute(this.adb, args, {...options, env: this.env}));
    this.wait = wait; this.progress = progress; this.busy = false;
  }
  async command(args, options) {await fs.mkdir(this.env.ANDROID_USER_HOME, {recursive: true, mode: 0o700}); return this.runner(['-P', String(this.port), ...args], options || {});}
  async device(id, args, options) {return this.command(['-s', serial(id), ...args], options);}
  async shell(id, ...args) {return this.device(id, ['shell', ...args.map(shellArg)]);}
  async exclusive(fn) {if (this.busy) throw new Error(tr("Wait for the current operation to finish.")); this.busy = true; try {return await fn();} finally {this.busy = false;}}
  async list() {return devices(await this.command(['devices', '-l']));}
  async connect(address) {const out = await this.command(['connect', endpoint(address)], {timeout: 20000}); if (/failed|cannot|unable|refused/i.test(out)) throw new Error(out); return this.list();}
  async pair(address, code) {
    if (typeof code !== 'string' || !/^\d{6}$/.test(code)) throw new Error(tr("Enter the six-digit pairing code shown on the TV."));
    const out = await this.command(['pair', endpoint(address, 0)], {input: code + '\n', timeout: 30000});
    if (!/Successfully paired/i.test(out)) throw new Error(tr("Pairing failed. Check the pairing address, port and code."));
    return {message: 'Paired. Connect using the TV connection address; it may use a different port.'};
  }
  async homeRoleHolders(id, user) {
    const direct = await this.shell(id,'cmd','role','get-role-holders','--user',user,'android.app.role.HOME').catch(() => null);
    if (direct !== null) {
      const names = direct.split(/\r?\n/).map(s => s.trim()).filter(Boolean);
      if (names.every(packageName)) return names;
    }
    const dump = await this.shell(id,'dumpsys','role').catch(() => '');
    return roleDumpHolders(dump, user);
  }
  async resolveHome(id, user) {
    const out = await this.shell(id,'cmd','package','resolve-activity','--brief','--user',user,'-a','android.intent.action.MAIN','-c','android.intent.category.HOME');
    const found = components(out);
    return found.length === 1 ? found[0] : null;
  }
  async homeBridgeStatus(id, user) {
    const out = await this.shell(id,'content','call','--user',user,'--uri','content://nl.thuis.launcher.manage','--method','homeBridgeStatus').catch(() => '');
    const values = Object.fromEntries([...out.matchAll(/(?:\{|,\s*)([A-Za-z]+)=([^,}]+)/g)].map(m => [m[1],m[2].trim()]));
    if (values.protocol !== '2') return null;
    return {protocol:2,enabled:values.enabled==='true',connected:values.connected==='true',ownsHome:values.ownsHome==='true',bootCount:Number(values.bootCount),handledBoot:Number(values.handledBoot)};
  }
  async inspect(id) {
    const found = (await this.list()).find(d => d.serial === serial(id));
    if (!found) throw new Error(tr("This device is no longer connected. Refresh the device list."));
    if (found.state !== 'device') throw new Error(found.state === 'unauthorized' ? tr("Allow USB/network debugging on the TV first.") : tr("This device is offline or inaccessible. Check ADB on the TV."));
    const userText = await this.shell(id, 'am', 'get-current-user');
    if (!/^\d+$/.test(userText)) throw new Error(tr("Could not determine the active Android user."));
    const user = userText;
    const read = (...args) => this.shell(id, ...args);
    const values = await Promise.all([
      read('getprop','ro.product.manufacturer'), read('getprop','ro.product.model'), read('getprop','ro.build.version.sdk'),
      read('getprop','ro.build.version.release'), read('getprop','ro.serialno'), read('settings','--user',user,'get','secure','android_id'),
      read('pm','list','features'), read('wm','size'), read('wm','density'),
      read('cmd','package','resolve-activity','--brief','--user',user,'-a','android.intent.action.MAIN','-c','android.intent.category.HOME'),
      read('cmd','package','query-activities','--brief','--user',user,'-a','android.intent.action.MAIN','-c','android.intent.category.HOME'),
      read('settings','--user',user,'get','secure','enabled_accessibility_services'),
      read('pm','list','packages','--user',user,PACKAGE),
      this.homeRoleHolders(id,user),
      read('getprop','ro.product.brand').catch(() => ''),
      read('getprop','ro.build.fingerprint').catch(() => ''),
      read('dumpsys','webviewupdate').catch(() => ''),
    ]);
    const [manufacturer, model, sdk, android, hardwareSerial, androidId, features, size, density, home, candidates, access, installed, roles, brand, firmware, webview] = values;
    const identity = /^[a-fA-F0-9]{8,64}$/.test(androidId) ? digest([manufacturer,model,hardwareSerial,androidId,user].join('\0')) : null;
    const result = {serial:id,user,manufacturer,brand,model,sdk:Number(sdk),android,identity,
      isTv:/feature:android\.(software\.leanback|hardware\.type\.television)\b/.test(features),
      display:dimensions(size),density,home:components(home).pop() || null,
      homes:components(candidates).filter(launcherComponent),
      services:services(access),installed:installed.split(/\r?\n/).includes('package:' + PACKAGE)};
    result.roleHome = result.homes.find(c => roles.includes(c.split('/')[0])) || null;
    result.profile = deviceProfile.assess(result, {features,firmware,webview});
    result.compatible = result.profile.compatible;
    result.backup = identity ? await this.readBackup(identity) : null;
    return result;
  }
  backupFile(identity) {
    if (!/^[a-f0-9]{64}$/.test(identity || '')) throw new Error(tr("The device identity could not be verified for automatic recovery."));
    return path.join(this.dataDir, 'backups', identity + '.json');
  }
  async readBackup(identity) {
    try {
      const b = JSON.parse(await fs.readFile(this.backupFile(identity), 'utf8'));
      if (b.schema !== 1 || b.identity !== identity || !/^\d+$/.test(b.user)) throw new Error(tr("Invalid recovery file."));
      if (b.originalHome && (!launcherComponent(b.originalHome) || b.originalHome.startsWith(PACKAGE + '/'))) throw new Error(tr("The recovery file does not identify an original home screen."));
      return b;
    } catch (e) {if (e.code === 'ENOENT') return null; throw e;}
  }
  async backup(info) {
    if (info.backup) return info.backup;
    const originalHome = launcherComponent(info.home) && !info.home.startsWith(PACKAGE + '/') ? info.home : null;
    const data = {schema:1,identity:info.identity,user:info.user,manufacturer:info.manufacturer,model:info.model,created:new Date().toISOString(),originalHome,display:info.display};
    const file = this.backupFile(info.identity); await fs.mkdir(path.dirname(file), {recursive:true, mode:0o700});
    // Immutable first snapshot; never replace the original with Thuis on a later run.
    await fs.writeFile(file, JSON.stringify(data, null, 2), {flag:'wx', mode:0o600}); return data;
  }
  assertCompatible(info) {if (!info.compatible) throw new Error(tr("This installer requires Android TV or Google TV with Android 8 or newer. This device does not meet that requirement."));}
  async payload() {
    const release = JSON.parse(await fs.readFile(path.join(this.payloadDir, 'release.json'), 'utf8'));
    const version = /^Thuis-(\d+\.\d+\.\d+(?:-[a-z0-9]+(?:[.-][a-z0-9]+)*)?)\.apk$/.exec(release.file || '');
    if (release.package !== PACKAGE || !version || release.version !== version[1] || !/^[a-f0-9]{64}$/.test(release.sha256)) throw new Error(tr("Invalid bundled release."));
    const apk = path.join(this.payloadDir, release.file);
    if (digest(await fs.readFile(apk)) !== release.sha256) throw new Error(tr("The APK checksum is incorrect. Use an intact Thuis release."));
    return {...release, apk};
  }
  async install(id) {
    return this.exclusive(async () => {
      const info = await this.inspect(id); this.assertCompatible(info);
      const release = await this.payload(); await this.backup(info);
      this.progress(tr("Recovery data saved. Thuis {0} installing…", release.version));
      let out;
      try {out = await this.device(id, ['install','-r','--user',info.user,'--no-incremental',release.apk], {timeout:180000});}
      catch (e) {if (/UPDATE_INCOMPATIBLE/.test(e.message)) throw new Error(tr("The installed Thuis app has a different signature. Use an update from the same publisher. The existing installation was preserved.")); throw e;}
      if (!/\bSuccess\b/.test(out)) throw new Error(tr("Installation not confirmed: {0}", out.slice(-1200)));
      this.progress(tr("Thuis is installed. The Home setting was preserved."));
      return this.inspect(id);
    });
  }
  async launch(id, page) {
    const args = ['am','start','--user',String((await this.inspect(id)).user),'-W','-a','android.intent.action.MAIN','-c','android.intent.category.HOME','-n',HOME];
    if (page === 'display') args.push('--es','thuis.page','display');
    const out = await this.shell(id, ...args);
    if (!/Status: ok/.test(out) || /Error:/.test(out)) throw new Error(tr("Could not open Thuis. Install the app first."));
    return {message: page === 'display' ? tr("Appearance and performance settings opened on the TV.") : tr("Thuis opened on the TV.")};
  }
  async enabled(id, user) {return services(await this.shell(id,'settings','--user',user,'get','secure','enabled_accessibility_services'));}
  async bridge(id, user, enable) {
    const current = await this.enabled(id,user); const next = current.filter(s => !ours(s)); if (enable) next.push(BRIDGE);
    if (next.length) {
      await this.shell(id,'settings','--user',user,'put','secure','enabled_accessibility_services',next.join(':'));
      if (enable) await this.shell(id,'settings','--user',user,'put','secure','accessibility_enabled','1');
    } else {
      // Android 8/9 vendor SettingsCmd rejects --user for delete. Writing an
      // empty list works per user and does not touch another user's settings.
      await this.shell(id,'settings','--user',user,'put','secure','enabled_accessibility_services','');
      await this.shell(id,'settings','--user',user,'put','secure','accessibility_enabled','0');
    }
    const actual = await this.enabled(id,user);
    if (actual.some(ours) !== enable || current.filter(s => !ours(s)).some(s => !actual.some(x => same(x,s)))) throw new Error(tr("Android did not apply the Home setting. Set it manually on the TV if needed."));
  }
  async setHome(id, user, target) {
    component(target);
    const out = await this.shell(id,'cmd','package','set-home-activity','--user',user,target);
    if (/Error|Exception|Failed|not found/i.test(out)) throw new Error(tr("Android refused to change the default home screen."));
  }
  async pressHome(id) {
    await this.shell(id,'input','keyevent','3'); await this.wait(1800);
    return foreground(await this.shell(id,'dumpsys','activity','activities'));
  }
  async activate(id, allowBridge = false) {
    return this.exclusive(async () => {
      const info = await this.inspect(id); this.assertCompatible(info);
      if (!info.installed) throw new Error(tr("Install Thuis first."));
      const backup = await this.backup(info);
      if (!backup.originalHome) throw new Error(tr("The original home screen is unknown. Choose the default launcher manually in TV settings."));
      const beforeBridge = info.services.some(ours); const beforeHome = info.roleHome || info.home;
      await this.launch(id);
      try {
        // Determine whether native HOME works without depending on an existing bridge.
        if (beforeBridge) await this.bridge(id,info.user,false);
        this.progress(tr("Checking default Home handling…"));
        await this.setHome(id,info.user,HOME);
        if (same(await this.pressHome(id),HOME)) return {mode:'native',message:tr("The Home button opens Thuis. No accessibility integration is needed.")};
        if (!same(backup.originalHome,GOOGLE)) throw new Error(tr("This manufacturer blocks the default Home selection. No tested integration is available for this system launcher yet."));
        if (!allowBridge) throw new Error(tr("This TV needs Google TV Home integration. Enable that option and try again."));
        this.progress(tr("Enabling the limited Google TV Home integration…"));
        await this.bridge(id,info.user,true); await this.wait(1200);
        // Another key mapper can consume Home. Our window-event fallback needs
        // a transition into Google Home, not a second Home press while it is open.
        await this.launch(id);
        if (!same(await this.pressHome(id),HOME)) throw new Error(tr("The Home button does not open Thuis yet. Check accessibility settings on the TV."));
        return {mode:'bridge',message:tr("The Home button opens Thuis through Google TV integration.")};
      } catch (error) {
        try {await this.bridge(id,info.user,beforeBridge); if (beforeHome) await this.setHome(id,info.user,beforeHome); await this.pressHome(id);}
        catch {throw new Error(error.message + ' Automatic recovery was incomplete. Use Restore when the TV is reachable again.');}
        throw new Error(error.message + ' The previous Home setting was restored.');
      }
    });
  }
  async restore(id) {
    return this.exclusive(async () => {
      const info = await this.inspect(id), backup = info.backup;
      if (!backup?.originalHome) throw new Error(tr("No original home screen was saved for this TV and Android user."));
      if (!info.homes.some(c => same(c,backup.originalHome))) throw new Error(tr("The saved home screen is unavailable. Choose a default app in TV settings."));
      this.progress(tr("Restoring the original home screen…"));
      await this.bridge(id,info.user,false); await this.setHome(id,info.user,backup.originalHome);
      const active = await this.pressHome(id);
      if (!same(active,backup.originalHome)) throw new Error(tr("The setting was restored, but the original home screen was not confirmed in the foreground. Check the TV; the recovery file was preserved."));
      return {message:tr("Home opens the original home screen again. Thuis and your Plex connection were preserved.")};
    });
  }
}
module.exports = {Adb, execute, endpoint, serial, component, same, devices, services, dimensions, foreground, shellArg, launcherComponent, roleDumpHolders, PACKAGE, HOME, BRIDGE, GOOGLE};
