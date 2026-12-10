import { randomUUID } from 'node:crypto';
export const LIMITS = Object.freeze({ members:250, contacts:250, ttl:30000, extension:15000, maxTtl:120000, sightTtl:3000 });
const uuid = v => typeof v === 'string' && /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(v);
const pos = p => p && ['x','y','z'].every(k => Number.isFinite(p[k]) && Math.abs(p[k]) <= 30000000) && Math.abs(p.y) <= 4096;
const name = v => typeof v === 'string' && /^[A-Za-z0-9_]{1,16}$/.test(v);
const dimension = v => typeof v === 'string' && /^[a-z0-9_.-]+:[a-z0-9_./-]+$/.test(v) && v.length <= 128;
export class Room {
  constructor(clock = Date.now) { this.clock=clock; this.members=new Map(); this.markers=new Map(); this.kills=new Map(); this.deaths=new Map(); this.revision=0; }
  join(identity, send) {
    if (this.members.has(identity.uuid) || this.members.size >= LIMITS.members) throw Error('duplicate or full room');
    const m={...identity, send, dim:'', sightings:[], seen:0, position:null}; this.members.set(m.uuid,m); this.revision++; return m;
  }
  leave(m) { if(this.members.get(m.uuid)!==m)return; this.members.delete(m.uuid);this.markers.delete(m.uuid);this.revision++; }
  handle(m, msg) {
    const now=this.clock();
    if(msg.type==='observe') {
      if(!dimension(msg.dim)||!pos(msg.position)||!Array.isArray(msg.contacts)||msg.contacts.length>LIMITS.contacts) return;
      if(m.dim!==msg.dim){this.markers.delete(m.uuid);m.sightings=[];}
      m.dim=msg.dim;m.position={x:msg.position.x,y:msg.position.y,z:msg.position.z};m.seen=now;
      m.sightings=msg.contacts.filter(c=>c&&uuid(c.uuid)&&name(c.name)&&pos(c)&&['ALLY','ENEMY','NEUTRAL'].includes(c.relation)&&Math.hypot(c.x-m.position.x,c.z-m.position.z)<=1024)
        .map(c=>({uuid:c.uuid,name:c.name,x:c.x,y:c.y,z:c.z,relation:c.relation}));
      this.revision++;
    } else if(msg.type==='ping') {
      if(!m.dim||!pos(msg)||!['NORMAL','ENEMY','ALLY_FLAG','ENEMY_FLAG'].includes(msg.kind)||now-m.seen>LIMITS.sightTtl) return;
      if(Math.hypot(msg.x-m.position.x,msg.y-m.position.y,msg.z-m.position.z)>1024) return;
      this.markers.set(m.uuid,{id:randomUUID(),owner:m.uuid,name:m.name,dim:m.dim,x:msg.x,y:msg.y,z:msg.z,kind:msg.kind,created:now,expires:now+LIMITS.ttl,acks:new Set(),pulse:0});this.revision++;
    } else if(msg.type==='cancel') {
      const p=this.markers.get(m.uuid); if(p?.id===msg.id){this.markers.delete(m.uuid);this.revision++;}
    } else if(msg.type==='ack') {
      const p=[...this.markers.values()].find(p=>p.id===msg.id);
      if(!p||p.owner===m.uuid||p.dim!==m.dim||p.expires<=now||p.acks.has(m.uuid))return;
      p.acks.add(m.uuid);p.expires=Math.min(p.created+LIMITS.maxTtl,Math.max(now,p.expires)+LIMITS.extension);p.pulse=now;
      m.send({type:'notice',text:`你已响应${p.name}的标点`});this.members.get(p.owner)?.send({type:'notice',text:`${m.name}已响应你的标点`});this.revision++;
    } else if(msg.type==='kill') {
      // Reports are observations, not authoritative game-server events. Only connected killers count.
      if(!uuid(msg.victim)||!uuid(msg.killer)||msg.killer===msg.victim||!this.members.has(msg.killer)||this.members.get(msg.killer).dim!==m.dim||!m.dim)return;
      const key=m.dim+':'+msg.victim;
      if(now-(this.deaths.get(key)??-Infinity)<5000)return;
      this.deaths.set(key,now);const k=this.kills.get(msg.killer)??{uuid:msg.killer,name:this.members.get(msg.killer).name,kills:0};k.kills++;this.kills.set(msg.killer,k);this.revision++;
    }
  }
  sweep(){const now=this.clock();for(const [id,p]of this.markers)if(p.expires<=now){this.markers.delete(id);this.revision++;}for(const [k,t]of this.deaths)if(now-t>10000)this.deaths.delete(k);}
  snapshot(dim){
    this.sweep();const now=this.clock(), contacts=new Map(),members=[...this.members.values()].filter(m=>m.dim===dim&&now-m.seen<=LIMITS.sightTtl);
    for(const m of members)for(const c of m.sightings){const prev=contacts.get(c.uuid);if(!prev||m.seen>prev.seen||m.seen===prev.seen&&c.relation==='ENEMY')contacts.set(c.uuid,{...c,seen:m.seen});}
    for(const m of members)contacts.set(m.uuid,{uuid:m.uuid,name:m.name,...m.position,relation:'ALLY',seen:m.seen});
    const list=[...contacts.values()].sort((a,b)=>b.seen-a.seen).slice(0,1000);
    // Room-wide, session-scoped leaderboard, including participants who disconnected after scoring.
    const leader=[...this.kills.values()].sort((a,b)=>b.kills-a.kills||a.name.localeCompare(b.name))[0]??null;
    return {type:'state',now,contacts:list,members:members.map(m=>({uuid:m.uuid,name:m.name})),markers:[...this.markers.values()].filter(p=>p.dim===dim).map(({acks,...p})=>({...p,ackCount:acks.size})),leader};
  }
}
