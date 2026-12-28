import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import {createManagedStorage, relativeManagedPath, cacheState} from '../managed-storage.js';

assert.equal(relativeManagedPath('E:\\','e:\\NAS\\編集素材.mov'),'NAS/編集素材.mov');
for(const p of ['C:\\other','E:relative','\\\\server\\share','E:\\a:stream']) assert.throws(()=>relativeManagedPath('E:\\',p));
assert.throws(()=>relativeManagedPath('E:\\NAS','E:\\NAS-other\\a'));
assert.throws(()=>relativeManagedPath('E:\\NAS','E:\\NAS\\..\\other'));
assert.equal(cacheState({cachedBytes:10,size:20,complete:false}),'partial');
assert.equal(cacheState({cachedBytes:10,size:20,complete:false,pinned:true}),'fetching');
assert.equal(cacheState({complete:true,pinned:true,dirty:true}),'syncing');
assert.equal(cacheState(null),'online');
const temp=await fs.mkdtemp(path.join(os.tmpdir(),'filnio-storage-test-'));
try {
  const configFile=path.join(temp,'config.json');
  await fs.writeFile(configFile,JSON.stringify({version:1,mountRoot:'E:\\',endpoint:'http://127.0.0.1:18876',remote:'test:',blockedPaths:['NAS/Case.mov']}));
  const calls=[];
  const storage=createManagedStorage({configFile,invoke:async request=>{
    calls.push(request);
    if(request.action==='snapshot')return {managed:{version:2,connection:'offline',folders:['NAS/retained'],entries:[{name:'NAS/partial.mov',cachedBytes:10,size:20,complete:false},{name:'NAS/retained/child.mov',size:20,complete:false,pinned:true,folderPins:['NAS/retained']}],errors:{}},stats:{diskCache:{bytesUsed:10}}};
    return {ok:true};
  }});
  const entries=await storage.annotate('E:\\NAS',[{path:'E:\\NAS\\partial.mov',type:'file'},{path:'E:\\NAS\\case.mov',type:'file'}]);
  assert.equal(entries[0].cloud.state,'partial');assert.equal(entries[1].cloud.state,'conflict');
  await assert.rejects(storage.action('pin','C:\\other'));
  await assert.rejects(storage.action('pin','E:\\NAS\\CASE.mov'));
  await assert.rejects(storage.action('core/quit','E:\\NAS\\partial.mov'));
  await storage.action('pin','E:\\NAS\\partial.mov');
  assert.deepEqual(calls.at(-1),{action:'pin',name:'NAS/partial.mov'});
  await storage.action('pin-folder','E:\\Other');
  assert.deepEqual(calls.at(-1),{action:'pin-folder',name:'Other'});
  await assert.rejects(storage.action('pin-folder','E:\\NAS')); // blocked case-only paths inside subtree
  const folders=await storage.annotate('E:\\NAS',[{path:'E:\\NAS\\retained',type:'directory'},{path:'E:\\NAS\\retained\\child.mov',type:'file'}]);
  assert.equal(folders[0].cloud.state,'fetching');
  assert.equal(folders[0].cloud.explicitPin,true);
  assert.deepEqual(folders[1].cloud.folderPins,['NAS/retained']);
  assert.equal((await storage.snapshot()).connection,'offline');
  const offline=createManagedStorage({configFile,invoke:async()=>{throw Error('offline')}});
  assert.equal((await offline.annotate('E:\\NAS',[{path:'E:\\NAS\\partial.mov',type:'file'}]))[0].cloud.state,'unknown');
  await fs.writeFile(configFile,JSON.stringify({version:1,mountRoot:'E:\\',endpoint:'https://untrusted.example',remote:'test:'}));
  await assert.rejects(storage.snapshot(true));
  console.log('managed storage boundary/state tests passed');
} finally {await fs.rm(temp,{recursive:true,force:true});}
