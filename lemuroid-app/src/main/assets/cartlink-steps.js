// The guided view edits the SDK draft in place. Only explicit Shelf picks can become assignments.
const studio = element("div"), workbench = document.querySelector(".workbench");
const live = document.querySelector(".preview"), advancedEditor = $("record-editor");
const picks = new Set(), automatic = new WeakSet();
let shelf = [], stage = 0, activeTool = 0, advanced = false, editing = false;
const uid = prefix => prefix+"-"+Array.from(crypto.getRandomValues(new Uint32Array(3)),n=>n.toString(36)).join("-");
const dashboard = () => pack.records[selected];
const instruments = () => dashboard()?.interactive?.tools || [];
const namesByType = {split:"Split timer",lap:"Lap timer",sector:"Sector timer",turn:"Turn tracker",status:"Status tracker",score:"Scoreboard"};
const toolName = type => namesByType[type] || type[0].toUpperCase()+type.slice(1);
const symbols = {counter:"±",notes:"✎",health:"♥",score:"★",checklist:"✓",dice:"⚄",resource:"◆",calculator:"=",turn:"↻",status:"◎"};
const group = () => element("div",undefined,"cluster");
studio.id="studio";
const editorHome = advancedEditor.parentNode;
// The structured SDK editor regenerates nested fields when adding map markers or checklist entries.
new MutationObserver(()=>{
  for(const label of advancedEditor.querySelectorAll("label")){
    label.classList.toggle("identity",/^(ID$|Record ID|Game ID|Platform \/ edition ID|Stable card ID|Card type)/.test(label.firstChild?.textContent||""));
  }
}).observe(advancedEditor,{childList:true,subtree:true});
const toggle = button("Advanced Editor",()=>{advanced=!advanced; paint(); window.scrollTo(0,0)});
toggle.id="switch-editor";
document.body.prepend(toggle,studio);
$("mode").value="full";
$("mode").onchange();

function freshCompanion(){
  picks.clear();
  replacePack({...newPack(),id:uid("pack"),name:"",games:[],license:"My own content for personal use"});
}
function shelfFromBase64(raw){
  setShelf(JSON.parse(new TextDecoder().decode(Uint8Array.from(atob(raw),c=>c.charCodeAt(0)))));
}
function setShelf(rows){
  shelf=rows;
  for(const row of rows)if(row.chosen)picks.add(row.key);
  refreshShelf();
}
function targets(){
  return shelf.filter(g=>picks.has(g.key)&&pack.games.includes(g.title));
}
function syncGame(r){
  if(!automatic.has(r))return;
  const games=targets();
  if(games.length===1 && pack.games.length===1){
    r.gameId=games[0].title;
    r.editionId=games[0].platform;
  }else{
    delete r.gameId;
    delete r.editionId;
  }
}
function refreshShelf(){
  const list=$("shelf-options");
  if(!list)return;
  list.replaceChildren();
  $("chosen-games").textContent=pack.games.join(" · ")||"Choose a cartridge or make this universal.";
  const choose=game=>{
    if(!game){picks.clear();pack.games=["All games"]}
    else if(picks.delete(game.key)){
      if(!targets().some(g=>g.title===game.title))pack.games=pack.games.filter(t=>t!==game.title);
    }else{
      picks.add(game.key);
      pack.games=[...new Set([...pack.games.filter(t=>t!=="All games"),game.title])];
    }
    pack.records.forEach(syncGame);
    changed({reset:false});
    refreshShelf();
    Array.from(list.children).find(b=>b.dataset.key===game?.key)?.focus();
  };
  const universal=button("Universal · All games",()=>choose(null));
  universal.setAttribute("aria-pressed",String(pack.games.length===1&&pack.games[0]==="All games"));
  list.append(universal);
  for(const title of pack.games){
    if(title!=="All games"&&!targets().some(g=>g.title===title)){
      list.append(button("Remove match · "+title,()=>{
        pack.games=pack.games.filter(t=>t!==title);
        pack.records.forEach(syncGame);
        changed({reset:false});refreshShelf();
      }));
    }
  }
  const query=$("find-game").value.trim().toLowerCase();
  const matches=shelf.filter(g=>(g.title+" "+g.platform).toLowerCase().includes(query));
  for(const g of matches.slice(0,100)){
    const b=button(g.title+" · "+g.platform.toUpperCase(),()=>choose(g));
    b.dataset.key=g.key;
    b.disabled=!pack.games.includes(g.title)&&pack.games.length>=100;
    b.setAttribute("aria-pressed",String(picks.has(g.key)));
    list.append(b);
  }
  if(matches.length>100)list.append(element("p","Showing 100 results. Narrow your search to find more."));
}
function chooseGame(){
  const name=field("Companion name",pack.name,v=>{
    for(const r of pack.records)if(automatic.has(r)&&r.title===pack.name)r.title=v;
    pack.name=v;
  },{max:64});
  name.lastChild.placeholder="My game dashboard";
  const find=field("Search your Shelf","",refreshShelf,{type:"search"});
  find.lastChild.id="find-game";
  const chosen=element("p"), list=element("div");
  chosen.id="chosen-games"; list.id="shelf-options";
  studio.append(name,find,chosen,list);
  refreshShelf();
}
function insertCard(r){
  if(pack.records.length>=5000)return;
  r.id=uid("card");
  if(r.interactive)r.interactive.id=uid("panel");
  automatic.add(r);
  syncGame(r);
  selected=pack.records.push(r)-1;
  activeTool=0;
}
function addTool(type,copy){
  if(!dashboard()?.interactive?.tools || instruments().length>=8){
    if(pack.records.length>=5000)return;
    insertCard({...newRecord(),title:pack.name||"My dashboard",category:"Dashboard",body:"Track your game here.",
      interactive:{kind:"panel",tools:[]}});
  }
  const tools=instruments(), base=copy?copy.label.slice(0,32)+" copy":toolName(type);
  let label=base, n=2;
  while(tools.some(x=>x.label===label))label=base+" "+n++;
  const x=copy?{...JSON.parse(JSON.stringify(copy)),id:uid("tool"),label}:newInstrument(type,uid("tool"),label);
  if(!copy && type==="counter"){delete x.target;delete x.unit;delete x.down}
  if(!copy && type==="checklist")x.points=[""];
  activeTool=tools.push(x)-1;
  editing=true;
  updateDashboard();
}
function updateDashboard(){
  page=Math.floor(selected/pageSize);
  changed();
  paint();
  $("current-tool")?.focus();
}
function action(row,label,fn,disabled=false){
  const b=button(label,fn);
  b.disabled=disabled;
  row.append(b);
  return b;
}
function cardSelector(root){
  if(pack.records.length>1)root.append(field("Dashboard or guide",selected,v=>{
    selected=Number(v);activeTool=0;paint();
  },{options:pack.records.map((r,i)=>({label:(i+1)+" · "+r.title,value:i}))}));
}
function build(root){
  const tray=group();
  for(const type of ["counter","checklist","notes","countdown",...instrumentNames.filter(t=>!["counter","checklist","notes","countdown"].includes(t))])
    action(tray,(symbols[type]||"◷")+" "+toolName(type),()=>addTool(type));
  const presets=element("details"), options=group();
  presets.append(element("summary","Templates and guides"),options);
  for(const title of Object.keys(templates))action(options,title,()=>{
    insertCard(templateRecord(title,pack.records));editing=true;updateDashboard();
  });
  root.append(element("h2","Add an instrument"),tray,presets);
  if(!dashboard())return;
  cardSelector(root);
  if(!instruments().length){
    action(root,"Edit "+dashboard().title,()=>{editing=true;paint()});
    return;
  }
  root.append(element("h2",dashboard().title+" · "+instruments().length+"/8"));
  instruments().forEach((x,i)=>{
    const card=group();
    card.classList.add("tile");
    const pick=action(card,(symbols[x.type]||"◷")+" "+(x.label||toolName(x.type)),()=>{
      activeTool=i;editing=true;paint();$("current-tool")?.focus();
    });
    pick.setAttribute("aria-pressed",String(activeTool===i));
    for(const delta of [-1,1]){
      const b=action(card,delta<0?"↑":"↓",()=>{
        const tools=instruments();
        tools.splice(i,1);tools.splice(i+delta,0,x);
        activeTool=i+delta;updateDashboard();
        document.querySelectorAll(".tile")[activeTool]?.firstChild.focus();
      },!instruments()[i+delta]);
      b.setAttribute("aria-label",(delta<0?"Move up ":"Move down ")+x.label);
    }
    root.append(card);
  });
}
function listSettings(root,x,key){
  const list=x[key], numeric=key==="presets", players=key==="players";
  const name=numeric?"Duration (seconds)":players?"Player":x.type==="checklist"?"Item":"Checkpoint";
  function redraw(index){
    root.replaceChildren();
    list.forEach((item,i)=>{
      const line=group();
      line.append(field(name+" "+(i+1),item,v=>{list[i]=v;changed()},numeric?{type:"number",min:1,maxNumber:86400}:{max:players?24:64}));
      for(const d of [-1,1,0]){
        const b=action(line,d===0?"×":d<0?"↑":"↓",()=>{
          const [value]=list.splice(i,1);
          if(d)list.splice(i+d,0,value);
          changed();redraw(Math.min(i+d,list.length-1));
        },d===0?list.length<=(players?2:1):i+d<0||i+d>=list.length);
        b.setAttribute("aria-label",["Move earlier","Remove","Move later"][d+1]+" "+name+" "+(i+1));
      }
      root.append(line);
    });
    action(root,"Add "+name.toLowerCase(),()=>{list.push(numeric?60:"");changed();redraw(list.length-1)},list.length>=(players?4:numeric?6:16));
    if(index!=null)root.querySelectorAll("input")[index]?.focus();
  }
  redraw();
}
function customise(root){
  const tools=instruments();
  activeTool=Math.min(activeTool,Math.max(0,tools.length-1));
  const x=tools[activeTool];
  if(!x){
    renderEditor();
    root.append(advancedEditor);
    return;
  }
  const picker=field("Editing",activeTool,v=>{
    activeTool=Number(v);paint();$("current-tool").focus();
  },{options:tools.map((tool,i)=>({value:i,label:(i+1)+" · "+tool.label+" / "+toolName(tool.type)}))});
  picker.lastChild.id="current-tool";
  const row=group();
  row.append(picker);
  action(row,"Duplicate",()=>addTool(x.type,x),tools.length>=8);
  action(row,"Remove",()=>{
    if(!confirm("Remove "+x.label+" from this draft?"))return;
    tools.splice(activeTool,1);
    if(!tools.length){
      pack.records.splice(selected,1);
      selected=Math.max(0,selected-1);
    }
    updateDashboard();
  });
  root.append(row);
  function bind(parent,key,label,opts={},optional=false){
    parent.append(field(label,x[key],v=>{
      if(optional&&(v===null||v===""))delete x[key];else x[key]=v;
      if(key==="label"){
        picker.lastChild.selectedOptions[0].textContent=(activeTool+1)+" · "+v+" / "+toolName(x.type);
        const tile=document.querySelectorAll(".tile")[activeTool];
        if(tile){
          tile.firstChild.textContent=(symbols[x.type]||"◷")+" "+v;
          tile.children[1].setAttribute("aria-label","Move up "+v);
          tile.children[2].setAttribute("aria-label","Move down "+v);
        }
      }
      changed();
      showSelected();
    },opts));
  }
  bind(root,"label","Display name",{max:40});
  const number={type:"number",step:1};
  if("initial" in x){
    const values=group();
    bind(values,"initial","Starting value",number);
    bind(values,"step","Increment",number);
    const limits=element("details");
    limits.open="target" in x;
    limits.append(element("summary","Target, limits and units"));
    for(const [key,title] of Object.entries({min:"Minimum",max:"Maximum",target:"Target (optional)",down:"Decrement (defaults to increment)"}))
      bind(limits,key,title,number,["target","down"].includes(key));
    bind(limits,"unit","Unit",{max:16},true);
    root.append(values,limits);
  }
  if(x.type==="notes")bind(root,"starter","Starting text (optional)",{max:240},true);
  if(x.type==="calculator"){
    bind(root,"operation","Calculation",{options:["add","subtract","multiply","divide","percent"]});
    bind(root,"unit","Unit",{max:16},true);
  }
  if(x.type==="status")bind(root,"targetName","Track for",{max:32});
  for(const [k,label] of Object.entries({turns:"Turns",sides:"Sides",count:"Dice",modifier:"Bonus"}))
    if(k in x)bind(root,k,label,number);
  for(const key of ["points","players","presets"])if(key in x){
    const items=element("div");
    root.append(items);listSettings(items,x,key);
  }
  const options=group();
  bind(options,"reset","When resetting",{options:[{value:"initial",label:"Reset now"},{value:"confirm",label:"Ask first"}]});
  options.append(field("Start",x.collapsed?"Collapsed":"Expanded",v=>{x.collapsed=v==="Collapsed";changed()},{options:["Expanded","Collapsed"]}));
  root.append(options);
}
function showSelected(){
  const card=$("card-preview");
  const tile=card.querySelectorAll(".sample")[activeTool];
  if(stage===2&&tile&&$("mode").value==="full") {
    card.scrollTop=tile.offsetTop;
  }
}
function paint(){
  editorHome.append(advancedEditor);
  workbench.append(live);
  studio.replaceChildren();
  document.body.classList.toggle("advanced",advanced);
  toggle.textContent=advanced?"Back to dashboard":"Advanced Editor";
  if(advanced){
    page=Math.floor(selected/pageSize);
    renderAll();
    return;
  }
  if(stage===0)return chooseGame();
  const edit=element("div",undefined,"edit-pane");
  studio.append(edit);
  if(stage===1)build(edit);else cardSelector(edit);
  if(!dashboard()){
    if(stage>1)edit.append(element("p","Go back to Build dashboard and add an instrument or guide."));
    return;
  }
  if(stage===2||stage===1&&editing)customise(edit);
  if(stage<2)return;
  const preview=element("div",undefined,"test-pane");
  live.querySelector("h2").textContent="Try it";
  const clear=button("Reset preview",()=>{previewState={};renderPreview()});
  preview.append(live,clear,element("small"," Test changes stay here. Your game progress is safe."));
  studio.append(preview);
  renderPreview();renderValidation();
  if(stage===2){
    studio.className="split";
    showSelected();
  }else{
    edit.append(element("h2",pack.name||"Name your companion"),element("p",pack.games.join(" · ")));
    const issues=element("div");
    issues.setAttribute("role","status");
    preview.append(field("Content source and rights",pack.license,v=>{pack.license=v;report()},{max:160}),issues);
    function report(){
      issues.replaceChildren();
      for(const e of validatePack(pack).slice(0,6)){
        const row=pack.records[Number(e.where.match(/^Record (\d+)/)?.[1])-1];
        if(row?.interactive?.kind==="panel"&&e.message.startsWith("Invalid interactive")){
          for(const tool of row.interactive.tools){
            try{validateTool(tool)}catch{
              issues.append(element("p",(tool.label||toolName(tool.type))+" · "+(tool.points?.some(v=>!v.trim())?"Finish or remove empty items.":"Check the name, numbers and limits.")));
            }
          }
          if(issues.children.length)continue;
        }
        const message=({Games:"Choose a game or select Universal.",name:"Enter a companion name.",license:"Describe your right to use this content."})[e.where];
        issues.append(element("p",message||e.where.replace("Record","Card")+" · "+e.message.replace(/Invalid panel instrument .*/,"Check the names, values and list items.")));
      }
      if(!issues.children.length)issues.append(element("p","Ready for permission review."));
    }
    report();
  }
}
window.creatorStep=(step,background,surface,ink,accent,onAccent)=>{
  const style=$("step-theme")||element("style");
  style.id="step-theme";
  style.textContent=`
    :root,body,main{background:${background};color:${ink};--accent:${accent};--panel:${surface};--muted:${ink};--line:${accent}70}
    body header,body .panel,body .start{background:${surface};color:${ink};padding:10px}
    body header>div:first-child,body footer,.eyebrow,[hidden],body:not(.advanced)>:is(main,header),.advanced #studio,
    #studio .preview>.muted,#studio #record-editor .identity{display:none!important}
    body main,body .workbench{display:block;padding:0;margin:0;width:100%}
    body .panel{margin:0 0 8px;width:100%;max-height:none;position:static}
    body :is(h2,label,p,.muted,.section-head,summary){color:${ink};overflow-wrap:anywhere}
    body :is(input,select,textarea,button.secondary,summary){color:${ink};background:${background};border:1px solid var(--line);min-height:44px;border-radius:12px;padding:9px}
    body :is(button.primary,button[aria-pressed=true]){background:${accent};color:${onAccent}}
    body :focus-visible{outline:3px solid ${accent};outline-offset:-3px;box-shadow:inset 0 0 0 5px ${background}}
    body :is(.actions,.section-head){flex-wrap:wrap}
    body :is(input,select,textarea,.field-row,.fields,button){max-width:100%;min-width:0;overflow-wrap:anywhere;white-space:normal}
    body .fields,body .field-row{display:block}
    #switch-editor{display:block;margin:3px 10px 0 auto}
    #studio{padding:8px 12px 24px}
    #studio :is(h2,p,label,details){margin:6px 0}
    #studio h2{font-size:1.05rem}
    #studio label{display:grid;gap:5px;font-size:.9rem}
    #studio :is(select,input,textarea){width:100%;font-size:1rem}
    #studio .cluster{display:flex;flex-wrap:wrap;align-items:end;gap:5px;margin:6px 0}
    #studio .cluster>label,#studio .tile>button:first-child{flex:1 1 120px;min-width:0;margin:0}
    #studio .tile{padding:5px;border-radius:14px;background:${surface};align-items:stretch}
    #studio .tile>button:first-child{text-align:left;font-weight:bold}
    #studio .cluster button{min-width:42px}
    #studio .edit-pane>h2:first-child+.cluster button{flex:1 1 96px}
    #shelf-options button{width:100%;margin:3px 0;text-align:left}
    #studio .test-pane,#studio .edit-pane{min-width:0}
    #studio .preview{padding:5px}
    #studio .preview .section-head{display:grid;grid-template-columns:auto minmax(0,1fr);align-items:center}
    #studio .edit-pane>.cluster:has(#current-tool)>label{flex-basis:100%}
    #studio .cluster:has(#current-tool) button{flex:1}
    #studio .preview .stage{min-height:0;max-height:64vh;padding:5px}
    #studio .game-card{background:${background};color:${ink};overflow:auto;max-height:50vh;position:relative}
    #studio .game-card .sample{background:${surface};color:${ink};padding:7px;overflow-wrap:anywhere;min-width:0}
    #studio .game-card :is(p,h3,small){color:inherit}
    #studio .sample button{margin:2px}
    #studio.split{display:grid;grid-template-columns:minmax(0,1fr);gap:8px}
    #studio.split .test-pane{grid-row:1;position:sticky;top:0;background:${background};z-index:1}
    #studio.split .stage,#studio.split .game-card{max-height:24vh}
    #studio.split .test-pane>:is(small,button){display:none}
    @media(min-width:620px){
      #studio.split{grid-template-columns:1fr 1fr;align-items:start}
      #studio.split .test-pane{grid-column:2}
      #studio.split .stage,#studio.split .game-card{max-height:68vh}
    }
    @media(max-height:300px){#studio.split .test-pane{position:static}}
  `;
  document.head.append(style);
  if(step===2&&stage!==2){
    $("mode").value="full";
    $("mode").onchange();
  }
  stage=step;advanced=false;editing=false;studio.className="";
  paint();window.scrollTo(0,0);
};

// Android translates gamepad A to Center. Keep text editing and open select menus native.
document.addEventListener("keydown",event=>{
  const delta={ArrowDown:1,ArrowRight:1,ArrowUp:-1,ArrowLeft:-1}[event.key];
  if(!delta||advanced||event.defaultPrevented||event.altKey||event.ctrlKey||event.metaKey)return;
  const current=document.activeElement;
  if(current.matches("textarea,select")||current.matches("input")&&event.key!=="ArrowDown"&&event.key!=="ArrowUp")return;
  const nodes=[toggle,...studio.querySelectorAll("button:enabled,input,textarea,select,summary")].filter(n=>n.getClientRects().length);
  const index=nodes.indexOf(current);
  const next=nodes[index+delta];
  if(!next)return;
  event.preventDefault();
  next.focus({preventScroll:true});
  next.scrollIntoView({block:"center",inline:"nearest"});
});
