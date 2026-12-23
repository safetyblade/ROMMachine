// Generate a self-contained release of the exporter for each standalone repository.
import fs from 'node:fs'
import path from 'node:path'
const read=p=>fs.readFileSync(new URL(p,import.meta.url),'utf8')
const strip=s=>s.replace(/^import .*;\s*$/gm,"").replace(/^export /gm,"")
for(const product of ['splitrecord','arcade-scores','trackrecords','deckbench']){
 const dir=path.resolve(process.argv[2],product)
 fs.copyFileSync(new URL("check-pack.mjs",import.meta.url),path.join(dir,"check-cartlink-pack.mjs"))
 const snapshot=product==='splitrecord'?'reference-v1.json':'cartlink/data.json'
 const licence=product==='trackrecords'?fs.readFileSync(path.join(dir,"cartlink/geometry-license.txt"),"utf8"):""
 const script=["'use strict';","const product="+JSON.stringify(product)+",snapshot="+JSON.stringify(snapshot)+",licence="+JSON.stringify(licence)+";",strip(read("../cartlink.mjs")),strip(read("../creator/model.mjs")).replace("const bytes=s=>","const packBytes=s=>").replace(/\bbytes\(/g,"packBytes("),strip(read("content.mjs")),read("ui.js")].join("\n").replace(/<\/script/gi,"<\\/script")
 const out=read("export.html").replace("/*bundle*/",()=>script)
 fs.writeFileSync(path.join(dir,product==='splitrecord'?'public':'','cartlink-export.html'),out)
}
