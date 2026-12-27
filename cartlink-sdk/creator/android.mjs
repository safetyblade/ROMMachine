// Package the same offline Creator. The Android host owns review, file access and export.
import {buildHtml} from "./build.mjs";
import {readFileSync,writeFileSync} from "node:fs";
const path=new URL("../../lemuroid-app/src/main/assets/cartlink-creator.html",import.meta.url);
const page=buildHtml()
  .replace("<head>",`<head><meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'"><style>#export,.manifest .actions,section[aria-labelledby="publishing-title"],.validation .muted{display:none!important}body>header{position:static!important}</style>`)
  .replace("localStorage.getItem(storageKey)","null")
  .replace('localStorage.setItem(storageKey,raw);$("draft-state").textContent="Saved locally"','$("draft-state").textContent="Editing · export or review before leaving"')
  .replace('Local draft','Unsaved draft');
if(page.includes("localStorage") || page.includes('src="./')) throw Error("Creator must be self-contained");
if(process.argv.includes("--write"))writeFileSync(path,page);
else if(readFileSync(path,"utf8")!==page)throw Error("Refresh the Android Creator with node creator/android.mjs --write");
