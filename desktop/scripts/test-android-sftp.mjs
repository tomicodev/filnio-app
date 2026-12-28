import assert from "node:assert/strict";
import {execFile} from "node:child_process";
import crypto from "node:crypto";
import {promisify} from "node:util";
import ssh2 from "ssh2";

const serial = process.argv[2];
if (!/^emulator-\d+$/.test(serial || "")) throw Error("Use a disposable emulator with the debug app and instrumentation installed.");
const run = promisify(execFile);
const adb = async (...args) => (await run("adb", ["-s",serial,...args], {timeout:85000})).stdout.trim();
let auth = 0;
async function fixture() {
  const key = ssh2.utils.generateKeyPairSync("ed25519");
  const fp = "SHA256:" + crypto.createHash("sha256").update(ssh2.utils.parseKey(key.private).getPublicSSH()).digest("base64").replace(/=+$/,"");
  const server = new ssh2.Server({hostKeys:[key.private]}, client => {
    client.on("error",()=>{});
    client.on("authentication", ctx => {
      if (ctx.method !== "password") return ctx.reject(["password"]);
      auth++; ctx.accept();
    });
    client.on("ready",()=>client.on("session", accept=>accept().on("sftp", accept=>{
      const sftp=accept();
      sftp.on("REALPATH",id=>sftp.name(id,[{filename:"/",longname:"/",attrs:{}}]));
    })));
  });
  await new Promise(resolve => server.listen(0,"127.0.0.1",resolve));
  return {server,fp,port:server.address().port};
}
const first = await fixture(), second = await fixture();
const port = await adb("reverse","tcp:0","tcp:"+first.port);
assert.match(port,/^\d+$/);
try {
  for (const phase of ["cancel","approve","reconnect","changed"]) {
    const target = phase==="changed" ? second : first;
    if (phase==="changed") await adb("reverse","tcp:"+port,"tcp:"+second.port);
    const report = await adb("shell","am","instrument","-r","-w","-e","suite","sftp-identity","-e","phase",phase,
      "-e","port",port,"-e","fingerprint",target.fp,"app.filnio.android.test/local.filehub.android.FilnioTestRunner");
    if(!report.includes("INSTRUMENTATION_CODE: -1")) throw Error(report);
    assert.equal(auth,["cancel","approve","reconnect","changed"].indexOf(phase) - (phase==="changed"?1:0));
    console.log("Android SFTP " + phase + " passed");
  }
} finally {
  await adb("reverse","--remove","tcp:"+port);
  await Promise.all([first,second].map(x=>new Promise(resolve=>x.server.close(resolve))));
}
