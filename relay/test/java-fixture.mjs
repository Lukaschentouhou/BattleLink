// Local end-to-end fixture used only by the Minecraft client game test.
import { once } from 'node:events';
import { WebSocket } from 'ws';
import { gunzipSync } from 'node:zlib';
import { startRelay } from '../server.mjs';
const [uuid,name]=process.argv.slice(2);
const token='battlelink-test-credential-for-local-tests';
const bob={uuid:'00000000-0000-4000-8000-000000000098',name:'TestResponder',token:'responder-test-credential-for-local-tests'};
const app=startRelay({port:0,rooms:{integration:{server:'singleplayer',members:[{uuid,name,token},bob]}}});
await once(app.server,'listening');const port=app.server.address().port;
const ws=new WebSocket(`ws://127.0.0.1:${port}`);await once(ws,'open');const welcome=once(ws,'message');ws.send(JSON.stringify({type:'hello',protocol:1,room:'integration',server:'singleplayer',...bob}));await welcome;
const observe=()=>ws.send(JSON.stringify({type:'observe',dim:'minecraft:overworld',position:{x:0,y:-60,z:0},contacts:[]}));observe();setInterval(observe,510);
const responded=new Set();ws.on('message',(bytes,binary)=>{const msg=JSON.parse(binary?gunzipSync(bytes):bytes.toString());if(msg.type==='state')for(const p of msg.markers)if(p.owner===uuid&&!responded.has(p.id)){responded.add(p.id);ws.send(JSON.stringify({type:'ack',id:p.id}));}});
console.log(port);
