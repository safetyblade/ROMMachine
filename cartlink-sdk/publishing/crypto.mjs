import {createHash,createPrivateKey,createPublicKey,sign,verify,timingSafeEqual} from "node:crypto";
import {unsignedRelease,inspectRelease,signingText,checkUpgrade,MAX_RELEASE_BYTES} from "./release.mjs";

export const sha256=raw=>createHash("sha256").update(raw,"utf8").digest("hex");
function keyObject(pem){
 const key=createPublicKey(pem);
 if(key.asymmetricKeyType!=="ed25519")throw Error("Only Ed25519 publisher keys are supported.");
 return key;
}
export const fingerprint=pem=>createHash("sha256").update(keyObject(pem).export({type:"spki",format:"der"})).digest("hex");
export function prepare(raw,declaration){
 return unsignedRelease(raw,declaration,sha256(raw));
}
export function parseRelease(raw){
 if(Buffer.byteLength(raw,"utf8")>MAX_RELEASE_BYTES)throw Error("Release exceeds 16 MiB.");
 return inspectRelease(JSON.parse(raw));
}
export function verifyIntegrity(release){
 inspectRelease(release);
 const actual=Buffer.from(sha256(release.payload.content),"hex"),expected=Buffer.from(release.payload.sha256,"hex");
 if(!timingSafeEqual(actual,expected))throw Error("Payload SHA-256 mismatch.");
 return true;
}
export function signRelease(release,privatePem){
 verifyIntegrity(release);
 if(release.signature)throw Error("Already signed; create a new unsigned candidate instead.");
 const privateKey=createPrivateKey(privatePem);
 if(privateKey.asymmetricKeyType!=="ed25519")throw Error("Only Ed25519 publisher keys are supported.");
 const publicKey=createPublicKey(privateKey);
 const keyId=createHash("sha256").update(publicKey.export({type:"spki",format:"der"})).digest("hex");
 const value=sign(null,Buffer.from(signingText(release,keyId),"utf8"),privateKey).toString("base64");
 return {...release,signature:{algorithm:"Ed25519",keyId,value}};
}
export function verifyRelease(release,{publicPem,publisherId}={}){
 verifyIntegrity(release);
 if(!publicPem||!publisherId)throw Error("An independently trusted public key and publisher ID are required.");
 if(release.publisher.id!==publisherId)throw Error("Publisher identity mismatch.");
 if(!release.signature)throw Error("Unsigned release; integrity alone is not publisher authentication.");
 const key=keyObject(publicPem),id=fingerprint(publicPem);
 if(release.signature.keyId!==id)throw Error("Signing key fingerprint mismatch.");
 const sig=Buffer.from(release.signature.value,"base64");
 if(sig.length!==64||sig.toString("base64")!==release.signature.value||!verify(null,Buffer.from(signingText(release,id),"utf8"),key,sig))throw Error("Signature verification failed.");
 return {publisherId,keyId:id,pluginId:release.plugin.id,version:release.plugin.version,sha256:release.payload.sha256,signatureVerified:true,deviceAccepted:false};
}
export function verifyUpgrade(previous,next,trust){
 verifyRelease(previous,trust);verifyRelease(next,trust);return checkUpgrade(previous,next);
}
