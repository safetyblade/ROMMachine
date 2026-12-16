// CARTLINK v2 web provider SDK. No dependencies, no emulator privileges.
const kindPattern=/^[-a-z0-9]{1,32}$/;
const idPattern=/^[-a-z0-9]{1,100}$/;
const clean=(value,max)=>String(value??"").replace(/[\u0000-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]/g," ").trim().slice(0,max);
const bytes=value=>new TextEncoder().encode(value).length;
export function buildReference(nonce,companionId,card){
  const message={v:2,type:"reference",nonce,companionId,title:clean(card.title,80),body:clean(card.body,400)};
  if(!message.title)throw Error("Card title required");
  if(card.subtitle)message.subtitle=clean(card.subtitle,80);
  if(card.attributes)message.attributes=card.attributes.slice(0,8).map(({k,v})=>({k:clean(k,36),v:clean(v,96)})).filter(x=>x.k&&x.v);
  if(card.items)message.items=card.items.slice(0,8).map(x=>clean(x,96)).filter(Boolean);
  if(card.sequences)message.sequences=card.sequences.slice(0,6).map(({name,input})=>({name:clean(name,40),input:clean(input,64)})).filter(x=>x.name&&x.input);
  if(!message.body&&!message.attributes?.length&&!message.items?.length&&!message.sequences?.length)throw Error("Card content required");
  if(bytes(JSON.stringify(message))>4096)throw Error("Card exceeds 4096 bytes");
  return message;
}
export function createProvider({id,kinds,search,open,onConnected=()=>{},initialQuery="",initialKind},env=globalThis){
  if(!kindPattern.test(id)||!Array.isArray(kinds)||kinds.length<1||kinds.length>8||kinds.some(k=>!kindPattern.test(k.id)||!clean(k.label,32))||new Set(kinds.map(k=>k.id)).size!==kinds.length)throw Error("Invalid provider definition");
  const allowed=new Set(kinds.map(k=>k.id));
  let kind=allowed.has(initialKind)?initialKind:kinds[0].id,query=clean(initialQuery,100),port=null,native=false,token=0,lastIds=new Set();
  const win=env.window??env;
  const params=new URLSearchParams(win.location.search),nonce=win.location.hash.slice(1);
  if(win.top!==win||params.get("cartlink")!=="1"||params.get("embed")!=="1"||! /^[a-f0-9-]{36}$/.test(nonce))return {connected:false,pin:()=>false,close:()=>{}};
  function send(message){const raw=JSON.stringify(message);if(bytes(raw)>4096)throw Error("Message too large");port.postMessage(raw);}
  function state(){send({v:2,type:"search-state",nonce,query,kind,kinds:kinds.map(k=>({id:k.id,label:clean(k.label,32)}))});}
  async function receive(event){
    if(typeof event.data!=="string"||bytes(event.data)>2048)return;
    let m;try{m=JSON.parse(event.data)}catch{return}
    if(m.v!==2||m.nonce!==nonce)return;
    if(m.type==="search-init"){native=true;state();return}
    if(!native)return;
    if(m.type==="search"&&allowed.has(m.kind)&&typeof m.query==="string"&&m.query.length<=100&&Number.isInteger(m.requestId)&&m.requestId>0&&Number.isInteger(m.offset)&&m.offset>=0&&m.offset<=10000){
      const t=++token;kind=m.kind;query=m.query;lastIds.clear();
      const response={v:2,type:"search-results",nonce,requestId:m.requestId,query,kind,offset:m.offset,total:0,results:[],error:""};
      try{
        const result=await search({kind,query,offset:m.offset,limit:12});
        if(t!==token||!port)return;
        if(!Number.isInteger(result.total)||result.total<0||result.total>100000||!Array.isArray(result.results))throw Error("Invalid search result");
        const hits=result.results.slice(0,12).map(x=>({id:String(x.id),title:clean(x.title,80)}));
        if(hits.some(x=>!idPattern.test(x.id)||!x.title)||new Set(hits.map(x=>x.id)).size!==hits.length||(hits.length&&m.offset+hits.length>result.total))throw Error("Invalid records");
        response.total=result.total;response.results=hits;lastIds=new Set(hits.map(x=>x.id));send(response);
      }catch{
        if(t!==token||!port)return;
        response.total=0;response.results=[];response.error="Search unavailable. Retry.";lastIds.clear();send(response);
      }
    }else if(m.type==="open-record"&&m.kind===kind&&lastIds.has(m.id)){
      try{await open({kind,id:m.id})}catch{/* provider owns its detail error state */}
    }
  }
  function close(){++token;win.removeEventListener("message",connect);port?.close();port=null;}
  function connect(event){
    if(port||event.data!=="cartlink/1/"+nonce||event.ports?.length!==1)return;
    port=event.ports[0];win.removeEventListener("message",connect);port.onmessage=receive;port.postMessage("ready/2/"+nonce);onConnected();
  }
  win.addEventListener("message",connect);win.addEventListener("pagehide",close,{once:true});
  return {get connected(){return !!port},pin(card){if(!port)return false;send(buildReference(nonce,id,card));return true;},close};
}
