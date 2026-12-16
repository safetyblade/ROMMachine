import {test} from "node:test";
import assert from "node:assert/strict";
import {readFileSync} from "node:fs";
import {generateKeyPairSync} from "node:crypto";
import {prepare,signRelease,verifyRelease,verifyIntegrity,parseRelease,verifyUpgrade,fingerprint} from "./crypto.mjs";
import {validateWebManifest,compareVersions} from "./release.mjs";
const sample=()=>({...JSON.parse(readFileSync(new URL("../example-interactive-pack.json",import.meta.url),"utf8")),version:"1.0.0"});
const author={id:"example-author",name:"Example Author",source:"Original test content",rightsConfirmed:true,notes:"Initial release."};
const keys=()=>generateKeyPairSync("ed25519",{privateKeyEncoding:{type:"pkcs8",format:"pem"},publicKeyEncoding:{type:"spki",format:"pem"}});
const candidate=(version="1.0.0")=>prepare(JSON.stringify({...sample(),version}),author);
test("release preserves exact plugin bytes and compatibility facts",()=>{
 const raw=JSON.stringify(sample(),null,2)+"\n",r=prepare(raw,author);
 assert.equal(r.payload.content,raw);assert.equal(r.payload.bytes,Buffer.byteLength(raw));assert.equal(r.compatibility.interactive,true);assert.equal(r.validation.deviceAccepted,false);
 assert.equal(verifyIntegrity(parseRelease(JSON.stringify(r))),true);
});
test("sign and verify using independently supplied trust key",()=>{
 const k=keys(),r=signRelease(candidate(),k.privateKey);
 const receipt=verifyRelease(parseRelease(JSON.stringify(r)),{publicPem:k.publicKey,publisherId:author.id});
 assert.equal(receipt.signatureVerified,true);assert.equal(receipt.keyId,fingerprint(k.publicKey));assert.equal(receipt.deviceAccepted,false);
});
test("reject unsigned, wrong key, wrong publisher and changed signature",()=>{
 const k=keys(),other=keys(),r=signRelease(candidate(),k.privateKey),trust={publicPem:k.publicKey,publisherId:author.id};
 assert.throws(()=>verifyRelease(candidate(),trust));assert.throws(()=>verifyRelease(r,{...trust,publicPem:other.publicKey}));
 assert.throws(()=>verifyRelease(r,{...trust,publisherId:"different-author"}));assert.throws(()=>verifyRelease(r));
 const t=structuredClone(r);t.signature.value=Buffer.alloc(64).toString("base64");assert.throws(()=>verifyRelease(t,trust));
});
test("tampered payload, publisher, compatibility or certification claims are rejected",()=>{
 const k=keys(),r=signRelease(candidate(),k.privateKey),trust={publicPem:k.publicKey,publisherId:author.id};
 for(const mutate of [t=>{t.payload.content=t.payload.content.replace("Original demonstration data.","Altered content.")},t=>{t.publisher.name="Different"},t=>{t.compatibility.protocolVersion=3},t=>{t.validation.deviceAccepted=true},t=>{t.plugin.name="Changed"}]){
  const t=structuredClone(r);mutate(t);assert.throws(()=>verifyRelease(t,trust));
 }
});
test("only monotonically increasing signed versions from the same publisher and key",()=>{
 const k=keys(),trust={publicPem:k.publicKey,publisherId:author.id},signed=v=>signRelease(candidate(v),k.privateKey);
 assert.equal(verifyUpgrade(signed("1.0.0"),signed("1.0.1"),trust),true);assert.equal(compareVersions("1.10.0","1.2.0"),1);
 assert.throws(()=>verifyUpgrade(signed("1.0.0"),signed("1.0.0"),trust));assert.throws(()=>verifyUpgrade(signed("2.0.0"),signed("1.9.0"),trust));
 assert.throws(()=>candidate("1.0"));assert.throws(()=>candidate("01.0.0"));
});
test("reject missing rights, unsafe payload and inconsistent filename",()=>{
 assert.throws(()=>prepare(JSON.stringify(sample()),{...author,rightsConfirmed:false}));
 const p=sample();p.records[0].script="bad";assert.throws(()=>prepare(JSON.stringify(p),author));
 const t=candidate();t.payload.filename="../evil";assert.throws(()=>verifyIntegrity(t));
});
test("web manifests enforce the current host policy; runtime is not certified",()=>{
 const manifest={schemaVersion:1,type:"web",id:"sample-web",name:"Sample",version:"1.0.0",entryUrl:"https://sample.vercel.app/index.html",games:["Example"],capabilities:["search","pin"],license:"Original"};
 assert.deepEqual(validateWebManifest(manifest),[]);assert.equal(prepare(JSON.stringify(manifest),author).validation.webRuntimeReviewed,false);
 for(const url of ["http://sample.vercel.app/index.html","https://sample.vercel.app.evil.test/index.html","https://sample.vercel.app/../a","https://sample.vercel.app/index.html?x=1","https://pokecartdex.vercel.app/index.html"])assert.ok(validateWebManifest({...manifest,entryUrl:url}).length);
 assert.ok(validateWebManifest({...manifest,capabilities:["pin"]}).length);
});
