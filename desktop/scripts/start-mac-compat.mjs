import {execFile} from "node:child_process";
import {randomBytes} from "node:crypto";
import fs from "node:fs/promises";
import http from "node:http";
import os from "node:os";
import path from "node:path";
import {fileURLToPath} from "node:url";
import {promisify} from "node:util";

const root = fileURLToPath(new URL("../", import.meta.url));
const run = promisify(execFile);

async function openOnMac(url) {
  // Launch Services may know about a browser installed outside /Applications.
  for (const bundle of ["org.mozilla.firefox", "com.apple.Safari", null]) {
    try {
      await run("/usr/bin/open", bundle ? ["-b", bundle, url] : [url], {timeout: 10000});
      return;
    } catch { /* Do not print the one-use launch address. */ }
  }
  throw new Error("browser");
}

// Runs on the compatibility page, alongside the standard FILNIO renderer.
function compatibilityControls() {
  const stop = document.querySelector("#compatStop");
  stop.onclick = async () => {
    stop.disabled = true;
    try {
      const response = await fetch("/api/transfer/jobs");
      if (!response.ok) throw new Error();
      const {jobs} = await response.json();
      if (jobs.some(job => ["running", "queued"].includes(job.status))) {
        alert("転送が終わってから、もう一度終了してください。");
        return;
      }
      if (!confirm("FILNIO 互換版を終了しますか？")) return;
      const result = await fetch("/api/compat/stop", {method:"POST", headers:{"X-FILNIO-Exit":"yes"}});
      if (!result.ok) throw new Error();
      // Leave the renderer so its event stream cannot reconnect after shutdown.
      const ended = new Blob(['<!DOCTYPE html><html lang="ja"><meta charset="utf-8"><title>FILNIO</title>',
        '<p>FILNIO 互換版を終了しました。このタブを閉じてください。</p></html>'], {type:"text/html"});
      location.replace(URL.createObjectURL(ended));
    } catch { alert("接続を確認できませんでした。"); }
    finally { stop.disabled = false; }
  };

  // Safari 16 has dialog support but lacks the HTML popover API.
  const panel = document.querySelector("#appearancePanel");
  const button = document.querySelector("#appearanceBtn");
  if (panel && button && !panel.showPopover) {
    panel.hidden = true;
    Object.assign(panel.style, {position:"fixed", zIndex:"999"});
    panel.showPopover = () => { panel.hidden = false; };
    button.onclick = () => { panel.hidden = !panel.hidden; };
    document.addEventListener("pointerdown", event => {
      if (!panel.contains(event.target) && !button.contains(event.target)) panel.hidden = true;
    });
    document.addEventListener("keydown", event => {
      if (event.key === "Escape") panel.hidden = true;
    });
  }
  if (!window.HTMLDialogElement?.prototype.showModal || !Array.prototype.at) {
    const warning = document.createElement("p");
    warning.textContent = "このブラウザは一部の操作に未対応です。更新済みの Safari または Firefox をお使いください。";
    stop.before(warning);
  }
}

function compatPage(html) {
  const footer = '<footer class="sidebar-footer">';
  const remember = 'id="rememberCredentialsToggle" checked';
  if (![footer, remember, 'id="saveServerBtn"', "</body>"].every(s => html.includes(s))) throw new Error("layout");
  return html.replace("<title>FILNIO</title>", "<title>FILNIO 互換版</title>")
    .replace(remember, 'id="rememberCredentialsToggle" disabled aria-describedby="compatCredentials"')
    .replace('id="saveServerBtn"', 'id="saveServerBtn" disabled')
    .replace('<p id="connectStatus"', '<p class="settings-note" id="compatCredentials">互換版では接続情報を暗号化して保存できません。接続のたびに入力してください。</p><p id="connectStatus"')
    .replace('id="settingsTokenInput"', 'id="settingsTokenInput" disabled')
    .replace('placeholder="変更する場合のみ入力"', 'placeholder="互換版では保存できません"')
    .replace(footer, '<footer class="sidebar-footer" id="compatFooter"><button id="compatStop" type="button"><span class="material-symbols-outlined">power_settings_new</span>互換版を終了</button>')
    .replace("</head>", "<style>#compatFooter{display:block} #compatFooter #disconnectBtn:disabled{display:none}</style></head>")
    .replace("</body>", "<script>(" + compatibilityControls.toString() + ")();</script></body>");
}

// This process belongs to one launch. Keep the application profile separate
// even when launched from a terminal with a configured FILNIO installation.
export async function startMacCompat({home = os.homedir(), openBrowser = openOnMac, launchTimeout = 90000} = {}) {
  const profile = path.join(home, "Library", "Application Support", "FILNIO Compat");
  await fs.mkdir(profile, {recursive:true, mode:0o700});
  for (const key of Object.keys(process.env)) {
    if (/^(FILEHUB_|FILNIO_|LIFEOS_|SSH_|PORT$)/i.test(key)) delete process.env[key];
  }
  process.env.HOME = profile;
  if (process.platform === "win32") process.env.USERPROFILE = profile;
  if (os.homedir() !== profile) throw new Error("profile");
  const {createFILNIOServer} = await import("../app-server.js");
  const staticDir = path.join(root, "public");
  const page = compatPage(await fs.readFile(path.join(staticDir, "index.html"), "utf8"));
  const accessToken = randomBytes(32).toString("base64url");
  const fileHub = createFILNIOServer({localHome: home, staticDir, accessToken, enforceLoopbackHost:true});
  let launchPath = "/start/" + randomBytes(32).toString("base64url");
  let origin, cookieName, timeout, closing;
  const listener = http.createServer((req, res) => {
    res.setHeader("Cache-Control", "no-store");
    res.setHeader("Referrer-Policy", "no-referrer");
    res.setHeader("X-Frame-Options", "DENY");
    if ("http://" + req.headers.host !== origin ||
        (req.headers.origin && req.headers.origin !== origin) ||
        req.headers["sec-fetch-site"] === "cross-site") {
      res.writeHead(403).end();
      return;
    }
    // The browser only sees a single-use launch path, removed immediately
    // by redirect. The API credential never appears in argv, history or URLs.
    if (req.method === "GET" && launchPath && req.url === launchPath) {
      launchPath = null;
      clearTimeout(timeout);
      res.writeHead(303, {Location:"/compat",
        "Set-Cookie": cookieName + "=" + accessToken + "; HttpOnly; SameSite=Strict; Path=/"});
      res.end();
      return;
    }
    if (req.url.startsWith("/start/")) {
      res.writeHead(410).end();
      return;
    }
    // Cookie scope is host-wide. Accept only this launch's cookie, even
    // when another FILNIO window is running on a different local port.
    const cookie = (req.headers.cookie || "").split(";").map(v => v.trim())
      .find(v => v.startsWith(cookieName + "="));
    req.headers.cookie = "";
    req.headers["x-filehub-token"] = cookie?.slice(cookieName.length + 1) || "";
    if (req.url === "/" || req.url === "/index.html") req.url = "/compat";
    fileHub.app(req, res);
  });
  function close() {
    if (!closing) closing = (async () => {
      clearTimeout(timeout);
      const stopped = new Promise(resolve => listener.close(resolve));
      listener.closeAllConnections();
      await fileHub.close();
      await stopped;
    })();
    return closing;
  }
  // These routes run after the same host and access-token checks as the API.
  fileHub.app.get("/compat", (_req, res) => res.type("html").send(page));
  fileHub.app.get("/compat/pane", (_req,res) => {
    res.setHeader("X-Frame-Options","SAMEORIGIN");
    res.type("html").send(page);
  });
  fileHub.app.post("/api/compat/stop", (req, res) => {
    if (req.headers.origin !== origin || req.headers["x-filnio-exit"] !== "yes") return res.sendStatus(403);
    res.setHeader("Set-Cookie", cookieName + "=; HttpOnly; SameSite=Strict; Path=/; Max-Age=0");
    res.once("finish", () => setImmediate(close));
    res.status(204).end();
  });
  try {
    await new Promise((resolve, reject) => {
      listener.once("error", reject);
      listener.listen(0, "127.0.0.1", resolve);
    });
    origin = "http://127.0.0.1:" + listener.address().port;
    cookieName = "filnio_compat_" + listener.address().port;
    timeout = setTimeout(close, launchTimeout);
    await openBrowser(origin + launchPath);
    return {close};
  } catch (error) {
    await close();
    throw error;
  }
}

if (import.meta.main ?? (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url))) {
  try {
    const session = await startMacCompat();
    for (const signal of ["SIGINT", "SIGTERM", "SIGHUP"]) process.once(signal, session.close);
  } catch {
    console.error("FILNIO 互換版を起動できませんでした。ブラウザと実行環境をご確認ください。");
    process.exitCode = 1;
  }
}
