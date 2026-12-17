import {readFileSync,writeFileSync,mkdirSync,statSync} from "node:fs";
import {resolve,join} from "node:path";
import {generateKeyPairSync} from "node:crypto";
import {prepare,parseRelease,signRelease,verifyRelease,verifyUpgrade,fingerprint} from "./crypto.mjs";
import {MAX_RELEASE_BYTES} from "./release.mjs";

const help=`CARTLINK publishing tools
  prepare <plugin.json> <publisher.json> <release.json>
  keygen <private.pem> <public.pem>
  sign <release.json> <private.pem> <signed.json>
  verify <signed.json> <public.pem> <publisher-id>
  upgrade <previous.json> <next.json> <public.pem> <publisher-id>
  distribute <signed.json> <public.pem> <publisher-id> <output-directory>
  extract <signed.json> <public.pem> <publisher-id> <plugin.json>
All output files are created exclusively. No automatic upload or installation.
`;
const read=(file,max=MAX_RELEASE_BYTES)=>{if(statSync(file).size>max)throw Error("File exceeds size limit: "+file);return readFileSync(file,"utf8")};
const write=(file,text,mode=0o644)=>writeFileSync(file,text,{flag:"wx",mode});
const json=o=>JSON.stringify(o,null,2)+"\n";
const load=file=>parseRelease(read(file));
function trust(key,id){return {publicPem:read(key,16384),publisherId:id}}
function main([cmd,...args]){
 const arity={prepare:3,keygen:2,sign:3,verify:3,upgrade:4,distribute:4,extract:4};
 if(cmd==="help"||!cmd){console.log(help);return}
 if(args.length!==arity[cmd])throw Error(help);
 switch(cmd){
 case "prepare":{const [payload,author,out]=args;const release=prepare(read(payload,2*1024*1024),JSON.parse(read(author,8192)));write(out,json(release));console.log("Contract-validated unsigned candidate created; not certified.");break}
 case "keygen":{const [priv,pub]=args;const keys=generateKeyPairSync("ed25519",{privateKeyEncoding:{type:"pkcs8",format:"pem"},publicKeyEncoding:{type:"spki",format:"pem"}});write(priv,keys.privateKey,0o600);write(pub,keys.publicKey);console.log("Public key fingerprint:",fingerprint(keys.publicKey));break}
 case "sign":{const [input,key,out]=args;write(out,json(signRelease(load(input),read(key,16384))));console.log("Signed candidate; independent reviewer approval still required.");break}
 case "verify":{const [input,key,id]=args;console.log(json(verifyRelease(load(input),trust(key,id))));break}
 case "upgrade":{const [previous,next,key,id]=args;verifyUpgrade(load(previous),load(next),trust(key,id));console.log("Verified publisher and increasing version.");break}
 case "extract":{const [input,key,id,out]=args;const release=load(input);verifyRelease(release,trust(key,id));write(out,release.payload.content);console.log("Verified original installable manifest extracted.");break}
 case "distribute":{const [input,key,id,output]=args;const release=load(input);const receipt=verifyRelease(release,trust(key,id));const dir=resolve(output,release.plugin.id,release.plugin.version);mkdirSync(dir,{recursive:true});write(join(dir,release.payload.filename),release.payload.content);write(join(dir,"release.json"),json(release));write(join(dir,"verification.json"),json(receipt));write(join(dir,"SHA256SUMS"),release.payload.sha256+"  "+release.payload.filename+"\n");console.log("Distribution directory prepared:",dir);break}
 }
}
try{main(process.argv.slice(2))}catch(e){console.error(e.message);process.exitCode=1}
