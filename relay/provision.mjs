import fs from 'node:fs';
import path from 'node:path';
import { randomBytes } from 'node:crypto';
const [room,server,uuid,name]=process.argv.slice(2);
if(!/^[a-zA-Z0-9_-]{1,64}$/.test(room??'')||!server||!/^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(uuid??'')||!/^[A-Za-z0-9_]{1,16}$/.test(name??'')){
 console.error('Usage: node provision.mjs room server playerUUID playerName');process.exit(1);
}
const file=process.env.BATTLELINK_ROOMS??'rooms.json';
const rooms=fs.existsSync(file)?JSON.parse(fs.readFileSync(file,'utf8').replace(/^\uFEFF/,'')):{};
const cfg=rooms[room]??{server,members:[]};if(cfg.server!==server)throw Error('Room is bound to another game server');
const token=randomBytes(32).toString('hex');cfg.members=cfg.members.filter(m=>m.uuid!==uuid);if(cfg.members.length>=250)throw Error('Room full');cfg.members.push({uuid,name,token});rooms[room]=cfg;
fs.writeFileSync(file+'.tmp',JSON.stringify(rooms,null,2),{mode:0o600});fs.renameSync(file+'.tmp',file);
fs.mkdirSync('invites',{recursive:true,mode:0o700});const invite=path.join('invites',uuid+'.json');fs.writeFileSync(invite,JSON.stringify({networkEnabled:true,relay:'ws://127.0.0.1:8765',room,token},null,2),{mode:0o600});console.log(`Updated ${name}; private client configuration: ${invite}`);
