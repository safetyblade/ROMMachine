import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createProvider,buildReference} from './cartlink.mjs';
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
