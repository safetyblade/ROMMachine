// Keep the packaged SDK's pack, form nodes and preview state alive across steps.
window.creatorStep = (step, background, surface, ink, accent, onAccent) => {
  const select = selector => document.querySelector(selector);
  const sections = [['header','.start'],['.manifest'],['.library','.editor'],['.preview'],['.validation']];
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
      body .actions{flex-wrap:wrap}
    `;
    document.head.append(style);
    select('.start p').textContent='Add a template or load examples. You can combine templates in one data pack.';
    select('#manifest-title').textContent='Games and pack details';
    for(const h of document.querySelectorAll('h2')) h.textContent=h.textContent.replace(/^\d+ · /,'');
    const summary = document.createElement('p');
    summary.id='step-count';
    select('.start').append(summary);
    const refresh = () => summary.textContent = pack.name+' · '+pack.records.length+' records';
    for(const id of ['apply-template','load-example','new-pack']) $(id).addEventListener('click',refresh);
  }
  sections.forEach((group,i)=>group.forEach(selector=>select(selector).hidden=i!==step));
  $('step-count').textContent=pack.name+' · '+pack.records.length+' records';
  if(step===3)renderPreview();
  if(step===4)renderValidation();
  window.scrollTo(0,0);
};
