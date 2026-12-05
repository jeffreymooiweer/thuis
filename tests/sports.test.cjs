'use strict';
const {test}=require('node:test'),assert=require('node:assert/strict'),S=require('../app/src/main/assets/sports.js'),G=require('../app/src/main/assets/guide.js');
const ch=(id,title,group='NL | SPORTS',sourceId='source')=>({id,title,group,sourceId,categoryId:'country:NL'});
const data=(channels,programs=[])=>G.select({channels,programs});
const now=1800000000000,p=(channel,title,start=now-60000,end=now+60000)=>({id:channel+':'+start,channel,title,start,end});
test('dense sport bundles preserve regular channels, favourites, countries and original IDs',()=>{
 const channels=[ch('main','ESPN 1'),ch('tv','Viaplay TV+'),...Array.from({length:80},(_,i)=>ch('v'+i,'Viaplay '+(i+1)))];
 const rows=S.rows(data(channels),{favorites:['v7']});assert.equal(rows.filter(r=>r.bundle).length,1);assert.equal(rows.find(r=>r.bundle).channels.length,79);assert(rows.some(r=>r.channel?.id==='main'));assert(rows.some(r=>r.channel?.id==='tv'));assert(rows.some(r=>r.channel?.id==='v7'));
 const expanded=S.rows(data(channels),{},new Set([S.classify(channels).get('v1').bundle]));assert.equal(expanded.filter(r=>r.channel).length,82);
 const separated=S.rows(data([ch('n','ESPN Extra 1'),{...ch('u','ESPN Extra 1','US | SPORTS'),categoryId:'country:US'},ch('s','ESPN Extra 1','NL | SPORTS','second')]));assert.equal(separated.length,3);
 assert.equal(S.rows(data(channels),{compactSports:false}).length,82);
});
test('small ambiguous families stay regular and user corrections are reversible',()=>{
 const channels=[ch('a','Sky Sports 7'),ch('b','Sky Sports 8'),ch('x','Odd channel','Unknown')];assert.equal(S.rows(data(channels)).length,3);assert(!S.classify(channels).get('a').event);
 assert(S.classify(channels,{sportsChannels:{x:'event'}}).get('x').event);assert(!S.classify([ch('e','ESPN Extra 1')],{sportsChannels:{e:'regular'}}).get('e').event);
});
test('unknown, placeholder, upcoming and overrun programmes never become an offline claim',()=>{
 assert.equal(S.state([],now).status,'unknown');assert.equal(S.state([p('a','No live event')],now).status,'unknown');assert.equal(S.state([p('a','Game',now-10000,now-1)],now).status,'unknown');assert.equal(S.state([p('a','Match',now+60000,now+120000)],now).status,'soon');
 const d=data([ch('a','ESPN Extra 1'),ch('b','ESPN Extra 2'),ch('c','ESPN Extra 3')],[p('a','Ajax vs PSV'),p('b','Later',now+60000,now+120000)]);
 assert.deepEqual(S.zapExcluded(d,{sportsZap:'scheduled'},now),['b']);assert.deepEqual(S.zapExcluded(d,{sportsZap:'scheduled',favorites:['b']},now),[]);assert.deepEqual(S.zapExcluded(d,{sportsZap:'all'},now),[]);
});
test('event cards retain alternative feeds while generic, replay and different-time titles stay separate',()=>{
 const channels=Array.from({length:6},(_,i)=>ch('c'+i,'ESPN Extra '+i));const programs=[p('c0','Ajax vs PSV'),p('c1','Ajax vs PSV'),p('c2','Live football'),p('c3','Live football'),p('c4','Ajax vs PSV',now-120000,now+60000),p('c5','Ajax vs PSV replay')];
 const out=S.events(data(channels,programs),{},{},now);assert.equal(out.rows.length,5);assert.equal(out.rows.find(e=>e.channels.length===2).channels.length,2);assert.equal(S.events(data(channels,programs),{},{status:'soon'},now).rows.length,0);
});
test('sports and competition filters distinguish American football and source/country choices',()=>{
 const channels=[ch('a','ESPN Extra 1'),ch('b','Viaplay Extra 1')],d=data(channels,[p('a','NFL: Team A vs Team B'),p('b','Premier League: Team C vs Team D')]);assert.equal(S.events(d,{},{sport:'American football'},now).rows.length,1);assert.equal(S.events(d,{},{competition:'Premier League'},now).rows[0].brand,'Viaplay');assert.equal(S.events(d,{},{brand:'ESPN',country:'NL',source:'source'},now).rows.length,1);
});
test('continuous selection indexes programmes once and keeps every channel beyond the old page',()=>{
 const channels=Array.from({length:20000},(_,i)=>ch('c'+i,'Channel '+i,'News'));const d=data(channels,[p('c19999','Final fixture')]);assert.equal(d.total,20000);assert.equal(G.select(d,{}, {query:'Final fixture'}).channels[0].id,'c19999');assert.equal(G.append(d,{channels:[channels[0]],programs:[p('c19999','Updated fixture')]}).channels.length,20000);
});

test('a channel keeps its event card identity when schedule information arrives',()=>{
 const channels=[ch('a','ESPN Extra 1')];const pending=S.events(data(channels),{},{},now).rows[0];const ready=S.events(data(channels,[p('a','Ajax vs PSV')]),{},{},now).rows[0];assert.equal(ready.key,pending.key);assert.equal(ready.status,'now');
 assert(!S.classify([{...channels[0],aliases:['old']}],{sportsChannels:{old:'regular'}}).get('a').event);assert.equal(S.country({country:'UK'}),'GB');
});

test('programme sport takes priority over a mismatched channel name',()=>{
 assert.equal(S.sport({title:'PGA Tour Hoogtepunten'},{title:'Ziggo Sport Tennis'}),'Golf');
 assert.equal(S.sport({title:'Primeira Liga'},{title:'Ziggo Sport Golf'}),'Football');
 assert.equal(S.sport({title:'Keuken Kampioen Divisie'},{title:'ESPN Sports 1'}),'Football');
 assert.equal(S.sport(null,{title:'Ziggo Sport Tennis'}),'Tennis');
});
