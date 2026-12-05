const {t:tr} = require('./locale.cjs');
'use strict';
const catalog = require('./device-profiles.json');
const minimumWebView = 66;
function webview(text = '') {
  const current = text.match(/Current WebView package[^\n]*?\(([^,\s]+),\s*([0-9][^\s)]+)\)/i);
  if (!current) return {available: false, package: null, version: null, major: null};
  const major = Number(current[2].split('.')[0]);
  return {available: true, package: current[1], version: current[2], major: Number.isInteger(major) && major > 0 ? major : null};
}
function assess(info, observations = {}) {
  const values = [info.brand, info.manufacturer].filter(Boolean).map(x => x.trim().toLowerCase());
  const family = catalog.families.find(f => values.some(v => f.aliases.includes(v)));
  const view = webview(observations.webview || '');
  const features = observations.features || '';
  const fire = /amazon/i.test(info.manufacturer || '') || /amazon\.hardware\.fire_tv|amazon\.software\.firetv/i.test(features);
  const blockers = [];
  if (!info.isTv) blockers.push(tr("Android TV OS features were not detected."));
  if (!Number.isFinite(info.sdk) || info.sdk < 26) blockers.push('Android 8 / API 26 or newer is required.');
  if (fire) blockers.push(tr("Fire TV is outside the tested Android TV / Google TV scope."));
  if (view.major && view.major < minimumWebView) blockers.push(tr("Update Android System WebView to version {0} or newer.", minimumWebView));
  const notes = [];
  if (!view.available) notes.push(tr("The active WebView could not be verified. Check Android System WebView before use."));
  if (family) notes.push(family.notes);
  else notes.push(tr("Unlisted manufacturer: generic Android TV checks apply; system packages remain protected."));
  notes.push(tr("Home takeover, physical tuner access and HDR playback need testing on this exact model and firmware."));
  return {
    version: catalog.version, family: family?.id || 'generic', name: family?.name || tr("Generic Android TV"),
    researched: !!family, deviceTested: false, compatible: blockers.length === 0,
    blockers, notes, webview: view, firmware: String(observations.firmware || '').slice(0,512),
    homeRoute: (info.homes || []).some(h => h.startsWith('com.google.android.apps.tv.launcherx/')) ? 'native-or-google-bridge' : 'native-home-role',
    tuner: /feature:android\.software\.live_tv\b/.test(features) ? 'framework-detected-access-unverified' : 'not-reported',
    certification: 'not-verified', source: family?.source || catalog.androidPartnerSource
  };
}
module.exports = {assess, webview, catalog};
