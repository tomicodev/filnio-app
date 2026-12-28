// The same bounded, read-only preview pipeline is used for local and remote files.
async function readRange(url, offset, length, signal) {
  if (!length) return new Uint8Array();
  const response = await fetch(url, {headers:{Range:`bytes=${offset}-${offset+length-1}`}, signal});
  const stream = response.body?.getReader();
  if (!stream || !response.ok || (offset && response.status !== 206)) {
    await stream?.cancel();
    throw Error("指定した範囲を読み込めません。");
  }
  const bytes = new Uint8Array(length);
  let written = 0;
  try {
    while (written < length) {
      const {value,done} = await stream.read();
      if (done) break;
      const count = Math.min(value.length,length-written);
      bytes.set(value.subarray(0,count),written);
      written += count;
    }
  } finally { await stream.cancel().catch(()=>{}); }
  return bytes.subarray(0,written);
}

function decodeText(bytes) {
  if (bytes[0] === 255 && bytes[1] === 254) return new TextDecoder("utf-16le").decode(bytes);
  if (bytes[0] === 254 && bytes[1] === 255) return new TextDecoder("utf-16be").decode(bytes);
  try {
    const value = new TextDecoder("utf-8",{fatal:true}).decode(bytes, {stream:true});
    if (!/[\x00-\x08\x0b\x0e-\x1f]/.test(value)) return value;
  } catch {}
  return null;
}

function hexDump(bytes) {
  const result=[];
  for (let i=0;i<Math.min(bytes.length,512);i+=16) {
    const part=bytes.subarray(i,i+16);
    const hex=Array.from(part,b=>b.toString(16).padStart(2,"0").toUpperCase()).join(" ");
    const chars=Array.from(part,b=>b>=32 && b<=126 ? String.fromCharCode(b) : "·").join("");
    result.push(i.toString(16).padStart(6,"0")+"   "+hex.padEnd(47)+"   "+chars);
  }
  return result.join("\n");
}

async function zipPreview(entry,url,ext,signal) {
  const {Reader,ZipReader} = await import("/vendor/zip-native.js");
  class RangeReader extends Reader {
    size=entry.size;
    budget=24*1024*1024;
    async readUint8Array(index,length) {
      if (length>8*1024*1024 || (this.budget-=length)<0) throw Error("大きな書庫です");
      return readRange(url,index,length,signal);
    }
  }
  const reader=new ZipReader(new RangeReader(),{useWebWorkers:false});
  const entries=[];
  try {
    for await (const file of reader.getEntriesGenerator()) {
      entries.push(file);
      if (entries.length>=2000) break;
    }
    const byName=new Map(entries.map(f=>[f.filename,f]));
    async function xml(file) {
      const limit=2*1024*1024;
      if (!file || file.encrypted || file.uncompressedSize>limit) return null;
      const chunks=[];
      let count=0;
      await file.getData(new WritableStream({write(chunk) {
        if ((count+=chunk.length)>limit) throw Error("プレビュー上限に達しました");
        chunks.push(chunk);
      }}),{signal,useWebWorkers:false});
      const text=await new Blob(chunks).text();
      if (/<!DOCTYPE/i.test(text)) return null;
      const parsed=new DOMParser().parseFromString(text,"application/xml");
      return parsed.querySelector("parsererror") ? null : parsed;
    }
    const tags=(node,tag)=>node ? Array.from(node.getElementsByTagNameNS("*",tag)) : [];
    const runs=node=>tags(node,"t").map(t=>t.textContent).join("");
    if (ext==="docx" || ext==="pptx") {
      const slide=entries.filter(e=>/^ppt\/slides\/slide\d+\.xml$/.test(e.filename)).sort((a,b)=>a.filename.localeCompare(b.filename,undefined,{numeric:true}))[0];
      const doc=await xml(ext==="docx"?byName.get("word/document.xml"):slide);
      if (doc) return {layout:"page",title:ext==="docx"?"本文":"最初のスライド",text:tags(doc,"p").slice(0,400).map(runs).join("\n")};
    }
    if (["odt","ods","odp"].includes(ext)) {
      const doc=await xml(byName.get("content.xml"));
      if (doc) return {layout:"page",title:"本文",text:tags(doc,"p").slice(0,400).map(p=>p.textContent).join("\n")};
    }
    if (ext==="xlsx") {
      const sheet=entries.find(e=>/^xl\/worksheets\/sheet\d+\.xml$/.test(e.filename));
      const doc=await xml(sheet);
      const strings=tags(await xml(byName.get("xl/sharedStrings.xml")),"si").map(runs);
      if (doc) return {title:"シートの内容",text:tags(doc,"row").slice(0,80).map(row=>tags(row,"c").slice(0,24).map(c=>{
        const value=tags(c,"v")[0]?.textContent || "";
        return c.getAttribute("t")==="s" ? strings[Number(value)] ?? value : value || runs(c);
      }).join("\t")).join("\n")};
    }
    return {layout:"list",title:"収録ファイル",text:entries.slice(0,160).map(e=>e.filename).join("\n")+(entries.length>160?"\n…":"") || "空のアーカイブ"};
  } finally { await reader.close(); }
}

export async function inspectFile(entry,url,ext,signal) {
  if (!entry.size) return {title:"空のファイル",text:"0 B"};
  if (["zip","zipx","jar","epub","docx","pptx","xlsx","odt","ods","odp"].includes(ext)) {
    try { return await zipPreview(entry,url,ext,signal); } catch (error) { if (signal.aborted) throw error; }
  }
  const bytes=await readRange(url,0,Math.min(entry.size,32768),signal);
  const text=decodeText(bytes);
  if (text!==null) return {title:entry.size>bytes.length?"テキスト · 先頭32 KiB":"テキスト",text};
  return {title:"バイナリ · 先頭 "+Math.min(bytes.length,512)+" B",text:hexDump(bytes)};
}
