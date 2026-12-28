import fs from 'node:fs/promises';
import path from 'node:path';
import os from 'node:os';
import { spawn } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const helper = fileURLToPath(new URL('./managed-storage.ps1', import.meta.url)).replace(/([\\/])app\.asar([\\/])/, '$1app.asar.unpacked$2');
export function relativeManagedPath(root, value) {
  if (typeof value !== 'string' || /[\x00-\x1f]/.test(value)) throw new Error('対象のパスが不正です。');
  const p = /^[a-z]:[\\/]/i.test(root) ? path.win32 : path;
  if (!p.isAbsolute(value) || value.startsWith('\\\\?\\')) throw new Error('絶対パスが必要です。');
  const relative = p.relative(p.resolve(root), p.resolve(value));
  if (relative === '..' || relative.startsWith(`..${p.sep}`) || p.isAbsolute(relative) || relative.includes(':')) throw new Error('管理対象のドライブ外です。');
  return relative.split(p.sep).join('/');
}

export function cacheState(item, error = '') {
  if (error) return 'error';
  if (item?.dirty) return 'syncing';
  if (item?.pinned) return item.complete ? 'pinned' : 'fetching';
  if (item?.complete) return 'local';
  return item?.cachedBytes > 0 ? 'partial' : 'online';
}

export function createManagedStorage({ configFile = path.join(os.homedir(), '.filnio', 'managed-storage.json'), invoke } = {}) {
  let savedSnapshot = null, expires = 0, inflight = null;
  async function config() {
    const value = await fs.readFile(configFile, 'utf8').catch(error => {if(error.code === 'ENOENT') return ''; throw error;});
    if (!value) return null;
    const c = JSON.parse(value.replace(/^\uFEFF/, ''));
    if (c.version !== 1 || !c.mountRoot || !c.remote || !/^http:\/\/127\.0\.0\.1:\d+$/.test(c.endpoint)) throw new Error('ストレージ設定を確認してください。');
    return c;
  }
  async function call(request) {
    if (!invoke && process.platform === 'darwin') {
      const c = await config();
      const file = await fs.lstat(c.credentialFile);
      if (!file.isFile() || file.uid !== process.getuid() || (file.mode & 0o077)) throw new Error('NAS認証ファイルのアクセス権を確認してください。');
      const {rcPassword} = JSON.parse(await fs.readFile(c.credentialFile,'utf8'));
      if (!rcPassword) throw new Error('NAS認証情報がありません。');
      async function control(method, body = {}) {
        const response = await fetch(c.endpoint + '/' + method, {
          method:'POST', redirect:'error', signal:AbortSignal.timeout(30000),
          headers:{'Content-Type':'application/json', Authorization:'Basic ' + Buffer.from('filnio:' + rcPassword).toString('base64')},
          body:JSON.stringify({fs:c.remote,...body})
        });
        const data = await response.json();
        if (!response.ok || data.error) throw new Error(data.error || 'NAS制御サービスが応答しません。');
        return data;
      }
      if (request.action === 'snapshot') {
        const [root,parent] = await Promise.all([fs.stat(c.mountRoot),fs.stat(path.dirname(c.mountRoot))]);
        if (root.dev === parent.dev) throw new Error('NASのマウントを待っています。');
        const [managed,stats] = await Promise.all([control('filnio/status'),control('vfs/stats')]);
        return {managed,stats};
      }
      if (request.action === 'refresh') return control('vfs/refresh',request.name ? {dir:request.name} : {});
      return control('filnio/' + request.action,{name:request.name});
    }
    if (invoke) return invoke(request);
    return new Promise((resolve, reject) => {
      const child = spawn('powershell.exe', ['-NoProfile', '-NonInteractive', '-File', helper, '-ConfigFile', configFile], { windowsHide: true, stdio: ['pipe','pipe','pipe'] });
      let out = '', err = '', done = false;
      const timer = setTimeout(() => { child.kill(); finish(new Error('ストレージへの応答を確認できません。処理状態を更新してください。')); }, 40000);
      function finish(error, result) { if(done)return; done=true; clearTimeout(timer); error ? reject(error) : resolve(result); }
      child.on('error', () => finish(new Error('ストレージ制御を起動できません。')));
      child.stdout.on('data', b => { out+=b; if(out.length>8*1024*1024){child.kill();finish(new Error('ストレージ応答が大きすぎます。'));} });
      child.stderr.on('data', b => { if(err.length<8192)err+=b; });
      child.on('close', code => {
        if(code!==0) return finish(new Error('ストレージと通信できません。接続を確認してください。'));
        try {const result=JSON.parse(out.replace(/^\uFEFF/,'')); if(result.error) return finish(new Error(result.error)); finish(null,result);}catch{finish(new Error('ストレージの応答が不正です。'));}
      });
      child.stdin.on('error', () => {});
      child.stdin.end(JSON.stringify(request));
    });
  }
  async function snapshot(fresh=false) {
    const c=await config(); if(!c)return {configured:false};
    if(!fresh && savedSnapshot && Date.now()<expires)return savedSnapshot;
    if(inflight)return inflight;
    inflight=(async()=>{
      try {
        const data=await call({action:'snapshot'});
        const entries=data.managed.entries || [];
        const stats=data.stats.diskCache || {};
        const result={configured:true,available:true,label:c.label||'NAS',mountRoot:c.mountRoot,version:data.managed.version,
          entries,folders:data.managed.folders||[],folderPlans:data.managed.folderPlans||{},connection:data.managed.connection||'unknown',errors:data.managed.errors||{},bytesUsed:stats.bytesUsed||0,cacheLimit:data.managed.cacheLimit,
          minimumFree:Math.max(0,data.managed.minimumFree || 0),maxAgeSeconds:data.managed.maxAgeSeconds,
          queued:stats.uploadsQueued||0,uploading:stats.uploadsInProgress||0,errorsCount:stats.erroredFiles||0,
          pinnedBytes:entries.filter(e=>e.pinned).reduce((n,e)=>n+e.size,0),at:new Date().toISOString()};
        savedSnapshot=result;expires=Date.now()+2000;return result;
      }catch(error){return {configured:true,available:false,label:c.label||'NAS',mountRoot:c.mountRoot,error:error.message};}
    })();
    try{return await inflight;}finally{inflight=null;}
  }
  async function annotate(target,entries) {
    const c=await config();if(!c)return entries;
    try {relativeManagedPath(c.mountRoot,target);}catch{return entries;}
    const s=await snapshot();
    const lookup=new Map((s.entries||[]).map(e=>[e.name.toLowerCase(),e]));
    return entries.map(entry=>{
      const name=relativeManagedPath(c.mountRoot,entry.path);
      if(entry.type==='directory') {
        const folders=s.folders||[],explicit=folders.includes(name),inherited=folders.filter(f=>name.startsWith(f+'/'));
        const members=(s.entries||[]).filter(e=>e.name.startsWith(name+'/'));
        const plan=explicit?s.folderPlans?.[name]:inherited.flatMap(f=>s.folderPlans?.[f]||[]).filter(p=>p.startsWith(name+'/'));
        const complete=Array.isArray(plan)&&plan.every(p=>lookup.get(p.toLowerCase())?.complete);
        const error=s.errors?.[name]||s.error||'';
        const pinned=explicit||inherited.length>0;
        return {...entry,cloud:{state:!s.available?'unknown':error?'error':pinned?(complete?'pinned':'fetching'):'folder',
          pinned,explicitPin:explicit,folderPins:inherited,available:s.available,error,directory:true,connection:s.connection}};
      }
      const item=lookup.get(name.toLowerCase());
      const conflict=(c.blockedPaths||[]).some(p=>p.toLowerCase()===name.toLowerCase());
      return {...entry,cloud:{state:conflict?'conflict':!s.available?'unknown':cacheState(item,s.errors[name]),
        pinned:!!item?.pinned,explicitPin:!!item?.explicitPin,folderPins:item?.folderPins||[],cachedBytes:item?.cachedBytes||0,complete:!!item?.complete,
        error:conflict?'NAS上に大文字・小文字だけが異なる同名ファイルがあります。':s.errors?.[name]||s.error||'',
        available:s.available && !conflict}};
    });
  }
  async function action(action,target) {
    if(!['pin','unpin','evict','pin-folder','unpin-folder'].includes(action))throw new Error('未対応の操作です。');
    const c=await config();if(!c)throw new Error('管理するストレージが設定されていません。');
    const name=relativeManagedPath(c.mountRoot,target);
    if(!name)throw new Error('ファイルを指定してください。');
    if((c.blockedPaths||[]).some(p=>p.toLowerCase()===name.toLowerCase() || (action==='pin-folder' && p.toLowerCase().startsWith(name.toLowerCase()+'/'))))throw new Error('NAS上の同名ファイルの競合が含まれるため、保持できません。原本は変更していません。');
    try{return await call({action,name});}finally{expires=0;}
  }
  async function refreshDirectory(target) {
    const c = await config();
    if (!c) return;
    let name;
    try {name = relativeManagedPath(c.mountRoot,target);} catch {return;}
    const response = await call({action:'refresh',name});
    if (response.result?.[name] !== 'OK') throw Error('NASのフォルダー一覧を更新できません。');
    expires = 0;
  }
  return {snapshot,annotate,action,refreshDirectory};
}
