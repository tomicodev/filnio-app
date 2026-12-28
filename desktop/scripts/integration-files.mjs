// Run with FILNIO_QA_CONFIG pointing to disposable fixtures and NODE_EXTRA_CA_CERTS
// pointing to their CA. Actual SFTP is selected only by FILNIO_QA_SSH_ALIAS.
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
const root=await fs.mkdtemp(path.join(os.tmpdir(),'filnio-integration-'));
const allowed=[root];
const server=await startFILNIOServer({host:'127.0.0.1',port:0,trashLocal:async target=>{
  assert(allowed.some(dir=>path.resolve(target).startsWith(path.resolve(dir)+path.sep)),'test cleanup escaped QA folder');
  await fs.rm(target,{recursive:true});
}});
const result=[];
const bytes=crypto.randomBytes(262177);
async function api(route,body) {
  const response=await fetch(server.url+route,body?{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify(body)}:{});
  const data=await response.json();
  if(!response.ok) throw new Error(data.error||response.status);
  return data;
}
async function test(name,action) {try {await action();result.push({name,status:'PASS'});}catch(error){result.push({name,status:'FAIL',error:error.message});}}
async function local(folder) {
  await fs.mkdir(folder,{recursive:true});allowed.push(folder);
  const source=path.join(folder,'日本語 source.bin');await fs.writeFile(source,bytes);
  const list=await api('/api/local/list?path='+encodeURIComponent(folder));assert(list.entries.some(e=>e.name==='日本語 source.bin'));
  const raw=await fetch(server.url+'/api/local/raw?path='+encodeURIComponent(source),{headers:{Range:'bytes=123-4219'}});
  assert.equal(raw.status,206);assert.deepEqual(Buffer.from(await raw.arrayBuffer()),bytes.subarray(123,4220));
  const copy=path.join(folder,'copy.bin'),renamed=path.join(folder,'renamed.bin'),moved=path.join(folder,'moved.bin');
  await api('/api/copy',{side:'local',from:source,to:copy,type:'file'});
  await api('/api/rename',{side:'local',from:copy,to:renamed});
  await api('/api/move',{side:'local',from:renamed,to:moved});
  assert.deepEqual(await fs.readFile(moved),bytes);
  await assert.rejects(api('/api/copy',{side:'local',from:source,to:moved,type:'file'}));
  await api('/api/delete',{side:'local',path:moved,type:'file'});
  await api('/api/delete',{side:'local',path:source,type:'file'});
  assert.equal((await fs.readdir(folder)).length,0);
}
async function job(sessionId,direction,items,destinationDir) {
  const queued=await api('/api/transfer',{sessionId,direction,items,destinationDir});
  for(let i=0;i<120;i++) {
    const value=(await api('/api/transfer/jobs')).jobs.find(j=>j.id===queued.jobId);
    if(value.status==='completed')return;
    if(['error','failed','canceled'].includes(value.status))throw new Error('transfer '+value.status+': '+value.error);
    await new Promise(resolve=>setTimeout(resolve,250));
  }
  throw new Error('transfer timed out');
}
async function remote(protocol,connect,base='/') {
  const {sessionId}=await api('/api/connect',connect);
  const name='filnio-qa-'+crypto.randomUUID();const dir=base.replace(/\/$/,'')+'/'+name;
  try {
    await api('/api/mkdir',{side:'remote',sessionId,path:base,name});
    const source=path.join(root,'日本語 source.bin');await fs.writeFile(source,bytes);
    await job(sessionId,'upload',[{path:source,type:'file',name:'日本語 source.bin'}],dir);
    const list=await api('/api/remote/list?sessionId='+sessionId+'&path='+encodeURIComponent(dir));
    assert(list.entries.some(e=>e.name==='日本語 source.bin'));
    const raw=await fetch(server.url+'/api/remote/raw?sessionId='+sessionId+'&path='+encodeURIComponent(dir+'/日本語 source.bin'));
    assert(raw.ok);assert.deepEqual(Buffer.from(await raw.arrayBuffer()),bytes);
    await api('/api/copy',{side:'remote',sessionId,from:dir+'/日本語 source.bin',to:dir+'/copy.bin',type:'file'});
    await api('/api/rename',{side:'remote',sessionId,from:dir+'/copy.bin',to:dir+'/renamed.bin'});
    await api('/api/move',{side:'remote',sessionId,from:dir+'/renamed.bin',to:dir+'/moved.bin'});
    const destination=path.join(root,protocol);await fs.mkdir(destination,{recursive:true});
    await job(sessionId,'download',[{path:dir+'/moved.bin',type:'file',name:'moved.bin'}],destination);
    assert.deepEqual(await fs.readFile(path.join(destination,'moved.bin')),bytes);
    const trash={sessionId,parent:dir};
    await api('/api/delete',{side:'remote',sessionId,path:dir+'/moved.bin',type:'file'});
    const [saved]=(await api('/api/remote/trash',trash)).entries;
    assert.equal(saved.name,'moved.bin');
    await api('/api/mkdir',{side:'remote',sessionId,path:dir,name:'moved.bin'});
    await assert.rejects(api('/api/remote/trash',{...trash,...saved}));
    await api('/api/rename',{side:'remote',sessionId,from:dir+'/moved.bin',to:dir+'/occupied'});
    await api('/api/remote/trash',{...trash,...saved});
    assert.equal((await api('/api/remote/trash',trash)).entries.length,0);
    const restored=await fetch(server.url+'/api/remote/raw?sessionId='+sessionId+'&path='+encodeURIComponent(dir+'/moved.bin'));
    assert.deepEqual(Buffer.from(await restored.arrayBuffer()),bytes);
    await api('/api/delete',{side:'remote',sessionId,path:dir,type:'directory'});
    assert(!(await api('/api/remote/list?sessionId='+sessionId+'&path='+encodeURIComponent(base))).entries.some(e=>e.name===name));
  } finally {await api('/api/disconnect',{sessionId});}
}
try {
  await test('local CRUD, range, overwrite protection',()=>local(path.join(root,'local')));
  if(process.env.FILNIO_QA_DRIVE)await test('mounted Google Drive CRUD and byte equality',()=>local(path.join(process.env.FILNIO_QA_DRIVE,'FILNIO-QA-'+crypto.randomUUID())));
  if(process.env.FILNIO_QA_SHARE)await test('existing Windows SMB share CRUD and byte equality',()=>local(path.join(process.env.FILNIO_QA_SHARE,'FILNIO-QA-'+crypto.randomUUID())));
  for(const protocol of ['sftp','ftp','ftps'])await test(protocol+' real protocol transfer/CRUD',()=>remote(protocol,{protocol,approvedKey:fixturePin,host:cfg.host,port:cfg[protocol],username:cfg.username,password:cfg.password}));
  for(const protocol of ['sftp','ftp','ftps'])await test(protocol+' invalid credentials rejected',async()=>{
    await assert.rejects(api('/api/connect',{protocol,approvedKey:fixturePin,host:cfg.host,port:cfg[protocol],username:cfg.username,password:cfg.password+'-invalid'}));
  });
  if(process.env.FILNIO_QA_SSH_ALIAS)await test('configured SFTP transfer/CRUD',()=>remote('actual-sftp',{configHost:process.env.FILNIO_QA_SSH_ALIAS},'/tmp'));
  await test('missing session rejected',async()=>{await assert.rejects(api('/api/remote/list?sessionId=invalid&path=/'));});
  await test('recent new download',async()=>{
    const locations=(await api('/api/locations')).locations;const downloads=locations.find(x=>x.id==='downloads');
    const target=path.join(downloads.path,'FILNIO-QA-recent-'+crypto.randomUUID()+'.txt');
    try{await fs.writeFile(target,'FILNIO test');const entries=(await api('/api/local/recent')).entries;assert.equal(entries[0].path,target);}finally{await fs.unlink(target);}
  });
} finally {
  await server.close();
  for(const folder of allowed.filter(f=>f!==root)){if(path.basename(folder).startsWith('FILNIO-QA-') && (await fs.readdir(folder)).length===0)await fs.rmdir(folder);}
  await fs.rm(root,{recursive:true,force:true});
}
console.log(JSON.stringify(result,null,2));
if(process.env.FILNIO_QA_REPORT)await fs.writeFile(process.env.FILNIO_QA_REPORT,JSON.stringify(result,null,2));
if(result.some(r=>r.status!=='PASS'))process.exitCode=1;
