import {readFileSync,writeFileSync,mkdirSync} from "node:fs";
import {dirname,resolve} from "node:path";
import {fileURLToPath} from "node:url";
import {buildDirectory} from "./directory.mjs";
const root=dirname(fileURLToPath(import.meta.url));
const config=JSON.parse(readFileSync(resolve(root,"registry.json"),"utf8"));
const safe=(p,pattern)=>{if(typeof p!=="string"||!pattern.test(p))throw Error("Invalid registry path");return p};
const publishers=config.publishers.map(p=>({...p,publicPem:readFileSync(resolve(root,"../publishing/trusted-publishers",safe(p.id,/^[a-z0-9][a-z0-9-]{1,47}$/)+".pem"),"utf8")}));
const releases=config.releases.map(p=>readFileSync(resolve(root,"../publishing/submissions",safe(p,/^[a-z0-9][a-z0-9.-]{0,150}\.json$/)),"utf8"));
const entries=buildDirectory({publishers,releases,revoked:config.revoked});
const out=resolve(root,"dist");mkdirSync(out,{recursive:true});
writeFileSync(resolve(out,"catalogue.json"),JSON.stringify({schemaVersion:1,entries,publishers,revoked:config.revoked},null,2));
for(const file of ["index.html","directory-ui.mjs"])writeFileSync(resolve(out,file),readFileSync(resolve(root,file)));
console.log("Directory built:",entries.length,"reviewed listings");

 // Native trust is anchored to the signed APK and this build-time verified registry.
 const nativeEntries=entries.map(e=>({id:e.id,version:e.version,type:e.type,publisher:e.publisher,sha256:e.sha256,payload:JSON.parse(e.release).payload.content}));
 if(nativeEntries.length>1000)throw Error("Native catalogue exceeds 1,000 listings");
 const native=JSON.stringify({schemaVersion:1,entries:nativeEntries},null,2)+"\n";
 if(Buffer.byteLength(native,"utf8")>16*1024*1024)throw Error("Native catalogue exceeds 16 MiB");
 const asset=resolve(root,"../../lemuroid-app/src/main/assets/cartlink-community-catalogue.json");
 if(process.argv.includes("--write-native")){mkdirSync(dirname(asset),{recursive:true});writeFileSync(asset,native)}
 else if(readFileSync(asset,"utf8")!==native)throw Error("Native catalogue stale: run npm run build:directory -- --write-native and review the asset");
 console.log("Native reviewed catalogue verified:",nativeEntries.length,"listings");
