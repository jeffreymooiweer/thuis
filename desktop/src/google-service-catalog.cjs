'use strict';
// Explicit disable-only choices; critical Google WebView/input/update/DRM packages are excluded.
const catalog = [
 ['com.google.android.tungsten.setupwraith', 'Google TV Setup', 'Setup and recovery screens stop working. Casting may fail and some TVs may lose Wi-Fi.', 'core', true],
 ['com.google.android.setupwraith', 'Android TV Setup', 'Setup and recovery screens stop working. Casting may fail and some TVs may lose Wi-Fi.', 'core', true],
 ['com.google.android.gsf', 'Google Services Framework', 'Google registration and services used by other apps may stop working.', 'core'],
 ['com.google.android.gms', 'Google Play services', 'Google sign-in, casting and apps that depend on Google services may stop working.', 'core'],
 ['com.android.vending', 'Google Play Store', 'The Play Store and its automatic app updates will be unavailable.', 'apps'],
 ['com.google.android.apps.mediashell', 'Google Cast', 'You will no longer be able to cast to this TV through Google Cast.', 'features'],
 ['com.google.android.katniss', 'Google Assistant and search', 'Google voice search and Assistant will be unavailable.', 'features'],
 ['com.google.android.speech.pumpkin', 'Google speech recognition', 'Google voice recognition may stop working.', 'features'],
 ['com.google.android.backdrop', 'Google photo screensaver', 'The Google photo screensaver will be unavailable. Choose another screensaver first.', 'features'],
 ['com.google.android.apps.tv.dreamx', 'Google ambient screensaver', 'The Google photo screensaver will be unavailable. Choose another screensaver first.', 'features'],
 ['com.google.android.youtube.tv', 'YouTube', 'The YouTube app will be unavailable.', 'apps'],
 ['com.google.android.youtube.tvmusic', 'YouTube Music', 'The YouTube Music app will be unavailable.', 'apps'],
 ['com.google.android.videos', 'Google TV movies', 'The Google movies app and purchases accessed through it will be unavailable.', 'apps'],
 ['com.google.android.play.games', 'Google Play Games', 'Google Play Games features will be unavailable.', 'apps'],
 ['com.google.android.feedback', 'Google feedback', 'Sending feedback through this Google component will be unavailable.', 'features'],
 ['com.google.android.tv.bugreportsender', 'Google TV error reports', 'Sending error reports through this component will be unavailable.', 'features'],
 ['com.google.android.syncadapters.calendar', 'Google calendar sync', 'Google calendar synchronisation will stop.', 'features'],
].map(([pkg,name,impact,group,setup=false]) => ({package:pkg,name,impact,group,setup}));
module.exports=catalog;
