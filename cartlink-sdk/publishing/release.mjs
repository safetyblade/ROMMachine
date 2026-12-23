import {instrumentNames} from "../cartlink.mjs";
import {validatePack,MAX_BYTES} from "../creator/model.mjs";

export const RELEASE_FORMAT="cartlink-release-v1";
export const MAX_RELEASE_BYTES=16*1024*1024;
const textBytes=s=>new TextEncoder().encode(s).length;
const plain=(v,max)=>typeof v==="string"&&v.trim().length>0&&v.length<=max&&!/[\u0000-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]/.test(v);
const fields=(v,keys)=>v&&typeof v==="object"&&!Array.isArray(v)&&Object.keys(v).length===keys.length&&keys.every(k=>Object.hasOwn(v,k));
const fail=m=>{throw Error(m)};
export const publisherPattern=/^[a-z0-9][a-z0-9-]{1,47}$/;
const versionPattern=/^(0|[1-9]\d{0,8})\.(0|[1-9]\d{0,8})\.(0|[1-9]\d{0,8})$/;
export function compareVersions(a,b){
 if(!versionPattern.test(a)||!versionPattern.test(b))fail("Publishing requires numeric major.minor.patch versions.");
 const x=a.split(".").map(Number),y=b.split(".").map(Number);
 for(let i=0;i<3;i++){if(x[i]!==y[i])return x[i]>y[i]?1:-1}
 return 0;
}
export function validateWebManifest(m){
 const errors=[],check=(v,msg)=>{if(!v)errors.push(msg)};
 if(m && Object.hasOwn(m,"instruments")){
   const a=m.instruments;
   if(!Array.isArray(a)||!a.length||a.length>instrumentNames.length||new Set(a).size!==a.length||!a.every(k=>instrumentNames.includes(k)))return ["Invalid instrument declarations."];
   m={...m};delete m.instruments;
 }
 if(!fields(m,["schemaVersion","type","id","name","version","entryUrl","games","capabilities","license"]))return ["Invalid or unknown web manifest fields."];
 check(m.schemaVersion===1&&m.type==="web","Expected web manifest v1.");
 check(typeof m.id==="string"&&/^[a-z0-9][a-z0-9-]{1,31}$/.test(m.id)&&!m.id.startsWith("pack-")&&m.id!=="pokedeck","Invalid or reserved provider ID.");
 for(const [k,max] of [["name",64],["version",32],["license",160]])check(plain(m[k],max),"Invalid "+k+".");
 check(Array.isArray(m.games)&&m.games.length>=1&&m.games.length<=100&&m.games.every(x=>plain(x,100)),"Invalid game titles.");
 check(Array.isArray(m.capabilities)&&m.capabilities.length<=4&&new Set(m.capabilities).size===m.capabilities.length&&m.capabilities.every(x=>["search","pin","reference","commands"].includes(x))&&m.capabilities.includes("search")&&m.capabilities.includes("pin"),"Search and pin capabilities required; unknown capabilities rejected.");
 const match=typeof m.entryUrl==="string"&&m.entryUrl.length<=512&&m.entryUrl.match(/^https:\/\/([a-z0-9.-]+\.(?:vercel\.app|netlify\.app|pages\.dev|github\.io))(\/[a-zA-Z0-9._~/-]*)$/);
 check(match&&match[1]!=="pokecartdex.vercel.app"&&match[1].split(".").every(s=>/^[a-z0-9](?:[a-z0-9-]*[a-z0-9])?$/.test(s))&&!match[2].split("/").some(s=>s==="."||s===".."),"Entry URL must use an approved HTTPS hosting tenant; no query, fragment, port, credentials or traversal.");
 return errors;
}
export function validatePayload(raw){
 if(typeof raw!=="string"||textBytes(raw)>MAX_BYTES)fail("Payload exceeds 2 MiB.");
 const p=JSON.parse(raw);
 const errors=p?.type==="web"?validateWebManifest(p):validatePack(p).map(e=>e.where+": "+e.message);
 if(p?.type==="web"&&textBytes(raw)>65536)errors.push("Web manifest exceeds 64 KiB.");
 if(errors.length)fail(errors.join("\n"));
 if(!versionPattern.test(p.version))fail("Publishing requires numeric major.minor.patch versions.");
 return p;
}
export function validateDeclaration(d){
 if(!fields(d,["id","name","source","rightsConfirmed","notes"]))fail("Invalid publisher declaration.");
 if(typeof d.id!=="string"||!publisherPattern.test(d.id)||!plain(d.name,80)||!plain(d.source,200)||!plain(d.notes,400)||d.rightsConfirmed!==true)fail("Publisher ID, name, provenance, release notes and explicit rights confirmation required.");
 return d;
}
export function canonical(value){
 if(value===null||typeof value==="string"||typeof value==="boolean")return JSON.stringify(value);
 if(typeof value==="number"&&Number.isFinite(value))return JSON.stringify(value);
 if(Array.isArray(value))return "["+value.map(canonical).join(",")+"]";
 if(value&&typeof value==="object")return "{"+Object.keys(value).sort().map(k=>JSON.stringify(k)+":"+canonical(value[k])).join(",")+"}";
 fail("Unsupported canonical value.");
}
export function unsignedRelease(raw,publisher,sha256){
 const p=validatePayload(raw);validateDeclaration(publisher);
 if(typeof sha256!=="string"||!/^[a-f0-9]{64}$/.test(sha256))fail("SHA-256 digest required.");
 return {format:RELEASE_FORMAT,publisher,plugin:{id:p.id,version:p.version,type:p.type,name:p.name,games:p.games,license:p.license},compatibility:{schemaVersion:1,protocolVersion:2,interactive:p.type==="data"&&p.records.some(r=>r.interactive!==undefined)},validation:{level:"contract-validated",deviceAccepted:false,webRuntimeReviewed:false},payload:{filename:p.id+".json",bytes:textBytes(raw),sha256,content:raw},signature:null};
}
export function inspectRelease(r){
 if(!fields(r,["format","publisher","plugin","compatibility","validation","payload","signature"])||r.format!==RELEASE_FORMAT||!fields(r.payload,["filename","bytes","sha256","content"]))fail("Invalid release envelope.");
 const rebuilt=unsignedRelease(r.payload.content,r.publisher,r.payload.sha256);
 for(const k of ["plugin","compatibility","validation","payload"])if(canonical(r[k])!==canonical(rebuilt[k]))fail("Release metadata does not match payload: "+k);
 if(r.signature!==null&&(!fields(r.signature,["algorithm","keyId","value"])||r.signature.algorithm!=="Ed25519"||typeof r.signature.keyId!=="string"||!/^[a-f0-9]{64}$/.test(r.signature.keyId)||typeof r.signature.value!=="string"||!/^[A-Za-z0-9+/]{86}==$/.test(r.signature.value)))fail("Invalid signature envelope.");
 return r;
}
export function signingText(r,keyId){
 inspectRelease(r);
 if(!/^[a-f0-9]{64}$/.test(keyId))fail("Invalid key fingerprint.");
 const {signature,...unsigned}=r;
 return canonical({...unsigned,signing:{algorithm:"Ed25519",keyId}});
}
export function checkUpgrade(previous,next){
 inspectRelease(previous);inspectRelease(next);
 if(previous.plugin.id!==next.plugin.id||previous.plugin.type!==next.plugin.type||previous.publisher.id!==next.publisher.id)fail("Publisher or plugin identity mismatch.");
 if(compareVersions(next.plugin.version,previous.plugin.version)<=0)fail("Release version must increase.");
 if(previous.signature&&(!next.signature||previous.signature.keyId!==next.signature.keyId))fail("Signing key changed; manual trust review required.");
 return true;
}
