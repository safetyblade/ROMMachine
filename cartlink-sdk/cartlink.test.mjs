import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createProvider,buildReference,validateInteractive} from './cartlink.mjs';
const nonce='038a2793-9384-4db8-8a06-7aae6079e31e';
function harness(search='?embed=1&cartlink=1'){
  const listeners=new Map(),messages=[],opened=[];
  const window={location:{search,hash:'#'+nonce},addEventListener:(n,f)=>listeners.set(n,f),removeEventListener:n=>listeners.delete(n)};
  window.top=window;
  const port={postMessage:m=>messages.push(m),close(){}};
  const provider=createProvider({id:'example-provider',kinds:[{id:'moves',label:'Moves'}],search:async()=>({total:1,results:[{id:'move-a',title:'Move A'}]}),open:r=>opened.push(r)}, {window});
  return {provider,messages,opened,connect:()=>listeners.get('message')?.({data:'cartlink/1/'+nonce,ports:[port]}),send:m=>port.onmessage?.({data:JSON.stringify(m)})};
}
test('ordinary web app remains isolated',()=>{const h=harness('');h.connect();assert.equal(h.provider.connected,false);assert.equal(h.provider.pin({title:'A',body:'B'}),false)});
test('handshake and search then selection and pin',async()=>{const h=harness();h.connect();assert.equal(h.messages[0],'ready/2/'+nonce);await h.send({v:2,type:'search-init',nonce});assert.equal(JSON.parse(h.messages[1]).type,'search-state');await h.send({v:2,type:'search',nonce,requestId:1,kind:'moves',query:'a',offset:0});assert.equal(JSON.parse(h.messages[2]).results[0].id,'move-a');await h.send({v:2,type:'open-record',nonce,kind:'moves',id:'not-returned'});assert.equal(h.opened.length,0);await h.send({v:2,type:'open-record',nonce,kind:'moves',id:'move-a'});assert.equal(h.opened[0].id,'move-a');assert.equal(h.provider.pin({title:'Move A',body:'Original example'}),true);assert.equal(JSON.parse(h.messages[3]).type,'reference')});
test('wrong nonce ignored',async()=>{const h=harness();h.connect();await h.send({v:2,type:'search-init',nonce:'wrong'});assert.equal(h.messages.length,1)});
test('bounded structured cards',()=>{assert.throws(()=>buildReference(nonce,'example-provider',{title:'A'}));const r=buildReference(nonce,'example-provider',{title:'A',body:'x'.repeat(500),items:Array(10).fill('a')});assert.equal(r.body.length,400);assert.equal(r.items.length,8)});

test('all six interactive card types pass SDK validation and retain a legacy fallback',()=>{
  const cases=[
    {id:'combo',kind:'combo',steps:[{input:'A'}]},
    {id:'check',kind:'checklist',entries:[{id:'a',label:'Task'}]},
    {id:'map',kind:'map',region:'Region',markers:[{id:'a',label:'Point',x:0.2,y:0.8}]},
    {id:'progress',kind:'progress',label:'Count',target:10,initial:2},
    {id:'calc',kind:'calculator',operation:'multiply',left:'Base',right:'Factor',initialLeft:2,initialRight:3},
    {id:'compare',kind:'comparison',values:[{label:'A',value:2}]}
  ];
  for(const c of cases){const v=validateInteractive(c);assert.equal(v.kind,c.kind);const card=buildReference(nonce,'example-provider',{title:c.id,interactive:c});assert.equal(card.interactive.kind,c.kind);assert.ok(card.body)}
});
test('interactive cards reject arbitrary code, duplicate IDs, invalid coordinates and bounds',()=>{
  assert.throws(()=>validateInteractive({id:'x',kind:'calculator',operation:'eval',left:'A',right:'B',initialLeft:1,initialRight:2}));
  assert.throws(()=>validateInteractive({id:'x',kind:'checklist',entries:[{id:'a',label:'A'},{id:'a',label:'B'}]}));
  assert.throws(()=>validateInteractive({id:'x',kind:'map',region:'A',markers:[{id:'a',label:'A',x:2,y:0}]}));
  assert.throws(()=>validateInteractive({id:'x',kind:'progress',label:'Count',target:1,initial:2}));
  assert.throws(()=>validateInteractive({id:'x',kind:'combo',steps:[{input:'A',script:'alert(1)'}]}));
  assert.throws(()=>validateInteractive({id:'x',kind:'comparison',values:[{label:'A',value:Infinity}]}));
});

test('SR-02 sidecar only requests known native tools and all route pins remain v2 checklists',async()=>{
  const {readFileSync}=await import('node:fs')
  const asset=name=>JSON.parse(readFileSync(new URL('../lemuroid-app/src/main/assets/cartlink/splitrecord/'+name,import.meta.url)))
  const manifest=asset('cartlink-tools.json')
  assert.equal(manifest.schemaVersion,1)
  assert.equal(manifest.transport,'cartlink/2')
  assert.equal(manifest.provider,'splitrecord')
  const types=readFileSync(new URL('./cartlink.d.ts',import.meta.url),'utf8').split('export type NativeToolV1 =')[1].split(';')[0]
  assert.deepEqual(manifest.capabilities, [...types.matchAll(/"([a-z]+)"/g)].map(m=>m[1]))
  for(const game of asset(manifest.reference).games){
    for(let i=0;i<game.checkpoints.length;i+=16){
      const entries=game.checkpoints.slice(i,i+16).map((label,j)=>({id:'s'+(i+j),label}))
      const interactive={kind:'checklist',id:game.id+'-route-'+i,entries}
      const card=buildReference(nonce,manifest.provider,{title:game.title,body:game.category,interactive})
      assert.deepEqual(card.interactive,interactive)
    }
  }
})
