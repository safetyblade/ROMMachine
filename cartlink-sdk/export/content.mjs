import {newInstrument} from "../cartlink.mjs";
import {declareTools,serializePack,MAX_BYTES} from "../creator/model.mjs";

// Only public snapshot fields enter these adapters. Never read app state.
const printable=v=>String(v??"").replace(/[\u0000-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]/g," ").trim()
const describe=v=>Array.isArray(v)?v.map(describe).filter(Boolean).join(" · "):v&&typeof v==="object"?Object.entries(v).filter(([,a])=>a!=null&&describe(a)).map(([k,a])=>k+" = "+describe(a)).join(" · "):printable(v)
function hashKey(v){
 let h=2166136261
 for(const c of new TextEncoder().encode(v))h=Math.imul(16777619,h^c)
 return (h>>>0).toString(36)
}
const makeKey=v=>v.toLowerCase().replace(/[^a-z0-9]+/g,"-").slice(0,47)+"-"+hashKey(v)
const shortLabel=(s,n)=>s.length<=n?s:Array.from(s).slice(0,Math.floor(n/2)-1).join("")+"…"
const namedTool=(type,label,id=type,values={})=>({...newInstrument(type,id,label),...values})
function chunks(text){
 const result=[]
 while(text.length>400){
 let i=text.lastIndexOf(" ",399)
 if(i<240)i=399
 if(/[\uD800-\uDBFF]/.test(text[i-1]))i--
 result.push(text.slice(0,i).trim());text=text.slice(i).trim()
 }
 if(text)result.push(text)
 return result
}
export function publicCatalogue(site,data){
 const out=[],seen=new Set()
 if(data.site&&data.site!==site)throw Error("Snapshot provider mismatch")
 const ids=new Set(data.games.map(g=>g.id))
 if(ids.size!==data.games.length)throw Error("Duplicate game identity")
 if(site==="trackrecords"){
 for(const r of [...data.cars,...data.referenceBests,...data.tracks.flatMap(t=>t.presentations)])if(!ids.has(r.gameId))throw Error("Unknown game link")
 }
 for(const g of data.games){
 for(const e of g.editions||[{id:g.id+"@"+(g.system||g.edition),platform:g.edition}]){
 const game=g.title,ed=e.id,platform=e.platform,source=describe(g.sources||g.source)
 if(!game||!platform||!g.id||!ed||seen.has(ed))throw Error("Invalid or duplicate edition "+ed)
 seen.add(ed)
 const records=[],keys=new Set()
 function add(k,category,title,content,interactive,src=source){
 const text=describe(content)
 if(!text)return
 const id=makeKey(ed+"-"+k)
 if(keys.has(id))throw Error("Conflicting record "+k+" in "+ed)
 keys.add(id)
 if(interactive)interactive.id=id
 const raw=printable(title)
 const parts=chunks([raw.length>80?raw:"",text,src?"Source · "+src:""].filter(Boolean).join(" · "))
 const rows=parts.map((body,i)=>({
 id:id+"-"+(i+1),title:shortLabel(raw,68)+(parts.length>1?" ("+(i+1)+"/"+parts.length+")":""),body,category,gameId:g.id,editionId:ed,
 attributes:[{k:"Game",v:shortLabel(game,96)},{k:"Edition",v:shortLabel(platform,96)}],
 ...(!i&&interactive?{interactive}:{})
 }))
 records.push({id,title:raw,category,rows,source:src})
 }
 const panel=(id,label,tools,info="Manual planning template. Adjust the examples in Creator.")=>add(id,"Instruments",label,info,{kind:"panel",tools})
 add("identity","Game",game,[game,platform,g.year,g.note,g.category,g.genre,g.developer,g.publisher,g.styleTags,g.players])
 if(site==="splitrecord"){
 add("category","Category",g.category,[g.timing,g.rules||"No verified category rules in this source.",g.rulesSource])
 g.checkpoints.forEach((v,i)=>add("stop-"+i,"Checkpoints",String(i+1)+" · "+v,[g.category,g.timing,"Checkpoint "+(i+1),v]))
 for(let i=0;i<g.checkpoints.length;i+=12){
 const stops=g.checkpoints.slice(i,i+12),points=stops.map((v,j)=>v.length<=64?v:"Checkpoint "+(i+j+1))
 panel("route-"+i,"Route · "+(i+1)+"–"+(i+points.length),[namedTool("split","Live splits","timer",{points}),namedTool("checklist","Route checklist","list",{points}),namedTool("counter","Practice attempts","attempts",{unit:"tries"})],["Independent segment. Mark in order using the stated timing method.",g.timing,stops])
 }
 }else if(site==="arcade-scores"){
 add("score","Scoring",game+" scoring",[g.direction,g.scoreUnit,g.guide.tagline,g.guide.overview])
 add("table","Scoring table","Point values",[g.guide.scoring,g.guide.points])
 add("modes","Modes","Modes and difficulty",[g.modes,e.rules,e.difficulty,e.lives,e.continues])
 add("strategy","Strategy","Play and pitfalls",[g.guide.play,g.guide.traps])
 add("benchmark","Benchmark","Documented benchmark",g.benchmark)
 for(const c of g.challenges)add("challenge-"+c.id,"Challenges",c.title,[c.difficulty,c.criteria],{kind:"checklist",entries:[{id:"complete",label:"Completed manually"}]})
 const counters=[namedTool("counter","Score","score",{max:1000000}),namedTool("counter","Lives","lives",{unit:"lives"}),namedTool("counter","Continues","continues",{unit:"credits"})]
 for(const x of counters)delete x.target
 panel("arcade","Arcade session",[...counters,newInstrument("stopwatch"),newInstrument("countdown"),newInstrument("score","players")],"Manual counters start at zero. Multiplayer uses higher points. Check mode rules.")
 }else if(site==="trackrecords"){
 add("race","Strategy","Race strategy and timing",[g.guide,g.timing,g.modes])
 for(const t of data.tracks)for(const p of t.presentations.filter(x=>x.gameId===g.id)){
 add("circuit-"+t.id,"Circuits",p.name,[t.canonicalName,p.layouts,p.direction,p.sectors,p.corners,t.country,t.location,t.meters,t.surface],null,p.source)
 if(t.map?.line?.length){
 const line=t.map.line
 const markers=Array.from({length:Math.min(12,line.length)},(_,j)=>{const [x,y]=line[Math.floor(j*line.length/12)];return {id:"m-"+j,label:"Sample "+(j+1),x,y}})
 add("map-"+t.id,"Schematics",p.name+" · markers","Geographic sample points only. Layout can differ in game. © Tomislav Bacinger, MIT.",{kind:"map",region:shortLabel(p.name,64),markers},t.map.source)
 }
 }
 for(const c of data.cars.filter(x=>x.gameId===g.id))add("car-"+c.id,"Vehicles",c.name,[c.name,c.class,c.model,c.year,c.manufacturer,c.gameStats,c.realSpecs,c.setup],null,c.source)
 for(const b of data.referenceBests.filter(x=>x.gameId===g.id))add("time-"+b.id,"Benchmarks",b.label,[b.kind,b.trackId,b.layout,b.carName,b.time],null,b.source)
 panel("engineer","Race Engineer",[newInstrument("lap"),newInstrument("sector"),namedTool("counter","Lap count","laps",{unit:"laps"}),namedTool("calculator","Fuel × laps","fuel",{unit:"litres"}),namedTool("notes","Setup notes")],"Illustrative sectors. Record tyre, balance and gearing changes in your own notes.")
 }else if(site==="deckbench"){
 add("rules","Construction","Construction rules",[g.format.summary,g.rules,g.coverage])
 for(const x of g.refs)add("entry-"+x.id,x.kind,x.name,[x.name,x.stats,x.materials,x.spoiler?"Spoiler":""],x.kind==="Card"||x.materials?{kind:"checklist",entries:(x.materials||[{name:x.name,count:1}]).map((v,i)=>({id:"item-"+i,label:shortLabel(v.name+" × "+v.count,80)}))}:undefined,describe([x.source,x.extraSource]))
 if(g.workshops.includes("rpg"))panel("battle","RPG battle",["health","resource","turn","status","checklist"].map(k=>newInstrument(k)))
 if(g.workshops.includes("card"))panel("duel","Card table",["health","resource","turn","dice"].map(k=>newInstrument(k)))
 }else throw Error("Unsupported snapshot")
 out.push({id:ed,title:game,platform,franchise:g.franchise||"",records})
 }
 }
 return out
}

export function partition(site,editionList,version,sourceRevision,exportedAt=new Date().toISOString(),geometry=""){
 if(!/^\d{1,9}\.\d{1,9}\.\d{1,9}$/.test(version))throw Error("Use a numeric version like 1.0.0")
 const selected=editionList.filter(x=>x.records.length)
 if(!selected.length)throw Error("Select at least one reference or template")
 const prefix="pack-"+site+"-"+hashKey(selected.map(e=>e.id).sort().join("|"))
 const result=[]
 let rows=[],games=new Set(),size=0,map=false
 function finish(){
 if(!rows.length)return
 const num=result.length+1
 if(map){
 if(!geometry)throw Error("Missing circuit licence")
 chunks(printable(geometry)).forEach((body,i)=>rows.push({id:"geometry-"+i,category:"Rights",title:"Circuit geometry licence "+(i+1),body}))
 }
 const pack=declareTools({schemaVersion:1,type:"data",id:prefix+"-"+num,name:shortLabel(site+" · "+[...games][0],51)+" · "+num,version,release:{provider:site,sourceRevision,exportedAt,minimumContract:"CL-OPEN-01"},license:"Possibly So · public reference selection. See cited sources. No game assets. Review rights before redistribution.",games:[...games],records:rows})
 const raw=serializePack(pack)
 if(new TextEncoder().encode(raw).length>MAX_BYTES)throw Error("Pack too large")
 result.push({pack,raw});rows=[];games=new Set();size=0;map=false
 }
 for(const e of selected)for(const group of e.records){
 const extra=new TextEncoder().encode(JSON.stringify(group.rows)).length
 if(extra>MAX_BYTES-65536||group.rows.length>4990)throw Error("Split oversized source entry "+group.title)
 if(size+extra>MAX_BYTES-65536||rows.length+group.rows.length>4990||!games.has(e.title)&&games.size>=100)finish()
 size+=extra;games.add(e.title);rows.push(...group.rows);map||=group.category==="Schematics"
 }
 finish()
 return result
}
