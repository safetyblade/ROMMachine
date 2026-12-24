import {test} from "node:test";
import assert from "node:assert/strict";
import {readFileSync} from "node:fs";
import {newPack,newRecord,newInteractive,cardKinds,validatePack,serializePack,parsePack,parseCsv,importCsv,filterRecords,duplicateRecord,calculate,MAX_BYTES} from "./model.mjs";
const sample=()=>JSON.parse(readFileSync(new URL("../example-interactive-pack.json",import.meta.url),"utf8"));
test("six supplied card examples round-trip through strict export",()=>{
 const p=sample();assert.deepEqual(validatePack(p),[]);assert.deepEqual(parsePack(serializePack(p)),p);
});
test("all seven form templates create installable records",()=>{
 const p=newPack();p.records=cardKinds.map((kind,i)=>{const r=newRecord("record-"+i);const c=newInteractive(kind,r.id);if(c)r.interactive=c;return r});
 assert.deepEqual(validatePack(p),[]);
});
test("empty, duplicate, unsafe, out-of-bounds and unsupported packs fail closed",()=>{
 const p=newPack();assert.throws(()=>serializePack(p));p.records=[newRecord("a"),newRecord("a")];assert.throws(()=>serializePack(p));
 const bad=sample();bad.records[2].interactive.markers[0].x=2;assert.throws(()=>serializePack(bad));
 const x=sample();x.records[0].title="\u202eunsafe";assert.throws(()=>serializePack(x));
 const y=sample();y.records[0].script="alert(1)";assert.throws(()=>serializePack(y));
 assert.throws(()=>parsePack(" ".repeat(MAX_BYTES+1)));
});
test("CSV handles quoted commas, escaped quotes, CRLF and BOM",()=>{
 const raw='\uFEFFtitle,body,category\r\n"Move, A","Use ""A""",Moves\r\n';
 assert.deepEqual(parseCsv(raw),[["title","body","category"],["Move, A",'Use "A"',"Moves"]]);
 const added=importCsv(raw);assert.equal(added[0].id,"move-a");assert.equal(added[0].body,'Use "A"');
});
test("CSV imports are atomic and duplicate IDs rejected or generated uniquely",()=>{
 const prior=[newRecord("move")];const added=importCsv("title,body\nMove,One\nMove,Two",prior);
 assert.deepEqual(added.map(x=>x.id),["move-2","move-3"]);assert.equal(prior.length,1);
 assert.throws(()=>importCsv("id,title,body\nmove,X,Y",prior));assert.throws(()=>importCsv("title,body\nBroken",prior));
 assert.throws(()=>parseCsv('title,body\n"Unclosed,text'));assert.throws(()=>parseCsv('title,body\n"Bad"x,text'));
});
test("duplication does not share state or card ID; search is category-aware",()=>{
 const p=sample(),r=p.records[0],copy=duplicateRecord(r,p.records);assert.notEqual(copy.id,r.id);assert.notEqual(copy.interactive.id,r.interactive.id);copy.interactive.steps[0].input="B";assert.notEqual(r.interactive.steps[0].input,"B");
 p.records.push(copy);assert.deepEqual(validatePack(p),[]);assert.equal(filterRecords(p.records,"practice","combo").length,2);
});
test("calculator is fixed operation, finite and zero-safe",()=>{
 assert.equal(calculate("multiply",8,2),16);assert.equal(calculate("percent",80,25),20);assert.equal(calculate("divide",1,0),null);assert.equal(calculate("eval",1,2),null);assert.equal(calculate("add",Infinity,1),null);
});
test("byte and record limits apply to exports",()=>{
 const p=newPack();p.records=Array.from({length:5001},(_,i)=>newRecord("r-"+i));assert.ok(validatePack(p).some(e=>e.where==="Records"));
 const large=newPack();large.records=Array.from({length:5000},(_,i)=>({...newRecord("r-"+i),body:"😀".repeat(200)}));assert.ok(validatePack(large).some(e=>e.where==="Pack size"));
});

test("driver dashboard accepts existing tools with optional Mini preferences",async()=>{
 const {templateRecord,declareTools}=await import("./model.mjs")
 const p=newPack()
 const r=templateRecord("Driver Dashboard")
 p.records=[r]
 declareTools(p)
 const previous=parsePack(serializePack(p))
 assert.deepEqual(previous.records[0].interactive.tools.map(x=>x.type),
   ["countdown","counter","counter","notes","checklist","calculator"])
 Object.assign(r.interactive.tools[0],{shortLabel:"Time",icon:"time",compact:"read",presentation:"micro",group:"A"})
 const after=parsePack(serializePack(p))
 assert.deepEqual(previous.instruments,after.instruments)
 assert.equal(after.records[0].interactive.tools[0].shortLabel,"Time")
 r.interactive.tools[0].icon="file:///x"
 assert.throws(()=>serializePack(p))
})
