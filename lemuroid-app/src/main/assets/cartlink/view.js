// Executed only inside the selected, local CARTLINK workspace.
'use strict';
const el = id => document.getElementById(id);
const nonce = location.hash.slice(1);
const game = el('game'), query = el('query');
const brands = {'arcade-scores':'▚ Arcade Scores',trackrecords:'⏱ TrackRecords',deckbench:'♠ DeckBench'};
const normal = s => s.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g,'').replace(/[^a-z0-9]+/g,'');
const short = (s,n) => s.length<=n ? s : s.slice(0,n-1).trimEnd()+'…';
let port, data, records, kinds, filter='all', offset=0, navigated=false;
function node(tag,text,css) {
  const n=document.createElement(tag);
  if(text!=null) n.textContent=text;
  if(css) n.className=css;
  return n;
}
function action(label, run, css) {
  const b=node('button',label,css);
  b.onclick=run;
  return b;
}
function send(type,fields) {port.postMessage(JSON.stringify({...fields,v:2,type,nonce}));}
function build() {
  document.body.dataset.site=data.site;
  el('brand').textContent=brands[data.site];
  const arcade=data.site==='arcade-scores', racing=data.site==='trackrecords';
  const groups=arcade ? {games:'Guides',points:'Scoring',play:'Strategy',traps:'Traps'} :
    racing ? {games:'Games',tracks:'Tracks',cars:'Cars',bests:'Reference times'} :
    {card:'Card games',rpg:'RPGs',reference:'Library'};
  kinds=Object.entries({all:'All',...groups}).map(([id,label])=>({id,label}));
  query.placeholder=arcade?'Find a game or scoring tip':racing?'Find a track, car or target':'Find a game, console or rule';
  if(data.site==='deckbench'&&!el('reveal')){
    const input=node('input'),label=node('label','Reveal spoilers ');
    input.type='checkbox';input.id='reveal';input.style.width='auto';label.append(input);
    query.after(label);
    input.onchange=()=>{const id=game.value;game.replaceChildren();build();game.value=id;offset=0;showList();};
  }
  game.add(new Option('All games ('+data.games.length+')',''));
  records=[];
  for(const g of data.games) {
    const system=arcade?(g.platforms?.join(" · ")||g.note):racing?g.platforms.join(' · '):data.consoles.find(c=>c.id===g.consoleId).name;
    game.add(new Option(g.title+' · '+system,g.id));
    function add(kind,title,sub,body,sections=[],stats=[],tool=null) {
      const id='r'+records.length;
      const terms=normal([g.title,g.aliases,g.genre,g.platforms,title,sub,body,...sections.flat(2),...stats.flat()].join(' '));
      records.push({id,game:g,kind,title,sub,body,sections,stats,tool,terms});
    }
    if(arcade) {
      const a=g.guide;
      const scores=a.scoring.map(s=>[s.label,s.value]);
      const modes=g.modes.map(m=>m.name);
      add('games',g.title,system,a.overview,[['How to play',a.play],['Scoring tips',a.points],['Traps',a.traps]],scores,'score');
      add('points',g.title,'Scoring',a.tagline,[['Scoring tips',a.points],['Modes',modes]],scores,'score');
      add('play',g.title,'Strategy',a.tagline,[['Practice',a.play]]);
      add('traps',g.title,'Traps',a.tagline,[['Watch for',a.traps]]);
    } else if(racing) {
      const tracks=data.tracks.flatMap(t=>t.presentations.filter(p=>p.gameId===g.id).map(p=>({...p,track:t})));
      const cars=data.cars.filter(c=>c.gameId===g.id);
      const times=data.referenceBests.filter(b=>b.gameId===g.id);
      add('games',g.title,system,g.styleTags.join(' · '),[['Circuits',tracks.map(t=>t.name)],['Cars',cars.map(c=>c.name)]]);
      for(const t of tracks) {
        const benchmarks=times.filter(b=>b.trackId===t.track.id);
        add('tracks',t.name,g.title,t.track.canonicalName,[['Layouts',t.layouts],['Reference times',benchmarks.map(b=>b.label+' · '+b.time)]]);
        records[records.length-1].trackId=t.track.id;
        for(const b of benchmarks) {add('bests',t.name,g.title,b.label+' · '+b.time,
          [['Source',[b.source]]],[['Reference',b.time],['Type',b.kind],['Car',b.carName],['Layout',b.layout]].filter(row=>row[1]),b.timeMs);
          Object.assign(records[records.length-1],{trackId:t.track.id,carId:b.carId,layout:b.layout});
        }
      }
      for(const c of cars) {add('cars',c.name,g.title,[c.class,system].filter(Boolean).join(' · '),[['Circuits in this game',tracks.map(t=>t.name)]]);records[records.length-1].carId=c.id;}
    } else {
      const f=g.format;
      const stats=[['Platform',system],['Players',g.players],['Year',g.year],['Minimum cards',f.deckMin],['Maximum cards',f.deckMax],['Copies per card',f.maxCopies]];
      add(g.category,g.title,system+' · '+g.year+' · '+groups[g.category],f.summary,[['Rules',[g.rules]]],
          stats.filter(pair=>pair[1]!=null).map(([k,v])=>[k,String(v)]),f.deckMin?'deck':null);
      for(const x of g.refs){
        if(x.spoiler&&!el('reveal').checked)continue;
        const fields=Object.entries(x.stats).filter(([,v])=>String(v)).map(([k,v])=>[k,String(v)]);
        if(x.materials)fields.push(['Materials',x.materials.map(m=>m.name+' × '+m.count).join(', ')]);
        add('reference',x.name,g.title+' · '+system,x.kind+' · '+g.edition,[],fields);
        records[records.length-1].ref=x;
      }
    }
  }
}
function matches(kind,text) {
  const term=normal(text);
  return records.filter(r=>(!game.value||game.value===r.game.id)&&(kind==='all'||kind===r.kind)&&r.terms.includes(term));
}
function showList(focus=false) {
  el('detail').hidden=true;
  el('browse').hidden=false;
  el('status').textContent='';
  el('kinds').replaceChildren(...kinds.map(k=>{
    const b=action(k.label,()=>{filter=k.id;offset=0;showList();el('kinds').querySelector('[aria-pressed=true]').focus();});
    b.setAttribute('aria-pressed',String(filter===k.id));
    return b;
  }));
  const hits=matches(filter,query.value);
  const results=el('results');
  results.replaceChildren();
  el('count').textContent=hits.length?(offset+1)+'–'+Math.min(offset+12,hits.length)+' of '+hits.length:'No matches. Try another search or choose All games.';
  function page(delta){offset+=delta;showList(true);}
  if(offset) results.append(action('Previous',()=>page(-12)));
  for(const r of hits.slice(offset,offset+12)){
    const b=action(r.title,()=>openRecord(r));
    b.append(node('small',r.sub));
    results.append(b);
  }
  if(hits.length>offset+12) results.append(action('More results',()=>page(12)));
  if(focus) (results.querySelector('button')||query).focus();
}
function calculator(operation,left,right,unit,initialRight) {
  return {kind:'calculator',operation,left,right,unit,initialLeft:0,initialRight};
}
function card(r) {
  const ref={companionId:data.site,title:short(r.title,80),subtitle:short(r.sub,80),body:short(r.body,400),
    attributes:r.stats.slice(0,8).map(([k,v])=>({k:short(k,36),v:short(String(v),96)}))};
  const lines=r.sections.flatMap(([,items])=>items);
  if(r.tool==='deck') {
    const f=r.game.format;
    ref.interactive={kind:'progress',target:f.deckMax||f.deckMin,initial:0,label:f.deckMax?'Cards in deck':'Minimum cards'};
  } else if(typeof r.tool==='number') {
    ref.interactive=calculator('subtract','Your time (s)','Reference (s)','s',r.tool/1000);
  } else if(r.tool==='score') {
    ref.interactive=calculator('add','Current score','Points gained',r.game.scoreUnit,0);
  } else if(lines.length && r.kind!=='rpg' && r.kind!=='card') {
    ref.interactive={kind:'checklist',entries:lines.slice(0,12).map((line,i)=>({id:'item-'+i,label:short(line,80)}))};
  } else ref.items=lines.slice(0,4).map(line=>short(line,96));
  if(ref.interactive) ref.interactive.id=r.id;
  return ref;
}
function tool(r,host) {
  if(!r.tool)return;
  const box=node('section',null,'tool');
  const input=node('input'), label=node('label'), output=node('output');
  input.type='number';input.min='0';input.inputMode='decimal';
  if(r.tool==='deck'){
    const f=r.game.format;
    label.textContent='Deck size';
    input.oninput=()=>{
      const n=input.valueAsNumber;
      output.textContent=!Number.isInteger(n)||n<0?'Enter a whole number':n<f.deckMin?(f.deckMin-n)+' more to reach minimum':
        f.deckMax&&n>f.deckMax?'Remove '+(n-f.deckMax)+' cards':'Within the deck size limits';
    };
  } else if(r.tool==='score') {
    label.textContent='Your score';
    const target=node('input');
    target.type='number';target.min='0';target.placeholder='Target score';target.setAttribute('aria-label','Target score');
    box.append(target);
    target.oninput=input.oninput=()=>{
      const diff=target.valueAsNumber-input.valueAsNumber;
      output.textContent=!Number.isFinite(diff)||!target.validity.valid||!input.validity.valid?'Enter two scores':diff>0?diff+' points to go':'Target reached';
    };
  } else {
    label.textContent='Your time in seconds';
    input.step='0.001';
    input.oninput=()=>{
      const delta=Math.round(input.valueAsNumber*1000)-r.tool;
      output.textContent=!(input.valueAsNumber>0)?'Enter your time':delta===0?'Matched the reference':(Math.abs(delta)/1000).toFixed(3)+' s '+(delta<0?'faster':'slower');
    };
  }
  label.append(input);box.append(label,output);host.append(box);
}
function openRecord(r) {
  navigated=true;
  const host=el('detail');
  el('browse').hidden=true;
  host.hidden=false;
  host.replaceChildren();
  const actions=node('div',null,'actions');
  const back=action('Back to results',()=>{showList();(el('results').children[offset?1:0]||query).focus();});
  const pin=action('Pin reference',()=>send('reference',card(r)),'primary');
  actions.append(back,pin);
  if(data.site==='deckbench'){
    for(const mode of r.game.workshops)actions.append(action('Pin '+(mode==='card'?'Card':'RPG')+' Workshop',()=>send('reference',{
      companionId:data.site,title:short(r.game.title,80),subtitle:mode==='card'?'Card Workshop':'RPG Workshop',body:'Manual tools · '+r.game.edition,
      interactive:{kind:'checklist',id:'db-'+r.game.id,entries:[{id:'mode',label:mode},{id:'ref',label:r.ref?.id||'none'}]}
    }),'primary'));
  }
  if(data.site==='arcade-scores' && data.version===1){
    actions.append(action('Pin tools',()=>send('reference',{
      companionId:data.site,title:short(r.game.title,80),subtitle:'Arcade Scores',body:'Choose instruments in the pin.',
      interactive:{kind:'checklist',id:'as-'+r.game.id,entries:[{id:'practice',label:short(r.game.guide.play[0],80)}]}
    }),'primary'));
  }
  host.append(actions,node('h1',r.title),node('small',r.sub),node('p',r.body));
  if(data.site==="arcade-scores"&&r.game.status)host.append(node("small",r.game.status));
  if(data.site==='trackrecords'&&data.version===1){
    const g=r.game, box=node('section',null,'tool');
    function select(title,items,value){
      const label=node('label',title), list=node('select');
      for(const [key,text] of items)list.add(new Option(text,key));
      if(value)list.value=value;
      label.append(list);box.append(label);return list;
    }
    const tracks=data.tracks.filter(t=>g.trackIds.includes(t.id));
    const track=select('Circuit',tracks.map(t=>[t.id,t.canonicalName]),r.trackId);
    const car=select('Vehicle',data.cars.filter(c=>c.gameId===g.id).map(c=>[c.id,c.name]),r.carId);
    track.add(new Option('Other circuit','custom'));
    car.add(new Option('Other vehicle','custom'));
    const platform=select('Platform',g.platforms.map(name=>[name,name]));
    const layout=select('Layout',[]);
    track.onchange=()=>{
      const options=tracks.find(t=>t.id===track.value)?.presentations.find(p=>p.gameId===g.id).layouts||[];
      layout.replaceChildren();
      for(const name of options)layout.add(new Option(name,name));
      layout.parentElement.hidden=!options.length;
    };
    track.onchange();if(r.layout)layout.value=r.layout;
    if(!tracks.length||car.length===1)box.append(node('p','Partial roster. Enter missing names in the pin.'));
    box.append(action('Pin Race Engineer',()=>send('reference',{
      companionId:data.site,title:short(g.title,80),subtitle:short(track.selectedOptions[0]?.text||'Race Engineer',80),
      body:short(car.selectedOptions[0]?.text||'Manual race session',180),
      interactive:{kind:'checklist',id:'tr-'+g.id,entries:[['track',track],['car',car],['platform',platform],['layout',layout]].map(([id,s])=>({id,label:s.value||'custom'}))}
    }),'primary'));
    host.append(box,node('p',g.guide));
  }
  if(r.ref)host.append(node("small",r.ref.source));
  tool(r,host);
  if(r.stats.length){
    const table=node('table');
    for(const [key,value] of r.stats){
      const row=node('tr');row.append(node('td',key),node('td',value));table.append(row);
    }
    host.append(table);
  }
  for(const [title,lines] of r.sections){
    if(!lines.length)continue;
    const list=node('ul');for(const text of lines)list.append(node('li',text));
    host.append(node('h2',title),list);
  }
  window.scrollTo(0,0);pin.focus({preventScroll:true});
}
game.onchange=()=>{navigated=true;query.value='';offset=0;filter='all';showList();};
query.oninput=()=>{navigated=true;offset=0;showList();};
document.addEventListener('keydown',e=>{
  if(e.target.tagName==='SELECT' && ['ArrowLeft','ArrowRight'].includes(e.key))return;
  if(e.target.tagName==='INPUT'&&['ArrowLeft','ArrowRight'].includes(e.key))return;
  if(!['ArrowUp','ArrowDown','ArrowLeft','ArrowRight'].includes(e.key))return;
  const items=Array.from(document.querySelectorAll('input,button,select')).filter(n=>n.offsetWidth);
  const next=items[items.indexOf(e.target)+(['ArrowLeft','ArrowUp'].includes(e.key)?-1:1)];
  if(next){e.preventDefault();next.focus();}
});
function receive(event){
  let msg;
  try{msg=JSON.parse(event.data);}catch{return;}
  if(!msg||msg.v!==2||msg.nonce!==nonce)return;
  if(msg.type==='search-init'){
    send('search-state',{kind:filter,query:query.value,kinds});
    send('context-request',{topic:'game',requestId:1});
    showList();
  } else if(msg.type==='context-response'&&msg.topic==='game'&&msg.requestId===1&&!navigated){
    if(msg.data&&data.games.some(g=>g.id===msg.data.editionId)){game.value=msg.data.editionId;showList();}
  } else if(msg.type==='search'&&kinds.some(k=>k.id===msg.kind)&&typeof msg.query==='string'&&msg.query.length<=100){
    const {kind,query,offset,requestId}=msg;
    if(!Number.isInteger(offset)||offset<0||offset>10000||!Number.isInteger(requestId)||requestId<1)return;
    const hits=matches(kind,query);
    const results=hits.slice(offset,offset+12).map(r=>({id:r.id,title:short(r.title+' · '+r.sub,80)}));
    send('search-results',{kind,query,offset,requestId,total:hits.length,results});
  } else if(msg.type==='open-record'){
    const r=records.find(r=>r.id===msg.id&&(r.kind===msg.kind||msg.kind==='all'));
    if(r)openRecord(r);
  } else if(msg.type==='pin-status'&&msg.stage==='rejected')el('status').textContent=msg.detail;
}
async function connect(e){
  if(e.source&&e.source!==window)return;
  if(!nonce||e.data!=='cartlink/1/'+nonce||!e.ports[0]||port)return;
  window.removeEventListener('message',connect);
  port=e.ports[0];
  try {
    const response=await fetch('data.json',{credentials:'omit',cache:'no-store'});
    if(!response.ok)throw Error();
    data=await response.json();
    if(!Object.hasOwnProperty.call(brands,data.site))throw Error();
    build();
    port.onmessage=receive;
    port.postMessage('ready/2/'+nonce);
  } catch {
    el('status').textContent='Reference unavailable. Reopen CARTLINK or restore the app update.';
  }
}
window.addEventListener('message',connect);
