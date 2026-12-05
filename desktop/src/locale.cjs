'use strict';
const fs=require('node:fs'),path=require('node:path');
const I=require('./ui/i18n/runtime.js');
function load(code){if(!I.hasPack(code)){try{I.register(code,JSON.parse(fs.readFileSync(path.join(__dirname,'ui','i18n',code+'.json'),'utf8')));}catch{}}}
function configure(preference='auto',systems=['en']){const code=I.configure(preference,systems);load('en');load(code);return snapshot();}
function snapshot(){return {preference:I.preference,locale:I.locale,systemLanguages:I.systemLanguages};}
configure('en');
module.exports={configure,snapshot,valid:I.valid,t:I.t};
