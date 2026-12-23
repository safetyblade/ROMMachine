import {readFileSync,writeFileSync,mkdirSync} from "node:fs";
import {fileURLToPath} from "node:url";
import {resolve,dirname} from "node:path";
const root=dirname(fileURLToPath(import.meta.url));
const read=p=>readFileSync(resolve(root,p),"utf8");
const strip=s=>s.replace(/^import .*;\s*$/gm,"").replace(/^export /gm,"");
export function buildHtml(){
 const sdk=strip(read("../cartlink.mjs"));
 const model=strip(read("model.mjs")).replace("const bytes=s=>","const packBytes=s=>").replace(/\bbytes\(/g,"packBytes(");
 const release=strip(read("../publishing/release.mjs"));
 const raw=JSON.stringify(JSON.parse(read("../example-interactive-pack.json")));
 const example="const bundledExample="+raw+";\n";
 const ui=strip(read("creator.mjs")).replace('const r=await fetch("../example-interactive-pack.json");if(!r.ok)throw Error("Example file unavailable.");replacePack(parsePack(await r.text()));','replacePack(parsePack(JSON.stringify(bundledExample)));');
 if(ui.includes("await fetch("))throw Error("Unresolved example fetch");
 const script=[sdk,model,release,example,ui].join("\n").replace(/<\/script/gi,"<\\/script");
 const html=read("index.html").replace('<link rel="stylesheet" href="./creator.css">',()=>"<style>"+read("creator.css")+"</style>").replace('<script type="module" src="./creator.mjs"></script>',()=>"<script>"+script+"</script>");
 if(html.includes('src="./creator.mjs"')||html.includes('href="./creator.css"'))throw Error("Bundle replacement failed");
 return html;
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)){
 const out=resolve(root,"dist");mkdirSync(out,{recursive:true});writeFileSync(resolve(out,"index.html"),buildHtml());writeFileSync(resolve(out,"cartlink-creator.html"),buildHtml());console.log("Built creator/dist/cartlink-creator.html");
}
