// Run from a product repository after npm run build. Test the actual shipped adapter.
import fs from 'node:fs'
import assert from 'node:assert/strict'
const html=fs.readFileSync("dist/cartlink-export.html","utf8")
const code=html.split("<script>")[1].split("const el=id=>")[0]
const api=code+"\nexport {product,snapshot,licence,publicCatalogue,partition,parsePack,hashKey}"
const {product,snapshot,licence,publicCatalogue,partition,parsePack,hashKey}=await import("data:text/javascript;base64,"+Buffer.from(api).toString("base64"))
const raw=fs.readFileSync("dist/"+snapshot,"utf8")
const data=JSON.parse(raw)
const revision=(data.revision||"catalogue-"+data.version)+"-"+hashKey(raw)
const editions=publicCatalogue(product,data)
const groups=editions.flatMap(e=>e.records)
const ids=groups.flatMap(g=>g.rows.map(r=>r.id))
assert.equal(new Set(ids).size,ids.length)
const files=partition(product,editions,"1.0.0",revision,undefined,licence)
const rows=files.flatMap(x=>parsePack(x.raw).records).filter(r=>!r.id.startsWith("geometry-"))
assert.deepEqual(rows.map(r=>r.id),ids)
assert.throws(()=>publicCatalogue(product,{...data,games:[data.games[0],data.games[0]]}))
console.log(product,revision,data.games.length,"games",editions.length,"editions",rows.length,"records",files.length,"packs")
for(const category of new Set(groups.map(r=>r.category))){
 const selected=groups.filter(r=>r.category===category)
 console.log(category,selected.length,"groups in",new Set(selected.map(g=>g.rows[0].editionId)).size,"editions")
}
