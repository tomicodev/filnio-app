import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import crypto from 'node:crypto';
import assert from 'node:assert/strict';
import {startFILNIOServer} from '../app-server.js';
const cfg=JSON.parse(await fs.readFile(process.env.FILNIO_QA_CONFIG,'utf8'));
const fixturePin = {
  endpoint: JSON.stringify([cfg.host.toLowerCase(), Number(cfg.sftp)]),
  fingerprint: (await fs.readFile(process.env.FILNIO_QA_CONFIG + '.sftp-fingerprint', 'utf8')).trim()
};
const root=await fs.mkdtemp(path.join(os.tmpdir(),'filnio-transfer-'));
const trash=path.join(root,'trash');
await fs.mkdir(trash);
const server=await startFILNIOServer({host:'127.0.0.1',port:0,trashLocal:async target=>{
  assert(path.resolve(target).startsWith(root+path.sep));
  await fs.rename(target,path.join(trash,crypto.randomUUID()));
}});
const results=[];
const delay=ms=>new Promise(r=>setTimeout(r,ms));
const hash=b=>crypto.createHash('sha256').update(b).digest('hex');
async function api(route,body){const r=await fetch(server.url+route,body?{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify(body)}:{});const j=await r.json();if(!r.ok)throw Error(j.error||r.status);return j;}
async function test(name,fn){const started=Date.now();try{await fn();results.push({name,status:'PASS',ms:Date.now()-started});}catch(e){results.push({name,status:'FAIL',error:e.message});}console.log(JSON.stringify(results.at(-1)));}
async function status(id){return (await api('/api/transfer/jobs')).jobs.find(j=>j.id===id);}
async function wait(id){for(let i=0;i<3000;i++){const j=await status(id);if(['completed','canceled','error'].includes(j.status))return j;await delay(30);}throw Error('transfer timeout');}
async function queue(s,d,source,dest,type='file',move=false){return (await api('/api/transfer',{sessionId:s,direction:d,items:[{path:source,type}],destinationDir:dest,move})).jobId;}
async function done(id){const j=await wait(id);assert.equal(j.status,'completed',j.error);return j;}
const large=path.join(root,'large.bin');
const block=crypto.randomBytes(1024*1024);
const handle=await fs.open(large,'w');for(let i=0;i<128;i++)await handle.write(block);await handle.close();
const expected=hash(await fs.readFile(large));
try{
for(const protocol of ['sftp','ftp','ftps']){
 let sessionId;
 const connect=async()=>{sessionId=(await api('/api/connect',{protocol,approvedKey:fixturePin,host:cfg.host,port:cfg[protocol],username:cfg.username,password:cfg.password})).sessionId;};
 await connect();const dir='/extended-'+crypto.randomUUID();await api('/api/mkdir',{side:'remote',sessionId,path:'/',name:dir.slice(1)});
 try{
 await test(protocol+' recursive folders, Unicode and empty files',async()=>{
   const tree=path.join(root,protocol,'tree');await fs.mkdir(path.join(tree,'空'),{recursive:true});await fs.writeFile(path.join(tree,'日本語.txt'),'FILNIO 日本語 😀');await fs.writeFile(path.join(tree,'empty.bin'),'');
   await done(await queue(sessionId,'upload',tree,dir,'directory'));
   const download=path.join(root,protocol,'roundtrip');await done(await queue(sessionId,'download',dir+'/tree',download,'directory'));
   assert.equal(await fs.readFile(path.join(download,'tree','日本語.txt'),'utf8'),'FILNIO 日本語 😀');assert.equal((await fs.stat(path.join(download,'tree','empty.bin'))).size,0);assert((await fs.stat(path.join(download,'tree','空'))).isDirectory());
 });
 await test(protocol+' existing download preserved',async()=>{
   const dest=path.join(root,protocol,'conflicts');
   await fs.mkdir(dest,{recursive:true});
   const existing=path.join(dest,'日本語.txt');
   await fs.writeFile(existing,'existing');
   const j=await wait(await queue(sessionId,'download',dir+'/tree/日本語.txt',dest));
   assert.equal(await fs.readFile(existing,'utf8'),'existing');
   assert.equal(j.status,'error');assert.equal(j.doneCount,0);
 });
 await test(protocol+' existing upload, copy and rename preserved',async()=>{
   const dest=path.join(root,protocol,'conflicts');
   const file=path.join(dest,'日本語.txt');
   await fs.writeFile(file,'replacement');
   const j=await wait(await queue(sessionId,'upload',file,dir+'/tree'));
   assert.equal(j.status,'error');assert.equal(j.doneCount,0);
   for(const action of ['copy','rename','move']){
     await assert.rejects(api('/api/'+action,{side:'remote',sessionId,from:dir+'/tree/empty.bin',to:dir+'/tree/日本語.txt',type:'file'}));
   }
   const restored=path.join(dest,'verify');
   await done(await queue(sessionId,'download',dir+'/tree/日本語.txt',restored));
   assert.equal(await fs.readFile(path.join(restored,'日本語.txt'),'utf8'),'FILNIO 日本語 😀');
 });
 await test(protocol+' move verifies both sides and preserves conflicting source',async()=>{
   const source=path.join(root,protocol,'relocate');
   await fs.mkdir(path.join(source,'empty'),{recursive:true});
   await fs.writeFile(path.join(source,'payload.bin'),block);
   await done(await queue(sessionId,'upload',source,dir,'directory',true));
   await assert.rejects(fs.stat(source),{code:'ENOENT'});
   await fs.mkdir(source);
   const remote=dir+'/relocate';
   const conflict=await wait(await queue(sessionId,'download',remote,path.dirname(source),'directory',true));
   assert.equal(conflict.status,'error');
   await fs.rmdir(source);
   await done(await queue(sessionId,'download',remote,path.dirname(source),'directory',true));
   assert.equal(hash(await fs.readFile(path.join(source,'payload.bin'))),hash(block));
   assert((await fs.stat(path.join(source,'empty'))).isDirectory());
   const list=await api('/api/remote/list?sessionId='+sessionId+'&path='+encodeURIComponent(dir));
   assert(!list.entries.some(e=>e.name==='relocate'));
 });
 await test(protocol+' same-length source edit blocks all move deletion',async()=>{
   const name='edit-'+protocol;
   await api('/api/mkdir',{side:'remote',sessionId,path:dir,name});
   const first=path.join(root,protocol,'editing.txt');
   await fs.writeFile(first,'before');
   const {jobId}=await api('/api/transfer',{sessionId,direction:'upload',move:true,
     destinationDir:dir+'/'+name,items:[first,large].map(path=>({path,type:'file'}))});
   let transferring=false;
   for(let n=0;n<500;n++){
     const job=await status(jobId);
     assert.equal(job.status,'running');
     if(job.doneCount===1){transferring=true;break;}
     await delay(5);
   }
   assert(transferring,'batch must still be copying its second file');
   await fs.writeFile(first,'edited');
   const result=await wait(jobId);
   assert.equal(result.status,'error');assert.match(result.error,/内容が一致/);
   assert.equal(await fs.readFile(first,'utf8'),'edited');
   assert.equal((await fs.stat(large)).size,128*1024*1024);
 });
 await test(protocol+' 128 MiB roundtrip SHA-256 and progress',async()=>{
   const upload=await done(await queue(sessionId,'upload',large,dir));assert.equal(upload.transferredBytes,128*1024*1024);
   const download=path.join(root,protocol,'large');await done(await queue(sessionId,'download',dir+'/large.bin',download));assert.equal(hash(await fs.readFile(path.join(download,'large.bin'))),expected);
 });
 if (process.env.FILNIO_QA_FIXTURE_ROOT===cfg.root && cfg.host==='127.0.0.1') {
   await test(protocol+' concurrent edit on server after first comparison preserves originals',async()=>{
     const fixtureDir=path.join(cfg.root,protocol,dir.slice(1));
     const first=path.join(fixtureDir,'late.txt');
     await fs.writeFile(first,'before',{flag:'wx'});
     const {jobId}=await api('/api/transfer',{sessionId,direction:'download',move:true,
       destinationDir:path.join(root,protocol,'late'),items:['late.txt','large.bin'].map(name=>({path:dir+'/'+name,type:'file'}))});
     let verifying=false;
     for(let n=0;n<3000;n++){
       const job=await status(jobId);
       assert.equal(job.status,'running');
       if(job.phase==='verifying' && job.currentName==='large.bin'){verifying=true;break;}
       await delay(5);
     }
     assert(verifying,'must edit after the first file was compared');
     await fs.writeFile(first,'edited');
     const result=await wait(jobId);
     assert.equal(result.status,'error');assert.match(result.error,/内容が一致/);
     assert.equal(await fs.readFile(first,'utf8'),'edited');
     assert.equal((await fs.stat(path.join(fixtureDir,'large.bin'))).size,128*1024*1024);
   });
 }
 if (process.env.FILNIO_QA_FIXTURE_ROOT===cfg.root && cfg.host==='127.0.0.1') await test(protocol+' interrupted first file in a folder leaves a retryable destination',async()=>{
   const dest=path.join(root,protocol,'folder-cancel');
   const fixtureDir=path.join(cfg.root,protocol,dir.slice(1),'retry-folder');
   await fs.mkdir(fixtureDir);
   await fs.copyFile(large,path.join(fixtureDir,'large.bin'));
   const id=await queue(sessionId,'download',dir+'/retry-folder',dest,'directory');
   const folder=path.join(dest,'retry-folder');
   for(let i=0;i<1500;i++){
     const names=await fs.readdir(folder).catch(()=>[]);
     if(names.length){await api('/api/transfer/cancel',{jobId:id});break;}
     await delay(3);
   }
   const result=await wait(id);
   assert.equal(result.status,'canceled');
   assert.equal(result.doneCount,0);
   await assert.rejects(fs.stat(folder),{code:'ENOENT'});
   await api('/api/disconnect',{sessionId}).catch(()=>{});await connect();
   await done(await queue(sessionId,'download',dir+'/retry-folder',dest,'directory'));
   assert.equal(hash(await fs.readFile(path.join(folder,'large.bin'))),expected);
 });
 if(protocol==='sftp') await test('sftp repeated previews stay within one session',async()=>{
   const url=server.url+'/api/remote/raw?sessionId='+sessionId+'&path='+encodeURIComponent(dir+'/large.bin');
   for(let i=0;i<24;i++){
     const r=await fetch(url,{headers:{Range:'bytes='+i+'-'+(i+31)}});
     assert.equal(r.status,206);assert.deepEqual(Buffer.from(await r.arrayBuffer()),block.subarray(i,i+32));
   }
 });
 await test(protocol+' suffix, end and invalid ranges',async()=>{
   const url=server.url+'/api/remote/raw?sessionId='+sessionId+'&path='+encodeURIComponent(dir+'/large.bin');
   for(const [header,start,end] of [['bytes=-23',block.length-23,block.length],['bytes=0-31',0,32]]){const r=await fetch(url,{headers:{Range:header}});assert.equal(r.status,206);assert.deepEqual(Buffer.from(await r.arrayBuffer()),block.subarray(start,end));}
   const bad=await fetch(url,{headers:{Range:'bytes=999999999-'}});assert.equal(bad.status,416);await bad.arrayBuffer();
   assert((await api('/api/remote/list?sessionId='+sessionId+'&path='+encodeURIComponent(dir))).entries.some(e=>e.name==='large.bin'));
 });
 await test(protocol+' active and queued cancellation, reconnect and retry',async()=>{
   const download=path.join(root,protocol,'cancel');
   const id=await queue(sessionId,'download',dir+'/large.bin',download,'file',true);
   const queued=await queue(sessionId,'download',dir+'/tree/empty.bin',path.join(root,protocol,'never'));
   await api('/api/transfer/cancel',{jobId:queued});assert.equal((await wait(queued)).status,'canceled');
   let started=false;
   for(let i=0;i<500;i++){
     const names=await fs.readdir(download).catch(()=>[]);
     const written=names.length && await fs.stat(path.join(download,names[0])).catch(()=>null);
     if(written?.size>0&&written.size<128*1024*1024){started=true;break;}
     assert.equal((await status(id)).status,'running');await delay(5);
   }
   assert(started,'must cancel after bytes have been written');
   await api('/api/transfer/cancel',{jobId:id});assert.equal((await wait(id)).status,'canceled');
   assert.deepEqual(await fs.readdir(download),[],'canceled download left a file behind');
   assert(!await fs.stat(path.join(root,protocol,'never','empty.bin')).catch(()=>null));
   await api('/api/disconnect',{sessionId}).catch(()=>{});await connect();
   await done(await queue(sessionId,'download',dir+'/large.bin',download));assert.equal(hash(await fs.readFile(path.join(download,'large.bin'))),expected);
 });
 await test(protocol+' missing source failure and session recovery',async()=>{
   const j=await wait(await queue(sessionId,'download',dir+'/missing.bin',path.join(root,protocol,'missing')));assert.equal(j.status,'error');
   const dest=path.join(root,protocol,'recovery');await done(await queue(sessionId,'download',dir+'/tree/日本語.txt',dest));assert.equal(await fs.readFile(path.join(dest,'日本語.txt'),'utf8'),'FILNIO 日本語 😀');
 });
 }finally{await api('/api/delete',{side:'remote',sessionId,path:dir,type:'directory'}).catch(()=>{});await api('/api/disconnect',{sessionId}).catch(()=>{});}
}
}finally{await server.close();await fs.rm(root,{recursive:true,force:true});}
await fs.writeFile(process.env.FILNIO_QA_REPORT||path.join(os.tmpdir(),'filnio-transfer-results.json'),JSON.stringify(results,null,2));
if(results.some(r=>r.status==='FAIL'))process.exitCode=1;
