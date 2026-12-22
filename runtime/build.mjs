import {build} from "esbuild";
import {readFileSync,writeFileSync} from "node:fs";
import {fileURLToPath} from "node:url";
import {resolve} from "node:path";
process.chdir(fileURLToPath(new URL(".",import.meta.url)));
const target=resolve(process.argv[2]||"../app/src/main/assets");
await build({absWorkingDir:process.cwd(),entryPoints:["bridge.js"],bundle:true,platform:"browser",format:"iife",target:"chrome85",
    minify:true,legalComments:"inline",outfile:resolve(target,"tools.js")});
const deps=["@noble/ciphers","@noble/hashes","buffer","ieee754","base64-js","fflate"];
const licenses=deps.map(name=>{
    const dir="node_modules/"+name;
    return name+" "+JSON.parse(readFileSync(dir+"/package.json","utf8")).version+"\n\n"+readFileSync(dir+"/LICENSE","utf8");
});
writeFileSync(resolve(target,"THIRD_PARTY.txt"),licenses.join("\n\n"));
