// Exercise the real SSH handshake. All keys, credentials and pins belong to this test.
import assert from "node:assert/strict";
import crypto from "node:crypto";
import fs from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import ssh2 from "ssh2";
import { startFILNIOServer } from "../app-server.js";

const home = await fs.mkdtemp(path.join(os.tmpdir(), "filnio-identity-"));
process.env.HOME = process.env.USERPROFILE = home;
const api = await startFILNIOServer({host: "127.0.0.1", port: 0});
let passwordAttempts = 0;
async function fixture(port) {
  const key = ssh2.utils.generateKeyPairSync("ed25519");
  const fingerprint = "SHA256:" + crypto.createHash("sha256")
    .update(ssh2.utils.parseKey(key.private).getPublicSSH()).digest("base64url")
    .replaceAll("-", "+").replaceAll("_", "/");
  const server = new ssh2.Server({hostKeys: [key.private]}, client => {
    client.on("error", () => {});
    client.on("authentication", ctx => {
      if (ctx.method !== "password") return ctx.reject(["password"]);
      passwordAttempts++;
      ctx.accept();
    });
    client.on("ready", () => client.on("session", accept => accept().on("sftp", accept => accept())));
  });
  await new Promise((ok, fail) => server.once("error", fail).listen(port, "127.0.0.1", ok));
  return { server, fingerprint };
}
let target = await fixture(0);
const port = target.server.address().port;
const body = { host: "127.0.0.1", protocol: "sftp", port, username: "test", password: "fixture", initialPath: "/" };
async function request(route, data) {
  const response = await fetch(api.url + route, {method:"POST", headers:{"content-type":"application/json"}, body:JSON.stringify(data)});
  return {status:response.status, data:await response.json()};
}
const connect = approvedKey => request("/api/connect", {...body, approvedKey});
try {
  const first = await connect();
  assert.equal(first.status, 409);
  assert.equal(first.data.challenge.fingerprint, target.fingerprint);
  assert.equal((await connect({...first.data.challenge, endpoint: "other"})).status, 409);
  assert.equal(passwordAttempts, 0);
  for (const approval of [first.data.challenge, undefined]) {
    const session = await connect(approval);
    assert.equal(session.status, 200, session.data.error);
    const status = () => request("/api/session/status", {sessionId:session.data.sessionId});
    assert.equal((await status()).data.connected,true);
    await request("/api/disconnect", { sessionId:session.data.sessionId });
    assert.equal((await status()).data.connected,false);
  }
  await new Promise(resolve => target.server.close(resolve));
  target = await fixture(port);
  const changed = await connect({...first.data.challenge, fingerprint:target.fingerprint});
  assert.equal(changed.status, 409);
  assert.equal(changed.data.challenge, undefined);
  assert.equal(passwordAttempts, 2);
  console.log("SFTP first contact, endpoint-bound approval, reconnect and changed-key refusal passed");
} finally {
  await api.close();
  await new Promise(resolve => target.server.close(resolve));
  await fs.rm(home, {recursive:true, force:true});
}
