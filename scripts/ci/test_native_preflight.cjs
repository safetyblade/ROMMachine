const {test} = require('node:test');
const assert = require('node:assert/strict');
const {trusted,ENGINES,listWithRateLimitRetry} = require('./native_preflight.cjs');
const sha = 'a'.repeat(40), base = 'b'.repeat(40), head = 'c'.repeat(40);
const context = {repo:{owner:'owner',repo:'repo'}};
const github = {rest:{git:{getCommit:async()=>({data:{parents:[{sha:base},{sha:head}]}})}}};
const artifact = {name:'native-ci01-cemu-'+sha,expired:false,workflow_run:{id:1}};
const run = {id:1,head_repository:{full_name:'owner/repo',id:2},status:'completed',
  event:'workflow_dispatch',path:'.github/workflows/cartdeck-ci01-native-engine.yml',
  conclusion:'success',head_sha:sha};
const job = 'Verify and retain one genuine native component';
function check(r=run,a=artifact,n=job,g=github) {
  return trusted({github:g,context,engine:'cemu',artifact:a,run:r,
    jobs:async()=>[{name:n,conclusion:'success'}]});
}
test('ten independent components, no restricted PS3 payload',()=>assert.equal(new Set(ENGINES).size,10));
test('exhausted artifact quota retries once without changing candidate validation',async()=>{
  let attempts=0;
  const quota = {status:403,response:{headers:{'x-ratelimit-remaining':'0',
    'x-ratelimit-reset':String(Math.floor(Date.now()/1000)+60)}}};
  const retained = await listWithRateLimitRetry(async()=>{
    if (++attempts === 1) throw quota;
    return [artifact];
  },()=>{},async delay=>assert.ok(delay>0));
  assert.deepEqual(retained,[artifact]);
  assert.equal(attempts,2);
  const denied = {status:403,response:{headers:{'x-ratelimit-remaining':'8'}}};
  await assert.rejects(listWithRateLimitRetry(async()=>{throw denied;},()=>{}), error=>error===denied);
});
test('exact dispatched producer accepted',async()=>assert.equal(await check(),true));
test('wrong repository, run, SHA or producer rejected',async()=>{
  assert.equal(await check({...run,head_repository:{full_name:'fork/repo'}}),false);
  assert.equal(await check(run,{...artifact,workflow_run:{id:9}}),false);
  assert.equal(await check({...run,head_sha:base}),false);
  assert.equal(await check(run,artifact,'Other job'),false);
});
test('expired or incomplete producer rejected',async()=>{
  assert.equal(await check(run,{...artifact,expired:true}),false);
  assert.equal(await check({...run,status:'in_progress'}),false);
});
test('failed later APK can retain independently successful master component',async()=>{
  assert.equal(await check({...run,path:'.github/workflows/cartdeck-standalone-debug.yml',
    event:'push',head_branch:'master',conclusion:'failure'},artifact,'Refresh native (cemu) / '+job),true);
});
test('historical PR merge receipt requires both recorded parents',async()=>{
  const prRun={...run,path:'.github/workflows/cartdeck-standalone-debug.yml',event:'pull_request',
    head_sha:head,pull_requests:[{head:{sha:head,repo:{id:2}},base:{sha:base,ref:'master',repo:{id:2}}}]};
  assert.equal(await check(prRun,artifact,'Refresh native (cemu) / '+job),true);
  assert.equal(await check({...prRun,pull_requests:[]},artifact,'Refresh native (cemu) / '+job),false);
  assert.equal(await check(prRun,artifact,'Refresh native (cemu) / '+job,
    {rest:{git:{getCommit:async()=>({data:{parents:[{sha:head},{sha:base}]}})}}}),false);
});

test('advancing linked PR head does not invalidate an immutable run receipt',async()=>{
  const prRun={...run,path:'.github/workflows/cartdeck-standalone-debug.yml',event:'pull_request',
    head_sha:head,pull_requests:[{head:{sha:'d'.repeat(40),repo:{id:2}},
      base:{sha:base,ref:'master',repo:{id:2}}}]};
  assert.equal(await check(prRun,artifact,'Refresh native (cemu) / '+job),true);
  assert.equal(await check({...prRun,head_sha:'d'.repeat(40)},artifact,'Refresh native (cemu) / '+job),false);
});
test('advancing master requires the actual merge first parent to be its ancestor',async()=>{
  const prRun={...run,path:'.github/workflows/cartdeck-standalone-debug.yml',event:'pull_request',
    head_sha:head,pull_requests:[{head:{sha:'d'.repeat(40),repo:{id:2}},
      base:{sha:'e'.repeat(40),ref:'master',repo:{id:2}}}]};
  const api=(status,mergeBase)=>({rest:{...github.rest,repos:{
    compareCommitsWithBasehead:async()=>({data:{status,merge_base_commit:{sha:mergeBase}}})
  }}});
  assert.equal(await check(prRun,artifact,'Refresh native (cemu) / '+job,api('ahead',base)),true);
  assert.equal(await check(prRun,artifact,'Refresh native (cemu) / '+job,api('diverged',base)),false);
  assert.equal(await check(prRun,artifact,'Refresh native (cemu) / '+job,api('ahead',head)),false);
});

test('stacked product receipts require the same approved PR and both exact parents',async()=>{
  const pinned = '4188ed5c59876e683b8291739507530f3af0b9e0';
  const product = {number:417,head:{ref:'engineering/gem-id-02-quick-setup', repo:{id:2}},
    base:{ref:'engineering/pcomp-00a',sha:pinned,repo:{id:2}}};
  const prRun = {...run,path:'.github/workflows/cartdeck-standalone-debug.yml',event:'pull_request',
    head_sha:head,pull_requests:[product]};
  const verify = (current, firstParent, secondParent) => trusted({
    github:{rest:{git:{getCommit:async()=>({data:{parents:[{sha:firstParent},{sha:secondParent}]}})}}},
    context:{...context,payload:{pull_request:current}},engine:'cemu',artifact,run:prRun,
    jobs:async()=>[{name:'Refresh native (cemu) / '+job,conclusion:'success'}]});
  assert.equal(await verify(product,pinned,head),true);
  assert.equal(await verify({...product,number:418},pinned,head),false);
  assert.equal(await verify(product,base,head),false);
  assert.equal(await verify(product,pinned,base),false);
});
test('performance branch prefers unexpired base components without changing other lanes',()=>{
  const {orderedCandidates} = require('./native_preflight.cjs');
  const pr={head:{ref:'engineering/performance-continuous'},base:{sha:base}};
  const older={...artifact,name:'native-ci01-cemu-'+base,created_at:'2026-01-01'};
  const newer={...artifact,created_at:'2026-02-01'};
  assert.deepEqual(orderedCandidates([newer,older],'cemu',pr),[older,newer]);
  assert.deepEqual(orderedCandidates([older,newer],'cemu'),[newer,older]);
  assert.deepEqual(orderedCandidates([newer,{...older,expired:true}],'cemu',pr),[newer]);
});
