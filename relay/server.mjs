import http from 'node:http';
import { pathToFileURL } from 'node:url';
import { resolve } from 'node:path';
import fs from 'node:fs';
import { gzipSync, gunzipSync } from 'node:zlib';
import { timingSafeEqual } from 'node:crypto';
import { WebSocketServer, WebSocket } from 'ws';
import { Room } from './core.mjs';
export function startRelay({rooms,host='127.0.0.1',port=8765}) {
  const states=new Map(), sessions=new Set();
  const server=http.createServer((req,res)=>{res.writeHead(req.url==='/health'?200:404,{'Content-Type':'application/json'});res.end(JSON.stringify({ok:req.url==='/health'}));});
  const wss=new WebSocketServer({server,maxPayload:65536,perMessageDeflate:false});
  const equal=(a,b)=>typeof a==='string'&&typeof b==='string'&&Buffer.byteLength(a)===Buffer.byteLength(b)&&timingSafeEqual(Buffer.from(a),Buffer.from(b));
  wss.on('connection',(ws)=>{
    if(sessions.size>=1000){ws.close(1013,'capacity');return;}
    const s={ws,m:null,room:null,alive:true,count:0,bucket:Date.now(),observeAt:0,gzip:false};sessions.add(s);
    const timer=setTimeout(()=>{if(!s.m)ws.close(1008,'authentication timeout');},5000);
    const send=o=>{if(ws.readyState===WebSocket.OPEN){if(ws.bufferedAmount>512*1024){ws.close(1013,'slow client');return;}ws.send(JSON.stringify(o));}};
    ws.on('pong',()=>s.alive=true);ws.on('error',()=>{});
    ws.on('message',(data)=>{
      const now=Date.now();if(now-s.bucket>=1000){s.count=0;s.bucket=now;}if(++s.count>12){ws.close(1008,'rate limit');return;}
      let msg;try{msg=JSON.parse((data[0]===0x1f&&data[1]===0x8b?gunzipSync(data,{maxOutputLength:65536}):data).toString());}catch{ws.close(1007,'invalid JSON');return;}if(!msg||typeof msg!=='object')return;
      if(!s.m){
        const cfg=rooms[msg.room]; const identity=cfg?.members?.find(m=>equal(m.token,msg.token));
        if(msg.type!=='hello'||msg.protocol!==1||!identity||identity.uuid!==msg.uuid||identity.name!==msg.name||cfg.server.toLowerCase()!==String(msg.server).toLowerCase()){ws.close(1008,'authentication failed');return;}
        let room=states.get(msg.room);if(!room){room=new Room();states.set(msg.room,room);}
        try{s.m=room.join({uuid:identity.uuid,name:identity.name},send);s.room=room;clearTimeout(timer);s.gzip=msg.compression==='gzip';send({type:'welcome',protocol:1,compression:s.gzip?'gzip':'none'});}catch{ws.close(1008,'duplicate identity or full room');}return;
      }
      if(msg.type==='observe'){if(now-s.observeAt<400)return;s.observeAt=now;}
      s.room.handle(s.m,msg);
    });
    ws.on('close',()=>{clearTimeout(timer);sessions.delete(s);if(s.m)s.room.leave(s.m);});
  });
  const tick=setInterval(()=>{
    const cache=new Map();
    for(const s of sessions){
      if(!s.m?.dim||s.ws.readyState!==WebSocket.OPEN)continue;
      let dims=cache.get(s.room);if(!dims){dims=new Map();cache.set(s.room,dims);}
      let state=dims.get(s.m.dim);
      if(!state){const text=JSON.stringify(s.room.snapshot(s.m.dim));state={text,gzip:gzipSync(text,{level:1})};dims.set(s.m.dim,state);}
      if(s.ws.bufferedAmount>512*1024)s.ws.close(1013,'slow client');else s.ws.send(s.gzip?state.gzip:state.text);
    }
  },500);
  const heartbeat=setInterval(()=>{for(const s of sessions){if(!s.alive){s.ws.terminate();continue;}s.alive=false;s.ws.ping();}},15000);
  server.listen(port,host);
  return {server,wss,states,close:()=>new Promise(resolve=>{clearInterval(tick);clearInterval(heartbeat);for(const s of sessions)s.ws.terminate();wss.close(()=>server.close(resolve));})};
}
if(process.argv[1]&&import.meta.url===pathToFileURL(resolve(process.argv[1])).href){
 const path=process.env.BATTLELINK_ROOMS??'rooms.json';
 const rooms=JSON.parse(fs.readFileSync(path,'utf8').replace(/^\uFEFF/,''));
 for(const [id,cfg] of Object.entries(rooms)){
  if(!cfg.server||!Array.isArray(cfg.members)||cfg.members.length>250)throw Error(`Invalid room ${id}`);
  const ids=new Set(),tokens=new Set();for(const m of cfg.members){if(!/^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(m.uuid)||!/^[A-Za-z0-9_]{1,16}$/.test(m.name)||typeof m.token!=='string'||m.token.length<32||ids.has(m.uuid)||tokens.has(m.token))throw Error(`Invalid/duplicate member in ${id}`);ids.add(m.uuid);tokens.add(m.token);}
 }
 const app=startRelay({rooms,host:process.env.HOST??'127.0.0.1',port:Number(process.env.PORT??8765)});
 app.server.on('listening',()=>console.log(`BattleLink relay listening on ${JSON.stringify(app.server.address())}`));
 for(const signal of ['SIGINT','SIGTERM'])process.on(signal,()=>app.close().then(()=>process.exit(0)));
}
