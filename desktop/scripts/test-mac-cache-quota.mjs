// Exercise the shipped engine with a disposable upstream and the production VFS mode.
import assert from "node:assert/strict";
import {spawn} from "node:child_process";
import crypto from "node:crypto";
import {once} from "node:events";
import fs from "node:fs/promises";
import net from "node:net";
import os from "node:os";
import path from "node:path";
import {setTimeout as delay} from "node:timers/promises";
const engine = process.argv[2];
if (!engine || process.platform !== "darwin") throw Error("Pass the packaged Mac engine path");
const dir = await fs.mkdtemp(path.join(os.tmpdir(),"filnio-quota-"));
const upstream = path.join(dir,"source");
const user = "fixture", password = crypto.randomBytes(24).toString("hex");
const headers = {Authorization:"Basic " + Buffer.from(user + ":" + password).toString("base64")};
const fsName = "quota:", MiB = 1024 * 1024;
async function port() {
  const server = net.createServer();
  server.listen(0,"127.0.0.1"); await once(server,"listening");
  const selected = server.address().port;
  await new Promise(resolve => server.close(resolve));
  return selected;
}
const dav = await port();
let rc = await port();
while (rc === dav) rc = await port();
const endpoint = p => "http://127.0.0.1:" + p + "/";
let child, stopped;
function start() {
  child = spawn(engine,["serve","webdav",fsName,"--config",path.join(dir,"engine.conf"),"--addr","127.0.0.1:"+dav,
    "--rc","--rc-addr","127.0.0.1:"+rc,"--cache-dir",path.join(dir,"cache"),"--vfs-cache-mode","full",
    "--vfs-cache-max-size","3Mi","--vfs-cache-max-age","24h","--vfs-cache-poll-interval","1s","--vfs-read-ahead","0"],
    {env:{...process.env,FILNIO_MANAGED_CACHE:"1",RCLONE_USER:user,RCLONE_PASS:password,RCLONE_RC_USER:user,RCLONE_RC_PASS:password},stdio:"ignore"});
  stopped = once(child,"close");
}
async function stop() {
  if (child && child.exitCode === null && !child.signalCode) child.kill();
  if (stopped) await stopped;
}
async function control(method, body={}) {
  const res = await fetch(endpoint(rc)+method,{method:"POST",redirect:"error",headers:{...headers,"Content-Type":"application/json"},
    body:JSON.stringify({fs:fsName,...body}),signal:AbortSignal.timeout(3000)});
  if (!res.ok) throw Error(method + " HTTP " + res.status);
  return res.json();
}
async function until(test, label) {
  let last;
  for (let i=0;i<100;i++) {
    try { if (await test()) return; } catch(error) { last = error; }
    await delay(200);
  }
  throw Error(label + (last ? " (" + last.message + ")" : ""));
}
const digest = data => crypto.createHash("sha256").update(data).digest("hex");
const hashes = new Map();
try {
  await fs.mkdir(upstream);
  await fs.writeFile(path.join(dir,"engine.conf"),"[quota]\ntype = filnio\nremote = "+upstream+"\n",{mode:0o600});
  for (const [name,size] of [["kept",1],["first",2],["second",2],["third",2]]) {
    const data = crypto.randomBytes(size*MiB);
    hashes.set(name,digest(data)); await fs.writeFile(path.join(upstream,name),data);
  }
  start();
  const status = () => control("filnio/status");
  await until(status,"start");
  assert.equal((await fetch(endpoint(dav)+"kept")).status,401);
  assert.equal((await fetch(endpoint(rc)+"filnio/status",{method:"POST"})).status,401);
  await control("filnio/pin",{name:"kept"});
  const pinned = s => s.entries.some(e=>e.name==="kept" && e.pinned && e.complete);
  await until(async()=>pinned(await status()),"pin fetch");
  for (const name of ["first","second","third"]) {
    const res = await fetch(endpoint(dav)+name,{headers});
    assert.equal(res.status,200);
    assert.equal(digest(Buffer.from(await res.arrayBuffer())),hashes.get(name));
  }
  await until(async()=>{
    const s = await status(), stats = await control("vfs/stats");
    const ordinary = s.entries.filter(e=>e.name!=="kept" && e.complete);
    return pinned(s) && ordinary.length <= 1 && stats.diskCache.bytesUsed <= 3*MiB;
  },"automatic quota eviction with retained file");
  await stop(); start();
  await until(async()=>pinned(await status()),"retention after restart");
  for (const [name,hash] of hashes) assert.equal(digest(await fs.readFile(path.join(upstream,name))),hash);
  console.log("PASS 7 MiB read under 3 MiB budget, automatic eviction, retained file and restart, upstream hashes");
} finally {
  await stop();
  await fs.rm(dir,{force:true,recursive:true});
}
