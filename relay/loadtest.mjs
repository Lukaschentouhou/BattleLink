import { WebSocket } from 'ws';
import { once } from 'node:events';
import { randomUUID } from 'node:crypto';
import { monitorEventLoopDelay } from 'node:perf_hooks';
import { gzipSync,gunzipSync } from 'node:zlib';
import { startRelay } from './server.mjs';
const n=Number(process.env.CLIENTS??250),duration=Number(process.env.SECONDS??15);
const members=Array.from({length:n},(_,i)=>({uuid:randomUUID(),name:'Player'+i,token:randomUUID()}));
const app=startRelay({port:0,rooms:{load:{server:'load.local',members}}});await once(app.server,'listening');const port=app.server.address().port;
const sockets=[];let received=0,bytes=0,uploaded=0,states=0,closed=0;
const delay=monitorEventLoopDelay({resolution:10});delay.enable();const cpu=process.cpuUsage(),start=performance.now();
try{
 for(const m of members){const ws=new WebSocket(`ws://127.0.0.1:${port}`);sockets.push(ws);await once(ws,'open');ws.on('message',(data,binary)=>{received++;bytes+=data.length;if(binary){const s=JSON.parse(gunzipSync(data));if(s.type==='state')states++;}});ws.on('close',()=>closed++);const welcome=once(ws,'message');ws.send(JSON.stringify({type:'hello',protocol:1,compression:'gzip',room:'load',server:'load.local',...m}));await welcome;}
 let step=0;
 const send=()=>{step++;const contacts=members.map((m,i)=>({uuid:m.uuid,name:m.name,x:(i%25)*3+step/4,y:64,z:Math.floor(i/25)*3,relation:i%2?'ENEMY':'ALLY'}));const data=gzipSync(JSON.stringify({type:'observe',dim:'minecraft:overworld',position:{x:0,y:64,z:0},contacts}),{level:1});for(const ws of sockets){ws.send(data);uploaded+=data.length;}};
 send();const interval=setInterval(send,510);await new Promise(r=>setTimeout(r,duration*1000));clearInterval(interval);
 const seconds=(performance.now()-start)/1000,usage=process.cpuUsage(cpu);delay.disable();
 const result={clients:n,seconds:+seconds.toFixed(2),states,unexpectedDisconnects:closed,downloadMiB:+(bytes/1048576).toFixed(2),uploadMiB:+(uploaded/1048576).toFixed(2),downloadKiBPerClientSec:+(bytes/n/1024/seconds).toFixed(2),eventLoopP99ms:+(delay.percentile(99)/1e6).toFixed(2),cpuSecondsIncludingSimulatedClients:+((usage.user+usage.system)/1e6).toFixed(2),rssMiB:+(process.memoryUsage().rss/1048576).toFixed(2)};
 console.log(JSON.stringify(result,null,2));if(closed||states<n*duration)process.exitCode=1;
}finally{for(const ws of sockets)ws.terminate();await app.close();}
