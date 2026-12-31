// Local browser QA of the exact two scripts packaged by CompanionCreator.
const {chromium}=require("playwright");
const assert=require("node:assert/strict");
const fs=require("node:fs");
const assets=__dirname+"/../../lemuroid-app/src/main/assets/";
const html=fs.readFileSync(assets+"cartlink-creator.html","utf8")+"<script>"+fs.readFileSync(assets+"cartlink-steps.js","utf8")+"</script>";
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROMIUM||"/usr/bin/chromium"});
 try{
 for(const [width,height] of [[360,635],[740,295]]){
  const p=await browser.newPage({viewport:{width,height},hasTouch:true});
  const errors=[];
  p.on("pageerror",e=>{errors.push(e);console.error(e)});
  p.setDefaultTimeout(2500);
  await p.setContent(html);
  const stage=i=>p.evaluate(i=>creatorStep(i,"#101521","#222c41","#f4f8ff","#83dfdf","#102131"),i);
  const tap=text=>p.getByRole("button",{name:text,exact:true}).tap();
  const set=(label,v)=>p.getByLabel(label,{exact:true}).fill(v);
  const capture=async name=>{if(process.env.SHOTS)await p.screenshot({path:process.env.SHOTS+"/"+width+name+".png"})};
  const fits=async()=>assert.ok(await p.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
  await p.evaluate(()=>{freshCompanion();setShelf([{title:"WWE SmackDown vs. Raw 2006",platform:"psp",key:"local-test"}])});
  await stage(0);
  await set("Search your Shelf","WWE");
  await tap("WWE SmackDown vs. Raw 2006 · PSP");
  await set("Companion name","Roxy's GM Office");
  await capture("games");await fits();await stage(1);
  await tap("± Counter");await set("Display name","Booking Week");await set("Starting value","1");
  await tap("Duplicate");await set("Display name","Five-Star Matches");await set("Starting value","0");
  await tap("✓ Checklist");
  const items=["Review contracts","Check fatigue","Develop rivalries","Book matches","Review show results"];
  for(const [i,text] of items.entries()){
    if(i)await tap("Add item");
    await set("Item "+(i+1),text);
  }
  await tap("✎ Notes");await set("Display name","Rivalries and Storylines");
  await tap("Move up Rivalries and Storylines");
  await capture("build");await fits();await stage(2);
  await set("Starting text (optional)","Opening night");
  await tap("Advanced Editor");await tap("Back to dashboard");
  await capture("edit");await fits();await stage(3);await capture("test");
  const raw=await p.evaluate(()=>serializePack(releasePack(pack)));
  const r=JSON.parse(raw).records[0], tools=r.interactive.tools;
  assert.equal(r.editionId,"psp");
  assert.deepEqual(tools.map(t=>t.initial),[1,0,undefined,undefined]);
  assert.equal(tools[2].starter,"Opening night");
  assert.deepEqual(tools[3].points,items);
  assert.equal(new Set(tools.map(t=>t.id)).size,4);
  assert.deepEqual(await p.evaluate(()=>targets().map(g=>g.key)),["local-test"]);
  await p.getByText("+1",{exact:true}).first().tap();
  await tap("○ Review contracts");
  await set("Preview note","Test only");
  assert.ok((await p.locator("#card-preview").innerText()).includes("Booking Week · 2"));
  assert.ok((await p.locator("#card-preview").innerText()).includes("✓ Review contracts"));
  for(const mode of ["portrait","landscape","float","micro","top","side","full"]){
    await p.selectOption("#mode",mode);await fits();
  }
  await stage(1);await stage(2);
  assert.deepEqual(await p.evaluate(()=>pack.records[0]),r);
  if(process.env.OUTPUT)fs.writeFileSync(process.env.OUTPUT,raw);
  await p.evaluate(()=>freshCompanion());await stage(0);
  await p.evaluate(()=>setShelf([]));
  await p.locator("#switch-editor").focus();await p.keyboard.press("ArrowDown");
  assert.equal(await p.evaluate(()=>document.activeElement.tagName),"INPUT");
  await tap("Universal · All games");await set("Companion name","Any game");await stage(1);
  await p.getByRole("button",{name:"± Counter",exact:true}).focus();await p.keyboard.press("ArrowRight");await p.keyboard.press("Enter");
  assert.equal(await p.evaluate(()=>instruments()[0].type),"checklist");
  await p.evaluate(()=>instruments()[0].points=["Try it"]);
  await p.evaluate(()=>{for(const t of instrumentNames){addTool(t);if(t==="checklist")instruments().at(-1).points=["Test"]}});
  await stage(3);
  assert.equal(await p.evaluate(()=>parsePack(serializePack(releasePack(pack))).instruments.length),15);
  assert.equal(errors.length,0);
  console.log(width,"passed");
  await p.close();
 }
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
