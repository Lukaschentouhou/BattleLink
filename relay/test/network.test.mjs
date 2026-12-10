import test from 'node:test';
import assert from 'node:assert/strict';
import { once } from 'node:events';
import { WebSocket } from 'ws';
import { gzipSync,gunzipSync } from 'node:zlib';
import { startRelay } from '../server.mjs';
const a={uuid:'00000000-0000-4000-8000-000000000001',name:'Alice',token:'a'.repeat(40)};
const b={uuid:'00000000-0000-4000-8000-000000000002',name:'Bob',token:'b'.repeat(40)};
async function fixture(t){const app=startRelay({port:0,rooms:{squad:{server:'play.example.org',members:[a,b]},other:{server:'play.example.org',members:[a]}}});await once(app.server,'listening');t.after(()=>app.close());return{app,url:`ws://127.0.0.1:${app.server.address().port}`};}
function next(ws,predicate,timeout=3000){return new Promise((resolve,reject)=>{const timer=setTimeout(()=>{ws.off('message',handler);reject(Error('timeout'));},timeout);function handler(data,binary){const msg=JSON.parse(binary?gunzipSync(data):data.toString());if(predicate(msg)){clearTimeout(timer);ws.off('message',handler);resolve(msg);}}ws.on('message',handler);});}
async function join(url,who,room='squad'){const ws=new WebSocket(url);await once(ws,'open');const welcome=next(ws,m=>m.type==='welcome');ws.send(JSON.stringify({type:'hello',protocol:1,compression:'gzip',room,server:'play.example.org',...who}));await welcome;return ws;}
const observe=ws=>ws.send(gzipSync(JSON.stringify({type:'observe',dim:'minecraft:overworld',position:{x:0,y:64,z:0},contacts:[]})));
test('authenticated compressed websocket exchange and private responses',async t=>{const{url}=await fixture(t);const alice=await join(url,a),bob=await join(url,b);observe(alice);observe(bob);alice.send(JSON.stringify({type:'ping',kind:'NORMAL',x:2,y:64,z:2}));const state=await next(bob,m=>m.type==='state'&&m.markers.length===1);assert.equal(state.members.length,2);const ownerNotice=next(alice,m=>m.type==='notice'),response=next(bob,m=>m.type==='notice');bob.send(JSON.stringify({type:'ack',id:state.markers[0].id}));assert.match((await ownerNotice).text,/Bob/);assert.match((await response).text,/Alice/);});
test('wrong credentials and identity spoofing rejected',async t=>{const{url}=await fixture(t);const ws=new WebSocket(url);await once(ws,'open');const closed=once(ws,'close');ws.send(JSON.stringify({type:'hello',protocol:1,room:'squad',server:'play.example.org',...a,name:'Bob'}));assert.equal((await closed)[0],1008);});
test('rooms do not share markers or contacts',async t=>{const{url}=await fixture(t);const one=await join(url,a),two=await join(url,a,'other');observe(one);observe(two);one.send(JSON.stringify({type:'ping',kind:'NORMAL',x:1,y:64,z:1}));const state=await next(two,m=>m.type==='state');assert.equal(state.markers.length,0);assert.equal(state.members.length,1);});
test('malformed JSON closes offending socket without terminating server',async t=>{const{url}=await fixture(t);const ws=new WebSocket(url);await once(ws,'open');const closed=once(ws,'close');ws.send('{');assert.equal((await closed)[0],1007);const ok=await join(url,a);assert.equal(ok.readyState,WebSocket.OPEN);});
