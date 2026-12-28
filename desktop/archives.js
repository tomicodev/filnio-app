import fs from "node:fs/promises";
import {Readable, Writable} from "node:stream";
import {ZipWriter} from "@zip.js/zip.js";
import {createReadStream, createWriteStream, existsSync, readFileSync} from "node:fs";
import os from "node:os";
import path from "node:path";
import {spawn} from "node:child_process";
import {pipeline} from "node:stream/promises";
import tar from "tar-stream";

export const archiveSuffix = /\.(?:tar\.(?:gz|bz2|xz|zst)|tgz|tbz2?|txz|tzst|tar|zipx?|7z|rar|cab|cpio)$/i;

function toolConfigFile() { return path.join(os.homedir(),".filnio","archive-tool.json"); }
export async function setArchiveTool(file) {
  if (file !== null && (!path.isAbsolute(file) || !/^(bsd)?tar(\.exe)?$/i.test(path.basename(file)))) throw new Error("libarchiveのbsdtarを選択してください。");
  const config=toolConfigFile();
  await fs.mkdir(path.dirname(config),{recursive:true});
  if (!file) { await fs.rm(config,{force:true}); return; }
  const temp=await fs.mkdtemp(path.join(path.dirname(config),".archive-tool-"));
  try {
    await fs.writeFile(path.join(temp,"config"),JSON.stringify({file}),{mode:0o600});
    await fs.rename(path.join(temp,"config"),config);
  } finally { await fs.rm(temp,{recursive:true,force:true}); }
}
export function archiveTool() {
  try {
    const {file}=JSON.parse(readFileSync(toolConfigFile(),"utf8"));
    if (file && path.isAbsolute(file) && existsSync(file)) return file;
  } catch {}
  const candidates = process.platform === "win32" ?
    [path.join(os.homedir(), ".filnio", "addons", "libarchive", "bsdtar.exe"), path.join(process.env.SystemRoot, "System32", "tar.exe")] :
    [path.join(os.homedir(), ".filnio", "addons", "libarchive", "bsdtar"), "/opt/homebrew/opt/libarchive/bin/bsdtar", "/usr/local/opt/libarchive/bin/bsdtar", "/usr/bin/bsdtar", ...(process.platform === "darwin" ? ["/usr/bin/tar"] : [])];
  const tool = candidates.find(existsSync);
  if (!tool) throw new Error("展開にはlibarchiveのbsdtarが必要です。");
  return tool;
}

function components(name) {
  if (typeof name !== "string" || name.startsWith("/") || name.includes("\\")) throw new Error("保存できないパスが含まれています。");
  const names = name.split("/").filter(part => part && part !== ".");
  if (names.some(part => part === ".." || /[:<>|"?*\x00-\x1f]/.test(part) || /[ .]$/.test(part) ||
      /^(con|prn|aux|nul|com[1-9]|lpt[1-9])(?:\.|$)/i.test(part))) throw new Error("保存できないファイル名が含まれています。");
  return names;
}

// One selection per archive. Never follow a directory link or replace an existing output.
export async function createArchive(sources,filename) {
  if (!Array.isArray(sources) || !sources.length || !sources.every(s=>typeof s==="string" && path.isAbsolute(s)))
    throw Error("圧縮するファイルを選択してください。");
  const items=sources.map(s=>path.resolve(s)), parent=path.dirname(items[0]);
  if (new Set(items).size!==items.length || items.some(s=>s===parent || path.dirname(s)!==parent))
    throw Error("同じフォルダの項目を選択してください。");
  if (typeof filename!=="string" || !/\.zip$/i.test(filename) || filename=== ".zip" ||
      filename.includes("/") || components(filename).length!==1)
    throw Error("ZIPの名前を確認してください。");
  const destination=path.join(parent,filename);
  if (await fs.lstat(destination).then(()=>true,e=>{ if (e.code==="ENOENT") return false; throw e; }))
    throw Error("同名の項目があります。別の名前を指定してください。");
  const staging=await fs.mkdtemp(path.join(parent,".filnio-zip-"));
  const temp=path.join(staging,"archive.part");
  const file=await fs.open(temp,"wx",0o600).catch(async e=>{await fs.rmdir(staging);throw e;});
  const output=file.createWriteStream();
  const closed=new Promise(resolve=>output.once("close",resolve));
  let total=0,files=0;
  try {
    const writer=new ZipWriter(Writable.toWeb(output),{useWebWorkers:false});
    async function add(source) {
      if (++total>500000) throw Error("圧縮する項目が多すぎます。");
      const rel=path.relative(parent,source).split(path.sep).join("/");
      components(rel);
      const st=await fs.lstat(source);
      if (st.isDirectory()) {
        await writer.add(rel+"/",null,{directory:true,lastModDate:st.mtime});
        for (const entry of await fs.readdir(source)) await add(path.join(source,entry));
      } else if (st.isFile()) {
        await writer.add(rel,Readable.toWeb(createReadStream(source)),{lastModDate:st.mtime});
        const end=await fs.lstat(source);
        if (end.size!==st.size || end.mtimeMs!==st.mtimeMs || end.ino!==st.ino)
          throw Error("圧縮中に元ファイルが変更されました。");
        files++;
      } else throw Error("リンクまたは特殊ファイルが含まれています。");
    }
    for (const source of items) await add(source);
    await writer.close();
    await closed;
    await fs.copyFile(temp,destination,fs.constants.COPYFILE_EXCL);
    return {destination,files};
  } finally {
    output.destroy();
    await closed;
    await fs.unlink(temp).catch(()=>{});
    await fs.rmdir(staging).catch(()=>{});
  }
}

export async function extractArchive(source) {
  if (!path.isAbsolute(source) || !archiveSuffix.test(source) || !(await fs.stat(source)).isFile()) throw new Error("対応するアーカイブを選択してください。");
  const base = path.basename(source).replace(archiveSuffix, "") || "Archive";
  if (!components(base).length) throw new Error("展開先の名前が不正です。");
  const parent = path.dirname(source), destination = path.join(parent, base);
  const tool = archiveTool();
  if (await fs.lstat(destination).then(()=>true, e=>{if(e.code==="ENOENT")return false; throw e;})) throw new Error("同名の展開先がすでにあります。");
  const staging = await fs.mkdtemp(path.join(parent, ".filnio-unpack-"));
  let reserved = false;
  try {
    // libarchive decodes to stdout. Only our writer creates regular files or directories.
    const child = spawn(tool, ["-cf","-","--format","pax","@"+source], {stdio:["ignore","pipe","pipe"],windowsHide:true,env:{...process.env,COPYFILE_DISABLE:"1"}});
    child.stderr.resume();
    const decoder = tar.extract();
    const exit = new Promise((ok,no) => {
      child.on("error",no);
      child.on("close",code => code===0 ? ok() : no(new Error("形式・暗号化・破損のため展開できません。")));
    });
    let count = 0, files = 0;
    decoder.on("entry", (header, input, next) => {
      async function write() {
        if (++count > 500000) throw new Error("1アーカイブの項目数の上限を超えました。");
        if (!["file","directory"].includes(header.type)) throw new Error("リンクまたは特殊ファイルを含むため展開を中止しました。");
        const parts = components(header.name);
        const output = path.join(staging, ...parts);
        if (header.type === "directory") {
          await fs.mkdir(output,{recursive:true});
          input.resume();
        } else {
          if (!parts.length) throw new Error("ファイル名がありません。");
          const space = await fs.statfs(staging);
          if (header.size > space.bavail * space.bsize) throw new Error("展開先の空き容量が足りません。");
          await fs.mkdir(path.dirname(output),{recursive:true});
          await pipeline(input,createWriteStream(output,{flags:"wx",mode:0o600}));
          files++;
        }
      }
      write().then(() => next(), err => decoder.destroy(err));
    });
    const streamed = pipeline(child.stdout,decoder);
    try { await Promise.all([exit,streamed]); }
    finally { child.kill(); await Promise.allSettled([exit,streamed]); }
    if (process.platform !== "win32") {
      await fs.mkdir(destination,{mode:0o700});
      reserved = true;
    }
    await fs.rename(staging,destination);
    return {destination,files};
  } catch (error) {
    if(reserved) await fs.rmdir(destination).catch(()=>{});
    throw error;
  } finally {
    await fs.rm(staging,{recursive:true,force:true});
  }
}
