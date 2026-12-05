'use strict';
const test=require('node:test'),assert=require('node:assert/strict');
const locale=require('../src/locale.cjs');
test('desktop backend follows a supported system locale and persists independent preference',()=>{
 assert.equal(locale.configure('auto',['fr-CA']).locale,'fr');assert.equal(locale.t('Cancel'),'Annuler');
 assert.equal(locale.configure('de',['fr-FR']).locale,'de');assert.equal(locale.t('Cancel'),'Abbrechen');assert.equal(locale.snapshot().preference,'de');
 assert.equal(locale.valid('../../outside'),false);assert.equal(locale.configure('auto',['xx']).locale,'en');assert.equal(locale.t('Cancel'),'Cancel');
});
test('formatted authored messages keep inserted provider data unchanged',()=>{
 locale.configure('en');assert.equal(locale.t('Recovery stopped: {0}','Plex / خانه'),'Recovery stopped: Plex / خانه');
 locale.configure('nl');assert.equal(locale.t('Opslaan'),'Opslaan');locale.configure('en');
});
