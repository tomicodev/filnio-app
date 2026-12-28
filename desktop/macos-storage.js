// macOS per-user NAS provisioning. Only the native desktop entry point calls this module.
import fs from "node:fs/promises";
import path from "node:path";
import os from "node:os";
import net from "node:net";
import crypto from "node:crypto";
import {execFile,spawn} from "node:child_process";
import {promisify} from "node:util";
import {setTimeout as pause} from "node:timers/promises";
const run = promisify(execFile);

const xml = value => String(value).replaceAll("&","&amp;").replaceAll("<","&lt;").replaceAll(">","&gt;").replaceAll('"',"&quot;");
const str = value => "<string>" + xml(value) + "</string>";
function agent(label,args,extra) {
  return '<?xml version="1.0" encoding="UTF-8"?><plist version="1.0"><dict><key>Label</key>'+str(label)+
    '<key>ProgramArguments</key><array>'+args.map(str).join("")+'</array><key>RunAtLoad</key><true/>'+extra+'</dict></plist>';
}
async function write(file,value) {
  const temp = file+"."+crypto.randomUUID();
  try { await fs.writeFile(temp,value,{mode:0o600,flag:"wx"}); await fs.rename(temp,file); }
  finally { await fs.rm(temp,{force:true}); }
}
async function passwordFile(file,password) {
  const child=spawn("/usr/sbin/htpasswd",["-niB","filnio"],{stdio:["pipe","pipe","ignore"]});
  let hash="";
  child.stdout.setEncoding("utf8").on("data",chunk=>{hash+=chunk;});
  const ended=new Promise((ok,no)=>{child.on("error",no);child.on("close",code=>code===0?ok():no(Error("NAS認証ファイルを作成できません。")));});
  child.stdin.on("error",()=>{});
  child.stdin.end(password+"\n");
  await ended;
  if (!/^filnio:\$2[aby]\$/.test(hash)) throw Error("NAS認証の生成に失敗しました。");
  await write(file,hash.trim()+"\n");
}
async function existing(file) {
  try{return JSON.parse(await fs.readFile(file,"utf8"));}catch(error){if(error.code==="ENOENT")return null;throw error;}
}
async function start(label,plist) {
  const domain="gui/"+process.getuid();
  try {await run("/bin/launchctl",["print",domain+"/"+label]); return;} catch {}
  await run("/bin/launchctl",["bootstrap",domain,plist]);
}

export async function setupMacStorage(input, resources, overrides={}) {
  if(process.platform!=="darwin") throw Error("macOSで実行してください。");
  const {alias,root}=input, cacheGiB=Number(input.cacheGiB ?? 48), freeGiB=Number(input.freeGiB ?? 32);
  if(typeof alias !== "string" || !/^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$/.test(alias) || typeof root!=="string" || !root.startsWith("/") ||
      /[\x00-\x1f]/.test(root) || root.split("/").includes("..")) throw Error("SSHの接続名とNASの絶対パスを確認してください。");
  if(![cacheGiB,freeGiB].every(x=>Number.isInteger(x)&&x>=1&&x<=65536)) throw Error("容量を1〜65536 GiBで指定してください。");
  const home=overrides.home || os.homedir(), namespace=overrides.namespace || "app.filnio.nas";
  const rcPort=overrides.rcPort || 18876, davPort=overrides.davPort || 18877;
  const base=path.join(home,"Library","Application Support","FILNIO","NAS"), agents=path.join(home,"Library","LaunchAgents");
  const configDir=path.join(home,".filnio"), configFile=path.join(configDir,"managed-storage.json");
  const rootFolder=path.join(home,"FILNIO NAS"), source=path.posix.normalize(root), remote="managed:"+source;
  const lock = net.createServer(socket => socket.destroy());
  await new Promise((resolve,reject) => {
    lock.once("error", () => reject(Error("別のNAS設定処理が進行中か、設定用ポートが使用中です。")));
    lock.listen(davPort + 1, "127.0.0.1", resolve);
  });
  try {
    const config=await existing(configFile) || await existing(path.join(base,"mount.json"));
    if(config && (config.sshAlias!==alias || config.remote!==remote || config.cacheGiB!==cacheGiB || config.freeGiB!==freeGiB)) {
      throw Error("設定済みのNASがあります。保留中の書き込みを保護するため、接続先を確認してください。");
    }
    await fs.mkdir(base,{recursive:true,mode:0o700});

    const bin=path.join(base,"bin"), cache=path.join(base,"cache"), engine=path.join(bin,"filnio-engine"), mount=path.join(bin,"filnio-mount");
    const auth=path.join(base,"credentials.json"), backend=path.join(base,"rclone.conf");
    for(const dir of [bin,cache,agents,configDir]) await fs.mkdir(dir,{recursive:true,mode:0o700});
    const previous=await existing(auth);
    if(config && !previous) throw Error("現在のNAS認証ファイルが必要です。");
    if(!config) {
      await fs.mkdir(rootFolder,{mode:0o700}).catch(error=>{if(error.code!=="EEXIST") throw error;});
      const stats=await fs.lstat(rootFolder);
      if(!stats.isDirectory() || stats.isSymbolicLink() || (await fs.readdir(rootFolder)).length) throw Error("マウント先が空ではありません。");
    }
    const secrets=previous || {rcPassword:crypto.randomBytes(32).toString("hex"),davPassword:crypto.randomBytes(32).toString("hex")};
    if(!previous) await write(auth,JSON.stringify(secrets));
    const rcAuth=path.join(base,"rc.htpasswd"), davAuth=path.join(base,"dav.htpasswd");
    for(const [name,destination] of [["filnio-engine",engine],["filnio-mount",mount]]) {
      const newFile=destination+".new";
      await fs.copyFile(path.join(resources,name),newFile); await fs.chmod(newFile,0o700);
      await run("/usr/bin/codesign",["--verify","--strict",newFile]);
      await fs.rename(newFile,destination);
    }
    await passwordFile(rcAuth,secrets.rcPassword); await passwordFile(davAuth,secrets.davPassword);
    await write(backend,"[nas-sftp]\ntype = sftp\nssh = /usr/bin/ssh -T -o BatchMode=yes -o StrictHostKeyChecking=yes -o ConnectTimeout=6 "+alias+"\nshell_type = none\ndisable_hashcheck = true\n\n[managed]\ntype = filnio\nremote = nas-sftp:\n");
    const davPath = config?.davEndpoint ? new URL(config.davEndpoint).pathname : "/FILNIO-NAS-" + davPort + "/";
    const settings={version:1,label:"NAS",sshAlias:alias,cacheGiB,freeGiB,mountRoot:rootFolder,remote,
      endpoint:"http://127.0.0.1:"+rcPort,davEndpoint:"http://127.0.0.1:"+davPort+davPath,credentialFile:auth,
      blockedPaths:config?.blockedPaths || overrides.blockedPaths || []};
    const engineLabel=namespace+".engine", mountLabel=namespace+".mount";
    // The mount helper consumes this private spec before FILNIO starts to advertise the drive.
    const spec=path.join(base,"mount.json");
    await write(spec,JSON.stringify(settings));
    const enginePlist=path.join(agents,engineLabel+".plist"), mountPlist=path.join(agents,mountLabel+".plist");
    const args=[engine,"serve","webdav",remote,"--config",backend,"--addr","127.0.0.1:"+davPort,"--htpasswd",davAuth,
      "--rc","--rc-addr","127.0.0.1:"+rcPort,"--rc-htpasswd",rcAuth,"--cache-dir",cache,"--vfs-cache-mode","full",
      "--vfs-cache-max-size",cacheGiB+"Gi","--vfs-cache-min-free-space",freeGiB+"Gi","--vfs-cache-max-age","336h",
      "--dir-cache-time","10s","--vfs-cache-poll-interval","1m","--vfs-write-back","5s","--contimeout","8s","--timeout","45s"];
    if (davPath !== "/") args.push("--baseurl",davPath.endsWith("/") ? davPath.slice(0,-1) : davPath);
    await write(enginePlist,agent(engineLabel,args,'<key>KeepAlive</key><true/><key>ThrottleInterval</key><integer>10</integer><key>EnvironmentVariables</key><dict><key>FILNIO_MANAGED_CACHE</key><string>1</string></dict>'));
    await write(mountPlist,agent(mountLabel,[mount,spec],'<key>StartInterval</key><integer>30</integer><key>StandardErrorPath</key>'+str(path.join(base,'mount-status.log'))));
    await start(engineLabel,enginePlist);
    let ready=false;
    for(let i=0;i<35&&!ready;i++){
      try {
        const response=await fetch(settings.endpoint+"/filnio/status",{method:"POST",redirect:"error",signal:AbortSignal.timeout(1500),
          headers:{"Content-Type":"application/json",Authorization:"Basic "+Buffer.from("filnio:"+secrets.rcPassword).toString("base64")},body:JSON.stringify({fs:remote})});
        ready=response.ok && (await response.json()).version>=2;
      } catch {}
      if(!ready)await pause(500);
    }
    if(!ready)throw Error("NASキャッシュサービスを起動できません。接続先とポートを確認してください。");
    await run(mount,[spec],{timeout:45000});
    await start(mountLabel,mountPlist);
    await write(configFile,JSON.stringify(settings,null,2));
    return {mountRoot:rootFolder,cacheGiB,freeGiB};
  } finally { await new Promise(resolve => lock.close(resolve)); }
}
