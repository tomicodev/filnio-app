import assert from "node:assert/strict";
import fs from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import {fileURLToPath} from "node:url";
import test from "node:test";
import {planBatchRename, runBatchRename} from "../public/batch-rename.js";

const select = (...names) => names.map(name => ({name,type:"file"}));
const numbered = {mode:"prefix",start:1,digits:2};
const replace = (find,replacement) => ({mode:"replace",find,replacement});

test("preview preserves view order, extensions and literal replacement text",()=>{
  const items = [...select("景色.MOV","a.b.txt",".env"),{name:"素材.2",type:"directory"}];
  const preview = opts => planBatchRename(items,items,opts).rows.map(row=>row.nextName);
  assert.deepEqual(preview(numbered),["01_景色.MOV","02_a.b.txt","03_.env","04_素材.2"]);
  assert.deepEqual(preview({...numbered,mode:"suffix",separator:"-",start:8}),["景色-08.MOV","a.b-09.txt",".env-10","素材.2-11"]);
  assert.deepEqual(preview(replace(".","$1")),["景色.MOV","a$1b.txt","$1env","素材$12"]);
  assert(planBatchRename(items,items,replace("MOV","mp4")).error);
});

test("reject invalid names and duplicate or preoccupied destinations before writing",()=>{
  const items = select("A.txt","B.txt");
  for (const value of ["","/bad","a\\b","*","NUL","COM3","名".repeat(90)]) {
    assert(planBatchRename(items,items,replace("A",value)).error,JSON.stringify(value));
  }
  assert(planBatchRename(select("A"),select("A"),replace("A","..")).error);
  assert(planBatchRename(items,items,{...numbered,digits:0}).error);
  assert(planBatchRename(items,items,replace("A","B")).error);
  assert(planBatchRename(items,items,replace("A","a")).error);
  assert(planBatchRename(items,select("A.txt","B.txt","01_a.txt"),numbered).error);
  assert(planBatchRename(select("A.txt"),select("A.txt","e\u0301.txt"),replace("A","é")).error);
  const same = select("1X.mp4","X1.mp4");
  assert(planBatchRename(same,same,replace("1","")).rows.every(row=>row.problem));
});

test("isolated local API checks stale previews, stop, partial completion, history and no clobber",async t=>{
  const home = await fs.mkdtemp(path.join(os.tmpdir(),"filnio-rename-"));
  const folder = path.join(home,"clips");
  const env = {...process.env};
  t.after(async()=>{
    for (const key of ["HOME","USERPROFILE"]) {
      if (env[key] === undefined) delete process.env[key]; else process.env[key] = env[key];
    }
    await fs.rm(home,{recursive:true,force:true});
  });
  Object.assign(process.env,{HOME:home,USERPROFILE:home});
  await fs.mkdir(folder);
  const write = (name,text) => fs.writeFile(path.join(folder,name),text,{flag:"wx"});
  const read = name => fs.readFile(path.join(folder,name),"utf8");
  const remove = name => fs.unlink(path.join(folder,name));
  await write("A.txt","A");
  await write("B.txt","B");
  const {startFILNIOServer} = await import("../app-server.js");
  const server = await startFILNIOServer({staticDir:fileURLToPath(new URL("../public/",import.meta.url))});
  try {
    const api = async (route,options)=>{
      const response = await fetch(server.url + route,options);
      const body = await response.json();
      if (!response.ok) throw Error(body.error);
      return body;
    };
    const history = action=>api("/api/local/move-history",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({action})});
    const undo = ()=>history("undo");
    const preview = async ()=>{
      const {entries} = await api("/api/local/list?"+new URLSearchParams({path:folder}));
      entries.sort((a,b)=>a.name.localeCompare(b.name));
      return planBatchRename(entries,entries,numbered);
    };
    const original = await preview();
    await write("02_B.txt","occupied");
    await assert.rejects(runBatchRename({folder,plan:original,api}),/02_B/);
    assert.equal(await read("02_B.txt"),"occupied");
    assert.equal(await read("A.txt"),"A");
    await remove("02_B.txt");
    await fs.appendFile(path.join(folder,"B.txt"),"2");
    await assert.rejects(runBatchRename({folder,plan:original,api}),/B\.txt/);
    assert.equal(await read("A.txt"),"A");
    let stop = false;
    const count = await runBatchRename({folder,plan:await preview(),api,progress:()=>{stop=true;},stop:()=>stop});
    assert.equal(count,1);
    assert.equal(await read("01_A.txt"),"A");
    assert.equal(await read("B.txt"),"B2");
    await undo();
    // The second destination appears *after* preflight and the first rename.
    let writes = 0;
    const createConflict = async (url,options)=>{
      if (url === "/api/rename" && ++writes===2) await write("02_B.txt","late");
      return api(url,options);
    };
    await assert.rejects(runBatchRename({folder,plan:await preview(),api:createConflict}),/B\.txt/);
    assert.equal(await read("02_B.txt"),"late");
    assert.equal(await read("B.txt"),"B2");
    await remove("02_B.txt");
    await undo();
    // Reuse the just-deleted target name. NTFS can transfer its creation time
    // to the moved file, including on undo or redo.
    assert.equal(await runBatchRename({folder,plan:await preview(),api}),2);
    assert.equal(await read("01_A.txt"),"A");
    assert.equal(await read("02_B.txt"),"B2");
    await undo();
    await undo();
    assert.equal(await read("A.txt"),"A");
    assert.equal(await read("B.txt"),"B2");
    await history("redo");
    await history("redo");
    assert.equal(await read("02_B.txt"),"B2");
    await fs.rename(path.join(folder,"02_B.txt"),path.join(folder,"backup.txt"));
    await write("02_B.txt","different file");
    await assert.rejects(undo(),/置き換わっています/);
    assert.equal(await read("02_B.txt"),"different file");
    assert.equal(await read("backup.txt"),"B2");
  } finally { await server.close(); }
});
