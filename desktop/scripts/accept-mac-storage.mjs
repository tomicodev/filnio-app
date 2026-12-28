// Run on the configured Mac. Only the new, uniquely owned fixture directory is removed.
import assert from "node:assert/strict";
import crypto from "node:crypto";
import fs from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import {execFile} from "node:child_process";
import {promisify} from "node:util";
import {setTimeout as sleep} from "node:timers/promises";
import {createManagedStorage} from "../managed-storage.js";
const exec=promisify(execFile);
const cfg=JSON.parse(await fs.readFile(path.join(os.homedir(),".filnio","managed-storage.json"),"utf8"));
const control=createManagedStorage();
const dirName="FILNIO-QA-"+crypto.randomUUID(), folder=path.join(cfg.mountRoot,dirName);
const name=dirName+"/fixture.bin", file=path.join(cfg.mountRoot,name);
const data=crypto.randomBytes(512*1024), hash=crypto.createHash("sha256").update(data).digest("hex");
const quote=s=>"'"+s.replaceAll("'","'\\''")+"'";
const remotePath=cfg.remote.slice(cfg.remote.indexOf(":")+1)+"/"+name;
async function wait(check,label){
  for(let n=0;n<100;n++){if(await check())return;await sleep(500);}
  throw Error("timeout: "+label);
}
const snapshot=()=>control.snapshot(true);
const item=async()=>(await snapshot()).entries.find(x=>x.name===name);
await assert.rejects(control.action("evict",path.join(os.homedir(),"Library","CloudStorage","fixture")));
await fs.mkdir(folder);
try {
  await fs.writeFile(file,data,{flag:"wx"});
  await wait(async()=>{try {
    const r=await exec("/usr/bin/ssh",["-o","BatchMode=yes","-o","StrictHostKeyChecking=yes",cfg.sshAlias,"sha256sum "+quote(remotePath)]);
    return r.stdout.split(/\s/)[0]===hash;
  }catch{return false;}},"NAS writeback hash");
  console.log("Mounted write and independent NAS SHA-256 passed");
  await control.action("pin-folder",folder);
  await wait(async()=>{const e=await item(); return e?.pinned&&e.complete;},"folder retention");
  await assert.rejects(control.action("evict",file));
  await control.action("pin",file);
  await control.action("unpin-folder",folder);
  assert((await item()).pinned);
  await control.action("unpin",file);
  await wait(async()=>{try {await control.action("evict",file);return true;}catch{return false;}},"clean eviction");
  assert(!(await item())?.complete);
  await control.action("pin",file);
  await wait(async()=>(await item())?.complete,"rehydration");
  assert.equal(crypto.createHash("sha256").update(await fs.readFile(file)).digest("hex"),hash);
  console.log("Folder/file retention, protected eviction, release, refetch, hash and CloudStorage exclusion passed");
} finally {
  await control.action("unpin-folder",folder).catch(()=>{});
  await control.action("unpin",file).catch(()=>{});
  await fs.unlink(file).catch(e=>{if(e.code!=="ENOENT")throw e;});
  await fs.rmdir(folder);
}
