const el=id=>document.getElementById(id)
const node=(tag,s)=>{const n=document.createElement(tag);n.textContent=s;return n}
function checkbox(text,checked,fn){
 const row=node("label",text),box=document.createElement("input");box.type="checkbox";box.checked=checked;box.onchange=()=>fn(box.checked);row.prepend(box);return row
}
const failExport=e=>{el("files").replaceChildren();el("issue").textContent=e.message}
el("site").textContent=product
async function loadEntries(){
 const response=await fetch(snapshot)
 if(!response.ok)throw Error("Public catalogue unavailable")
 const raw=await response.text(),data=JSON.parse(raw),catalogue=publicCatalogue(product,data)
 const revision=(data.revision||"catalogue-"+data.version)+"-"+hashKey(raw)
 const selected=new Set([catalogue[0].id]),excluded=new Set()
 const platforms=[...new Set(catalogue.map(e=>e.platform))].sort()
 el("platform").append(new Option("All platforms",""),...platforms.map(p=>new Option(p,p)))
 const matches=()=>catalogue.filter(e=>(!el("platform").value||el("platform").value===e.platform)&&(e.title+" "+e.franchise).toLowerCase().includes(el("find").value.toLowerCase()))
 const editions=()=>catalogue.filter(e=>selected.has(e.id))
 const current=()=>editions().flatMap(e=>e.records.map(r=>({...r,edition:e}))).filter(r=>(!el("category").value||r.category===el("category").value)&&r.title.toLowerCase().includes(el("term").value.toLowerCase()))
 function review(){
 el("issue").textContent="";el("files").replaceChildren();el("contents").replaceChildren();el("stats").textContent="Nothing selected"
 try{
 const items=editions().map(e=>({...e,records:e.records.filter(r=>!excluded.has(r.id))}))
 const parts=partition(product,items,el("version").value,revision,undefined,licence)
 const rows=parts.flatMap(x=>x.pack.records)
 const instruments=[...new Set(parts.flatMap(x=>x.pack.instruments||[]))]
 const games=new Set(rows.map(r=>r.gameId).filter(Boolean))
 const size=parts.reduce((n,x)=>n+new Blob([x.raw]).size,0)
 el("stats").textContent=games.size+" games · "+rows.length+" records · "+parts.length+" files · "+Math.ceil(size/1024)+" KiB · Data "+revision+" · Tools "+(instruments.join(", ")||"none")
 for(const {pack,raw} of parts){
 const title=pack.id+"-v"+pack.version+".json"
 const b=node("button","Download "+title+" · "+pack.records.length+" records")
 b.onclick=()=>{const a=document.createElement("a");a.href=URL.createObjectURL(new Blob([raw],{type:"application/json"}));a.download=title;a.click();setTimeout(()=>URL.revokeObjectURL(a.href),2000)}
 el("files").append(b)
 }
 el("contents").parentElement.ontoggle=()=>{if(el("contents").parentElement.open)el("contents").replaceChildren(...rows.map(r=>node("p",[r.editionId,r.title,r.body,r.interactive&&JSON.stringify(r.interactive)].filter(Boolean).join(" · "))))}
 if(el("contents").parentElement.open)el("contents").parentElement.ontoggle()
 }catch(e){failExport(e)}
 }
 function entries(){
 const a=current()
 el("entries").replaceChildren(...a.map(r=>checkbox(r.title+" · "+r.category+" · "+r.edition.platform,!excluded.has(r.id),yes=>{if(yes)excluded.delete(r.id);else excluded.add(r.id);review()})))
 }
 function refresh(){
 const kinds=[...new Set(editions().flatMap(e=>e.records.map(r=>r.category)))].sort()
 el("category").replaceChildren(new Option("All categories",""),...kinds.map(k=>new Option(k,k)))
 entries();review()
 }
 function draw(){
 el("list").replaceChildren(...matches().map(e=>checkbox(e.title+" · "+e.platform,selected.has(e.id),yes=>{if(yes)selected.add(e.id);else selected.delete(e.id);refresh()})))
 }
 el("all").onclick=()=>{matches().forEach(e=>selected.add(e.id));draw();refresh()}
 el("clear").onclick=()=>{selected.clear();excluded.clear();draw();refresh()}
 el("include").onclick=()=>{current().forEach(r=>excluded.delete(r.id));entries();review()}
 el("exclude").onclick=()=>{current().forEach(r=>excluded.add(r.id));entries();review()}
 el("find").oninput=el("platform").onchange=draw
 el("term").oninput=el("category").onchange=entries
 el("version").oninput=review
 draw();refresh()
}
loadEntries().catch(failExport)
