// Disposable directory and metadata-only requests, no provider account required.
import assert from "node:assert/strict";
import fs from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import {setTimeout as delay} from "node:timers/promises";
import {searchDirectory} from "../search-worker.js";
import {startFILNIOServer} from "../app-server.js";

const home = await fs.mkdtemp(path.join(os.tmpdir(),"filnio-search-"));
process.env.HOME = process.env.USERPROFILE = home;
const root = path.join(home,"media");
const nested = path.join(root,"日本語","2026","raw");
const api = await startFILNIOServer({searchRunner:searchDirectory,host:"127.0.0.1",port:0});
const request = (body,signal) => fetch(api.url + "/api/local/search",{
  method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(body),signal
});
const read = async body => {
  const response = await request(body);
  assert.equal(response.status,200);
  assert.match(response.headers.get("content-type"),/application\/x-ndjson/);
  const packets = (await response.text()).trim().split("\n").map(line=>JSON.parse(line));
  assert.equal(packets[0].done,false);
  assert.equal(packets.at(-1).done,true);
  return {...packets.at(-1),entries:packets.flatMap(p=>p.entries)};
};

const opendir = fs.opendir;
const readFile = fs.readFile;
try {
  await fs.mkdir(nested,{recursive:true});
  for (const folder of [root,nested]) await fs.writeFile(path.join(folder,"Clip.MOV"),"fixture");
  await fs.writeFile(path.join(nested,"Cafe\u0301.mp4"),"fixture");
  await fs.mkdir(path.join(nested,"clip-exports"));
  await fs.symlink(root,path.join(nested,"loop"),process.platform === "win32" ? "junction" : "dir");

  for (const invalid of [{path:root,query:"  "},{path:"relative",query:"clip"},{path:root,query:"clip",recursive:1}]) {
    const response = await request(invalid);
    assert.equal(response.status,400);
    await response.text();
  }
  let reads = 0;
  fs.readFile = async (file,...rest) => {
    if (String(file).startsWith(root + path.sep)) reads++;
    return readFile(file,...rest);
  };
  const isolated = await startFILNIOServer({host:"127.0.0.1",port:0});
  try {
    const query = await fetch(isolated.url + "/api/local/search",{
      method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({path:root,query:"clip"})});
    const report = (await query.text()).trim().split("\n").map(line=>JSON.parse(line)).at(-1);
    assert.equal(report.matched,3);
    assert(report.done && !report.error);
  } finally {await isolated.close();}
  const tree = await read({path:root,query:"  cLip "});
  assert.equal(tree.matched,3);
  assert.equal(tree.entries.length,3);
  assert(tree.entries.every(entry=>Number.isFinite(Date.parse(entry.modifiedAt))));
  assert(tree.entries.some(entry=>entry.relativeParent === path.relative(root,nested)));
  assert.deepEqual(tree.entries.filter(e=>e.type==="file").map(e=>e.parent),[root,nested]);
  assert.equal(tree.entries.find(e=>e.type==="directory").name,"clip-exports");
  assert.equal(tree.skipped,0);
  assert.equal(tree.limit,"");
  assert.equal((await read({path:root,query:"clip",recursive:false})).matched,1);
  assert.equal((await read({path:root,query:"café"})).matched,1);
  assert.equal((await read({path:root,query:"not-here"})).matched,0);
  assert((await read({path:path.join(root,"not-here"),query:"clip"})).error);
  assert.equal(reads,0,"no file payload read");

  const large = path.join(home,"large");
  await fs.mkdir(large);
  for (let i=0;i<510;i+=30) {
    await Promise.all(Array.from({length:30},(_,n)=>fs.writeFile(path.join(large,"item-"+(i+n)),"")));
  }
  const capped = await read({path:large,query:"item"});
  assert.equal(capped.entries.length,500);
  assert(capped.limit);
  const expanded = await read({path:large,query:"item",extended:true});
  assert.equal(expanded.entries.length,510);
  assert.equal(expanded.limit,"");
  assert.equal(new Set(expanded.entries.map(e=>e.path)).size,510);

  // Release the first directory read only after closing the HTTP stream.
  const controller = new AbortController();
  let release, visits = 0;
  const gate = new Promise(resolve=>{release=resolve;});
  fs.opendir = async (folder,...rest)=>{
    visits++;
    if (folder===root) await gate;
    return opendir(folder,...rest);
  };
  try {
    const response = await request({path:root,query:"clip"},controller.signal);
    const reader = response.body.getReader();
    assert.equal((await reader.read()).done,false);
    controller.abort();
    await reader.cancel().catch(()=>{});
    await delay(60);
  } finally {
    release();
  }
  await delay(100);
  assert.equal(visits,1,"stopped before descending into child folders");
  // A blocked provider must not hold the response open beyond the time limit.
  const schedule = globalThis.setTimeout;
  let unblock;
  const slow = new Promise(resolve=>{unblock=resolve;});
  let late;
  fs.opendir = async (folder,...rest)=>{
    if (folder===root) await slow;
    late = await opendir(folder,...rest);
    return late;
  };
  globalThis.setTimeout = (callback,ms,...args)=>schedule(callback,ms===60000?75:ms,...args);
  try {
    const partial = await read({path:root,query:"clip"});
    assert.match(partial.limit,/制限時間/);
    assert.equal(partial.scanned,0);
  } finally {
    globalThis.setTimeout = schedule;
    unblock();
  }
  await delay(100);
  assert(late);
  await assert.rejects(async()=>late.read(),{code:"ERR_DIR_CLOSED"});
  console.log("PASS provider stall deadline and late handle cleanup");
  console.log("PASS recursive and single-level names, duplicate paths, Unicode, link cycles, metadata-only, cap, cancellation");
} finally {
  fs.opendir = opendir;
  fs.readFile = readFile;
  await api.close();
  await fs.rm(home,{recursive:true,force:true});
}
