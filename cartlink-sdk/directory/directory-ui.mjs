const $=id=>document.getElementById(id);
let catalogue=null,history={};
try{history=JSON.parse(localStorage.getItem("cartlink-directory-downloads")||"{}")||{}}catch{}
const text=(tag,value)=>{const e=document.createElement(tag);e.textContent=value;return e};
const hex=b=>Array.from(new Uint8Array(b),v=>v.toString(16).padStart(2,"0")).join("");
const bytes=s=>new TextEncoder().encode(s);
const sha=async s=>hex(await crypto.subtle.digest("SHA-256",typeof s==="string"?bytes(s):s));
const canonical=v=>v===null||typeof v!=="object"?JSON.stringify(v):Array.isArray(v)?"["+v.map(canonical).join(",")+"]":"{"+Object.keys(v).sort().map(k=>JSON.stringify(k)+":"+canonical(v[k])).join(",")+"}";
const decode=s=>Uint8Array.from(atob(s),c=>c.charCodeAt(0));
async function verifyEntry(e){
 if(!crypto?.subtle)throw Error("Secure browser context required");
 const r=JSON.parse(e.release),p=catalogue.publishers.find(p=>p.id===e.publisherId);
 if(!p||r.format!=="cartlink-release-v1"||r.publisher.id!==p.id||r.signature?.algorithm!=="Ed25519"||r.signature.keyId!==p.keyId||e.keyId!==p.keyId)throw Error("Publisher mismatch");
 if(catalogue.revoked.some(x=>[e.id,e.id+"@"+e.version,"publisher:"+p.id].includes(x)))throw Error("Release revoked");
 const der=decode(p.publicPem.replace(/-----[^-]+-----/g,"").replace(/\s/g,""));
 if(await sha(der)!==p.keyId)throw Error("Key fingerprint mismatch");
 const key=await crypto.subtle.importKey("spki",der,{name:"Ed25519"},false,["verify"]);
 const {signature,...unsigned}=r;
 if(!await crypto.subtle.verify("Ed25519",key,decode(signature.value),bytes(canonical({...unsigned,signing:{algorithm:"Ed25519",keyId:p.keyId}}))))throw Error("Signature invalid");
 const payload=JSON.parse(r.payload.content);
 if(payload.id!==e.id||payload.version!==e.version||payload.type!==e.type||r.plugin.id!==e.id||r.plugin.version!==e.version||r.payload.filename!==e.id+".json"||r.payload.bytes!==bytes(r.payload.content).length||r.payload.sha256!==e.sha256||await sha(r.payload.content)!==e.sha256)throw Error("Payload mismatch");
 return r.payload.content;
}
function status(s){$("status").textContent=s}
function compare(a,b){if(!/^\d+\.\d+\.\d+$/.test(a)||!/^\d+\.\d+\.\d+$/.test(b))return 0;const x=a.split(".").map(Number),y=b.split(".").map(Number);for(let i=0;i<3;i++)if(x[i]!==y[i])return x[i]-y[i];return 0}
function render(){
 const root=$("entries");root.replaceChildren();if(!catalogue)return;
 const q=$("query").value.trim().toLowerCase(),g=$("game").value.trim().toLowerCase(),t=$("type").value;
 const entries=catalogue.entries.filter(e=>(!t||e.type===t)&&(!g||e.games.some(x=>x.toLowerCase()===g))&&(!q||[e.name,e.id,e.publisher,...e.games].some(x=>x.toLowerCase().includes(q))));
 if(!entries.length)root.append(text("p","No reviewed plugins match. New submissions appear only after approval."));
 for(const e of entries){
  const a=text("article","");a.append(text("h2",e.name),text("p",e.publisher+" · "+e.type+" · v"+e.version),text("p",e.games.join(", ")),text("p","License: "+e.license),text("p","Publisher key listed · device acceptance not established"));
  const old=history[e.id];if(old)a.append(text("p",old.keyId!==e.keyId||old.publisherId!==e.publisherId?"Publisher changed — review required":compare(e.version,old.version)>0?"Newer version available since last download":"Previously downloaded v"+old.version));
  const b=text("button","Verify and download");b.onclick=async()=>{b.disabled=true;try{
   if(old&&(old.keyId!==e.keyId||old.publisherId!==e.publisherId))throw Error("Publisher changed; independent trust review required");
   if(old&&compare(e.version,old.version)<0)throw Error("Older than previously downloaded version");
   const raw=await verifyEntry(e);const url=URL.createObjectURL(new Blob([raw],{type:"application/json"}));const link=text("a","");link.href=url;link.download=e.id+".json";document.body.append(link);link.click();link.remove();setTimeout(()=>URL.revokeObjectURL(url),1000);
   history[e.id]={version:e.version,publisherId:e.publisherId,keyId:e.keyId};try{localStorage.setItem("cartlink-directory-downloads",JSON.stringify(history))}catch{}status("Signature and payload verified against catalogue key. Import downloaded JSON in CARTLINK.");render();
  }catch(err){status(err.message);b.disabled=false}};a.append(b);root.append(a);
 }
}
async function refresh(){catalogue=null;render();try{const r=await fetch("./catalogue.json",{cache:"no-store",redirect:"error"});if(!r.ok)throw Error("Catalogue unavailable");const c=await r.json();if(c.schemaVersion!==1||!Array.isArray(c.entries)||!Array.isArray(c.publishers)||!Array.isArray(c.revoked))throw Error("Invalid catalogue");catalogue=c;status(c.entries.length+" reviewed listings");render()}catch(e){status(e.message)}}
for(const id of ["query","game","type"])$(id).addEventListener("input",render);
$("refresh").onclick=refresh;refresh();
