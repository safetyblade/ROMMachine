import {validateInteractive,newInstrument,instrumentNames} from "../cartlink.mjs";

export const MAX_BYTES=2*1024*1024;
export const cardKinds=["reference","combo","checklist","map","progress","calculator","comparison"];
const bytes=s=>new TextEncoder().encode(s).length;
const safe=(v,max)=>typeof v==="string"&&v.trim().length>0&&v.length<=max&&!/[\u0000-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]/.test(v);
const exact=(o,keys)=>o&&typeof o==="object"&&!Array.isArray(o)&&Object.keys(o).every(k=>keys.includes(k));
export const slug=s=>String(s).toLowerCase().normalize("NFKD").replace(/[^a-z0-9]+/g,"-").replace(/^-+|-+$/g,"").slice(0,64)||"record";
export function newPack(){
  return {schemaVersion:1,type:"data",id:"pack-my-guide",name:"My game guide",version:"1.0.0",games:["Example Game"],license:"Original content; replace with your source and rights declaration",records:[]};
}
export function newRecord(id="record-1"){
  return {id,category:"Reference",title:"New record",body:"Add your reference information.",attributes:[]};
}
export function nextId(records,seed="record"){
  let id=slug(seed),n=2;const used=new Set(records.map(r=>r.id));
  while(used.has(id))id=slug(seed).slice(0,56)+"-"+n++;
  return id;
}
export function newInteractive(kind,id){
  switch(kind){
    case "panel":return {id,kind,tools:[newInstrument("counter")]};
    case "reference":return undefined;
    case "combo":return {id,kind,steps:[{input:"A",note:"First input"}]};
    case "checklist":return {id,kind,entries:[{id:"task-1",label:"First objective"}]};
    case "map":return {id,kind,region:"Region",markers:[{id:"point-1",label:"Destination",x:.5,y:.5}]};
    case "progress":return {id,kind,label:"Objectives",target:10,initial:0};
    case "calculator":return {id,kind,operation:"multiply",left:"Base",right:"Factor",unit:"",initialLeft:1,initialRight:2};
    case "comparison":return {id,kind,unit:"",values:[{label:"Option A",value:1},{label:"Option B",value:2}]};
    default:throw Error("Unknown card type");
  }
}
export function validatePack(pack,{draft=false}={}){
  const errors=[];
  const check=(ok,where,message)=>{if(!ok)errors.push({where,message})};
  if(!exact(pack,["schemaVersion","type","id","name","version","games","license","records","description","release","instruments"]))return [{where:"Pack",message:"Unknown fields or invalid pack object."}];
  check(pack.schemaVersion===1&&pack.type==="data","Pack","Expected data schema version 1.");
  check(typeof pack.id==="string"&&/^pack-[a-z0-9][a-z0-9-]{1,47}$/.test(pack.id),"Pack ID","Use pack- followed by 2–48 lowercase letters, digits or hyphens.");
  for(const [key,max] of [["name",64],["version",32],["license",160]])check(safe(pack[key],max),key,"Required plain text; maximum "+max+" characters.");
  check(Array.isArray(pack.games)&&pack.games.length>=1&&pack.games.length<=100&&pack.games.every(g=>safe(g,100)),"Games","Provide 1–100 exact game titles, each at most 100 characters.");
  if(!Array.isArray(pack.records))return [...errors,{where:"Records",message:"Expected an array."}];
  check(pack.records.length<=(5000)&&(draft||pack.records.length>0),"Records","A pack requires 1–5,000 records.");
  if("description"in pack)check(safe(pack.description,240),"Description","Use 1–240 characters.")
  if("release"in pack){
    const m=pack.release
    check(exact(m,["provider","exportedAt","minimumContract","sourceRevision"])&&safe(m.provider,64)&&/^[a-z0-9][a-z0-9-]{0,63}$/.test(m.provider)&&m.minimumContract==="CL-OPEN-01"&&safe(m.sourceRevision,80)&&safe(m.exportedAt,40)&&/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(\.\d{1,9})?Z$/.test(m.exportedAt)&&Number.isFinite(Date.parse(m.exportedAt)),"Release","Check provider, revision, contract and UTC export time.")
  }
  const used=new Set()
  const ids=new Set(),cardIds=new Set();
  for(const [i,r] of pack.records.entries()){
    const at="Record "+(i+1);
    if(!exact(r,["id","category","title","body","attributes","interactive","gameId","editionId"])){errors.push({where:at,message:"Unknown fields or invalid record."});continue}
    for(const k of ["gameId","editionId"])if(k in r)check(safe(r[k],100),at,"Invalid "+k);
    check(typeof r.id==="string"&&/^[-a-z0-9]{1,100}$/.test(r.id),at,"Invalid record ID.");
    check(!ids.has(r.id),at,"Duplicate record ID: "+r.id);ids.add(r.id);
    for(const [key,max] of [["category",32],["title",80],["body",400]])check(safe(r[key],max),at+" "+key,"Required plain text; maximum "+max+" characters.");
    if(r.attributes!==undefined)check(Array.isArray(r.attributes)&&r.attributes.length<=8&&r.attributes.every(a=>exact(a,["k","v"])&&safe(a.k,36)&&safe(a.v,96)),at,"Attributes: up to 8 pairs, label ≤36, value ≤96 characters.");
    if(r.interactive!==undefined){
      try{
        const card=validateInteractive(r.interactive);
        if(card.kind==="panel")card.tools.forEach(t=>used.add(t.type));
        check(!cardIds.has(card.id),at,"Duplicate interactive card ID: "+card.id);cardIds.add(card.id);
        check(bytes(JSON.stringify(r.interactive))<=3000,at,"Interactive payload exceeds 3,000 bytes.");
      }catch{errors.push({where:at,message:"Invalid interactive card. Check required fields, ID uniqueness and numeric limits."})}
    }
  }
  if(used.size||"instruments"in pack)check(Array.isArray(pack.instruments)&&used.size>0&&used.size===pack.instruments.length&&new Set(pack.instruments).size===used.size&&pack.instruments.every(k=>used.has(k)&&instrumentNames.includes(k)),"Permissions","Declare exactly the panel instruments used.")
  check(bytes(JSON.stringify(pack))<=MAX_BYTES,"Pack size","Export exceeds 2 MiB.");
  return errors;
}
export function serializePack(pack){
  const errors=validatePack(pack);
  if(errors.length)throw Error(errors.map(e=>e.where+": "+e.message).join("\n"));
  return JSON.stringify(pack);
}
export function parsePack(raw,{draft=false}={}){
  if(bytes(raw)>MAX_BYTES)throw Error("File exceeds 2 MiB.");
  const pack=JSON.parse(raw);
  const errors=validatePack(pack,{draft});
  if(errors.length)throw Error(errors.map(e=>e.where+": "+e.message).join("\n"));
  return pack;
}
// RFC 4180-style quoted fields, embedded commas, escaped quotes and CRLF.
export function parseCsv(raw){
  if(bytes(raw)>MAX_BYTES)throw Error("CSV exceeds 2 MiB.");
  raw=raw.replace(/^\uFEFF/,"");
  const rows=[];let row=[],field="",quoted=false,closed=false;
  const endField=()=>{row.push(field);field="";closed=false};
  const endRow=()=>{endField();if(row.some(v=>v!==""))rows.push(row);row=[];if(rows.length>5001)throw Error("CSV exceeds 5,000 data rows.")};
  for(let i=0;i<raw.length;i++){
    const c=raw[i];
    if(quoted){if(c==='"'){if(raw[i+1]==='"'){field+='"';i++}else{quoted=false;closed=true}}else field+=c;continue}
    if(closed&&c!==","&&c!=="\r"&&c!=="\n")throw Error("Unexpected character after quoted CSV field.");
    if(c==='"'){if(field!=="")throw Error("Unexpected quote in CSV.");quoted=true}
    else if(c===",")endField();
    else if(c==="\r"||c==="\n"){if(c==="\r"&&raw[i+1]==="\n")i++;endRow()}
    else field+=c;
  }
  if(quoted)throw Error("Unclosed CSV quote.");
  if(field!==""||row.length||closed)endRow();
  return rows;
}
export function importCsv(raw,existing=[]){
  const rows=parseCsv(raw);if(rows.length<2)throw Error("CSV needs a header and at least one record.");
  const header=rows.shift().map(s=>s.trim().toLowerCase());
  if(new Set(header).size!==header.length||header.some(h=>!["id","category","title","body"].includes(h))||!["title","body"].every(h=>header.includes(h)))throw Error("CSV headers must be title,body and optional id,category.");
  if(existing.length+rows.length>5000)throw Error("Total records exceed 5,000.");
  const out=[],ids=new Set(existing.map(r=>r.id));
  for(const [i,row] of rows.entries()){
    if(row.length!==header.length)throw Error("CSV row "+(i+2)+" has an incorrect column count.");
    const get=k=>header.includes(k)?row[header.indexOf(k)].trim():"";
    const title=get("title"),body=get("body").replace(/\r?\n/g," "),category=get("category")||"Reference";
    let id=get("id");
    if(!id){let seed=slug(title),n=2;id=seed;while(ids.has(id))id=seed.slice(0,56)+"-"+n++}
    if(ids.has(id)||!/^[-a-z0-9]{1,100}$/.test(id)||!safe(title,80)||!safe(body,400)||!safe(category,32))throw Error("CSV row "+(i+2)+": invalid fields or duplicate ID.");
    ids.add(id);out.push({id,category,title,body,attributes:[]});
  }
  return out;
}
export function filterRecords(records,query,category=""){
  const q=query.trim().toLowerCase();
  return records.filter(r=>(!category||r.category===category)&&(!q||[r.id,r.title,r.body,r.category].some(x=>String(x).toLowerCase().includes(q))));
}
export function duplicateRecord(record,records){
  const copy=JSON.parse(JSON.stringify(record));copy.id=nextId(records,record.id+"-copy");copy.title=(record.title+" copy").slice(0,80);
  if(copy.interactive){const used=new Set(records.map(r=>r.interactive?.id));let id=copy.id.slice(0,64),n=2;while(used.has(id))id=copy.id.slice(0,56)+"-"+n++;copy.interactive.id=id}
  return copy;
}
export function calculate(operation,a,b){
  if(!Number.isFinite(a)||!Number.isFinite(b)||Math.abs(a)>1e6||Math.abs(b)>1e6)return null;
  switch(operation){case "add":return a+b;case "subtract":return a-b;case "multiply":return a*b;case "divide":return b===0?null:a/b;case "percent":return a*b/100;default:return null}
}

export const templates={
 "Driver Dashboard":["countdown","counter","counter","notes","checklist","calculator"],
 "General companion":["notes","counter"],
 "Fighting combos":"combo",
 "RPG battle":["health","resource","turn","status","checklist"],
 "Card game":["health","resource","dice","turn"],
 "Racing":["lap","sector","counter","calculator","notes"],
 "Speedrunning":["stopwatch","countdown","split","counter","notes"],
 "Arcade scorekeeper":["score","counter","stopwatch","countdown"],
 "Collectible tracker":"progress",
 "Achievement checklist":"checklist",
 "Strategy guide":"reference",
 "Custom calculator":"calculator",
 "Schematic map":"map"
}
export function templateRecord(name,records=[]){
 const r=newRecord(nextId(records,name)),types=templates[name]
 if(!types)throw Error("Choose a template")
 r.title=name;r.category=Array.isArray(types)?"Panel":"Guide";r.body="Illustrative example · edit these settings for your game."
 if(Array.isArray(types)){
  r.interactive={kind:"panel",id:r.id,tools:types.map(type=>newInstrument(type,type,({resource:"Mana",health:"Health",turn:"Turn",checklist:"Encounter",split:"Route splits",lap:"Lap timer",score:"Scorekeeper"})[type]))}
  if(name==="Driver Dashboard"){
   const [clock,drops,fare,note,checks,calc]=r.interactive.tools
   Object.assign(clock,{label:"Time left",presets:[90,120,180]})
   Object.assign(drops,{id:"drop-offs",label:"Drop-offs",target:10,unit:""})
   Object.assign(fare,{id:"fare",label:"Fare",max:999999,step:10,down:10,target:500,unit:"$"})
   delete drops.unit
   Object.assign(checks,{label:"Challenges",points:["Complete a drop-off","Reach the fare goal"]})
   note.label="Driver notes";calc.label="Fare calculator"
   r.body="Track time, drop-offs and fares during a run."
  }
 }else if(types!=="reference")r.interactive=newInteractive(types,r.id)
 return r
}
export function declareTools(p){
 const tools=[...new Set(p.records.flatMap(r=>r.interactive?.kind==="panel"?r.interactive.tools.map(t=>t.type):[]))]
 if(tools.length)p.instruments=tools;else delete p.instruments
 return p
}
export function releasePack(p){
 const next=declareTools(JSON.parse(JSON.stringify(p)))
 next.release={provider:p.release?.provider||p.id,sourceRevision:p.release?.sourceRevision||p.version,exportedAt:new Date().toISOString(),minimumContract:"CL-OPEN-01"}
 return next
}
