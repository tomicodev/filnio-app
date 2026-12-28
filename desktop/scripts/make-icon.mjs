import fs from "node:fs/promises";
import path from "node:path";
import {fileURLToPath} from "node:url";
import {Resvg} from "@resvg/resvg-js";

const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),"..");
const mark=await fs.readFile(path.join(root,"public/filnio-mark.svg"),"utf8");
const inside=mark.replace(/^.*?<svg[^>]*>/s,"").replace(/<\/svg>\s*$/,"");
const svg=`<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" viewBox="0 0 512 512" width="512" height="512">
<defs><linearGradient id="tile" x2=".8" y2="1"><stop stop-color="#263d5c"/><stop offset="1" stop-color="#101b30"/></linearGradient></defs>
<rect x="28" y="30" width="456" height="456" rx="102" fill="url(#tile)"/>
<rect x="29" y="31" width="454" height="454" rx="101" fill="none" stroke="#4c6986" stroke-width="2"/>
<svg x="96" y="66" width="320" height="380" viewBox="-46 -24 410 460">${inside}</svg></svg>`;
const sizes=[16,24,32,48,64,128,256,512,1024];
const images=new Map(sizes.map(size=>[size,new Resvg(svg,{fitTo:{mode:"width",value:size}}).render().asPng()]));
const output=path.join(root,"build");
await fs.mkdir(output,{recursive:true});
await fs.writeFile(path.join(output,"icon.png"),images.get(1024));
await fs.writeFile(path.join(root,"public/icon.png"),images.get(256));
const icoSizes=sizes.filter(size=>size<=256);
const header=Buffer.alloc(6+16*icoSizes.length);
header.writeUInt16LE(1,2);
header.writeUInt16LE(icoSizes.length,4);
let offset=header.length;
for (const [i,size] of icoSizes.entries()) {
  const at=6+i*16, image=images.get(size);
  header[at]=header[at+1]=size%256;
  header.writeUInt16LE(1,at+4); header.writeUInt16LE(32,at+6);
  header.writeUInt32LE(image.length,at+8); header.writeUInt32LE(offset,at+12);
  offset+=image.length;
}
await fs.writeFile(path.join(output,"icon.ico"),Buffer.concat([header,...icoSizes.map(s=>images.get(s))]));
const chunks=Object.entries({icp4:16,icp5:32,icp6:64,ic07:128,ic08:256,ic09:512,ic10:1024}).map(([id,size])=>{
  const data=images.get(size), prefix=Buffer.alloc(8);
  prefix.write(id); prefix.writeUInt32BE(data.length+8,4);
  return Buffer.concat([prefix,data]);
});
const icns=Buffer.alloc(8);
icns.write("icns"); icns.writeUInt32BE(8+chunks.reduce((n,b)=>n+b.length,0),4);
await fs.writeFile(path.join(output,"icon.icns"),Buffer.concat([icns,...chunks]));
