// macOS-only acceptance with independent launchd labels, ports, cache and mount.
import assert from "node:assert/strict";
import fs from "node:fs/promises";
import net from "node:net";
import os from "node:os";
import path from "node:path";
import {execFile} from "node:child_process";
import {promisify} from "node:util";
import {setTimeout as delay} from "node:timers/promises";
import {setupMacStorage} from "../macos-storage.js";
import {createManagedStorage} from "../managed-storage.js";
const exec = promisify(execFile);
const resources = process.argv[2];
if (process.platform !== "darwin" || !resources) throw Error("Pass the packaged Mac NAS resources path");
const production = JSON.parse(await fs.readFile(path.join(os.homedir(),".filnio","managed-storage.json"),"utf8"));
const home = await fs.realpath(await fs.mkdtemp(path.join(os.homedir(),".filnio-agent-qa-")));
const namespace = "app.filnio.qa." + path.basename(home).replace(/^\./,"").toLowerCase();
const domain = "gui/" + process.getuid() + "/" + namespace;
const volume = path.join(home,"FILNIO NAS");
const settings = {alias:production.sshAlias,root:production.remote.slice(production.remote.indexOf(":")+1),cacheGiB:1,freeGiB:1};
const port = async () => {
  const server=net.createServer();
  await new Promise((ok,no)=>{server.once("error",no);server.listen(0,"127.0.0.1",ok);});
  const n=server.address().port;
  await new Promise(ok=>server.close(ok));
  return n;
};
const davPort = await port();
let rcPort=await port();
while (rcPort===davPort || rcPort===davPort+1) rcPort=await port();
const options={home,namespace,davPort,rcPort};
const control = createManagedStorage({configFile:path.join(home,".filnio","managed-storage.json")});
async function mounted() {
  try {return (await fs.stat(volume)).dev !== (await fs.stat(home)).dev;} catch {return false;}
}
async function unmountFixture() {
  const real = await fs.realpath(volume);
  const expected = "/Volumes/FILNIO-NAS-" + davPort;
  assert.equal(real,expected);
  const {stdout} = await exec("/sbin/mount",[]);
  assert(stdout.split("\n").some(line=>line.startsWith("http://127.0.0.1:" + davPort + "/FILNIO-NAS-" + davPort + "/ on " + expected + " (webdav,")));
  await exec("/sbin/umount",[real]);
}
try {
  await setupMacStorage(settings,resources,options);
  assert(await mounted());
  assert((await control.snapshot(true)).available);
  await setupMacStorage(settings,resources,options);
  const mountHelper = path.join(home,"Library","Application Support","FILNIO","NAS","bin","filnio-mount");
  await exec(mountHelper,[path.join(path.dirname(path.dirname(mountHelper)),"mount.json")]);
  await exec("/bin/launchctl",["kickstart","-k",domain+".engine"]);
  let ready=false;
  for (let i=0;i<50;i++) {if ((await control.snapshot(true)).available){ready=true;break;} await delay(300);}
  assert(ready);
  await unmountFixture();
  assert(!await mounted());
  await exec("/bin/launchctl",["kickstart",domain+".mount"]);
  for (let i=0;i<150 && !await mounted();i++) await delay(300);
  if (!await mounted()) {
    const job = await exec("/bin/launchctl",["print",domain+".mount"]);
    const output = await fs.readFile(path.join(home,"Library","Application Support","FILNIO","NAS","mount-status.log"),"utf8").catch(()=>"");
    throw Error("launchd remount failed " + (output.match(/FILNIO mount status -?[0-9]+/g)||[]).slice(-3).join(", ") + ": " + (job.stdout.match(/last exit code = .*/)?.[0] || "no recorded exit"));
  }
  assert((await fs.readdir(volume)).length>0);
  console.log("PASS isolated provision, idempotent setup, launchd engine restart, unmount and launchd remount");
} finally {
  await exec("/bin/launchctl",["bootout",domain+".mount"]).catch(()=>{});
  await assert.rejects(exec("/bin/launchctl",["print",domain+".mount"]));
  if (await mounted()) await unmountFixture();
  await exec("/bin/launchctl",["bootout",domain+".engine"]).catch(()=>{});
  assert(!await mounted());
  await fs.rm(home,{recursive:true,force:true});
}
