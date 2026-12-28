import { execFileSync } from "node:child_process";
import http from "node:http";
import fs from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";
// Load the server only after isolating local settings and connection credentials.
const smokeHome = await fs.mkdtemp(path.join(os.tmpdir(), "filnio-smoke-"));
for (const key of Object.keys(process.env)) {
  if (/^(LIFEOS_|FILNIO_|FILEHUB_)/i.test(key)) delete process.env[key];
}
Object.assign(process.env, {
  HOME: smokeHome, USERPROFILE: smokeHome, TMPDIR: smokeHome, TMP: smokeHome, TEMP: smokeHome
});
const { safeDownloadName, startFILNIOServer } = await import("../app-server.js");

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const publicDir = path.join(root, "public");

function assert(condition, message) {
  if (!condition) throw new Error(message);
}

async function fetchJson(url) {
  const response = await fetch(url);
  assert(response.ok, `${url} returned ${response.status}`);
  return response.json();
}

async function fetchText(url) {
  const response = await fetch(url);
  assert(response.ok, `${url} returned ${response.status}`);
  return response.text();
}

function checkSyntax() {
  execFileSync(process.execPath, ["--check", path.join(publicDir, "app.js")], { stdio: "pipe" });
  execFileSync(process.execPath, ["--check", path.join(root, "app-server.js")], { stdio: "pipe" });
  execFileSync(process.execPath, ["--check", path.join(root, "server.js")], { stdio: "pipe" });
  execFileSync(process.execPath, ["--check", path.join(root, "main.js")], { stdio: "pipe" });
}

// Credential-at-rest + auth checks run in a child process with an isolated HOME
// so they never touch the real ~/.filnio.
function checkCredentials() {
  const isolatedHome = path.join(os.tmpdir(), `filehub-credtest-${process.pid}`);
  execFileSync(process.execPath, [path.join(root, "scripts", "test-credentials.mjs")], {
    stdio: "pipe",
    // The child refuses to run without this flag, so a stray direct
    // `node scripts/test-credentials.mjs` can never wipe the real ~/.filnio.
    env: { ...process.env, USERPROFILE: isolatedHome, HOME: isolatedHome, FILEHUB_TEST_HOME_OK: "1" }
  });
}

// One tool, one job: FILNIO must NOT re-implement LifeOS(Web) features.
// The only permitted LifeOS traffic is connection-source distribution (client-config).
// This test asserts the over-integration has been fully removed and stays removed.
async function checkLifeOsRemoved() {
  const serverCode = await fs.readFile(path.join(root, "app-server.js"), "utf8");
  const appJs = await fs.readFile(path.join(publicDir, "app.js"), "utf8");
  const stylesCss = await fs.readFile(path.join(publicDir, "styles.css"), "utf8");

  const forbiddenInServer = [
    "operation-logs",
    "postLifeOsOperationLog",
    "logOperation",
    "review-status",
    "annotateReviewStatus",
    "fetchLifeOsReviewStatuses",
    "fetchLifeOsJson",
    "/api/markdown"
  ];
  for (const needle of forbiddenInServer) {
    assert(!serverCode.includes(needle), `LifeOS over-integration must be removed from app-server.js: ${needle}`);
  }

  const forbiddenInApp = [
    "/api/markdown",
    "openMarkdownDocument",
    "saveMarkdownDocument",
    "renderMarkdownRelations",
    "reviewStatusLabel",
    "review-badge",
    "Markdown Vault"
  ];
  for (const needle of forbiddenInApp) {
    assert(!appJs.includes(needle), `LifeOS over-integration must be removed from public/app.js: ${needle}`);
  }

  assert(!stylesCss.includes("review-badge"), "review-badge style must be removed from styles.css");
  assert(!stylesCss.includes("markdown-editor"), "markdown editor style must be removed from styles.css");

  // The one permitted LifeOS integration — connection-source distribution — must remain.
  assert(serverCode.includes("fetchLifeOsClientConfig"), "client-config fetch must remain");
  assert(serverCode.includes("/api/filehub/client-config"), "client-config endpoint must remain");
  assert(serverCode.includes("lifeOsSourceToServer"), "client-config -> server mapping must remain");
}

async function checkStaticUi(html) {
  const requiredIds = [
    "app",
    "sidebarToggle",
    "sidebarCloseBtn",
    "homeView",
    "homeSearchInput",
    "categoryGrid",
    "storageGrid",
    "workspace",
    "browser",
    "fileRows",
    "previewPane",
    "viewToggleBtn",
    "contextMenu",
    "viewer",
    "miniPlayer"
  ];
  for (const id of requiredIds) assert(html.includes(`id="${id}"`), `missing #${id}`);
  assert(/styles\.css\?v=20261228-list/.test(html), "stylesheet cache version is stale");
  assert(/app\.js\?v=20261228-list/.test(html), "script cache version is stale");
  assert(["favorites.css", "favorites.js"].every(name => html.includes(name+"?v=20261228-list")), "favorites assets are stale");

  // Offline: no font CDN, fonts bundled and served locally.
  assert(!/googleapis|gstatic/.test(html), "index.html must not load fonts from a CDN");

  const css = (await Promise.all(["styles.css", "library.css"].map(name => fs.readFile(path.join(publicDir, name), "utf8")))).join("\n");
  const js = await fs.readFile(path.join(publicDir, "app.js"), "utf8");
  assert(css.includes("@font-face") && css.includes("Material Symbols Outlined"), "Material Symbols must be bundled via @font-face");
  assert(css.includes('font-feature-settings: "liga"') || css.includes("font-feature-settings: 'liga'"), "icon ligatures must be enabled locally");
  for (const fontFile of ["material-symbols-outlined.woff2", "inter-latin.woff2", "inter-latin-ext.woff2"]) {
    const stat = await fs.stat(path.join(publicDir, "fonts", fontFile));
    assert(stat.size > 1000, `bundled font missing or too small: ${fontFile}`);
  }
  assert(css.includes("object-fit: contain"), "media thumbnails must preserve aspect ratio");
  assert(css.includes(".app.sidebar-collapsed .sidebar") && css.includes("width: 0"), "closed desktop sidebar must not leave a visible gutter");
  assert(css.includes("position: sticky") && css.includes(".sidebar-close"), "sidebar close button must stay visible");
  assert(!css.includes(".thumb.video-placeholder") && css.includes(".thumb:hover .hover-play"), "play control must be limited to a hovered thumbnail");
  assert(css.includes(".workspace") && css.includes(".preview-pane"), "Windows desktop workspace preview pane is missing");
  assert(!js.includes("video-placeholder") && js.includes("thumb.prepend(fileGlyph(entry))"), "failed thumbnails need a normal file glyph");
  assert(js.includes("dataset.sidebar") && !js.includes("sidebar.style.setProperty(\"transform\""), "sidebar state must be class-driven, not inline-transform driven");
  assert(js.includes("addNetworkPlace"), "SMB/UNC network place workflow is missing");
  assert(js.includes("サーバーへ接続") && js.includes("connectToSshHost"), "SSH/SFTP must remain a first-class desktop action");

  // 課題A: a LifeOS-distributed server has no stored password, so clicking it must
  // ask for credentials instead of just failing. Without this route the only way in
  // is to retype the whole connection by hand, which is what blocked the user.
  assert(html.includes('id="connectNote"'), "credential prompt note element is missing");
  assert(html.includes('id="rememberCredentialsToggle"'), "remember-credentials toggle is missing");
  assert(js.includes("openCredentialPrompt"), "credential prompt is missing");
  assert(js.includes("needsCredentials"), "credential detection is missing");
  assert(js.includes("saveCredentialsForTarget"), "credential save-back is missing");
  assert(js.includes("connectToSavedServer") && js.includes("connectToSshHost"), "server/ssh rows must route through the credential-aware connect");

  // Brand tokens + dark theme (UI/UX master spec).
  assert(css.includes("--primary: #1667EF"), "FILNIO PRIMARY token (light) is missing");
  assert(css.includes("--primary: #70BEFF"), "FILNIO PRIMARY token (dark) is missing");
  assert(css.includes('prefers-color-scheme: dark') && css.includes('[data-theme="dark"]'), "dark theme blocks are missing");
  assert(css.includes("--brand-gradient"), "brand gradient token is missing");
  assert(css.includes('"Yu Gothic UI"'), "Japanese font stack is missing");
  // No hardcoded hex colors outside token definition lines.
  const strayHex = css.split("\n").filter((line) => /#[0-9a-fA-F]{3,8}\b/.test(line) && !/^\s*--[\w-]+:/.test(line));
  assert(strayHex.length === 0, `hex colors outside token definitions: ${strayHex.slice(0, 3).join(" | ")}`);
  // Japanese, sortable list headers.
  assert(html.includes('data-sort="name"') && html.includes("名前"), "list header must be Japanese and sortable");
  assert(js.includes("toggleSortColumn"), "sortable header handler is missing");
  assert(js.includes("cycleTheme"), "theme switcher is missing");

  // Desktop UX (UI/UX master spec P2/P3).
  assert(html.includes("helpDialog"), "keyboard help dialog is missing");
  assert(html.includes("sidebarResizer") && html.includes("previewResizer"), "pane resizers are missing");
  assert(js.includes("selectRangeTo"), "shift range selection is missing");
  assert(js.includes("typeaheadJump"), "type-ahead jump is missing");
  assert(js.includes("inline-rename"), "inline rename is missing");
  assert(js.includes("dropDragItemsInto"), "in-app drag & drop is missing");
  assert(js.includes("serverPreviewable") && js.includes("proxyUrl"), "RAW/RED preview wiring is missing");
  assert(js.includes("RAW_VIDEO_EXTS"), "RAW video extension list is missing");
  assert(css.includes(":focus-visible"), "keyboard focus ring is missing");
  assert(css.includes(".context-menu"), "context menu styles are missing");
  assert(!html.includes("actionDialog"), "mobile-style action sheet must be removed");
}

async function checkApi(baseUrl) {
  const locations = await fetchJson(`${baseUrl}/api/locations`);
  assert(Array.isArray(locations.locations), "locations response must include locations[]");
  assert(locations.locations.length > 0, "locations list is empty");

  const firstPath = locations.locations.find((item) => item?.path)?.path;
  assert(firstPath, "no usable location path");
  const list = await fetchJson(`${baseUrl}/api/local/list?path=${encodeURIComponent(firstPath)}`);
  assert(typeof list.path === "string", "local list must include path");
  assert(Array.isArray(list.entries), "local list must include entries[]");

  const servers = await fetchJson(`${baseUrl}/api/servers`);
  assert(Array.isArray(servers.servers), "servers response must include servers[]");
  for (const server of servers.servers.filter((item) => item.source === "lifeos")) {
    assert(!("password" in server), "LifeOS server list must not expose passwords");
    assert(!("privateKey" in server), "LifeOS server list must not expose private keys");
    assert(server.hasPassword === false || typeof server.hasPassword === "boolean", "LifeOS server must report credential state as a boolean");
  }

  // Markdown Vault has been removed from FILNIO (One tool, one job).
  const markdownGone = await fetch(`${baseUrl}/api/markdown/list?path=%2F`);
  assert(markdownGone.status === 404, "/api/markdown/* must no longer be served");

  // Media preview engine (RAW/RED) — endpoints wired and tool detection reports.
  const tools = await fetchJson(`${baseUrl}/api/media/tools`);
  assert(typeof tools.ffmpeg === "boolean" && typeof tools.redline === "boolean", "media tools status must report ffmpeg/redline booleans");
  const infoResp = await fetch(`${baseUrl}/api/media/info?path=${encodeURIComponent("nonexistent.r3d")}`);
  assert(infoResp.ok, "media info endpoint must respond");
  const info = await infoResp.json();
  assert(info.kind === "raw", ".r3d must be classified as raw");
  const badThumb = await fetch(`${baseUrl}/api/media/thumbnail?path=${encodeURIComponent(path.join(smokeHome, "does-not-exist.r3d"))}`);
  assert(badThumb.status === 422, "thumbnail of a missing file must fail cleanly (422)");

  // LifeOS URL is configurable, not hardcoded across the codebase.
  const config = await fetchJson(`${baseUrl}/api/config`);
  assert(typeof config.lifeOsBaseUrl === "string", "config must expose lifeOsBaseUrl as a string");
  assert(config.lifeOsBaseUrl === "", "a fresh profile must not have a distribution server");
  assert(typeof config.hasToken === "boolean", "config must report token state without exposing it");
  assert(!("lifeOsApiToken" in config), "config endpoint must not leak the token value");

  const serverSource = await fs.readFile(path.join(root, "app-server.js"), "utf8");
  assert(config.defaultLifeOsBaseUrl === "", "the distribution URL must default to empty");
  // Example paths in validation messages are fine. Check only default entries.
  assert(!/path:\s*"[A-Z]:\\\\/.test(serverSource), "personal drive paths must not be hardcoded default locations");
}

async function checkRangeRequests(baseUrl) {
  // Verify HTTP byte-range handling, especially suffix ranges ("bytes=-N").
  const tmpFile = path.join(os.tmpdir(), `filehub-range-${process.pid}.bin`);
  const total = 1000;
  const buf = Buffer.alloc(total);
  for (let i = 0; i < total; i += 1) buf[i] = i % 256;
  await fs.writeFile(tmpFile, buf);
  try {
    // Suffix range: last 16 bytes.
    const suffix = await fetch(`${baseUrl}/api/local/raw?path=${encodeURIComponent(tmpFile)}`, { headers: { Range: "bytes=-16" } });
    assert(suffix.status === 206, `suffix range must return 206 (got ${suffix.status})`);
    assert(suffix.headers.get("content-range") === `bytes 984-999/${total}`, `suffix range must map to the last bytes (got ${suffix.headers.get("content-range")})`);
    const suffixBody = Buffer.from(await suffix.arrayBuffer());
    assert(suffixBody.length === 16, "suffix range body must be 16 bytes");
    assert(suffixBody.equals(buf.subarray(984)), "suffix range body must equal the last 16 bytes");

    // Bounded range.
    const bounded = await fetch(`${baseUrl}/api/local/raw?path=${encodeURIComponent(tmpFile)}`, { headers: { Range: "bytes=10-19" } });
    assert(bounded.status === 206, "bounded range must return 206");
    const boundedBody = Buffer.from(await bounded.arrayBuffer());
    assert(boundedBody.equals(buf.subarray(10, 20)), "bounded range body must equal bytes 10-19");
  } finally {
    await fs.rm(tmpFile, { force: true }).catch(() => {});
  }
}

async function checkTransferApi(baseUrl) {
  const jobs = await fetchJson(`${baseUrl}/api/transfer/jobs`);
  assert(Array.isArray(jobs.jobs), "transfer jobs response must include jobs[]");

  // A transfer needs a live remote session; without one the API must reject cleanly.
  const noSession = await fetch(`${baseUrl}/api/transfer`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ direction: "upload", items: [{ path: "x", type: "file" }], destinationDir: "/" })
  });
  assert(noSession.status === 401, "transfer without a session must return 401");

  const cancelUnknown = await fetch(`${baseUrl}/api/transfer/cancel`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ jobId: "does-not-exist" })
  });
  assert(cancelUnknown.status === 404, "cancelling an unknown job must return 404");

  // The SSE progress stream must open and push an initial snapshot.
  const controller = new AbortController();
  const stream = await fetch(`${baseUrl}/api/transfer/stream`, { signal: controller.signal });
  assert(stream.ok, "transfer SSE stream must open");
  assert((stream.headers.get("content-type") || "").includes("text/event-stream"), "transfer stream must be text/event-stream");
  const reader = stream.body.getReader();
  const firstChunk = await reader.read();
  const text = new TextDecoder().decode(firstChunk.value || new Uint8Array());
  assert(text.includes("snapshot"), "transfer SSE stream must emit an initial snapshot");
  controller.abort();
  await reader.cancel().catch(() => {});
}

async function checkAccessTokenProtection() {
  const token = "test-token-123456";
  const server = await startFILNIOServer({ host: "127.0.0.1", port: 0, staticDir: publicDir, accessToken: token });
  try {
    const blocked = await fetch(`${server.url}/api/locations`);
    assert(blocked.status === 401, "token-protected API must reject requests without token");

    const opened = await fetch(`${server.url}/?token=${encodeURIComponent(token)}`, { redirect: "manual" });
    assert(opened.status === 200, "token-protected UI must open with token query");
    const cookie = opened.headers.get("set-cookie") || "";
    assert(cookie.includes("filehub_token="), "token-protected UI must set auth cookie");

    const allowed = await fetch(`${server.url}/api/locations`, { headers: { cookie } });
    assert(allowed.ok, "token-protected API must accept auth cookie");
  } finally {
    await server.close();
  }
}

async function checkSecurityBoundaries(baseUrl) {
  for (const name of ["..", "..\\outside.txt", "folder/file.txt", "CON.txt", "file.txt:stream"]) {
    let rejected = false;
    try { safeDownloadName(name); } catch { rejected = true; }
    assert(rejected, `unsafe remote name accepted: ${name}`);
  }
  assert(safeDownloadName("日本語.txt") === "日本語.txt", "normal remote names must remain usable");

  let lanRejected = false;
  try { await startFILNIOServer({ host: "192.0.2.1", port: 0 }); } catch { lanRejected = true; }
  assert(lanRejected, "a LAN listener without TLS and token must be rejected");

  const reboundStatus = await new Promise((resolve, reject) => {
    http.get(`${baseUrl}/api/locations`, { headers: { Host: "attacker.example" } }, (response) => {
      response.resume();
      resolve(response.statusCode);
    }).on("error", reject);
  });
  assert(reboundStatus === 403, "loopback browser mode must reject an untrusted Host header");

  const uploadDir = path.join(os.tmpdir(), "filehub-uploads");
  const before = new Set(await fs.readdir(uploadDir).catch(() => []));
  const form = new FormData();
  form.append("file", new Blob(["rejected upload"]), "bad.txt");
  const rejectedUpload = await fetch(`${baseUrl}/api/upload-browser?sessionId=missing`, { method: "POST", body: form });
  assert(rejectedUpload.status === 401, "missing remote session must be rejected before upload");
  const after = await fs.readdir(uploadDir).catch(() => []);
  assert(after.every((name) => before.has(name)), "rejected upload must not leave a temporary file");

  const folder = await fs.mkdtemp(path.join(os.tmpdir(), "filnio-svg-"));
  try {
    const svg = path.join(folder, "untrusted.svg");
    await fs.writeFile(svg, '<svg xmlns="http://www.w3.org/2000/svg"></svg>');
    const raw = await fetch(`${baseUrl}/api/local/raw?path=${encodeURIComponent(svg)}`);
    assert(raw.ok, "SVG fixture must be readable");
    assert((raw.headers.get("content-disposition") || "").includes("attachment"), "active content must download as an attachment");
    assert((raw.headers.get("content-security-policy") || "").includes("sandbox"), "raw content must have a sandbox CSP");
  } finally {
    await fs.rm(folder, { recursive: true, force: true });
  }
}

async function checkLocalFileOperations(baseUrl) {
  const folder = await fs.mkdtemp(path.join(os.tmpdir(), "filnio-ops-"));
  const request = (endpoint, body) => fetch(`${baseUrl}${endpoint}`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ side: "local", ...body })
  });
  try {
    const invalid = await request("/api/mkdir", { path: folder, name: "../outside" });
    assert(invalid.status === 400, "folder name must not escape the current folder");
    const made = await request("/api/mkdir", { path: folder, name: "Created" });
    assert(made.ok, "create folder must succeed");
    const source = path.join(folder, "source.txt");
    const copied = path.join(folder, "copied.txt");
    const renamed = path.join(folder, "renamed.txt");
    await fs.writeFile(source, "source content\n");
    const copy = await request("/api/copy", { from: source, to: copied, type: "file" });
    assert(copy.ok && (await fs.readFile(copied, "utf8")) === "source content\n", "copy must preserve content");
    const duplicateCopy = await request("/api/copy", { from: source, to: copied, type: "file" });
    assert(duplicateCopy.status === 400, "copy must refuse overwrite");
    const rename = await request("/api/rename", { from: copied, to: renamed });
    assert(rename.ok, "rename must succeed");
    for (const endpoint of ["/api/rename", "/api/move"]) {
      const overwrite = await request(endpoint, { from: source, to: renamed });
      assert(overwrite.status === 400, `${endpoint} must refuse overwrite`);
      assert((await fs.readFile(renamed, "utf8")) === "source content\n", "destination must stay intact");
    }
    const moved = path.join(folder, "Created", "moved.txt");
    const move = await request("/api/move", { from: renamed, to: moved });
    assert(move.ok && (await fs.readFile(moved, "utf8")) === "source content\n", "move must preserve content");
    const deleted = await request("/api/delete", { path: moved, type: "file" });
    assert(deleted.status === 501, "browser server must not permanently delete local files");
    assert((await fs.readFile(moved, "utf8")) === "source content\n", "blocked delete must preserve the file");
  } finally {
    await fs.rm(folder, { recursive: true, force: true });
  }
}

async function checkDesktopTrash() {
  const folder = await fs.mkdtemp(path.join(os.tmpdir(), "filnio-trash-"));
  const source = path.join(folder, "source.txt");
  const trashed = path.join(folder, "trashed.txt");
  await fs.writeFile(source, "recoverable\n");
  let opened = null;
  const server = await startFILNIOServer({
    host: "127.0.0.1",
    port: 0,
    staticDir: publicDir,
    trashLocal: (target) => fs.rename(target, trashed),
    openLocal: (target) => { opened = target; return ""; }
  });
  try {
    const open = await fetch(`${server.url}/api/local/open`, {
      method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ path: source })
    });
    assert(open.ok && opened === source, "unsupported files must delegate to the OS open handler");
    const invalid = await fetch(`${server.url}/api/local/open`, {
      method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ path: folder })
    });
    assert(invalid.status === 400 && opened === source, "non-files must not invoke the OS handler");
    const response = await fetch(`${server.url}/api/delete`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ side: "local", path: source, type: "file" })
    });
    assert(response.ok, "desktop delete must delegate to trash");
    assert((await fs.readFile(trashed, "utf8")) === "recoverable\n", "trashed file must remain recoverable");
  } finally {
    await server.close();
    await fs.rm(folder, { recursive: true, force: true });
  }
}

async function main() {
  checkSyntax();
  checkCredentials();
  await checkLifeOsRemoved();
  const server = await startFILNIOServer({ host: "127.0.0.1", port: 0, staticDir: publicDir });
  try {
    const html = await fetchText(server.url);
    await checkStaticUi(html);
    await fetchText(`${server.url}/styles.css?v=20261228-list`);
    await fetchText(`${server.url}/app.js?v=20261228-list`);
    await fetchText(`${server.url}/library.css?v=20261228-list`);
    for (const name of ["favorites.js","favorites.css"]) await fetchText(server.url+"/"+name+"?v=20261228-list");
    const fontResp = await fetch(`${server.url}/fonts/material-symbols-outlined.woff2`);
    assert(fontResp.ok, "bundled icon font must be served over HTTP");
    assert((fontResp.headers.get("content-type") || "").includes("font/woff2"), "icon font must be served as font/woff2");
    await checkApi(server.url);
    await checkRangeRequests(server.url);
    await checkTransferApi(server.url);
    await checkLocalFileOperations(server.url);
    await checkDesktopTrash();
    await checkAccessTokenProtection();
    await checkSecurityBoundaries(server.url);
    console.log("desktop smoke passed");
  } finally {
    await server.close();
  }
}

try {
  await main();
} catch (error) {
  console.error(error.stack || error.message);
  process.exitCode = 1;
} finally {
  await fs.rm(smokeHome, {recursive:true, force:true});
}
