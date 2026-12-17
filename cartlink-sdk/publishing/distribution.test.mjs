import {test} from "node:test";
import assert from "node:assert/strict";
import {mkdtempSync,writeFileSync,readFileSync,rmSync,statSync} from "node:fs";
import {tmpdir} from "node:os";
import {join} from "node:path";
import {fileURLToPath} from "node:url";
import {execFileSync} from "node:child_process";
import {sha256} from "./crypto.mjs";
const cli=fileURLToPath(new URL("./cli.mjs",import.meta.url));
const sample=JSON.parse(readFileSync(new URL("../example-interactive-pack.json",import.meta.url),"utf8"));
test("publisher CLI creates, signs, verifies and distributes original installable bytes",()=>{
 const dir=mkdtempSync(join(tmpdir(),"cartlink-release-"));
 const p=n=>join(dir,n);
 const run=(...args)=>execFileSync(process.execPath,[cli,...args],{encoding:"utf8",stdio:["ignore","pipe","pipe"]});
 try{
  const raw=JSON.stringify({...sample,version:"1.0.0"},null,2)+"\n";
  writeFileSync(p("plugin.json"),raw);
  writeFileSync(p("publisher.json"),JSON.stringify({id:"example-publisher",name:"Example Publisher",source:"Original fixture",rightsConfirmed:true,notes:"Initial release"}));
  run("prepare",p("plugin.json"),p("publisher.json"),p("candidate.json"));
  run("keygen",p("private.pem"),p("public.pem"));
  if(process.platform!=="win32")assert.equal(statSync(p("private.pem")).mode&0o777,0o600);
  run("sign",p("candidate.json"),p("private.pem"),p("signed.json"));
  const receipt=JSON.parse(run("verify",p("signed.json"),p("public.pem"),"example-publisher"));
  assert.equal(receipt.signatureVerified,true);
  run("extract",p("signed.json"),p("public.pem"),"example-publisher",p("extracted.json"));
  assert.equal(readFileSync(p("extracted.json"),"utf8"),raw);
  run("distribute",p("signed.json"),p("public.pem"),"example-publisher",p("out"));
  const output=join(p("out"),sample.id,"1.0.0");
  assert.equal(readFileSync(join(output,sample.id+".json"),"utf8"),raw);
  assert.equal(readFileSync(join(output,"SHA256SUMS"),"utf8"),sha256(raw)+"  "+sample.id+".json\n");
  assert.throws(()=>run("distribute",p("signed.json"),p("public.pem"),"example-publisher",p("out")));
  assert.throws(()=>run("extract",p("signed.json"),p("public.pem"),"wrong-author",p("bad.json")));
 }finally{rmSync(dir,{recursive:true,force:true})}
});
