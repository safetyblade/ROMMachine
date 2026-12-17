import {verifyRelease,parseRelease,fingerprint} from "../publishing/crypto.mjs";
import {compareVersions} from "../publishing/release.mjs";

export function buildDirectory({publishers,releases,revoked=[]}){
 if(!Array.isArray(publishers)||!Array.isArray(releases)||!Array.isArray(revoked))throw Error("Invalid registry");
 const keys=new Map(),latest=new Map(),seen=new Set();
 for(const p of publishers){
  if(!/^[a-z0-9][a-z0-9-]{1,47}$/.test(p.id)||keys.has(p.id)||typeof p.publicPem!=="string"||fingerprint(p.publicPem)!==p.keyId)throw Error("Invalid publisher registry");
  keys.set(p.id,p);
 }
 const blocked=new Set(revoked);
 for(const raw of releases){
  const r=parseRelease(raw),p=keys.get(r.publisher.id);
  if(!p)throw Error("Unknown publisher");
  verifyRelease(r,{publisherId:p.id,publicPem:p.publicPem});
  const id=r.plugin.id,version=r.plugin.version,key=id+"@"+version;
  if(seen.has(key))throw Error("Duplicate release");seen.add(key);
  const old=latest.get(id);
  if(old&&(old.release.publisher.id!==p.id||old.release.plugin.type!==r.plugin.type))throw Error("Plugin ownership changed");
  if(!old||compareVersions(version,old.release.plugin.version)>0)latest.set(id,{release:r,raw});
 }
 return [...latest.values()].filter(({release:r})=>!blocked.has(r.plugin.id)&&!blocked.has(r.plugin.id+"@"+r.plugin.version)&&!blocked.has("publisher:"+r.publisher.id)).map(({release:r,raw})=>({id:r.plugin.id,name:r.plugin.name,version:r.plugin.version,type:r.plugin.type,games:r.plugin.games,license:r.plugin.license,publisher:r.publisher.name,publisherId:r.publisher.id,keyId:r.signature.keyId,sha256:r.payload.sha256,interactive:r.compatibility.interactive,deviceAccepted:false,webRuntimeReviewed:false,release:raw})).sort((a,b)=>a.id.localeCompare(b.id));
}
export function searchDirectory(entries,{query="",game="",type=""}={}){
 const q=query.trim().toLowerCase(),g=game.trim().toLowerCase();
 return entries.filter(e=>(!type||e.type===type)&&(!g||e.games.some(x=>x.toLowerCase()===g))&&(!q||[e.name,e.id,e.publisher,...e.games].some(x=>x.toLowerCase().includes(q))));
}
export function updateStatus(entry,installed){
 if(!installed)return "not-installed";
 if(installed.publisherId!==entry.publisherId||installed.keyId!==entry.keyId)return "trust-review";
 const cmp=compareVersions(entry.version,installed.version);
 return cmp>0?"update-available":cmp===0?"current":"installed-newer";
}
