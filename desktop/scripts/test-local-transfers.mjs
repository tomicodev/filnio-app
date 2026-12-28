import assert from "node:assert/strict";
import fs from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import {setTimeout as pause} from "node:timers/promises";
import {test} from "node:test";
import {compareTrees,planDestinations,enqueueLocal} from "../public/local-transfers.js";

test("collision suggestions reserve original names and preserve file extensions",()=>{
  const rows = names=>names.map(name=>({name}));
  const items = rows(["A.mp4","B.wav","A copy.mp4"]);
  const plan = planDestinations(items,rows(["a.mp4","B.wav"]));
  assert.deepEqual(plan.map(e=>e.newName),["A copy 2.mp4","B copy.wav",undefined]);
});

test("queued local operations, destination conflicts, retry, comparison and duplicates",async t=>{
  const home = await fs.mkdtemp(path.join(os.tmpdir(),"filnio-transfers-"));
  const source = path.join(home,"source");
  const target = path.join(home,"target");
  const protectedFolder = path.join(home,process.platform==="darwin"?"Library/CloudStorage/QA":"OneDrive");
  const env = {...process.env};
  Object.assign(process.env,{HOME:home,USERPROFILE:home,OneDrive:protectedFolder});
  t.after(async()=>{
    for (const key of ["HOME","USERPROFILE","OneDrive"]) {
      if (env[key]===undefined) delete process.env[key]; else process.env[key] = env[key];
    }
    await fs.rm(home,{recursive:true,force:true});
  });
  for (const dir of [source,target,protectedFolder,path.join(source,"one.two")]) await fs.mkdir(dir,{recursive:true});
  const {startFILNIOServer} = await import("../app-server.js");
  const app = await startFILNIOServer();
  const api = async (route,options)=>{
    const res = await fetch(app.url+route,options);
    const data = await res.json();
    if (!res.ok) throw Error(data.error || "HTTP "+res.status);
    return data;
  };
  const post = (route,body)=>api(route,{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(body)});
  const jobs = async ()=>(await api("/api/transfer/jobs")).jobs;
  const job = async id=>(await jobs()).find(item=>item.id===id);
  const awaitJob = async (id,status="completed")=>{
    for (let i=0;i<150;i++) {
      const item = await job(id);
      if (item.status===status) return item;
      if (item.status==="error") throw Error(item.error);
      await pause(20);
    }
    throw Error("Job timeout "+status);
  };
  const inspect = (folder,mode="index")=>post("/api/local/inspect",{folder,mode});
  const add = (...names)=>enqueueLocal(api,names.map(name=>({path:path.join(source,name),name})),target);
  const control = (jobId,action)=>post("/api/transfer/control",{action,jobId});
  const write = (dir,name,text)=>fs.writeFile(path.join(dir,name),text,{flag:"wx"});
  const read = name=>fs.readFile(path.join(target,name),"utf8");
  try {
    if (process.platform==="win32") await api("/api/locations");
    for (const name of ["a","b","c","d"]) await write(source,name,name);
    await write(target,"b","original");
    // Hold one copy open to test ordering without relying on disk speed.
    const cp = fs.cp;
    let release;
    const blocked = new Promise(resolve=>{release=resolve;});
    const order = [];
    fs.cp = async (from,...args)=>{
      order.push(path.basename(from));
      await blocked;
      return cp(from,...args);
    };
    let first,second,third,canceled;
    try {
      first = await add("a","b");
      second = await add("c");
      third = await add("d");
      canceled = await add("b");
      await control(third.jobId,"up");
      assert.equal((await job(third.jobId)).queueIndex,0);
      assert.equal((await job(second.jobId)).queueIndex,1);
      await post("/api/transfer/cancel",{jobId:canceled.jobId});
      assert.equal((await job(canceled.jobId)).status,"canceled");
      release();
      const failed = await awaitJob(first.jobId,"error");
      assert.equal(failed.doneCount,1);
      assert(failed.retryable);
      await awaitJob(second.jobId);
      assert.deepEqual(order,["a","d","c"]);
    } finally { release();fs.cp=cp; }
    assert.equal(await read("b"),"original");
    await fs.rename(path.join(target,"b"),path.join(target,"original"));
    await control(first.jobId,"retry");
    await awaitJob(first.jobId);
    assert.equal(await read("b"),"b");
    assert.equal(await read("original"),"original");
    await write(source,"one.two/clip","latest");
    await write(source,"copy","latest");
    await write(source,"diff","LATEST");
    await fs.mkdir(path.join(target,"one.two"));
    await write(target,"one.two/clip","earlier");
    const groups = (await inspect(source,"verify")).groups;
    assert.deepEqual(groups.map(group=>group.map(e=>e.name).sort()),[["clip","copy"]]);
    if (["darwin","win32"].includes(process.platform)) {
      for (const name of ["f","g"]) await write(protectedFolder,name,"same");
      const unchecked = await inspect(protectedFolder,"verify");
      assert.equal(unchecked.groups.length,0);
      assert.equal(unchecked.ignored,2);
    }
    const changes = compareTrees((await inspect(source)).files,(await inspect(target)).files);
    const changed = changes.find(row=>row.newName==="clip copy");
    assert.equal(changed.action,"変更");
    assert(changes.some(row=>row.action==="転送先のみ" && row.name==="original"));
    const sync = await enqueueLocal(api,[changed,changes.find(e=>e.name==="copy")],target,false,true);
    await awaitJob(sync.jobId);
    assert.equal(await read("one.two/clip"),"earlier");
    assert.equal(await read("one.two/clip copy"),"latest");
    assert.equal(await read("copy"),"latest");
    await fs.appendFile(changed.path,"updated");
    await assert.rejects(enqueueLocal(api,[changed],target,false,true),/比較後/);
    await assert.rejects(enqueueLocal(api,[{path:changed.path,name:"../escape"}],target));
  } finally {await app.close();}
});
