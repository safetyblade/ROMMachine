import {test} from "node:test";
import assert from "node:assert/strict";
import {generateKeyPairSync} from "node:crypto";
import {prepare,signRelease,fingerprint} from "../publishing/crypto.mjs";
import {buildDirectory,searchDirectory,updateStatus} from "./directory.mjs";
const {privateKey,publicKey}=generateKeyPairSync("ed25519",{privateKeyEncoding:{type:"pkcs8",format:"pem"},publicKeyEncoding:{type:"spki",format:"pem"}});
const author={id:"test-publisher",name:"Test Publisher",source:"Original fixture",rightsConfirmed:true,notes:"Fixture"};
const publisher={id:author.id,publicPem:publicKey,keyId:fingerprint(publicKey)};
const pack={schemaVersion:1,type:"data",id:"pack-test",name:"Example guide",version:"1.0.0",games:["Example Game"],license:"Original",records:[{id:"a",title:"Guide",category:"Reference",body:"Original fixture"}]};
const release=(version="1.0.0")=>JSON.stringify(signRelease(prepare(JSON.stringify({...pack,version}),author),privateKey));
const build=(releases,revoked=[])=>buildDirectory({publishers:[publisher],releases,revoked});
test("verified latest release, exact game filtering and publisher search",()=>{
 const rows=build([release("1.10.0"),release("1.2.0")]);
 assert.equal(rows.length,1);assert.equal(rows[0].version,"1.10.0");
 assert.equal(searchDirectory(rows,{query:"publisher",game:"example game",type:"data"}).length,1);
 assert.equal(searchDirectory(rows,{game:"Example"}).length,0);
});
test("revocation blocks latest release without falling back to older version",()=>{
 for(const key of ["pack-test","pack-test@2.0.0","publisher:test-publisher"])assert.deepEqual(build([release(),release("2.0.0")],[key]),[]);
});
test("reject duplicate, tampered or untrusted submissions",()=>{
 const raw=release();assert.throws(()=>build([raw,raw]));
 const changed=JSON.parse(raw);changed.publisher.name="Impersonated";assert.throws(()=>build([JSON.stringify(changed)]));
 assert.throws(()=>buildDirectory({publishers:[],releases:[raw]}));
});
test("update detection requires same publisher and key and never offers a downgrade",()=>{
 const e=build([release("2.0.0")])[0],old={publisherId:e.publisherId,keyId:e.keyId,version:"1.0.0"};
 assert.equal(updateStatus(e,old),"update-available");
 assert.equal(updateStatus(e,{...old,version:"3.0.0"}),"installed-newer");
 assert.equal(updateStatus(e,{...old,keyId:"different"}),"trust-review");
 assert.equal(updateStatus(e,null),"not-installed");
});
test("empty reviewed registry produces no fictional listings",()=>assert.deepEqual(buildDirectory({publishers:[],releases:[]}),[]));
