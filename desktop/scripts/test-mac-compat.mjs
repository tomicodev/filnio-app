import assert from "node:assert/strict";
import fs from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import {startMacCompat} from "./start-mac-compat.mjs";

const originalEnv = {...process.env};
const home = await fs.mkdtemp(path.join(os.tmpdir(), "filnio-compat-"));
const testProfile = path.join(home, "Library", "Application Support", "FILNIO Compat", ".filnio");
const sessions = [];
async function launch() {
  let launchUrl;
  const app = await startMacCompat({home, openBrowser: async url => { launchUrl = url; }});
  sessions.push(app);
  const {origin, hostname, port} = new URL(launchUrl);
  assert.equal(hostname, "127.0.0.1");
  assert(Number(port) > 0);
  assert(!launchUrl.includes("?"));
  const request = (route, options) => fetch(origin + route, {redirect:"manual", ...options});
  assert.equal((await request("/api/locations")).status, 401);
  assert.equal((await request("/compat")).status, 401);
  const entry = await fetch(launchUrl, {redirect:"manual"});
  assert.equal(entry.status, 303);
  assert.equal(entry.headers.get("location"), "/compat");
  const set = entry.headers.get("set-cookie");
  assert(set.includes("HttpOnly") && set.includes("SameSite=Strict"));
  const cookie = set.split(";")[0];
  assert(!launchUrl.includes(cookie.split("=")[1]));
  assert.equal((await fetch(launchUrl, {redirect:"manual"})).status, 410);
  const auth = (route, options = {}) => request(route, {...options, headers:{cookie, ...options.headers}});
  const stop = () => auth("/api/compat/stop", {method:"POST", headers:{origin,"X-FILNIO-Exit":"yes"}});
  return {origin, request, auth, stop, cookie, app};
}

try {
  const mainProfile = path.join(home, ".filnio");
  await fs.mkdir(mainProfile);
  await fs.mkdir(path.join(home, ".ssh"));
  await fs.mkdir(path.join(home, "Documents"));
  await fs.writeFile(path.join(home, ".ssh", "config"), "Host fixture\n  HostName fixture.invalid\n");
  await fs.writeFile(path.join(mainProfile, "servers.json"), '{"servers":[{"host":"fixture.invalid"}]}');
  await fs.writeFile(path.join(mainProfile, "appearance.json"), '{"font":20}');
  await fs.writeFile(path.join(home, "Documents", "試験.txt"), "compat");
  Object.assign(process.env, {FILEHUB_ALLOW_LAN:"1", FILEHUB_HOST:"0.0.0.0", PORT:"1",
    LIFEOS_BASE_URL:"https://fixture.invalid", FILEHUB_FFMPEG:"ignore-me"});
  const one = await launch();
  assert.equal(process.env.FILEHUB_HOST, undefined);
  assert.equal(process.env.FILEHUB_ALLOW_LAN, undefined);
  assert.equal(process.env.LIFEOS_BASE_URL, undefined);
  assert.equal(process.env.FILEHUB_FFMPEG, undefined);
  for (const route of ["/", "/compat", "/index.html", "/compat/pane"]) {
    const result = await one.auth(route);
    assert.equal(result.status, 200);
    assert.equal(result.headers.get("x-frame-options"),route==="/compat/pane" ? "SAMEORIGIN" : "DENY");
    const html = await result.text();
    assert(html.includes('id="compatStop"') && html.includes('src="/app.js'));
    assert(html.includes('id="rememberCredentialsToggle" disabled') && html.includes('id="saveServerBtn" disabled'));
    assert(html.includes('id="compatCredentials"') && html.includes('id="settingsTokenInput" disabled'));
    assert(html.includes('src="/favorites.js?v=20261228-list"'));
    assert(!html.includes(one.cookie.split("=")[1]));
  }
  assert.equal((await one.auth("/app.js")).status, 200);
  const data = async route => {
    const response = await one.auth(route);
    assert.equal(response.status, 200);
    return response.json();
  };
  assert.equal((await data("/api/ssh-config")).hosts.length, 0);
  assert.equal((await data("/api/servers")).servers.length, 0);
  assert((await data("/api/locations")).locations.some(place => place.id === "home" && place.path === home));
  const listed = await data("/api/local/list?path=" + encodeURIComponent(path.join(home, "Documents")));
  assert(listed.entries.some(entry => entry.name === "試験.txt" && entry.size === 6));
  assert.equal((await data("/api/appearance")).font, undefined);
  const save = await one.auth("/api/appearance", {method:"POST", headers:{origin:one.origin,
    "Content-Type":"application/json"}, body:JSON.stringify({font:16})});
  assert.equal(save.status, 200);
  assert.equal(JSON.parse(await fs.readFile(path.join(testProfile, "appearance.json"), "utf8")).font, 16);
  assert.equal(JSON.parse(await fs.readFile(path.join(mainProfile, "appearance.json"), "utf8")).font, 20);
  const second = await launch();
  assert.notEqual(one.origin, second.origin);
  assert.equal((await second.request("/api/locations", {headers:{cookie:one.cookie}})).status, 401);
  assert.equal((await one.auth("/api/compat/stop", {method:"POST"})).status, 403);
  assert.equal((await one.auth("/api/compat/stop", {method:"POST", headers:{
    origin:"https://fixture.invalid", "X-FILNIO-Exit":"yes"}})).status, 403);
  assert.equal((await one.stop()).status, 204);
  await new Promise(resolve => setTimeout(resolve, 100));
  await assert.rejects(one.auth("/api/locations"));
  assert.equal((await second.auth("/api/locations")).status, 200);
  await second.app.close();
  await assert.rejects(second.auth("/api/locations"));
  console.log("PASS: isolated profiles, local browsing, one-use launch, session isolation, stop and shutdown");
} finally {
  for (const session of sessions) await session.close();
  Object.assign(process.env, originalEnv);
  await fs.rm(home, {recursive:true, force:true});
}
