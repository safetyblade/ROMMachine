// CARTLINK v2 web provider SDK. No dependencies, no emulator privileges.
const kindPattern=/^[-a-z0-9]{1,32}$/;
const idPattern=/^[-a-z0-9]{1,100}$/;
const clean=(value,max)=>String(value??"").replace(/[\u0000-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]/g," ").trim().slice(0,max);
const bytes=value=>new TextEncoder().encode(value).length;
export const instrumentFields={
 stopwatch:{},countdown:{presets:[30,60,120]},split:{points:["Start area","Finish"]},lap:{},sector:{points:["Sector 1","Sector 2"]},
 counter:{initial:0,min:0,max:9999,step:1,down:1,target:100,unit:"points"},
 health:{initial:20,min:0,max:20,step:1,down:1,unit:"HP"},
 resource:{initial:10,min:0,max:10,step:1,down:1,unit:"MP"},
 score:{initial:0,min:0,max:99999,step:1,down:1,players:["Player 1","Player 2"]},
 turn:{players:["Player 1","Player 2"]},status:{turns:3,targetName:"Player 1"},notes:{},
 dice:{sides:6,count:1,modifier:0},checklist:{points:["Prepare","Complete"]},calculator:{operation:"multiply",unit:"units"}
}
export const instrumentNames=Object.keys(instrumentFields);
export function newInstrument(type,id=type,label=type[0].toUpperCase()+type.slice(1)){
 if(!instrumentNames.includes(type))throw Error("Unknown instrument")
 return {id,type,label,revision:1,scope:"cartridge",reset:"initial",collapsed:false,...JSON.parse(JSON.stringify(instrumentFields[type]))}
}
export function validateTool(x){
 const fail=()=>{throw Error("Invalid panel instrument "+(x?.id||""))}
 if(!x||!instrumentNames.includes(x.type)||typeof x.id!=="string"||!/^[a-z0-9][a-z0-9-]{0,63}$/.test(x.id))fail()
 const fields=instrumentFields[x.type]
 const allowed=["id","type","label","revision","scope","reset","collapsed","shortLabel","icon","compact","group","presentation",...Object.keys(fields)]
 if(x.type==="notes")allowed.push("starter")
 if("initial" in fields)allowed.push("target","unit","down")
 if(Object.keys(x).some(k=>!allowed.includes(k)))fail()
 function number(v,min,max){if(!Number.isInteger(v)||v<min||v>max)fail()}
 function text(v,n){if(typeof v!=="string"||!v.trim()||v.length>n||/[\u0000-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]/.test(v))fail()}
 text(x.label,40)
 if("starter"in x)text(x.starter,240)
 if("shortLabel" in x)text(x.shortLabel,18)
 for(const [key,options] of Object.entries({icon:["time","health","score","goal"],group:["A","B","C"],compact:["read","actions"],presentation:["micro","mini","expanded"]})){
   if(key in x&&!options.includes(x[key]))fail()
 }
 if("scope" in x&&x.scope!=="cartridge"||"reset" in x&&!["initial","confirm"].includes(x.reset)||"collapsed" in x&&typeof x.collapsed!=="boolean")fail()
 if("revision"in x)number(x.revision,1,9999)
 if("unit"in x)text(x.unit,16)
 if("initial"in fields){
 number(x.min,-1000000,999999);number(x.max,x.min+1,1000000);number(x.initial,x.min,x.max);number(x.step,1,1000000)
 if("down"in x)number(x.down,1,1000000)
 if("target"in x)number(x.target,x.min,x.max)
 }
 for(const [k,min,max,n] of [["presets",1,6,0],["points",1,16,64],["players",2,4,24]])if(k in fields){
 if(!Array.isArray(x[k])||x[k].length<min||x[k].length>max)fail()
 for(const v of x[k])n?text(v,n):number(v,1,86400)
 }
 if(x.type==="status"){number(x.turns,1,9999);text(x.targetName,32)}
 if(x.type==="dice"){number(x.sides,2,1000);number(x.count,1,20);number(x.modifier,-10000,10000)}
 if(x.type==="calculator"&&!["add","subtract","multiply","divide","percent"].includes(x.operation))fail()
 return {...x}
}

// Universal native card extension. Validate instead of silently clipping structured content.
export function validateInteractive(card){
  const fail=()=>{throw Error("Invalid interactive card")};
  const object=(o,keys)=>{if(!o||typeof o!=="object"||Array.isArray(o)||Object.keys(o).some(k=>!keys.includes(k)))fail()};
  const str=(v,max,optional=false)=>{if(optional&&v===undefined)return "";if(typeof v!=="string"||v.length>max||(!optional&&!v.trim())||/[\u0000-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]/.test(v))fail();return v};
  const id=v=>{if(typeof v!=="string"||! /^[a-z0-9][a-z0-9-]{0,63}$/.test(v))fail();return v};
  const num=v=>{if(typeof v!=="number"||!Number.isFinite(v)||Math.abs(v)>1000000)fail();return v};
  const list=(v,max,fn)=>{if(!Array.isArray(v)||v.length<1||v.length>max)fail();return v.map(fn)};
  const unique=v=>{if(new Set(v.map(x=>x.id)).size!==v.length)fail();return v};
  if(!card||typeof card!=="object")fail();
  const base={id:id(card.id),kind:card.kind};
  let result;
  switch(card.kind){
    case "panel":
      object(card,["id","kind","tools"]);result={...base,tools:unique(list(card.tools,8,validateTool))};break;
    case "combo":
      object(card,["id","kind","steps"]);result={...base,steps:list(card.steps,24,x=>{object(x,["input","note"]);return {input:str(x.input,32),note:str(x.note,64,true)}})};break;
    case "checklist":
      object(card,["id","kind","entries"]);result={...base,entries:unique(list(card.entries,16,x=>{object(x,["id","label"]);return {id:id(x.id),label:str(x.label,80)}}))};break;
    case "map":
      object(card,["id","kind","region","markers"]);result={...base,region:str(card.region,64),markers:unique(list(card.markers,16,x=>{object(x,["id","label","x","y"]);const a=num(x.x),b=num(x.y);if(a<0||a>1||b<0||b>1)fail();return {id:id(x.id),label:str(x.label,64),x:a,y:b}}))};break;
    case "progress":
      object(card,["id","kind","label","target","initial"]);if(!Number.isInteger(card.target)||card.target<1||card.target>1000000||!Number.isInteger(card.initial)||card.initial<0||card.initial>card.target)fail();result={...base,label:str(card.label,64),target:card.target,initial:card.initial};break;
    case "calculator":
      object(card,["id","kind","operation","left","right","unit","initialLeft","initialRight"]);if(!["add","subtract","multiply","divide","percent"].includes(card.operation))fail();result={...base,operation:card.operation,left:str(card.left,32),right:str(card.right,32),unit:str(card.unit,16,true),initialLeft:num(card.initialLeft),initialRight:num(card.initialRight)};break;
    case "comparison":
      object(card,["id","kind","unit","values"]);result={...base,unit:str(card.unit,16,true),values:list(card.values,8,x=>{object(x,["label","value"]);return {label:str(x.label,48),value:num(x.value)}})};break;
    default:fail();
  }
  if(bytes(JSON.stringify(result))>3000)fail();
  return result;
}
export function buildReference(nonce,companionId,card){
  const message={v:2,type:"reference",nonce,companionId,title:clean(card.title,80),body:clean(card.body,400)};
  if(!message.title)throw Error("Card title required");
  if(card.subtitle)message.subtitle=clean(card.subtitle,80);
  if(card.attributes)message.attributes=card.attributes.slice(0,8).map(({k,v})=>({k:clean(k,36),v:clean(v,96)})).filter(x=>x.k&&x.v);
  if(card.items)message.items=card.items.slice(0,8).map(x=>clean(x,96)).filter(Boolean);
  if(card.sequences)message.sequences=card.sequences.slice(0,6).map(({name,input})=>({name:clean(name,40),input:clean(input,64)})).filter(x=>x.name&&x.input);
  if(card.interactive){
    message.interactive=validateInteractive(card.interactive);
    if(!message.body)message.body=clean("Open the "+message.interactive.kind+" card in a compatible CARTLINK host.",400);
  }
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
