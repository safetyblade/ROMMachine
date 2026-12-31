import {instrumentNames,newInstrument} from "../cartlink.mjs";
import {templates,templateRecord,declareTools,releasePack} from "./model.mjs";
import {unsignedRelease,inspectRelease,MAX_RELEASE_BYTES} from "../publishing/release.mjs";
import {newPack,newRecord,newInteractive,nextId,cardKinds,validatePack,serializePack,parsePack,importCsv,filterRecords,duplicateRecord,calculate,MAX_BYTES,slug} from "./model.mjs";

const $=id=>document.getElementById(id);
const storageKey="cartlink.creator.draft.v1";
let pack=newPack(),selected=0,page=0,previewState={},previewRecord=null,storageWarning=false;
const pageSize=25;
try{
  const raw=localStorage.getItem(storageKey);
  if(raw&&new TextEncoder().encode(raw).length<=MAX_BYTES){
    const draft=JSON.parse(raw);
    // A draft may contain invalid text or numbers. Recover it for editing, not installation.
    if(draft?.schemaVersion===1&&draft.type==="data"&&Array.isArray(draft.records)&&draft.records.length<=5000&&Array.isArray(draft.games)&&draft.records.every(r=>r&&typeof r==="object"&&!Array.isArray(r)&&typeof r.id==="string"&&(!r.attributes||Array.isArray(r.attributes))))pack=draft;
  }
}catch{storageWarning=true}
function element(tag,text,cls){const e=document.createElement(tag);if(text!==undefined)e.textContent=text;if(cls)e.className=cls;return e}
function button(text,click){const b=element("button",text,"secondary");b.type="button";b.onclick=click;return b}
function notice(text){$("notice").textContent=text}
function persist(){
  try{const raw=JSON.stringify(pack);if(new TextEncoder().encode(raw).length>MAX_BYTES)throw Error("Draft exceeds local size limit");localStorage.setItem(storageKey,raw);$("draft-state").textContent="Saved locally"}
  catch{$("draft-state").textContent="Draft not saved · export to preserve work";storageWarning=true}
}
function field(label,value,onChange,{type="text",max,options,step,min,maxNumber}={}){
  const wrap=element("label",label);let input;
  if(options){input=element("select");for(const opt of options){const o=element("option",typeof opt==="string"?opt:opt.label);o.value=typeof opt==="string"?opt:opt.value;input.append(o)}}
  else {input=element(type==="textarea"?"textarea":"input");if(type!=="textarea")input.type=type;if(max)input.maxLength=max;if(step!==undefined)input.step=step;if(min!==undefined)input.min=min;if(maxNumber!==undefined)input.max=maxNumber}
  input.value=value??"";
  input.addEventListener(options?"change":"input",()=>onChange(type==="number"?(input.value===""?null:Number(input.value)):input.value));
  wrap.append(input);return wrap;
}
function changed({list=false,reset=true}={}){
  if(reset)previewState={};
  declareTools(pack);persist();if(list)renderLibrary();renderPreview();renderValidation();
}
function renderManifest(){
  const root=$("manifest-fields");root.replaceChildren();
  for(const [key,label,max] of [["name","Plugin name",64],["id","Plugin ID (pack-…)",53],["version","Version",32],["license","Source / rights declaration",160]]){
    root.append(field(label,pack[key],v=>{pack[key]=v;changed({reset:false})},{max}));
  }
  if(pack.release)root.append(field("Source revision",pack.release.sourceRevision,v=>{pack.release.sourceRevision=v;changed({reset:false})},{max:80}))
  root.append(field("Description",pack.description||"",v=>{if(v)pack.description=v;else delete pack.description;changed()},{max:240}))
  root.append(field("Supported game titles (one per line)",pack.games.join("\n"),v=>{pack.games=v.split(/\r?\n/).map(s=>s.trim()).filter(Boolean);changed({reset:false})},{type:"textarea"}));
}
function renderLibrary(){
  const filter=$("filter"),old=filter.value;filter.replaceChildren();for(const c of ["",...new Set(pack.records.map(r=>r.category).filter(Boolean))].sort((a,b)=>a.localeCompare(b))){const o=element("option",c||"All categories");o.value=c;filter.append(o)}filter.value=[...filter.options].some(o=>o.value===old)?old:"";
  const found=filterRecords(pack.records,$("search").value,filter.value);const pages=Math.max(1,Math.ceil(found.length/pageSize));page=Math.min(page,pages-1);
  $("record-count").textContent=found.length+" of "+pack.records.length+" records · page "+(page+1)+"/"+pages;
  $("prev").disabled=page===0;$("next").disabled=page>=pages-1;
  const root=$("records");root.replaceChildren();for(const r of found.slice(page*pageSize,(page+1)*pageSize)){
    const i=pack.records.indexOf(r),b=element("button",r.title||"Untitled","record"+(i===selected?" active":""));b.type="button";b.setAttribute("aria-pressed",String(i===selected));b.append(element("small",(r.category||"Uncategorised")+" · "+(r.interactive?.kind||"reference")));b.onclick=()=>{selected=i;previewState={};renderLibrary();renderEditor();renderPreview()};root.append(b);
  }
  if(!found.length)root.append(element("p","No matching records.","muted"));
}
function numeric(label,object,key,opts={}){
  return field(label,object[key],v=>{object[key]=v;changed()},{type:"number",step:"any",...opts});
}
function textField(label,object,key,max,opts={}){
  return field(label,object[key],v=>{object[key]=v;changed({list:key==="title"||key==="category"})},{max,...opts});
}
function rowEditor(root,label,rows,limit,create,draw){
  root.append(element("h3",label));
  for(const [i,row] of rows.entries()){
    const card=element("div",undefined,"item-row");card.append(element("small",label+" "+(i+1),"muted"));
    const fields=element("div",undefined,"field-row");draw(fields,row);card.append(fields);
    const actions=element("div",undefined,"actions");
    const up=button("↑",()=>{[rows[i-1],rows[i]]=[rows[i],rows[i-1]];changed();renderEditor()});up.disabled=i===0;up.setAttribute("aria-label","Move "+label+" "+(i+1)+" up");
    const down=button("↓",()=>{[rows[i+1],rows[i]]=[rows[i],rows[i+1]];changed();renderEditor()});down.disabled=i===rows.length-1;down.setAttribute("aria-label","Move "+label+" "+(i+1)+" down");
    actions.append(up,down,button("Remove",()=>{rows.splice(i,1);changed();renderEditor()}));card.append(actions);root.append(card);
  }
  const add=button("Add "+label.toLowerCase(),()=>{rows.push(create());changed();renderEditor()});add.disabled=rows.length>=limit;root.append(add);
}
function instrumentEditor(root,c){
 const names={min:"Minimum",max:"Maximum",step:"Increase",down:"Decrease",target:"Goal",initial:"Starting value",turns:"Duration in turns",count:"Dice count",sides:"Sides",modifier:"Modifier",revision:"Configuration revision"}
 const change=()=>{changed();renderEditor()}
 const add=element("select");add.id="instrument-type";add.setAttribute("aria-label","Instrument type")
 for(const k of instrumentNames)add.append(new Option(k,k))
 const append=button("Add instrument",()=>{
 const type=add.value
 c.tools.push(newInstrument(type,nextId(c.tools,type)));change()
 })
 append.disabled=c.tools.length>=8
 root.append(element("p","Up to eight instruments. Each stores its state for the assigned cartridge and profile. Changing operating settings starts fresh state.","muted"),add,append)
 c.tools.forEach((x,i)=>{
 const box=element("details",undefined,"item-row instrument");box.open=i===0
 box.append(element("summary",(i+1)+"  ·  "+x.label+"  /  "+x.type))
 const actions=element("div",undefined,"actions")
 if(i>0)actions.append(button("Make primary",()=>{c.tools.splice(i,1);c.tools.unshift(x);change()}))
 const hints=element("details")
 hints.append(element("summary","Mini presentation · optional"))
 hints.append(field("Short label",x.shortLabel||"",v=>{if(v.trim())x.shortLabel=v;else delete x.shortLabel;changed()},{max:18}))
 for(const [key,name,options] of [["icon","Icon",["time","health","score","goal"]],["group","Group",["A","B","C"]],["compact","Mini controls",["actions","read"]],["presentation","Preferred view (primary)",["micro","mini","expanded"]]]){
   hints.append(field(name,x[key]||"Automatic",v=>{if(v==="Automatic")delete x[key];else x[key]=v;changed()},{options:["Automatic",...options]}))
 }
 box.append(hints)
 for(const [name,delta] of [["Earlier",-1],["Later",1],["Remove",0]]){
 const b=button(name,()=>{c.tools.splice(i,1);if(delta)c.tools.splice(i+delta,0,x);change()})
 b.disabled=i+delta<0||i+delta>=c.tools.length;actions.append(b)
 }
 box.append(actions,textField("Display name",x,"label",40),textField("Instrument ID",x,"id",64))
 const controls=element("div",undefined,"field-row")
 for(const [k,label] of Object.entries(names))if(k in x||k==="revision"){
 if(k==="revision")x.revision??=1
 controls.append(numeric(label,x,k))
 }
 box.append(controls)
 if("initial"in x){
 for(const key of ["target","down","unit"]){
 if(key in x)box.append(button("Clear "+key,()=>{delete x[key];change()}))
 else box.append(button("Set "+key,()=>{x[key]=key==="unit"?"points":key==="target"?x.max:x.step;change()}))
 }
 }
 for(const k of ["players","points","presets"])if(k in x)box.append(field(({players:"Players",points:"Ordered entries",presets:"Seconds"})[k]+" · one per line",x[k].join("\n"),v=>{x[k]=v.split(/\r?\n/).map(t=>t.trim()).filter(Boolean).map(t=>k==="presets"?Number(t):t);changed()},{type:"textarea"}))
 if("unit"in x||x.type==="calculator")box.append(field("Unit",x.unit||"",v=>{if(v)x.unit=v;else delete x.unit;changed()},{max:16}))
 if(x.type==="notes")box.append(field("Starting text (optional)",x.starter,v=>{if(v)x.starter=v;else delete x.starter;changed()},{max:240}))
 if("targetName"in x)box.append(textField("Target name",x,"targetName",32))
 if(x.type==="calculator")box.append(field("Operation",x.operation,v=>{x.operation=v;changed()},{options:["add","subtract","multiply","divide","percent"]}))
 box.append(field("Reset",x.reset||"initial",v=>{x.reset=v;changed()},{options:["initial","confirm"]}),field("Initially",x.collapsed?"collapsed":"expanded",v=>{x.collapsed=v==="collapsed";changed()},{options:["expanded","collapsed"]}))
 root.append(box)
 })
}
// All preview clocks use one temporary ticker, independent of installed instruments.
let previewTick
function previewClock(box,x,state){
 const readout=element("strong")
 const elapsed=()=>(state.elapsed||0)+(state.started==null?0:performance.now()-state.started)
 const refresh=()=>{
   const remaining=(state.duration??x.presets?.[0])*1000-elapsed()
   const seconds=x.presets?Math.max(0,remaining/1000):elapsed()/1000
   readout.textContent=seconds.toFixed(1)+" s"
   if(remaining<=0&&x.presets){state.started=null;state.elapsed=0;readout.updateClock=null;box.querySelectorAll("button")[x.presets.length].textContent="Restart"}
 }
 if(x.presets)for(const duration of x.presets)box.append(previewAction(duration+" s",()=>{state.elapsed=0;state.started=null;state.duration=duration}))
 box.append(readout,previewAction(state.started!=null?"Pause":"Start",()=>{
   if(state.started==null)state.started=performance.now()
   else {state.elapsed=elapsed();state.started=null}
 }),previewAction("Reset",()=>{state.elapsed=0;state.started=null;state.times=[]}))
 if(x.points||x.type==="lap"){
   const times=state.times??=[]
   if(!x.points||times.length<x.points.length)box.append(previewAction(x.points?.[times.length]||"Lap",()=>{
     if(times.length<100)times.push((elapsed()/1000).toFixed(1)+" s")
   }))
   if(times.length)box.append(element("p",times.join(" · ")))
 }
 readout.updateClock=refresh
 refresh()
 if(state.started!=null&&!previewTick)previewTick=setInterval(()=>{
   const clocks=Array.from(document.querySelectorAll("#card-preview strong")).filter(c=>c.updateClock&&c.getClientRects().length)
   if(!clocks.length){clearInterval(previewTick);previewTick=null}
   for(const c of clocks)c.updateClock()
 },100)
}
function previewPanel(root,c){
 previewState.instruments??=Object.create(null)
 const mode=$("mode").value, compact=["portrait","landscape","float","micro"].includes(mode)
 const columns=mode==="landscape"?3:mode==="float"?1:2
 const groups=new Map()
 for(const x of c.tools){const k=x.group||"A";if(!groups.has(k))groups.set(k,[]);groups.get(k).push(x)}
 const pages=[]
 for(const items of groups.values())for(let i=0;i<items.length;i+=columns)pages.push(items.slice(i,i+columns))
 const n=Math.min(previewState.page||0,Math.max(0,pages.length-1))
 const grid=element("div",undefined,compact?"mini-grid":"")
 root.append(grid)
 for(const x of compact?pages[n]||[]:c.tools){
 const box=element("section",undefined,"sample")
 const state=previewState.instruments[x.id]??={fold:x.collapsed}
 const label=({time:"◷ ",health:"♥ ",score:"★ ",goal:"✓ "})[x.icon]||""
 if(compact)box.append(element("strong",label+(x.shortLabel||x.label)))
 else box.append(previewAction((state.fold?"▸ ":"▾ ")+x.label,()=>state.fold=!state.fold))
 if(compact&&(mode==="micro"||state.fold||x.compact==="read")){
 const value="initial" in x?state[0]??x.initial:x.points?x.points[0]:x.presets?x.presets[0]+" s":x.type==="notes"?state.note??x.starter??"Notes":x.type==="turn"?"Turn "+((state.turn||0)+1):x.type==="dice"?x.count+"d"+x.sides:x.type==="status"?x.turns+" turns":x.type==="calculator"?"0":"0:00.00"
 box.append(element("p",value))
 }else if(!state.fold){
 if("initial"in x){
 for(const [i,label] of (x.players||[x.label]).entries()){
 const n=state[i]??x.initial
 box.append(element("strong",(compact&&!x.players?"":label+" · ")+n+" "+(x.unit||"")),previewAction("−"+(x.down??x.step),()=>state[i]=Math.max(x.min,n-(x.down??x.step))),previewAction("+"+x.step,()=>state[i]=Math.min(x.max,n+x.step)))
 }
 }else if(x.type==="turn"){
 const n=state.turn||0
 box.append(element("p","Turn "+(n+1)+" · "+x.players[n%x.players.length]),previewAction("Next turn",()=>state.turn=n+1))
 }else if(x.type==="checklist")x.points.forEach((p,i)=>box.append(previewAction((state[i]?"✓ ":"○ ")+p,()=>state[i]=!state[i])))
 else if(x.type==="status"){
   const turns=state.turns??x.turns
   box.append(element("p",x.targetName+" · "+turns+" turns"),previewAction("Next turn",()=>state.turns=Math.max(0,turns-1)))
 }
 else if(x.type==="notes")box.append(field("Preview note",state.note??x.starter,v=>state.note=v,{type:"textarea",max:600}))
 else if(x.type==="dice"){
   box.append(element("p",state.roll??(x.count+"d"+x.sides+" + "+x.modifier)),previewAction("Roll",()=>{
     state.roll=x.modifier
     for(let i=0;i<Math.min(20,x.count);i++)state.roll+=1+Math.floor(Math.random()*x.sides)
   }))
 }else if(x.type==="calculator"){
   const answer=element("p")
   const compute=()=>answer.textContent=(calculate(x.operation,state.a??0,state.b??0)??"Check numbers")+" "+(x.unit||"")
   for(const k of ["a","b"])box.append(field(k==="a"?"Left":x.operation+" by",state[k],v=>{state[k]=v;compute()},{type:"number"}))
   box.append(answer);compute()
 }else previewClock(box,x,state)

 }
 grid.append(box)
 }
 if(compact&&pages.length>1){
 const nav=element("div",undefined,"mini-nav")
 nav.append(previewAction("‹",()=>previewState.page=(n+pages.length-1)%pages.length),element("span",(n+1)+" / "+pages.length),previewAction("›",()=>previewState.page=(n+1)%pages.length))
 root.append(nav)
 }
}

function renderEditor(){
  const root=$("record-editor"),r=pack.records[selected];root.replaceChildren();$("duplicate").disabled=$("delete").disabled=!r;
  if(!r){root.append(element("p","Add a record or load an example pack.","muted"));return}
  root.append(textField("Record ID",r,"id",100),textField("Category",r,"category",32),textField("Title",r,"title",80),textField("Reference body (plain text)",r,"body",400,{type:"textarea"}));
  for(const [k,label] of [["gameId","Game ID"],["editionId","Platform / edition ID"]])root.append(field(label,r[k]||"",v=>{if(v)r[k]=v;else delete r[k];changed()},{max:100}))
  root.append(field("Card type",r.interactive?.kind||"reference",v=>{
    if(r.interactive&&!confirm("Replace this card's structured fields?")){renderEditor();return}
    let id=slug(r.id);const used=new Set(pack.records.filter(x=>x!==r).map(x=>x.interactive?.id));let n=2,seed=id;while(used.has(id))id=seed.slice(0,56)+"-"+n++;
    if(v==="reference")delete r.interactive;else r.interactive=newInteractive(v,id);changed({list:true});renderEditor();
  },{options:[...cardKinds,"panel"].map(k=>({value:k,label:k[0].toUpperCase()+k.slice(1)}))}));
  if(!Array.isArray(r.attributes))r.attributes=[];
  rowEditor(root,"Attribute",r.attributes,8,()=>({k:"Label",v:"Value"}),(f,a)=>f.append(textField("Label",a,"k",36),textField("Value",a,"v",96)));
  const c=r.interactive;if(!c)return;
  root.append(element("h3","Interactive card"),textField("Stable card ID",c,"id",64));
  switch(c.kind){
    case "panel":instrumentEditor(root,c);break;
    case "combo":
      if(!Array.isArray(c.steps))c.steps=[];
      rowEditor(root,"Step",c.steps,24,()=>({input:"A",note:""}),(f,a)=>f.append(textField("Input",a,"input",32),textField("Note (optional)",a,"note",64)));break;
    case "checklist":
      if(!Array.isArray(c.entries))c.entries=[];
      rowEditor(root,"Objective",c.entries,16,()=>({id:nextId(c.entries,"task"),label:"New objective"}),(f,a)=>f.append(textField("ID",a,"id",64),textField("Objective",a,"label",80)));break;
    case "map":
      if(!Array.isArray(c.markers))c.markers=[];
      root.append(textField("Region",c,"region",64),element("p","Coordinates run from 0 to 1, top-left origin.","muted"));
      rowEditor(root,"Marker",c.markers,16,()=>({id:nextId(c.markers,"point"),label:"Destination",x:.5,y:.5}),(f,a)=>f.append(textField("ID",a,"id",64),textField("Label",a,"label",64),numeric("X",a,"x",{min:0,maxNumber:1}),numeric("Y",a,"y",{min:0,maxNumber:1})));break;
    case "progress":
      root.append(textField("Progress label",c,"label",64),numeric("Target",c,"target",{step:1,min:1,maxNumber:1e6}),numeric("Starting count",c,"initial",{step:1,min:0,maxNumber:c.target}));break;
    case "calculator":
      root.append(field("Operation",c.operation,v=>{c.operation=v;changed()},{options:["add","subtract","multiply","divide","percent"]}),textField("Left label",c,"left",32),textField("Right label",c,"right",32),textField("Unit (optional)",c,"unit",16),numeric("Initial left",c,"initialLeft"),numeric("Initial right",c,"initialRight"));break;
    case "comparison":
      if(!Array.isArray(c.values))c.values=[];
      root.append(textField("Unit (optional)",c,"unit",16));
      rowEditor(root,"Option",c.values,8,()=>({label:"Option",value:0}),(f,a)=>f.append(textField("Label",a,"label",48),numeric("Value",a,"value")));break;
  }
}
function bar(fraction){const box=element("div",undefined,"bar"),fill=element("span");fill.style.width=Math.max(0,Math.min(100,Number(fraction)*100||0))+"%";box.append(fill);return box}
function previewAction(text,fn){return button(text,()=>{fn();renderPreview()})}
function renderPreview(){
  clearInterval(previewTick);previewTick=null;
  const root=$("card-preview"),r=pack.records[selected];root.replaceChildren();if(!r){root.append(element("p","Select a record to preview."));return}
  if(previewRecord!==r){previewRecord=r;previewState={}}
  if(r.interactive?.kind==="panel"&&["portrait","landscape","float","micro"].includes($("mode").value)){previewPanel(root,r.interactive);return}
  root.append(element("h3",r.title||"Untitled"),element("small",r.category||"Reference","muted"),element("p",r.body||"Reference text"));
  for(const a of r.attributes||[])root.append(element("p",String(a.k??"")+": "+String(a.v??"")));
  const c=r.interactive;if(!c)return;
  const actions=element("div",undefined,"actions");
  switch(c.kind){
    case "panel":previewPanel(root,c);break;
    case "combo":{
      const steps=c.steps||[],i=Math.min(previewState.step||0,steps.length);root.append(element("p","Practice steps · "+i+"/"+steps.length),element("h3",i===steps.length?"Sequence complete":steps[i]?.input),element("p",steps[i]?.note||"Manual practice guide","muted"));
      const prev=previewAction("Previous",()=>previewState.step=Math.max(0,i-1));prev.disabled=i===0;const next=previewAction("Next",()=>previewState.step=Math.min(steps.length,i+1));next.disabled=i===steps.length;actions.append(prev,next,previewAction("Reset",()=>previewState.step=0));break;
    }
    case "checklist":{
      const entries=c.entries||[],done=previewState.done||(previewState.done=new Set());root.append(element("p",entries.filter(e=>done.has(e.id)).length+"/"+entries.length+" complete"),bar(entries.length?entries.filter(e=>done.has(e.id)).length/entries.length:0));
      for(const e of entries){const label=element("label",undefined,"check"),input=element("input");input.type="checkbox";input.checked=done.has(e.id);input.onchange=()=>{if(input.checked)done.add(e.id);else done.delete(e.id);renderPreview()};label.append(input,document.createTextNode(e.label||"Objective"));root.append(label)}
      actions.append(previewAction("Reset checklist",()=>previewState.done=new Set()));break;
    }
    case "map":{
      const markers=c.markers||[],i=Math.min(previewState.marker||0,Math.max(0,markers.length-1));root.append(element("p",c.region||"Region"));const svg=document.createElementNS("http://www.w3.org/2000/svg","svg");svg.setAttribute("viewBox","0 0 200 100");svg.setAttribute("class","map");svg.setAttribute("role","img");svg.setAttribute("aria-label","Schematic marker preview");
      for(const [j,m] of markers.entries()){const dot=document.createElementNS(svg.namespaceURI,"circle");dot.setAttribute("cx",String(8+184*Math.max(0,Math.min(1,Number(m.x)||0))));dot.setAttribute("cy",String(8+84*Math.max(0,Math.min(1,Number(m.y)||0))));dot.setAttribute("r",i===j?"6":"3");dot.setAttribute("fill",i===j?"#f4cf7a":"#a5d5f6");svg.append(dot)}
      root.append(svg,element("p","Destination: "+(markers[i]?.label||"None")),element("small","Schematic only · no live location","muted"));
      if(markers.length){actions.append(previewAction("Previous",()=>previewState.marker=(i+markers.length-1)%markers.length),previewAction("Next destination",()=>previewState.marker=(i+1)%markers.length))}break;
    }
    case "progress":{
      const target=Math.max(1,Number(c.target)||1),initial=Math.max(0,Math.min(target,Number(c.initial)||0)),count=previewState.count??initial;root.append(element("p",(c.label||"Progress")+": "+count+"/"+target),bar(count/target));
      actions.append(previewAction("−1",()=>previewState.count=Math.max(0,count-1)),previewAction("+1",()=>previewState.count=Math.min(target,count+1)),previewAction("Reset",()=>previewState.count=initial));break;
    }
    case "calculator":{
      const result=element("p",undefined,"valid");const update=()=>{const a=("a" in previewState?previewState.a:c.initialLeft),b=("b" in previewState?previewState.b:c.initialRight),v=calculate(c.operation,a,b);result.textContent=v===null?"Enter valid numbers":Number(v.toFixed(4))+" "+(c.unit||"")};
      root.append(element("p",c.operation==="percent"?"Right percent of left":c.operation||"Operation"),field(c.left||"Left",("a" in previewState?previewState.a:c.initialLeft),v=>{previewState.a=v;update()},{type:"number",step:"any"}),field(c.right||"Right",("b" in previewState?previewState.b:c.initialRight),v=>{previewState.b=v;update()},{type:"number",step:"any"}),result);update();actions.append(previewAction("Reset",()=>{delete previewState.a;delete previewState.b}));break;
    }
    case "comparison":{
      const rows=c.values||[],sorted=previewState.rank?[...rows].sort((a,b)=>b.value-a.value):rows,max=Math.max(1,...rows.map(v=>Math.abs(v.value)||0));
      for(const v of sorted)root.append(element("p",v.label+": "+v.value+" "+(c.unit||"")),bar(Math.abs(v.value)/max));
      actions.append(previewAction(previewState.rank?"Original order":"Sort highest first",()=>previewState.rank=!previewState.rank));break;
    }
  }
  root.append(actions);
}
function renderValidation(){
  const errors=validatePack(releasePack(pack)),summary=$("validation-summary"),root=$("errors");summary.className=errors.length?"invalid":"valid";summary.textContent=errors.length?errors.length+" issue(s) — export blocked.":"Valid data pack · ready to export.";
  root.replaceChildren();for(const e of errors.slice(0,100))root.append(element("li",e.where+": "+e.message));if(errors.length>100)root.append(element("li","Additional issues: "+(errors.length-100)));
  $("export").disabled=errors.length>0;
  if(pack.instruments?.length)summary.textContent+=" Requested tools · "+pack.instruments.join(", ");
}
function renderAll(){renderManifest();renderLibrary();renderEditor();renderPreview();renderValidation()}
function replacePack(next){pack=next;selected=0;page=0;previewState={};$("search").value="";$("filter").value="";persist();renderAll()}
function download(filename,content,mime){const url=URL.createObjectURL(new Blob([content],{type:mime}));const a=element("a");a.href=url;a.download=filename;document.body.append(a);a.click();a.remove();setTimeout(()=>URL.revokeObjectURL(url),1000)}
async function readFile(input,fn){const file=input.files?.[0];if(!file)return;try{if(file.size>MAX_BYTES)throw Error("File exceeds 2 MiB.");await fn(await file.text());}catch(e){notice(e.message)}finally{input.value=""}}
$("new-pack").onclick=()=>{if(confirm("Replace your current draft? Export it first if needed.")){replacePack(newPack());notice("New local draft created.")}};
$("load-example").onclick=async()=>{if(!confirm("Replace the draft with original example cards?"))return;try{const r=await fetch("../example-interactive-pack.json");if(!r.ok)throw Error("Example file unavailable.");replacePack(parsePack(await r.text()));notice("Six original example cards loaded.")}catch(e){notice(e.message)}};
$("export").onclick=()=>{try{download(pack.id+".json",serializePack(releasePack(pack)),"application/json");notice("Exported "+pack.records.length+" records. Import the JSON into CARTLINK.")}catch(e){notice(e.message);renderValidation()}};
$("import-json").onchange=e=>readFile(e.target,raw=>{const next=parsePack(raw);if(confirm("Replace the draft with "+next.name+"?")){replacePack(next);notice("JSON pack imported.")}});
$("import-csv").onchange=e=>readFile(e.target,raw=>{const added=importCsv(raw,pack.records),next={...pack,records:[...pack.records,...added]};if(new TextEncoder().encode(JSON.stringify(next)).length>MAX_BYTES)throw Error("Combined pack exceeds 2 MiB.");selected=pack.records.length;pack=next;page=Math.floor(selected/pageSize);previewState={};$("search").value="";$("filter").value="";persist();renderAll();notice("Imported "+added.length+" CSV records.")});
$("csv-template").onclick=()=>download("cartlink-records.csv",'id,category,title,body\r\nexample,Reference,Example record,"Original reference information"\r\n',"text/csv");
$("search").oninput=$("filter").onchange=()=>{page=0;renderLibrary()};$("prev").onclick=()=>{page--;renderLibrary()};$("next").onclick=()=>{page++;renderLibrary()};
$("add-record").onclick=()=>{if(pack.records.length>=5000){notice("Maximum 5,000 records.");return}const r=newRecord(nextId(pack.records,"record"));pack.records.push(r);selected=pack.records.length-1;page=Math.floor(selected/pageSize);$("search").value="";$("filter").value="";changed({list:true});renderEditor()};
$("duplicate").onclick=()=>{if(!pack.records[selected]||pack.records.length>=5000)return;pack.records.push(duplicateRecord(pack.records[selected],pack.records));selected=pack.records.length-1;page=Math.floor(selected/pageSize);$("search").value="";$("filter").value="";changed({list:true});renderEditor()};
$("delete").onclick=()=>{if(pack.records[selected]&&confirm("Delete this record?")){pack.records.splice(selected,1);selected=Math.max(0,Math.min(selected,pack.records.length-1));changed({list:true});renderEditor()}};
$("mode").onchange=()=>{$("preview-stage").className="stage "+$("mode").value;previewState.page=0;renderPreview()};
$("validate").onclick=()=>{renderValidation();notice($("validation-summary").textContent)};
for(const name of Object.keys(templates))$("template").append(new Option(name,name))
$("apply-template").onclick=()=>{
 if(pack.records.length>=5000)return notice("Pack full")
 pack.records.push(templateRecord($("template").value,pack.records))
 selected=pack.records.length-1;page=Math.floor(selected/pageSize);$("search").value="";$("filter").value=""
 changed({list:true});renderEditor();$("record-editor").scrollIntoView({block:"start"})
}
renderAll();if(storageWarning)notice("Local storage may be unavailable. Export a copy to retain your work.");

// Publisher data is intentionally not included in plugin drafts or persisted.
const publisher={id:"",name:"",source:"",rightsConfirmed:false,notes:""};
for(const [key,label,max] of [["id","Publisher ID",48],["name","Publisher display name",80],["source","Content source / provenance",200],["notes","Release notes",400]]){
 $("publisher-fields").append(field(label,publisher[key],v=>{publisher[key]=v},{max}));
}
$("rights-confirmed").onchange=e=>{publisher.rightsConfirmed=e.target.checked};
async function digestPayload(raw){
 if(!globalThis.crypto?.subtle)throw Error("Secure browser cryptography unavailable. Use the publishing CLI.");
 const hash=await globalThis.crypto.subtle.digest("SHA-256",new TextEncoder().encode(raw));
 return Array.from(new Uint8Array(hash),b=>b.toString(16).padStart(2,"0")).join("");
}
const releaseStatus=message=>{$("publishing-status").textContent=message};
$("prepare-release").onclick=async()=>{
 const button=$("prepare-release");button.disabled=true;
 try{
  const raw=serializePack(releasePack(pack));
  const declaration={...publisher};
  const r=unsignedRelease(raw,declaration,await digestPayload(raw));
  download(r.plugin.id+"-"+r.plugin.version+".release.json",JSON.stringify(r,null,2),"application/json");
  releaseStatus("Unsigned release candidate exported. Sign with the publisher key and submit for independent review.");
 }catch(e){releaseStatus(e.message)}finally{button.disabled=false}
};
$("inspect-release").onchange=async e=>{
 const input=e.target,file=input.files?.[0];if(!file)return;
 try{
  if(file.size>MAX_RELEASE_BYTES)throw Error("Release exceeds 16 MiB.");
  const release=inspectRelease(JSON.parse(await file.text()));
  if(await digestPayload(release.payload.content)!==release.payload.sha256)throw Error("SHA-256 mismatch.");
  releaseStatus(release.plugin.name+" v"+release.plugin.version+": contract and digest valid. "+(release.signature?"Signature present, not authenticated in Creator.":"Unsigned; publisher not authenticated.")+" Device acceptance not established.");
 }catch(err){releaseStatus(err.message)}finally{input.value=""}
};
