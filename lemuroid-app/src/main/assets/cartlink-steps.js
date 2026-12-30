// Keep the packaged SDK's pack, form nodes and preview state alive across steps.
window.creatorStep = (step, background, surface, ink, accent, onAccent) => {
  const select = selector => document.querySelector(selector);
  const sections = [['.manifest'],['.start','header'],['.library','.editor'],['.preview','.validation']];
  if (!select('#step-theme')) {
    const style = document.createElement('style');
    style.id = 'step-theme';
    style.textContent = `
      :root,body,main{background:${background};color:${ink};--accent:${accent};--panel:${surface}}
      body header,body .panel,body .start{background:${surface};color:${ink};padding:12px}
      body header>div:first-child,body footer,body .manifest .muted,.eyebrow,[hidden]{display:none!important}
      body main,body .workbench{display:block;padding:0;margin:0;width:100%}
      body .panel{margin:0 0 8px;width:100%;max-height:none;position:static}
      body .panel :is(h2,label,p,.muted),body .section-head{color:${ink}}
      body .panel :is(input,select,textarea,button.secondary),body header button.secondary{
        color:${ink};background:${background};border:1px solid ${accent};min-height:44px}
      body button.primary{color:${onAccent};background:${accent}}
      body :focus-visible{outline:2px solid ${accent};outline-offset:2px}
      body .actions,body .section-head{flex-wrap:wrap}
      body :is(input,select,textarea,.field-row,.fields,button){max-width:100%;min-width:0;overflow-wrap:anywhere}
      body .fields,body .field-row{display:block}
      body:not(.advanced) :is(.technical,header,.manifest>.actions,.manifest .file-button,#draft-state){display:none!important}
      #shelf-options{max-height:32vh;overflow:auto}
      #shelf-options button,.start button{min-height:46px;margin:3px;white-space:normal}
      #advanced{margin:6px;min-height:44px}
      body #export{display:none}

    `;
    document.head.append(style);
    select('.start p').textContent='Add a card or combine tools. Edit the details in Customise.';
    select('#manifest-title').textContent='Games and pack details';
    for(const h of document.querySelectorAll('h2')) h.textContent=h.textContent.replace(/^\d+ · /,'');
    setupSimpleCreator();
    const summary = document.createElement('p');
    summary.id='step-count';
    select('.start').append(summary);
    const refresh = () => summary.textContent = pack.name+' · '+pack.records.length+' records';
    for(const id of ['apply-template','load-example','new-pack']) $(id).addEventListener('click',refresh);
  }
  sections.forEach((group,i)=>group.forEach(selector=>select(selector).hidden=i!==step));
  $('step-count').textContent=pack.name+' · '+pack.records.length+' records';
  if(step===3){renderPreview();renderValidation();}
  if(step===0)refreshShelf();
  $('advanced').hidden=step===3;
  window.scrollTo(0,0);
};

let shelfTitles = [];
function freshCompanion(){
  const fresh = newPack();
  fresh.id = 'pack-' + Array.from(crypto.getRandomValues(new Uint32Array(3)),v=>v.toString(36)).join('-');
  fresh.games = [];
  fresh.license = '';
  replacePack(fresh);
}
function setShelf(titles){
  shelfTitles = titles;
  if ($('shelf-options')) refreshShelf();
}
function refreshShelf(){
  const query = $('find-game').value.toLowerCase();
  const list = $('shelf-options');
  list.replaceChildren();
  $('chosen-games').textContent = pack.games.join(' · ') || 'Select games or enter an exact title in Advanced.';
  for(const title of shelfTitles.filter(t=>t.toLowerCase().includes(query)).slice(0,60)){
    const active = pack.games.includes(title);
    const row = button((active?'✓ ':'')+title,()=>{
      pack.games = active ? pack.games.filter(t=>t!==title) : [...pack.games,title];
      renderManifest();
      changed({reset:false});
      refreshShelf();
    });
    row.setAttribute('aria-pressed',String(active));
    row.disabled = !active && pack.games.length>=100;
    list.append(row);
  }
}
function setupSimpleCreator(){
  const advanced = button('Advanced fields',()=>{
    advanced.setAttribute('aria-pressed',String(document.body.classList.toggle('advanced')));
  });
  advanced.id='advanced';
  document.body.prepend(advanced);
  const search = element('input');
  search.id='find-game';
  search.type='search';
  search.placeholder='Search Shelf by title';
  search.setAttribute('aria-label',search.placeholder);
  search.oninput=refreshShelf;
  const chosen=element('p'), list=element('div');
  chosen.id='chosen-games'; list.id='shelf-options';
  $('manifest-fields').before(search,chosen,list);
  const tools=element('div',undefined,'actions');
  for(const type of ['Guide',...instrumentNames]){
    tools.append(button(type[0].toUpperCase()+type.slice(1),()=>{
      if(pack.records.length>=5000)return notice('Pack full');
      const card=newRecord(nextId(pack.records,'card'));
      card.title=type[0].toUpperCase()+type.slice(1);
      if(type!=='Guide'){
        card.category='Tools';
        card.body='Use the controls below.';
        card.interactive={kind:'panel',id:card.id,tools:[newInstrument(type)]};
      }
      selected=pack.records.push(card)-1;
      page=Math.floor(selected/pageSize);
      $('search').value=''; $('filter').value='';
      changed({list:true}); renderEditor();
      $('step-count').textContent=pack.records.length+' cards · Added '+card.title;
    }));
  }
  document.querySelector('.start').append(tools);
  const simplify=()=>{
    for(const label of document.querySelectorAll('#manifest-fields label,#record-editor label')){
      const name=label.firstChild?.textContent || '';
      label.classList.toggle('technical',/^(Plugin ID|Version|Source revision|Supported game titles|Record ID|Game ID|Platform \/ edition ID|Stable card ID|Instrument ID|Configuration revision)/.test(name));
      if(name.startsWith('Supported game titles')) label.querySelector('textarea').oninput=()=>queueMicrotask(refreshShelf);
    }
  };
  const observer=new MutationObserver(simplify);
  for(const id of ['manifest-fields','record-editor']) observer.observe($(id),{childList:true,subtree:true});
  simplify();
}

function shelfFromBase64(raw){
  setShelf(JSON.parse(new TextDecoder().decode(Uint8Array.from(atob(raw),c=>c.charCodeAt(0)))));
}
