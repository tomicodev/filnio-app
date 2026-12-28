import crypto from "node:crypto";
import { pipeline } from "node:stream/promises";
import fsSync from "node:fs";
import fs from "node:fs/promises";
import { createReadStream, createWriteStream } from "node:fs";
import { fork, spawn, execFile } from "node:child_process";
import { promisify } from "node:util";
import os from "node:os";
import path from "node:path";
import https from "node:https";
import { fileURLToPath } from "node:url";
import { Writable, PassThrough } from "node:stream";
import express from "express";
import multer from "multer";
import SftpClient from "ssh2-sftp-client";
import { Client as FtpClient } from "basic-ftp";
import { archiveTool, createArchive, extractArchive, setArchiveTool } from "./archives.js";
import { findFfmpeg, packageManager } from "./media-addon.js";
import { createManagedStorage } from "./managed-storage.js";

const __dirnameFromImport = path.dirname(fileURLToPath(import.meta.url));

// Only inspect directory metadata. Reading file contents can hydrate cloud files.
// Only explicit OS/provider reports count as sync evidence. In particular,
// "pinned", resident data and an empty transfer queue do not prove upload.
export function transferState(bits) {
  if (!Number.isInteger(bits) || bits<=0) return "";
  for (const [flag,key] of [[16,"error"],[256,"excluded"],[128,"warning"],[8,"paused"],[4,"syncing"],[1,"upload"],[2,"download"],[32,"fetching"],[512,"pending"]])
    if (bits & flag) return key;
  return "";
}
async function annotateDirectory(target, entries, volumeLabels) {
  const options = { timeout: 3500, windowsHide: true, maxBuffer: 16 * 1024 * 1024 };
  if (!entries.length) return;
  try {
    if (process.platform === "darwin") {
      const helper = process.resourcesPath && __dirnameFromImport.endsWith(".asar")
        ? path.join(process.resourcesPath, "nas", "filnio-metadata")
        : path.join(__dirnameFromImport, __dirnameFromImport.endsWith("/Contents/Resources/desktop")
          ? "../../MacOS" : "nas-build", "filnio-metadata");
      const {stdout} = await promisify(execFile)(helper, [target], options);
      const metadata = new Map(JSON.parse(stdout).map(([name,added,offline,sync]) => [name,{added,offline,sync}]));
      for (const entry of entries) {
        const info = metadata.get(entry.name);
        if (!info) continue;
        if (info.added) entry.addedAt = new Date(info.added).toISOString();
        if (info.sync) {
          entry.providerManaged=true;
          entry.providerSync=info.sync;
        }
        if (info.offline) {
          entry.providerManaged = true;
          entry.providerState = "online";
        } else if (entry.providerManaged && entry.type === "file") entry.providerState = "resident";
      }
    } else if (process.platform === "win32" && entries.some(e => e.providerManaged)) {
      const google=/google drive/i.test(volumeLabels?.get(path.parse(target).root.slice(0,2).toUpperCase()) || "");
      const command=await fs.readFile(path.join(__dirnameFromImport,"file-metadata.ps1"),"utf8");
      const {stdout} = await promisify(execFile)("powershell.exe", ["-NoProfile","-NonInteractive","-Command",command],
        {...options,timeout:5500, env:{...process.env,FILNIO_PROVIDER:google?"google":"",FILNIO_LIST_PATH:target}});
      const attrs = new Map(JSON.parse(stdout.replace(/^\uFEFF/,"")).map(item => [item.name,item]));
      for (const entry of entries) {
        const meta = attrs.get(entry.name);
        if (!entry.providerManaged || !meta) continue;
        const {flags,overlay,status,sync}=meta;
        entry.providerSync=sync || transferState(status);
        if (flags & (0x1000 | 0x40000 | 0x400000)) entry.providerState = "online";
        else if (overlay) entry.providerState=overlay;
        else if (flags & 0x80000) entry.providerState = "keep";
      }
    }
  } catch { /* Unavailable metadata must never block browsing or imply a local copy. */ }
}

function cookieValue(cookieHeader, name) {
  const cookies = String(cookieHeader || "").split(";").map((part) => part.trim());
  const prefix = `${name}=`;
  const match = cookies.find((cookie) => cookie.startsWith(prefix));
  return match ? decodeURIComponent(match.slice(prefix.length)) : "";
}

// Tolerant JSON parse: a single corrupt config file must never take down an API.
function safeJsonParse(text, fallback = null) {
  try {
    return JSON.parse(text);
  } catch {
    return fallback;
  }
}

const LOOPBACK_HOSTS = new Set(["127.0.0.1", "localhost", "[::1]", "::1"]);
export function safeDownloadName(value) {
  const name = String(value || "");
  if (!name || name === "." || name === ".." || /[\/\\:\u0000-\u001f]/.test(name) || /[. ]$/.test(name) || /^(con|prn|aux|nul|com[1-9]|lpt[1-9])(?:\.|$)/i.test(name)) {
    throw new Error("リモートのファイル名を安全に保存できません。");
  }
  return name;
}
// Optional integration has no private default in the independent build.
const DEFAULT_LIFEOS_BASE_URL = "";

// RAW cine formats that ffmpeg cannot decode — handled by REDline (RED SDK).
const RED_RAW_EXTS = new Set([".r3d"]);
// Video containers the browser <video> usually cannot play natively.
const NEEDS_TRANSCODE_EXTS = new Set([".mkv", ".avi", ".mxf", ".mts", ".m2ts", ".ts", ".wmv", ".flv", ".mpg", ".mpeg", ".vob", ".3gp"]);
// Video the browser can normally play as-is (served with range via /api/local/raw).
const NATIVE_VIDEO_EXTS = new Set([".mp4", ".m4v", ".mov", ".webm"]);
const ALL_VIDEO_EXTS = new Set([...RED_RAW_EXTS, ...NEEDS_TRANSCODE_EXTS, ...NATIVE_VIDEO_EXTS]);

// Best-effort default install locations (Windows). Overridable via config.json / env.
const DEFAULT_FFMPEG_PATHS = [
  "C:/Program Files/ffmpeg-master-latest-win64-gpl/bin/ffmpeg.exe"
];
const DEFAULT_REDLINE_PATHS = [
  "C:/Program Files/REDCINE-X PRO 64-bit/REDline.exe"
];

export function createFILNIOServer({
  staticDir = path.join(process.cwd(), "public"),
  localHome = os.homedir(),
  accessToken = "",
  credentialCipher = null,
  installMediaAddon = null,
  searchRunner = null,
  selectArchiveTool = null,
  setupManagedNAS = null,
  enforceLoopbackHost = false,
  trashLocal = null,
  openLocal = null
} = {}) {
  const app = express();
  const upload = multer({ dest: path.join(os.tmpdir(), "filehub-uploads"), limits: { fileSize: 512 * 1024 * 1024 } });
  const sessions = new Map();
  const trustDirectory = path.join(os.homedir(), ".filnio", "sftp-hosts");

  // --- Transfer engine state (local <-> remote, streamed, queued) ---
  const transfers = new Map();          // jobId -> job
  const transferQueue = [];             // queued jobIds
  const transferSseClients = new Set(); // open SSE response objects
  let transferWorkerActive = false;

  // Idle remote sessions are closed so they don't leak (e.g. after a page
  // reload loses the sessionId). Touched on every authenticated request.
  const SESSION_IDLE_TTL_MS = 30 * 60 * 1000;
  const sessionSweeper = setInterval(() => {
    const now = Date.now();
    for (const [id, session] of sessions) {
      if (!session.transferring && session.lastUsed && now - session.lastUsed > SESSION_IDLE_TTL_MS) {
        sessions.delete(id);
        session.close?.().catch(() => {});
      }
    }
  }, 5 * 60 * 1000);
  sessionSweeper.unref?.();

  app.use(express.json({ limit: "2mb" }));
  // DNS-rebinding protection for the desktop app: only accept requests whose
  // Host header is loopback. A malicious web page that resolves its own domain
  // to 127.0.0.1 would still send its own Host header, which is rejected here.
  if (enforceLoopbackHost) {
    app.use((req, res, next) => {
      const hostHeader = String(req.headers.host || "");
      const hostname = hostHeader.replace(/:\d+$/, "");
      if (!LOOPBACK_HOSTS.has(hostname)) {
        return res.status(403).json({ error: "FILNIOはループバック接続のみ受け付けます。" });
      }
      next();
    });
  }
  if (accessToken) {
    app.use((req, res, next) => {
      const supplied = String(req.query.token || req.headers["x-filehub-token"] || cookieValue(req.headers.cookie, "filehub_token") || "");
      const suppliedBuffer = Buffer.from(supplied);
      const tokenBuffer = Buffer.from(accessToken);
      if (suppliedBuffer.length === tokenBuffer.length && crypto.timingSafeEqual(suppliedBuffer, tokenBuffer)) {
        if (req.query.token) {
          res.setHeader("Set-Cookie", `filehub_token=${encodeURIComponent(accessToken)}; HttpOnly; SameSite=Lax; Path=/${req.secure ? "; Secure" : ""}`);
        }
        return next();
      }
      if (req.path.startsWith("/api/")) return res.status(401).json({ error: "FILNIOのアクセストークンが必要です。" });
      res.status(401).type("html").send("<!doctype html><meta charset=\"utf-8\"><title>FILNIO ロック中</title><body style=\"font-family:system-ui;padding:24px\"><h1>FILNIO はロックされています</h1><p>FILNIOを起動した信頼できる端末から、?token=... を付けたURLで開いてください。</p></body>");
    });
  }
  const zipModule = path.join(path.dirname(fileURLToPath(import.meta.resolve("@zip.js/zip.js/package.json"))), "index-native.min.js");
  app.get("/vendor/zip-native.js", (_req,res) => res.sendFile(zipModule));
  app.use(express.static(staticDir));

  function requireSession(req, res) {
    const sessionId = req.query.sessionId || req.body?.sessionId;
    const session = sessions.get(sessionId);
    if (!session) {
      res.status(401).json({ error: "接続が見つからないか切断されています。再接続してください。" });
      return null;
    }
    session.lastUsed = Date.now();
    return session;
  }

  function contentTypeFor(filePath) {
    const ext = path.extname(filePath).toLowerCase();
    const types = {
      ".jpg": "image/jpeg",
      ".jpeg": "image/jpeg",
      ".png": "image/png",
      ".gif": "image/gif",
      ".webp": "image/webp",
      ".svg": "image/svg+xml",
      ".mp4": "video/mp4",
      ".m4v": "video/mp4",
      ".mov": "video/quicktime",
      ".webm": "video/webm",
      ".mp3": "audio/mpeg",
      ".m4a": "audio/mp4",
      ".aac": "audio/aac",
      ".wav": "audio/wav",
      ".flac": "audio/flac",
      ".ogg": "audio/ogg",
      ".txt": "text/plain; charset=utf-8",
      ".md": "text/markdown; charset=utf-8",
      ".json": "application/json",
      ".pdf": "application/pdf"
    };
    return types[ext] || "application/octet-stream";
  }

  function parseRange(rangeHeader, size) {
    if (!rangeHeader || !size) return null;
    const match = String(rangeHeader).match(/^bytes=(\d*)-(\d*)$/);
    if (!match) return null;
    const hasStart = match[1] !== "";
    const hasEnd = match[2] !== "";
    let start;
    let end;
    if (!hasStart && hasEnd) {
      // Suffix range: "bytes=-500" means the LAST 500 bytes.
      const suffix = Number(match[2]);
      if (!Number.isFinite(suffix) || suffix <= 0) return null;
      start = Math.max(0, size - suffix);
      end = size - 1;
    } else {
      start = hasStart ? Number(match[1]) : 0;
      end = hasEnd ? Number(match[2]) : size - 1;
    }
    if (!Number.isFinite(start) || !Number.isFinite(end) || start > end || start >= size) return null;
    return { start, end: Math.min(end, size - 1) };
  }

  function sendRangeHeaders(req, res, filePath, size) {
    const range = parseRange(req.headers.range, size);
    const type = contentTypeFor(filePath);
    res.setHeader("Accept-Ranges", "bytes");
    res.setHeader("Content-Type", type);
    res.setHeader("X-Content-Type-Options", "nosniff");
    res.setHeader("Content-Security-Policy", "sandbox; default-src 'none'");
    if ([".svg", ".html", ".htm", ".xhtml", ".xml"].includes(path.extname(filePath).toLowerCase())) {
      res.setHeader("Content-Disposition", "attachment");
    }
    res.setHeader("Cache-Control", "private, max-age=3600");
    if (req.headers.range && !range) {
      res.status(416).setHeader("Content-Range", `bytes */${size}`);
      res.end();
      return null;
    }
    if (!range) {
      res.setHeader("Content-Length", size);
      return null;
    }
    res.status(206);
    res.setHeader("Content-Range", `bytes ${range.start}-${range.end}/${size}`);
    res.setHeader("Content-Length", range.end - range.start + 1);
    return range;
  }

  const SECRET_PREFIX = "enc:v1:";
  const SECRET_FIELDS = ["password", "privateKey", "passphrase"];

  // Refuse to persist a secret unless the OS-backed cipher is available.
  function sealSecret(value) {
    const text = String(value || "");
    if (!text) return "";
    if (text.startsWith(SECRET_PREFIX)) return text;
    if (!credentialCipher) throw new Error("OSの資格情報ストアを利用できません。保存せずに接続してください。");
    return SECRET_PREFIX + credentialCipher.encrypt(text);
  }

  // Decrypt a stored credential back to plaintext for use by the connect logic.
  function openSecret(value) {
    const text = String(value || "");
    if (!text.startsWith(SECRET_PREFIX)) return text;
    if (!credentialCipher) return ""; // cannot decrypt without the key
    try {
      return credentialCipher.decrypt(text.slice(SECRET_PREFIX.length));
    } catch {
      return "";
    }
  }

  function sealServerRecord(server) {
    const next = { ...server };
    for (const field of SECRET_FIELDS) next[field] = sealSecret(server[field]);
    return next;
  }

  async function readLocalServerRegistry() {
    const files = [
      path.join(__dirnameFromImport || process.cwd(), "servers.json"),
      path.join(os.homedir(), ".filnio", "servers.json")
    ];
    const merged = [];
    for (const file of files) {
      const text = await fs.readFile(file, "utf8").catch(() => "");
      if (!text.trim()) continue;
      const parsed = safeJsonParse(text, null);
      if (!parsed) continue;
      const servers = Array.isArray(parsed) ? parsed : parsed.servers;
      if (Array.isArray(servers)) merged.push(...servers);
    }
    return merged.map((server, index) => ({
      id: server.id || `${server.host || "server"}-${server.username || "user"}-${index}`,
      protocol: server.protocol || "sftp",
      name: server.name || server.alias || server.host || "Server",
      host: server.host,
      port: Number(server.port || 22),
      username: server.username || server.user,
      password: openSecret(server.password),
      privateKey: openSecret(server.privateKey),
      passphrase: openSecret(server.passphrase),
      initialPath: server.initialPath || server.path || "/"
    })).filter((server) => server.host && server.username);
  }

  // One-time migration: rewrite any plaintext credentials in ~/.filnio/servers.json
  // as encrypted values. No-op without a cipher or when everything is already sealed.
  async function migratePlaintextCredentials() {
    if (!credentialCipher) return;
    await updateConfig({}, true).catch(() => {});
    const file = path.join(os.homedir(), ".filnio", "servers.json");
    const text = await fs.readFile(file, "utf8").catch(() => "");
    if (!text.trim()) return;
    const parsed = safeJsonParse(text, null);
    if (!parsed) return;
    const servers = Array.isArray(parsed) ? parsed : parsed.servers;
    if (!Array.isArray(servers)) return;
    let dirty = false;
    for (const server of servers) {
      for (const field of SECRET_FIELDS) {
        const value = String(server[field] || "");
        if (value && !value.startsWith(SECRET_PREFIX)) {
          server[field] = sealSecret(value);
          dirty = true;
        }
      }
    }
    if (dirty) {
      await fs.writeFile(file, `${JSON.stringify(Array.isArray(parsed) ? servers : { ...parsed, servers }, null, 2)}\n`, "utf8");
    }
  }

  async function readNetworkPlaces() {
    const files = [
      path.join(__dirnameFromImport || process.cwd(), "network-places.json"),
      path.join(os.homedir(), ".filnio", "network-places.json")
    ];
    const merged = [];
    for (const file of files) {
      const text = await fs.readFile(file, "utf8").catch(() => "");
      if (!text.trim()) continue;
      const parsed = safeJsonParse(text, null);
      if (!parsed) continue;
      const places = Array.isArray(parsed) ? parsed : parsed.places;
      if (Array.isArray(places)) merged.push(...places);
    }
    return merged.map((place, index) => ({
      id: place.id || `network-${index}`,
      label: place.label || place.name || place.path,
      icon: place.icon || "dns",
      path: place.path,
      network: true
    })).filter((place) => place.path);
  }

  function matchesEndpoint(saved, { protocol, host, port, username }) {
    return saved && (saved.protocol || "sftp") === protocol &&
      String(saved.host).toLowerCase() === String(host).toLowerCase() &&
      Number(saved.port || (protocol === "sftp" ? 22 : 21)) === Number(port) && saved.username === username;
  }

  function serverMergeKey(server) {
    return [
      String(server.protocol || "sftp").toLowerCase(),
      String(server.name || "").trim().toLowerCase(),
      String(server.username || "").trim().toLowerCase(),
      String(server.initialPath || "/").trim()
    ].join("|");
  }

  const appConfigFile = path.join(os.homedir(), ".filnio", "config.json");

  function readAppConfig(strict = false) {
    try {
      const config = JSON.parse(fsSync.readFileSync(appConfigFile, "utf8"));
      if (!config || Array.isArray(config) || typeof config !== "object") throw Error("config");
      return config;
    } catch (error) {
      if (strict && error.code !== "ENOENT") throw Error("config");
      return {};
    }
  }

  function normalizeDistributionUrl(value) {
    const raw = String(value || "").trim();
    if (!raw) return "";
    const url = new URL(raw);
    // Keep existing loopback, LAN and private overlay routes usable.
    const host = url.hostname;
    const local = LOOPBACK_HOSTS.has(host) || /^(?:10\.|127\.|192\.168\.|172\.(?:1[6-9]|2\d|3[01])\.|100\.(?:6[4-9]|[7-9]\d|1[01]\d|12[0-7])\.)\d+(?:\.\d+){1,2}$/.test(host)
      || /^\[f[cd][\da-f]{2}:/.test(host) || host.endsWith(".local") || host.endsWith(".ts.net");
    if (!/^https?:\/\//i.test(raw) || /[?#\\\u0000-\u001f]/.test(raw) || url.username || url.password ||
        (url.protocol !== "https:" && !(local && url.protocol === "http:"))) throw Error("url");
    return url.href.replace(/\/+$/, "");
  }

  function validDistributionUrl(value) {
    try { return normalizeDistributionUrl(value); } catch { return ""; }
  }

  // An environment URL must never inherit another endpoint's credential.
  const envUrl = String(process.env.LIFEOS_BASE_URL || "").trim();
  const initialUrl = validDistributionUrl(envUrl || readAppConfig().lifeOsBaseUrl);
  function distributionUrl(config) {
    return validDistributionUrl(envUrl || config.lifeOsBaseUrl || DEFAULT_LIFEOS_BASE_URL);
  }

  function distributionSecret(config, endpoint) {
    if (!endpoint) return "";
    if (envUrl) {
      const configured = String(process.env.LIFEOS_API_TOKEN || process.env.LIFEOS_API_BEARER_TOKEN || "").trim();
      if (configured) return configured;
    }
    if (config.lifeOsCredential) {
      if (!String(config.lifeOsCredential).startsWith(SECRET_PREFIX)) return "";
      const saved = safeJsonParse(openSecret(config.lifeOsCredential));
      return saved?.endpoint === endpoint && typeof saved.token === "string" ? saved.token : "";
    }
    // Legacy external credentials have no endpoint of their own. Never let a
    // URL changed in Settings pick them up, including after an app restart.
    if (config.lifeOsExternalDisabled || endpoint !== initialUrl || config.lifeOsApiToken) return "";
    if (!envUrl) {
      const token = String(process.env.LIFEOS_API_TOKEN || process.env.LIFEOS_API_BEARER_TOKEN || "").trim();
      if (token) return token;
    } else if (validDistributionUrl(config.lifeOsBaseUrl) !== endpoint && config.lifeOsBaseUrl) {
      return "";
    }
    for (const file of [path.join(os.homedir(), ".filnio", "lifeos-api-token"),
      path.join(__dirnameFromImport || process.cwd(), "lifeos-api-token.txt")]) {
      try {
        const token = fsSync.readFileSync(file, "utf8").trim();
        if (token) return token;
      } catch { /* Optional external credential. */ }
    }
    return "";
  }

  let configWrites = Promise.resolve();
  function updateConfig(patch, migrating = false) {
    const op = configWrites.then(async () => {
      const current = readAppConfig(true);
      const next = {...current};
      if (migrating && !current.lifeOsApiToken) return;
      const previous = validDistributionUrl(current.lifeOsBaseUrl);
      if (!envUrl && typeof patch.lifeOsBaseUrl === "string") {
        const url = normalizeDistributionUrl(patch.lifeOsBaseUrl);
        if (url !== previous || (!url && current.lifeOsBaseUrl)) {
          delete next.lifeOsCredential;
          delete next.lifeOsApiToken;
          next.lifeOsExternalDisabled = true;
        }
        next.lifeOsBaseUrl = url;
      }
      if (typeof patch.lifeOsApiToken === "string") {
        const token = patch.lifeOsApiToken.trim();
        const endpoint = distributionUrl(next);
        if (token) {
          if (!endpoint || /[\r\n]/.test(token)) throw Error("endpoint");
          next.lifeOsCredential = sealSecret(JSON.stringify({endpoint, token}));
        } else {
          delete next.lifeOsCredential;
        }
        delete next.lifeOsApiToken;
        next.lifeOsExternalDisabled = true;
      } else if (next.lifeOsApiToken) {
        // Never bind a legacy value to an override URL, or write it back in plain text.
        if (!previous || next.lifeOsCredential || typeof next.lifeOsApiToken !== "string") throw Error("legacy");
        next.lifeOsCredential = sealSecret(JSON.stringify({endpoint:previous, token:next.lifeOsApiToken.trim()}));
        delete next.lifeOsApiToken;
      }
      for (const key of ["ffmpegPath", "redlinePath"]) {
        if (typeof patch[key] === "string") {
          const value = patch[key].trim();
          if (value) next[key] = value;
          else delete next[key];
        }
      }
      await fs.mkdir(path.dirname(appConfigFile), {recursive:true, mode:0o700});
      const tmp = appConfigFile + "." + crypto.randomUUID();
      try {
        await fs.writeFile(tmp, JSON.stringify(next, null, 2) + "\n", {mode:0o600, flag:"wx"});
        if (JSON.stringify(readAppConfig(true)) !== JSON.stringify(current)) throw Error("changed");
        await fs.rename(tmp, appConfigFile);
      } finally { await fs.rm(tmp, {force:true}); }
    });
    configWrites = op.catch(() => {});
    return op;
  }

  async function fetchLifeOsClientConfig() {
    const config = readAppConfig();
    const endpoint = distributionUrl(config);
    if (!endpoint) return null;
    const token = distributionSecret(config, endpoint);
    const headers = {accept:"application/json"};
    if (token) headers.authorization = "Bearer " + token;
    // Keep the existing desktop distribution contract for both platforms.
    const response = await fetch(endpoint + "/api/filehub/client-config?client=windows",
      {signal:AbortSignal.timeout(2500), headers, redirect:"error"});
    if (!response.ok) throw Error("LifeOS configuration unavailable");
    const {data} = await response.json();
    if (!data || data.contractVersion < 1 || data.policy?.secretsIncluded !== false) {
      throw Error("Invalid LifeOS FILNIO config");
    }
    return data;
  }

  function lifeOsSourceToServer(source, localMatch) {
    const routes = Array.isArray(source.routes) ? source.routes.filter((route) => route?.host && route?.port) : [];
    if (!routes.length || !source.loginUser) return null;
    const first = routes[0];
    const protocol = String(source.protocol || "sftp").toLowerCase();
    if (!["sftp", "ftp", "ftps"].includes(protocol)) return null;
    if (!matchesEndpoint(localMatch, {protocol, host: first.host, port: first.port, username: source.loginUser})) localMatch = null;
    return {
      id: `lifeos:${source.id}`,
      protocol,
      name: source.displayName || source.id || first.host,
      host: first.host,
      port: Number(first.port || (protocol === "sftp" ? 22 : 21)),
      username: source.loginUser,
      password: localMatch?.password || "",
      privateKey: localMatch?.privateKey || "",
      passphrase: localMatch?.passphrase || "",
      initialPath: source.defaultPath || "/",
      source: "lifeos",
      routeCandidates: routes.map((route) => ({
        host: route.host,
        port: Number(route.port || (protocol === "sftp" ? 22 : 21)),
        label: route.label || `${route.host}:${route.port || (protocol === "sftp" ? 22 : 21)}`
      }))
    };
  }

  async function readServerRegistry() {
    const localServers = await readLocalServerRegistry();
    let lifeOsServers = [];
    try {
      const config = await fetchLifeOsClientConfig();
      const sources = Array.isArray(config?.sources) ? config.sources : [];
      lifeOsServers = sources
        .map((source) => {
          const probe = {
            protocol: source.protocol,
            name: source.displayName,
            username: source.loginUser,
            initialPath: source.defaultPath
          };
          const localMatch = localServers.find((server) => serverMergeKey(server) === serverMergeKey(probe));
          return lifeOsSourceToServer(source, localMatch);
        })
        .filter(Boolean);
    } catch {
      lifeOsServers = [];
    }

    const lifeOsKeys = new Set(lifeOsServers.map(serverMergeKey));
    return [
      ...lifeOsServers,
      ...localServers.filter((server) => !lifeOsKeys.has(serverMergeKey(server)))
    ];
  }

  function remoteJoin(base, name) {
    if (!name) return base || "/";
    if (name.startsWith("/")) return name;
    return `${base === "/" ? "" : base}/${name}`.replace(/\/+/g, "/");
  }

  function remoteParent(remotePath) {
    if (!remotePath || remotePath === "/") return "/";
    const cleaned = remotePath.replace(/\/+$/, "");
    const parent = cleaned.slice(0, cleaned.lastIndexOf("/"));
    return parent || "/";
  }

  function localTarget(inputPath) {
    return path.resolve(inputPath || os.homedir());
  }

  function safeEntryName(value) {
    const name = String(value || "").trim();
    if (!name || name === "." || name === ".." || /[\\/\x00-\x1f]/.test(name) || name.includes(":")) {
      throw new Error("フォルダ名には1つの有効な名前を指定してください。");
    }
    return name;
  }

  const undoMoves = [], redoMoves = [];
  let moving = false;
  async function moveIdentity(target) {
    const item = await fs.lstat(target,{bigint:true});
    return item.ino ? [item.dev,item.ino,item.birthtimeNs].join("/") : null;
  }
  async function identityAfterMove(before,target) {
    if (!before || process.platform !== "win32") return before;
    // NTFS can give a renamed item the creation time of a recently deleted
    // destination. Only accept that change when volume and file ID still match.
    // On a race or inaccessible destination the move succeeded, but don't
    // register an undo/redo operation for a potentially different item.
    const after = await moveIdentity(target).catch(()=>null);
    const fileId = before.slice(0,before.lastIndexOf("/") + 1);
    return after?.startsWith(fileId) ? after : null;
  }
  async function moveLocal(from,to,replay) {
    if (moving) throw Error("ほかの移動が終わってから実行してください。");
    moving = true;
    try {
      if (replay) {
        const source = replay === "undo" ? undoMoves : redoMoves;
        const next = replay === "undo" ? redoMoves : undoMoves;
        const item = source.at(-1);
        if (!item) throw Error("対象の移動・名前変更がありません。");
        const current = replay === "undo" ? item.to : item.from;
        const previous = replay === "undo" ? item.from : item.to;
        if (await moveIdentity(current) !== item.identity) throw Error("項目が置き換わっています。元の場所を確認してください。");
        await renameLocalWithoutOverwrite(current,previous);
        source.pop();
        const identity = await identityAfterMove(item.identity,previous);
        if (identity) next.push({...item,identity});
      } else {
        const origin = localTarget(from), destination = localTarget(to);
        if (origin === destination) return;
        const originalIdentity = await moveIdentity(origin);
        await renameLocalWithoutOverwrite(origin,destination);
        redoMoves.length = 0;
        const identity = await identityAfterMove(originalIdentity,destination);
        if (identity) {
          undoMoves.push({from:origin,to:destination,identity});
          if (undoMoves.length>100) undoMoves.shift();
        }
      }
    } finally { moving = false; }
  }


  async function renameLocalWithoutOverwrite(from, to) {
    const source = localTarget(from);
    const destination = localTarget(to);
    if (source === destination) return;
    await fs.lstat(source);
    try {
      await fs.lstat(destination);
      throw new Error("同じ名前の項目が既にあります。");
    } catch (error) {
      if (error.code !== "ENOENT") throw error;
    }
    await fs.rename(source, destination);
    await retargetOrganizer(source,destination);
  }

  function expandHome(inputPath) {
    if (!inputPath) return "";
    if (inputPath === "~") return os.homedir();
    if (inputPath.startsWith("~/") || inputPath.startsWith("~\\")) {
      return path.join(os.homedir(), inputPath.slice(2));
    }
    return inputPath;
  }

  async function readSshConfig() {
    const configPath = path.join(os.homedir(), ".ssh", "config");
    const text = await fs.readFile(configPath, "utf8").catch(() => "");
    const hosts = [];
    let current = null;

    for (const rawLine of text.split(/\r?\n/)) {
      const line = rawLine.trim();
      if (!line || line.startsWith("#")) continue;
      const [key, ...rest] = line.split(/\s+/);
      const value = rest.join(" ");
      const normalized = key.toLowerCase();
      if (normalized === "host") {
        if (current) hosts.push(current);
        current = { alias: value };
        continue;
      }
      if (!current) continue;
      if (normalized === "hostname") current.host = value;
      if (normalized === "user") current.username = value;
      if (normalized === "port") current.port = Number(value);
      if (normalized === "identityfile") current.identityFile = expandHome(value);
    }
    if (current) hosts.push(current);

    return hosts.filter((host) => host.alias && host.host && !host.alias.includes("*"));
  }

  async function pathExists(targetPath) {
    try {
      await fs.access(targetPath);
      return true;
    } catch {
      return false;
    }
  }

  let volumeLabels = new Map();
  let volumeLabelsAt = 0;
  async function readLocalLocations() {
    const home = localHome;
    const candidates = [
      { id: "home", label: path.basename(home) || "個人フォルダ", icon: "person", path: home },
      { id: "desktop", label: "デスクトップ", icon: "desktop_windows", path: path.join(home, "Desktop") },
      { id: "downloads", label: "ダウンロード", icon: "download", path: path.join(home, "Downloads") },
      { id: "documents", label: "書類", icon: "description", path: path.join(home, "Documents") },
      { id: "pictures", label: "画像", icon: "image", path: path.join(home, "Pictures") },
      { id: "videos", label: "動画", icon: "movie", path: path.join(home, process.platform === "darwin" ? "Movies" : "Videos") },
      { id: "music", label: "音楽", icon: "music_note", path: path.join(home, "Music") }
    ];

    if (process.platform === "win32") {
      if (Date.now() - volumeLabelsAt > 60000) {
        volumeLabelsAt = Date.now();
        try {
          const {stdout} = await promisify(execFile)("powershell.exe", ["-NoProfile", "-NonInteractive", "-Command",
            "[Console]::OutputEncoding=[System.Text.UTF8Encoding]::new(); Get-CimInstance Win32_LogicalDisk | Select-Object DeviceID,VolumeName | ConvertTo-Json -Compress"],
            {windowsHide: true, timeout: 4000});
          const volumes = JSON.parse(stdout);
          volumeLabels = new Map([].concat(volumes).map(v => [v.DeviceID, v.VolumeName || ""]));
        } catch { /* Drive letters remain usable when volume metadata is unavailable. */ }
      }
      // Personal NAS/media paths are not hardcoded — add them as network places
      // (~/.filnio/network-places.json). Drive letters are still auto-discovered.
      for (let code = 67; code <= 90; code += 1) {
        const drive = `${String.fromCharCode(code)}:\\`;
        const volume = volumeLabels.get(drive.slice(0, 2));
        candidates.push({ id: `drive-${String.fromCharCode(code)}`, label: volume ? `${volume} (${drive.slice(0,2)})` : drive, icon: /google drive/i.test(volume || "") ? "cloud" : "hard_drive", path: drive });
      }
    } else if (process.platform === "darwin") {
      const cloudRoot = path.join(home, "Library", "CloudStorage");
      const providers = await fs.readdir(cloudRoot, {withFileTypes:true}).catch(() => []);
      for (const provider of providers.filter(item => item.isDirectory() && /^GoogleDrive(?:-|$)/i.test(item.name))) {
        candidates.push({id:"provider-" + provider.name, label:provider.name.replace(/^GoogleDrive-?/, "Google Drive ").trim(),
          icon:"cloud", path:path.join(cloudRoot, provider.name)});
      }
      candidates.push({ id: "volumes", label: "ボリューム", icon: "storage", path: "/Volumes" });
      for (const volume of await fs.readdir("/Volumes").catch(() => [])) {
        candidates.push({ id: "volume-" + volume, label: volume, icon: "hard_drive", path: path.join("/Volumes", volume) });
      }
    } else {
      candidates.push(
        { id: "root", label: "System", icon: "hard_drive", path: "/" },
        { id: "mnt", label: "mnt", icon: "dns", path: "/mnt" },
        { id: "media", label: "media", icon: "perm_media", path: "/media" },
        { id: "volumes", label: "Volumes", icon: "storage", path: "/Volumes" }
      );
    }

    const networkPlaces = await readNetworkPlaces().catch(() => []);
    candidates.push(...networkPlaces);

    const existing = [];
    for (const candidate of candidates) {
      if (await pathExists(candidate.path)) existing.push(candidate);
    }
    return existing;
  }

  async function resolveSshConfigHost(alias) {
    const host = (await readSshConfig()).find((entry) => entry.alias === alias);
    if (!host) return null;
    const privateKey = host.identityFile ? await fs.readFile(host.identityFile, "utf8").catch(() => "") : "";
    return { ...host, privateKey };
  }

  function localParent(inputPath) {
    const resolved = localTarget(inputPath);
    const parent = path.dirname(resolved);
    return parent === resolved ? resolved : parent;
  }

  function modeToText(mode, isDirectory) {
    const flags = ["r", "w", "x"];
    const value = mode & 0o777;
    let text = isDirectory ? "d" : "-";
    for (let group = 2; group >= 0; group -= 1) {
      const bits = (value >> (group * 3)) & 0b111;
      text += flags.map((flag, index) => (bits & (1 << (2 - index)) ? flag : "-")).join("");
    }
    return text;
  }

  function remoteEntry(entry, currentPath) {
    return {
      name: entry.name,
      path: remoteJoin(currentPath, entry.name),
      type: entry.type === "d" ? "directory" : entry.type === "l" ? "link" : "file",
      size: entry.size,
      modifiedAt: entry.modifyTime ? new Date(entry.modifyTime).toISOString() : null,
      permissions: entry.rights ? `${entry.rights.user}${entry.rights.group}${entry.rights.other}` : ""
    };
  }

  function ftpEntry(entry, currentPath) {
    return {
      name: entry.name,
      path: remoteJoin(currentPath, entry.name),
      type: entry.isSymbolicLink ? "link" : entry.isDirectory ? "directory" : "file",
      size: entry.size || 0,
      modifiedAt: entry.modifiedAt ? entry.modifiedAt.toISOString() : null,
      permissions: ""
    };
  }

  async function createRemoteSession({ protocol, host, port, username, password, privateKey, passphrase, initialPath, approvedKey }) {
    const normalized = String(protocol || "sftp").toLowerCase();
    if (normalized === "ftp" || normalized === "ftps") {
      if (!password) throw new Error("FTP/FTPSにはパスワードが必要です。");
      const client = new FtpClient(15000);
      let cwd;
      try {
      await client.access({
        host,
        port: Number(port || 21),
        user: username,
        password,
        secure: normalized === "ftps"
      });
      cwd = initialPath || await client.pwd().catch(() => "/");
      if (initialPath) await client.cd(initialPath);
      } catch (error) {
        client.close();
        throw error;
      }
      const session = {
        protocol: normalized,
        client,
        host,
        username,
        cwd,
        async close() { client.close(); },
        async list(targetPath) {
          const entries = await client.list(targetPath);
          return entries.map((entry) => ftpEntry(entry, targetPath));
        },
        async stat(remotePath) {
          // A listing may hide the transfer's dot-prefixed temporary file.
          try { return {size: await client.size(remotePath), type: "file"}; }
          catch (error) { if (client.closed) throw error; }
          const parent = remoteParent(remotePath);
          const name = path.posix.basename(remotePath);
          const entries = await client.list(parent);
          const entry = entries.find((item) => item.name === name);
          if (!entry) throw new Error("リモートファイルが見つかりません。");
          return { size: entry.size || 0, type: entry.isDirectory ? "directory" : "file" };
        },
        async mkdir(remotePath) {
          if (/[\r\n\0]/.test(remotePath)) throw Error("フォルダ名を確認してください。");
          await client.send("MKD " + await client.protectWhitespace(remotePath));
        },
        async delete(remotePath, type) {
          if (type === "directory") await client.removeDir(remotePath);
          else await client.remove(remotePath);
        },
        async rename(from, to) { await client.rename(from, to); },
        async removeEmptyDir(remotePath) { await client.removeEmptyDir(remotePath); },
        async size(remotePath) { return client.size(remotePath); },
        async modified(remotePath) {
          try { return (await client.lastMod(remotePath)).getTime(); }
          catch (error) { if (client.closed) throw error; return null; }
        },
        async download(remotePath, localPath) { await client.downloadTo(localPath, remotePath); },
        // Streaming transfer with per-file progress + cancellation.
        // basic-ftp uses a single control connection, so transfers are serialized by the
        // job worker. Cancelling closes the connection (the session must be reconnected).
        async transferFile({ direction, localPath, remotePath, onProgress, signal }) {
          if (signal?.aborted) throw new Error("canceled");
          const tracker = (info) => onProgress?.(info.bytes);
          client.trackProgress(tracker);
          const onAbort = () => { try { client.close(); } catch { /* already closing */ } };
          signal?.addEventListener("abort", onAbort, { once: true });
          try {
            if (direction === "upload") await client.uploadFrom(localPath, remotePath);
            else await client.downloadTo(localPath, remotePath);
          } catch (error) {
            if (signal?.aborted) throw new Error("canceled");
            throw error;
          } finally {
            client.trackProgress();
            signal?.removeEventListener("abort", onAbort);
          }
        },
        fragileOnCancel: true,
        async getBuffer(remotePath) {
          const chunks = [];
          const writable = new Writable({
            write(chunk, _encoding, callback) {
              chunks.push(Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk));
              callback();
            }
          });
          await client.downloadTo(writable, remotePath);
          return Buffer.concat(chunks);
        },
        // Stream the whole file to a writable (e.g. an HTTP response) without
        // buffering it in memory.
        async streamDownload(remotePath, res) {
          await client.downloadTo(res, remotePath);
        },
        // Range-aware streaming without loading the whole file into memory.
        // For an open-ended range ("bytes=N-") FTP REST starts exactly at N.
        // For a bounded range the tail past the window is drained (not buffered)
        // to keep the single FTP control connection healthy.
        async stream(remotePath, req, res) {
          const stat = await this.stat(remotePath);
          const size = Number(stat.size || 0);
          const range = sendRangeHeaders(req, res, remotePath, size);
          if (res.writableEnded) return;
          if (!range) {
            await client.downloadTo(res, remotePath);
            return;
          }
          const windowLen = range.end - range.start + 1;
          let sent = 0;
          const sink = new Writable({
            write(chunk, _encoding, callback) {
              if (sent >= windowLen) return callback(); // discard tail, keep connection alive
              const remaining = windowLen - sent;
              const slice = chunk.length <= remaining ? chunk : chunk.subarray(0, remaining);
              sent += slice.length;
              const flushed = res.write(slice);
              if (sent >= windowLen && !res.writableEnded) res.end();
              if (flushed || sent >= windowLen) callback();
              else res.once("drain", callback);
            }
          });
          try {
            await client.downloadTo(sink, remotePath, range.start);
          } finally {
            if (!res.writableEnded) res.end();
          }
        }
      };
      // FTP has one control channel. A range response may finish before its
      // remaining data is drained; queue subsequent operations until it is idle.
      let pending = Promise.resolve();
      return Object.fromEntries(Object.entries(session).map(([key, value]) => [key,
        typeof value !== "function" || key === "close" ? value : (...args) => {
          const operation = pending.then(() => value.apply(session, args));
          pending = operation.catch(() => {});
          return operation;
        }
      ]));
    }

    const client = new SftpClient();
    const endpoint = JSON.stringify([host.toLowerCase(), Number(port || 22)]);
    const pinFile = path.join(trustDirectory, crypto.createHash("sha256").update(endpoint).digest("hex"));
    const readPin = () => fs.readFile(pinFile, "utf8").catch(error => {
      if (error.code === "ENOENT") return null;
      throw error;
    });
    const pinned = await readPin();
    let identityError;
    try {
    await client.connect({
      hostVerifier: (key, done) => {
        const fingerprint = "SHA256:" + crypto.createHash("sha256").update(key).digest("base64").replace(/=+$/, "");
        async function verify() {
          if (pinned === fingerprint) return true;
          if (pinned === null && approvedKey?.endpoint === endpoint && approvedKey?.fingerprint === fingerprint) {
            await fs.mkdir(trustDirectory, { recursive: true, mode: 0o700 });
            try {
              await fs.writeFile(pinFile, fingerprint, { flag: "wx", mode: 0o600 });
              return true;
            } catch (error) {
              if (error.code !== "EEXIST") throw error;
              return (await readPin()) === fingerprint;
            }
          }
          identityError = new Error(pinned === null ? "初めて接続するSFTPサーバーです。" : "SFTPサーバーのホスト鍵が保存済みの鍵と一致しません。");
          identityError.identityFailure = true;
          if (pinned === null) identityError.challenge = { endpoint, host, port: Number(port || 22), fingerprint };
          return false;
        }
        verify().then(done, () => done(false));
      },
      host,
      port: Number(port || 22),
      username,
      password: password || undefined,
      privateKey: privateKey || undefined,
      passphrase: passphrase || undefined,
      readyTimeout: 15000
    });
    } catch (error) {
      await client.end().catch(() => {});
      throw identityError || error;
    }
    const cwd = initialPath || (await client.cwd().catch(() => "/"));
    return {
      protocol: "sftp",
      client,
      host,
      username,
      cwd,
      async close() { await client.end().catch(() => {}); },
      async list(targetPath) {
        const entries = await client.list(targetPath);
        return entries.map((entry) => remoteEntry(entry, targetPath));
      },
      async stat(remotePath) { return client.stat(remotePath); },
      async mkdir(remotePath) {
        // The convenience mkdir also reports success for an existing directory.
        // Only a newly created directory may be cleaned up on cancellation.
        await promisify(client.sftp.mkdir.bind(client.sftp))(remotePath);
      },
      async delete(remotePath, type) {
        if (type === "directory") await client.rmdir(remotePath, true);
        else await client.delete(remotePath);
      },
      async rename(from, to) { await client.rename(from, to); },
      async removeEmptyDir(remotePath) { await client.rmdir(remotePath, false); },
      async download(remotePath, localPath) { await client.fastGet(remotePath, localPath); },
      // Reuse the authenticated SFTP subsystem. Each independent stream owns
      // a file handle, not a new SSH channel that outlives its transfer.
      async transferFile({ direction, localPath, remotePath, onProgress, signal }) {
        signal?.throwIfAborted();
        const upload = direction === "upload";
        const source = upload ? createReadStream(localPath) : client.createReadStream(remotePath);
        const dest = upload ? client.createWriteStream(remotePath, { flags: "wx" }) : createWriteStream(localPath);
        let transferred = 0;
        source.on("data", chunk => onProgress?.(transferred += chunk.length));
        await pipeline(source, dest, { signal });
      },
      async getBuffer(remotePath) { return client.get(remotePath); },
      async streamDownload(remotePath, res) {
        await pipeline(client.createReadStream(remotePath), res);
      },
      async stream(remotePath, req, res) {
        const stat = await client.stat(remotePath);
        const range = sendRangeHeaders(req, res, remotePath, Number(stat.size || 0));
        if (res.writableEnded) return;
        await pipeline(client.createReadStream(remotePath, range ? {start: range.start, end: range.end} : {}), res);
      }
    };
  }

  async function localEntry(parent, name) {
    const fullPath = path.join(parent, name);
    const stat = await fs.stat(fullPath);
    return {
      name,
      path: fullPath,
      providerManaged: process.platform === "darwin" ? ["CloudStorage","Mobile Documents"].some(folder =>
        fullPath.startsWith(path.join(localHome, "Library", folder) + path.sep))
        : process.platform === "win32" && (/google drive/i.test(volumeLabels.get(path.parse(fullPath).root.slice(0,2).toUpperCase()) || "") ||
          [process.env.OneDrive,process.env.OneDriveCommercial,process.env.OneDriveConsumer].some(root =>
            root && fullPath.toLowerCase().startsWith(path.resolve(root).toLowerCase() + path.sep))),
      createdAt: stat.birthtimeMs > 0 ? stat.birthtime.toISOString() : null,
      accessedAt: stat.atimeMs > 0 ? stat.atime.toISOString() : null,
      type: stat.isDirectory() ? "directory" : "file",
      size: stat.isDirectory() ? 0 : stat.size,
      modifiedAt: stat.mtime.toISOString(),
      permissions: modeToText(stat.mode, stat.isDirectory())
    };
  }

  function collision(name) {
    return new Error("同名の項目があるため上書きせずに停止しました: " + name);
  }

  async function requireRemoteSpace(session, target) {
    const name = path.posix.basename(target);
    if (session.protocol === "sftp") {
      if (await session.client.exists(target)) throw collision(name);
      return;
    }
    const entries = await session.list(remoteParent(target));
    // FTP servers may be backed by a case-insensitive filesystem.
    const folded = value => value.normalize("NFC").toLowerCase();
    if (entries.some(entry => folded(entry.name) === folded(name))) throw collision(name);
    if (name.startsWith(".")) {
      // Some FTP servers deliberately omit dotfiles from LIST.
      const size = await session.size(target).catch(error => {
        if (error.code !== 550) throw error;
        return null;
      });
      if (size !== null) throw collision(name);
    }
  }

  async function renameRemote(session, from, to) {
    await requireRemoteSpace(session, to);
    await session.rename(from, to);
  }

  async function requireLocalSpace(target) {
    try { await fs.lstat(target); }
    catch (error) { if (error.code === "ENOENT") return; throw error; }
    throw collision(path.basename(target));
  }

  function checkSize(actual, expected) {
    if (!Number.isSafeInteger(expected) || expected < 0 || actual !== expected) {
      throw Error("転送前後のサイズを確認できませんでした。元のファイルは残っています。");
    }
  }

  // Commit a fully received file without replacing a concurrently created file.
  async function publishDownload(part, target) {
    try { await fs.link(part, target); }
    catch (error) {
      if (error.code === "EEXIST") throw collision(path.basename(target));
      if (!["EPERM", "EACCES", "ENOTSUP", "ENOSYS", "EINVAL", "EXDEV"].includes(error.code)) throw error;
      // Some mounted volumes do not implement hard links.
      await fs.copyFile(part, target, fsSync.constants.COPYFILE_EXCL);
    }
  }

  async function receiveFile(session, file, options) {
    const dir = path.dirname(file.localPath);
    await fs.mkdir(dir, { recursive: true });
    await requireLocalSpace(file.localPath);
    const part = path.join(dir, ".filnio-" + crypto.randomUUID() + ".part");
    await fs.writeFile(part, "", { flag: "wx", mode: 0o600 });
    try {
      await session.transferFile({ ...options, direction: "download", remotePath: file.remotePath, localPath: part });
      checkSize((await fs.stat(part)).size, file.size);
      options.signal.throwIfAborted();
      await publishDownload(part, file.localPath);
    } finally {
      await fs.rm(part, { force: true, maxRetries: 4, retryDelay: 50 });
    }
  }

  async function sendFile(session, file, options = {}) {
    await requireRemoteSpace(session, file.remotePath);
    const part = remoteJoin(remoteParent(file.remotePath), ".filnio-" + crypto.randomUUID() + ".part");
    try {
      await session.transferFile({ ...options, direction: "upload", localPath: file.localPath, remotePath: part });
      checkSize(Number((await session.stat(part)).size), file.size);
      options.signal?.throwIfAborted();
      await requireRemoteSpace(session, file.remotePath);
      options.signal?.throwIfAborted();
      await session.rename(part, file.remotePath);
    } catch (error) {
      // A disconnected FTP session cannot remove its temporary remote file.
      await session.delete(part, "file").catch(() => {});
      throw error;
    }
  }

  async function copyRemoteItem(session, from, to, type) {
    if (type === "link") throw Error("リンクを含むフォルダは転送できません。");
    await requireRemoteSpace(session, to);
    if (type === "directory") {
      const relative = path.posix.relative(from, to);
      if (!relative || (relative !== ".." && !relative.startsWith("../"))) {
        throw Error("コピー元のフォルダ内にはコピーできません。");
      }
      const entries = await session.list(from);
      await session.mkdir(to);
      for (const entry of entries) {
        await copyRemoteItem(session, entry.path, remoteJoin(to, safeDownloadName(entry.name)), entry.type);
      }
      return;
    }
    const temp = path.join(os.tmpdir(), "filnio-copy-" + crypto.randomUUID());
    try {
      const size = Number((await session.stat(from)).size);
      await session.download(from, temp);
      checkSize((await fs.stat(temp)).size, size);
      await sendFile(session, { localPath: temp, remotePath: to, size });
    } finally { await fs.rm(temp, { force: true }); }
  }

  // --- Transfer engine -------------------------------------------------------

  function publicJob(job) {
    const total = job.totalBytes;
    const transferred = total ? Math.min(job.transferredBytes, total) : job.transferredBytes;
    return {
      id: job.id,
      direction: job.direction,
      move: job.move,
      queueIndex: job.status === "queued" ? transferQueue.indexOf(job.id) : -1,
      retryable: job.direction === "local" && ["error","canceled"].includes(job.status) && job.doneCount < job.items.length,
      status: job.status,
      phase: job.phase,
      label: job.label,
      destinationDir: job.destinationDir,
      totalBytes: total,
      transferredBytes: transferred,
      fileCount: job.fileCount ?? job.files?.length ?? job.items.length,
      doneCount: job.doneCount,
      currentName: job.currentName || "",
      percent: job.direction === "local" ? Math.round(100 * job.doneCount / job.items.length) : total > 0
        ? Math.min(100, Math.round((transferred / total) * 100))
        : (job.status === "completed" ? 100 : 0),
      error: job.error || null,
      createdAt: job.createdAt
    };
  }

  function transferBroadcast(payload) {
    const data = `data: ${JSON.stringify(payload)}\n\n`;
    for (const client of transferSseClients) {
      try { client.write(data); } catch { transferSseClients.delete(client); }
    }
  }

  function emitJob(job, force = false) {
    const now = Date.now();
    if (!force && job.status === "running" && now - (job._lastEmit || 0) < 120) return;
    job._lastEmit = now;
    transferBroadcast({ type: "job", job: publicJob(job) });
  }

  // Local directory tree -> flat upload list (files) + directories to pre-create.
  async function enumerateUpload(localSource, remoteDestDir, signal) {
    const files = [], dirs = [];
    async function walk(localPath, remotePath) {
      signal.throwIfAborted();
      const stat = await fs.lstat(localPath);
      if (stat.isDirectory()) {
        dirs.push({localPath, remotePath});
        for (const name of await fs.readdir(localPath)) {
          await walk(path.join(localPath, name), remoteJoin(remotePath, name));
        }
      } else if (stat.isFile()) {
        files.push({ localPath, remotePath, size: stat.size });
      } else throw Error("リンクや特殊ファイルは転送できません: " + path.basename(localPath));
    }
    const name = path.basename(localSource);
    if (!name) throw Error("転送するフォルダを選択してください。");
    await walk(localSource, remoteJoin(remoteDestDir, name));
    return { files, dirs };
  }

  async function enumerateDownload(session, remoteSource, localDestDir, type, signal) {
    const files = [], dirs = [];
    async function walk(remotePath, localPath, entryType, size) {
      signal.throwIfAborted();
      if (entryType === "directory") {
        dirs.push({remotePath, localPath});
        for (const entry of await session.list(remotePath)) {
          const name = safeDownloadName(entry.name);
          await walk(entry.path, path.join(localPath, name), entry.type, entry.size);
        }
      } else {
        if (entryType === "link") throw Error("リンクは転送できません: " + path.basename(localPath));
        files.push({remotePath, localPath, size: Number(size ?? (await session.stat(remotePath)).size)});
      }
    }
    const baseName = safeDownloadName(path.posix.basename(remoteSource));
    await walk(remoteSource, path.join(localDestDir, baseName), type);
    return { files, dirs };
  }

  // For a move, re-read both sides before removing any source. Never use
  // recursive remote deletion: files added mid-transfer must stay in place.
  async function verifyMoveFile(session, file, signal) {
    const local = crypto.createHash("sha256");
    const remote = crypto.createHash("sha256");
    checkSize((await fs.lstat(file.localPath)).size, file.size);
    await pipeline(createReadStream(file.localPath), local, { signal });
    signal.throwIfAborted();
    const sink = new Writable({
      write(chunk, _, next) { remote.update(chunk); next(); }
    });
    const abort = () => sink.destroy(new Error("canceled"));
    signal.addEventListener("abort", abort, {once: true});
    try {
      await session.streamDownload(file.remotePath, sink);
    } finally { signal.removeEventListener("abort", abort); }
    signal.throwIfAborted();
    if (!local.digest().equals(remote.digest())) {
      throw Error("移動元と転送先の内容が一致しません。元のファイルを残しました。");
    }
  }

  async function finishMove(session, job, dirs) {
    const signal = job.abort.signal;
    const upload = job.direction === "upload";
    job.phase = "verifying";
    for (const file of job.files) {
      signal.throwIfAborted();
      job.currentName = path.basename(file.localPath);
      emitJob(job, true);
      file.verified = await fileVersion(session, file);
      await verifyMoveFile(session, file, signal);
    }
    signal.throwIfAborted();
    job.phase = "cleaning";
    emitJob(job, true);
    for (const file of job.files) {
      // FTP SIZE and low-resolution timestamps cannot identify a same-size
      // replacement while other files are being checked. Verify again at
      // removal time for batches, including the destination on uploads.
      if (job.files.length > 1) await verifyMoveFile(session, file, signal);
      if (file.verified !== await fileVersion(session, file)) {
        throw Error("確認後にファイルが変更されたため、残りの移動元を保持しました。");
      }
      if (upload) await trashLocal(file.localPath);
      else await session.delete(file.remotePath, "file");
    }
    for (const dir of dirs.reverse()) {
      if (upload) {
        if ((await fs.readdir(dir.localPath)).length) throw Error("移動元に新しい項目があるため、フォルダを残しました。");
        await trashLocal(dir.localPath);
      } else await session.removeEmptyDir(dir.remotePath);
    }
  }

  async function fileVersion(session, file) {
    const local = await fs.lstat(file.localPath);
    const remote = await session.stat(file.remotePath);
    if (!local.isFile()) throw Error("ファイルが変更されています。");
    checkSize(local.size, file.size);
    checkSize(Number(remote.size), file.size);
    const modified = session.modified ? await session.modified(file.remotePath) : remote.modifyTime;
    return JSON.stringify([local.dev, local.ino, local.mtimeMs, local.ctimeMs, modified, remote.size]);
  }

  async function runTransferJob(job) {
    const session = sessions.get(job.sessionId);
    if (!session) {
      job.status = "error";
      job.error = "セッションが見つかりません。再接続してください。";
      emitJob(job, true);
      return;
    }
    const signal = job.abort.signal;
    session.transferring = true;
    job.status = "running";
    emitJob(job, true);
    const createdDirs = [];
    const upload = job.direction === "upload";
    try {
      const allFiles = [];
      const dirs = [];
      const destination = upload ? job.destinationDir : localTarget(job.destinationDir);
      const roots = new Set();
      for (const item of job.items) {
        signal.throwIfAborted();
        const tree = upload
          ? await enumerateUpload(localTarget(item.path), destination, signal)
          : await enumerateDownload(session, item.path, destination, item.type, signal);
        const first = tree.dirs[0] || tree.files[0];
        const target = upload ? first.remotePath : first.localPath;
        const key = target.normalize("NFC").toLowerCase();
        if (roots.has(key)) throw collision(target);
        roots.add(key);
        if (upload) await requireRemoteSpace(session, target);
        else await requireLocalSpace(target);
        for (const dir of tree.dirs) dirs.push(dir);
        for (const file of tree.files) allFiles.push(file);
      }
      job.files = allFiles;
      job.totalBytes = allFiles.reduce((sum, file) => sum + file.size, 0);
      emitJob(job, true);

      signal.throwIfAborted();
      if (!upload) await fs.mkdir(destination, { recursive: true });
      for (const dir of dirs) {
        signal.throwIfAborted();
        if (upload) {
          await requireRemoteSpace(session, dir.remotePath);
          await session.mkdir(dir.remotePath);
        }
        else await fs.mkdir(dir.localPath);
        createdDirs.push(dir);
      }

      let baseBytes = 0;
      for (const file of allFiles) {
        signal.throwIfAborted();
        job.currentName = path.basename(file.localPath);
        emitJob(job, true);
        const transfer = upload ? sendFile : receiveFile;
        await transfer(session, file, {
          signal,
          onProgress: (fileBytes) => {
            job.transferredBytes = baseBytes + fileBytes;
            emitJob(job);
          }
        });
        baseBytes += file.size || 0;
        job.transferredBytes = baseBytes;
        job.doneCount += 1;
        emitJob(job, true);
      }

      signal.throwIfAborted();
      if (job.move) await finishMove(session, job, dirs);
      job.phase = null;
      job.status = "completed";
      job.currentName = "";
      emitJob(job, true);
    } catch (error) {
      let leftover = false;
      if (!job.phase) {
        // Never remove a populated directory or a user-supplied destination.
        for (const dir of createdDirs.reverse()) {
          try {
            if (upload) await session.removeEmptyDir(dir.remotePath);
            else await fs.rmdir(dir.localPath);
          } catch { leftover = true; }
        }
      }
      if (signal.aborted || /canceled/i.test(String(error?.message))) {
        job.status = "canceled";
        if (session.fragileOnCancel) {
          await session.close().catch(() => {});
          sessions.delete(job.sessionId);
          job.error = job.direction === "upload"
            ? "FTP接続を切断しました。サーバーに一時ファイル（.filnio-*.part）が残る場合があります。"
            : "キャンセルによりFTP接続を切断しました。再接続してください。";
        }
      } else {
        job.status = "error";
        job.error = job.phase === "cleaning" ? "転送先を確認済みですが、移動元の整理が途中で止まりました。 " + error.message : error.message;
      }
      if (leftover || (job.doneCount && !job.phase)) {
        job.error = [job.error, "転送先に一部の項目が残っています。再試行前にご確認ください。"].filter(Boolean).join(" ");
      }
      emitJob(job, true);
    } finally {
      session.lastUsed = Date.now();
      session.transferring = false;
      // Only the counts and status are needed for transfer history.
      job.fileCount = job.files?.length ?? job.items.length;
      job.files = job.items = null;
    }
  }

  function notifyQueueOrder() {
    for (const id of transferQueue) emitJob(transfers.get(id),true);
  }

  // Serialise local jobs through the same worker and event stream as uploads.
  // A stop is honoured between top-level items, never halfway through a move.
  async function runLocalJob(job) {
    job.status = "running";
    try {
      while (job.doneCount < job.items.length) {
        job.abort.signal.throwIfAborted();
        const item = job.items[job.doneCount];
        job.currentName = path.basename(item.from);
        emitJob(job);
        const stat = await fs.lstat(item.from);
        if (localStamp(stat) !== item.stamp) throw Error("転送元が変更されました。選び直してください。");
        if (item.relative) await ensureSyncParent(job.destinationDir,item.relative);
        await requireLocalSpace(item.to);
        job.abort.signal.throwIfAborted();
        if (job.move) await moveLocal(item.from,item.to);
        else await fs.cp(item.from,item.to,{
          recursive:stat.isDirectory(),force:false,errorOnExist:true,preserveTimestamps:true,verbatimSymlinks:true,
          mode:fsSync.constants.COPYFILE_EXCL
        });
        job.doneCount++;
      }
      job.status = "completed";
      job.currentName = "";
    } catch (error) {
      job.status = job.abort.signal.aborted ? "canceled" : "error";
      job.error = job.status === "canceled" ? null : error.code === "EXDEV"
        ? "別ドライブへの移動はできません。コピーして内容を確認してください。" : error.message;
    } finally {
      emitJob(job,true);
    }
  }
  function localStamp(stat) {
    return [stat.dev,stat.ino,stat.size,stat.mtimeMs,stat.birthtimeMs].join("/");
  }
  // A comparison may create missing subfolders, but never follow an existing
  // link in the destination tree or merge/replace a pre-existing file.
  async function ensureSyncParent(root,relative) {
    let dir = root;
    for (const name of relative.split(path.sep).slice(0,-1)) {
      dir = path.join(dir,name);
      try { await fs.mkdir(dir); } catch (err) { if (err.code !== "EEXIST") throw err; }
      if (!(await fs.lstat(dir)).isDirectory()) throw Error("転送先フォルダが変更されました。");
    }
  }

  async function pumpTransferQueue() {
    if (transferWorkerActive) return;
    transferWorkerActive = true;
    try {
      while (transferQueue.length) {
        const job = transfers.get(transferQueue.shift());
        if (!job) continue;
        notifyQueueOrder();
        if (job.status === "canceled" || job.abort.signal.aborted) {
          job.status = "canceled";
          emitJob(job, true);
          continue;
        }
        if (job.direction === "local") await runLocalJob(job);
        else await runTransferJob(job);
      }
    } finally {
      transferWorkerActive = false;
    }
  }

  // --- Media preview engine (RAW/RED thumbnails + proxy playback) ------------
  // Decodes formats the browser can't (R3D via RED's REDline, others via ffmpeg)
  // into cached JPEG thumbnails and low-res H.264 proxies. Local files only.

  const cacheDir = path.join(os.homedir(), ".filnio", "cache");
  const thumbCacheDir = path.join(cacheDir, "thumbs");
  const proxyCacheDir = path.join(cacheDir, "proxies");

  function firstExisting(paths) {
    for (const candidate of paths) {
      try { if (candidate && fsSync.existsSync(candidate)) return candidate; } catch { /* ignore */ }
    }
    return "";
  }

  function ffmpegPath() {
    const configured = String(process.env.FILEHUB_FFMPEG || readAppConfig().ffmpegPath || "").trim();
    return findFfmpeg(configured, DEFAULT_FFMPEG_PATHS);
  }

  function redlinePath() {
    return String(process.env.FILEHUB_REDLINE || "").trim()
      || String(readAppConfig().redlinePath || "").trim()
      || firstExisting(DEFAULT_REDLINE_PATHS);
  }

  function toolStatus() {
    const rl = redlinePath();
    return {
      ffmpeg: Boolean(ffmpegPath()),
      installer: installMediaAddon ? packageManager()?.name || "" : "",
      ffmpegPath: ffmpegPath(),
      redline: Boolean(rl && fsSync.existsSync(rl)),
      redlinePath: rl
    };
  }

  function mediaKind(name) {
    const ext = path.extname(String(name || "")).toLowerCase();
    if (RED_RAW_EXTS.has(ext)) return "raw";
    if (NEEDS_TRANSCODE_EXTS.has(ext)) return "transcode";
    if (NATIVE_VIDEO_EXTS.has(ext)) return "native";
    return "";
  }

  async function cacheKey(localPath) {
    const stat = await fs.stat(localPath);
    return crypto.createHash("sha1").update(`${localPath}|${stat.size}|${stat.mtimeMs}`).digest("hex");
  }

  // Cap concurrent decoder processes so scrolling a big folder can't fork-bomb.
  let activeMediaJobs = 0;
  const mediaQueue = [];
  function runMediaTask(task) {
    return new Promise((resolve, reject) => {
      mediaQueue.push({ task, resolve, reject });
      pumpMediaQueue();
    });
  }
  function pumpMediaQueue() {
    while (activeMediaJobs < 2 && mediaQueue.length) {
      const { task, resolve, reject } = mediaQueue.shift();
      activeMediaJobs += 1;
      task().then(resolve, reject).finally(() => {
        activeMediaJobs -= 1;
        pumpMediaQueue();
      });
    }
  }

  // allowNonZero: REDline finishes the render then often crashes on shutdown
  // (exit 0xC0000005) with the output already written — so for it we ignore the
  // exit code and let the caller verify the output file instead.
  function spawnTool(cmd, args, { timeoutMs = 120000, allowNonZero = false } = {}) {
    return new Promise((resolve, reject) => {
      const child = spawn(cmd, args, { windowsHide: true });
      let stderr = "";
      const timer = setTimeout(() => { child.kill("SIGKILL"); reject(new Error("処理がタイムアウトしました。")); }, timeoutMs);
      child.stderr.on("data", (chunk) => { stderr += chunk.toString(); if (stderr.length > 20000) stderr = stderr.slice(-20000); });
      child.on("error", (error) => { clearTimeout(timer); reject(error); });
      child.on("close", (code) => {
        clearTimeout(timer);
        if (code === 0 || allowNonZero) resolve();
        else reject(new Error(`${path.basename(cmd)} failed (${code}): ${stderr.slice(-400)}`));
      });
    });
  }

  const pendingMedia = new Map(); // dedupe concurrent identical generations

  function once(key, factory) {
    if (pendingMedia.has(key)) return pendingMedia.get(key);
    const promise = factory().finally(() => pendingMedia.delete(key));
    pendingMedia.set(key, promise);
    return promise;
  }

  // Generate (or reuse) a JPEG thumbnail for a local media file.
  async function ensureThumbnail(localPath) {
    const kind = mediaKind(path.basename(localPath));
    if (!kind) throw new Error("プレビュー非対応の形式です。");
    const key = await cacheKey(localPath);
    const out = path.join(thumbCacheDir, `${key}.jpg`);
    if (fsSync.existsSync(out)) return out;
    return once(`thumb:${key}`, () => runMediaTask(async () => {
      if (fsSync.existsSync(out)) return out;
      await fs.mkdir(thumbCacheDir, { recursive: true });
      if (kind === "raw") {
        const rl = redlinePath();
        if (!rl) throw new Error("REDCINE-X PRO (REDline) が見つかりません。");
        const tmp = path.join(thumbCacheDir, `${key}.tmp`);
        await fs.mkdir(tmp, { recursive: true });
        // Eighth-res single frame — the camera-preview trick (cheap wavelet level).
        await spawnTool(rl, ["--i", localPath, "--outDir", tmp, "--o", "t", "--format", "3", "--res", "8", "--frameCount", "1", "--start", "0"], { timeoutMs: 90000, allowNonZero: true });
        const produced = (await fs.readdir(tmp).catch(() => [])).find((f) => f.toLowerCase().endsWith(".jpg"));
        if (!produced) throw new Error("REDlineがフレームを出力しませんでした。");
        await fs.rename(path.join(tmp, produced), out);
        await fs.rm(tmp, { recursive: true, force: true }).catch(() => {});
      } else {
        await spawnTool(ffmpegPath(), ["-hide_banner", "-loglevel", "error", "-ss", "1", "-i", localPath, "-frames:v", "1", "-vf", "scale=640:-2", "-y", out], { timeoutMs: 60000 });
      }
      return out;
    }));
  }

  // Generate (or reuse) a low-res H.264 proxy for playback of a format the
  // browser can't decode (R3D via REDline→ffmpeg; others via ffmpeg transcode).
  async function ensureProxy(localPath) {
    const kind = mediaKind(path.basename(localPath));
    if (!["raw","transcode","native"].includes(kind)) throw new Error("プロキシ生成の対象外です。");
    if (!ffmpegPath()) throw new Error("設定の「拡張再生」からFFmpegを追加してください。");
    const key = await cacheKey(localPath);
    const out = path.join(proxyCacheDir, `${key}.mp4`);
    if (fsSync.existsSync(out)) return out;
    return once(`proxy:${key}`, () => runMediaTask(async () => {
      if (fsSync.existsSync(out)) return out;
      await fs.mkdir(proxyCacheDir, { recursive: true });
      const partial = `${out}.part.mp4`;
      const ff = ffmpegPath();
      if (kind === "raw") {
        const rl = redlinePath();
        if (!rl) throw new Error("REDCINE-X PRO (REDline) が見つかりません。");
        const tmp = path.join(proxyCacheDir, `${key}.tmp`);
        await fs.mkdir(tmp, { recursive: true });
        // Eighth-res ProRes from REDline (fast GPU debayer), then H.264 for the browser.
        await spawnTool(rl, ["--i", localPath, "--outDir", tmp, "--o", "p", "--format", "201", "--res", "8"], { timeoutMs: 600000, allowNonZero: true });
        const mov = (await fs.readdir(tmp).catch(() => [])).find((f) => f.toLowerCase().endsWith(".mov"));
        if (!mov) throw new Error("REDlineがクリップを出力しませんでした。");
        await spawnTool(ff, ["-hide_banner", "-loglevel", "error", "-i", path.join(tmp, mov), "-c:v", "libx264", "-preset", "veryfast", "-crf", "23", "-pix_fmt", "yuv420p", "-c:a", "aac", "-movflags", "+faststart", "-y", partial], { timeoutMs: 600000 });
        await fs.rm(tmp, { recursive: true, force: true }).catch(() => {});
      } else {
        await spawnTool(ff, ["-hide_banner", "-loglevel", "error", "-i", localPath, "-vf", "scale='min(1280,iw)':-2", "-c:v", "libx264", "-preset", "veryfast", "-crf", "23", "-pix_fmt", "yuv420p", "-c:a", "aac", "-movflags", "+faststart", "-y", partial], { timeoutMs: 600000 });
      }
      await fs.rename(partial, out);
      return out;
    }));
  }

  app.get("/api/ssh-config", async (req, res) => {
    try {
      const hosts = await readSshConfig();
      res.json({
        hosts: hosts.map(({ alias, host, username, port, identityFile }) => ({
          alias,
          host,
          username,
          port: port || 22,
          hasIdentityFile: Boolean(identityFile)
        }))
      });
    } catch (error) {
      res.status(400).json({ error: error.message });
    }
  });

  app.get("/api/servers", async (req, res) => {
    try {
      const servers = await readServerRegistry();
      res.json({
        servers: servers.map(({ password, privateKey, passphrase, ...server }) => ({
          ...server,
          hasPassword: Boolean(password),
          hasPrivateKey: Boolean(privateKey),
          hasPassphrase: Boolean(passphrase)
        }))
      });
    } catch (error) {
      res.status(400).json({ error: error.message });
    }
  });

  app.post("/api/servers", async (req, res) => {
    try {
      const dir = path.join(os.homedir(), ".filnio");
      const file = path.join(dir, "servers.json");
      await fs.mkdir(dir, { recursive: true });
      const currentText = await fs.readFile(file, "utf8").catch(() => "");
      const parsed = safeJsonParse(currentText, { servers: [] }) || { servers: [] };
      const servers = Array.isArray(parsed) ? parsed : (parsed.servers || []);
      const id = req.body.id || crypto.randomUUID();
      const name = req.body.name || req.body.host;
      const index = servers.findIndex((server) => server.id === id || server.name === name);
      const previous = servers[index];
      const protocol = req.body.protocol || "sftp";
      const port = Number(req.body.port || (protocol === "sftp" ? 22 : 21));
      const existing = matchesEndpoint(previous, { ...req.body, protocol, port }) ? previous : null;
      const record = {
        id,
        protocol: req.body.protocol || "sftp",
        name,
        host: req.body.host,
        port,
        username: req.body.username,
        // Seal new secrets; keep the already-sealed value when a field is left blank on edit.
        password: req.body.password ? sealSecret(req.body.password) : (existing?.password || ""),
        privateKey: req.body.privateKey ? sealSecret(req.body.privateKey) : (existing?.privateKey || ""),
        passphrase: req.body.passphrase ? sealSecret(req.body.passphrase) : (existing?.passphrase || ""),
        initialPath: req.body.initialPath || "/"
      };
      if (!record.host || !record.username) return res.status(400).json({ error: "ホスト名とユーザー名は必須です。" });
      if (index >= 0) servers[index] = record;
      else servers.push(record);
      const output = Array.isArray(parsed) ? servers : { ...parsed, servers };
      await fs.writeFile(file, `${JSON.stringify(output, null, 2)}\n`, "utf8");
      res.json({ ok: true, server: { ...record, password: "", privateKey: "", passphrase: "" } });
    } catch (error) {
      res.status(400).json({ error: error.message });
    }
  });

  function configSummary() {
    const config = readAppConfig();
    const endpoint = distributionUrl(config);
    return {
      lifeOsBaseUrl: endpoint,
      defaultLifeOsBaseUrl: DEFAULT_LIFEOS_BASE_URL,
      hasToken: Boolean(distributionSecret(config, endpoint)),
      hasSavedToken: Boolean(config.lifeOsCredential || config.lifeOsApiToken),
      canSaveToken: Boolean(credentialCipher),
      envOverride: Boolean(envUrl)
    };
  }

  app.get("/api/config", (_req, res) => {
    res.json({...configSummary(), media:toolStatus()});
  });

  app.post("/api/config", async (req, res) => {
    try {
      await updateConfig(req.body);
      res.json({ok:true, ...configSummary(), media:toolStatus()});
    } catch (error) {
      // Filesystem, URL and keychain errors can contain private input.
      const reason = error.message === "url" || error.code === "ERR_INVALID_URL"
        ? "HTTPSまたはローカルネットワークの配布URLを入力してください。"
        : error.message === "endpoint" ? "トークンの保存には有効な配布URLが必要です。"
        : "設定を保存できませんでした。既存の設定とOSの資格情報ストアを確認してください。";
      res.status(400).json({error:reason});
    }
  });

  app.get("/api/locations", async (req, res) => {
    try {
      res.json({ locations: await readLocalLocations() });
    } catch (error) {
      res.status(400).json({ error: error.message });
    }
  });

  app.post("/api/network-places", async (req, res) => {
    try {
      const targetPath = String(req.body.path || "").trim();
      if (!targetPath) return res.status(400).json({ error: "パスを入力してください。" });
      if (process.platform === "win32" && !/^(?:[A-Za-z]:\\|\\\\)/.test(targetPath)) {
        return res.status(400).json({ error: "D:\\Files や \\\\server\\share のようなWindowsパスを入力してください。" });
      }
      const dir = path.join(os.homedir(), ".filnio");
      const file = path.join(dir, "network-places.json");
      await fs.mkdir(dir, { recursive: true });
      const currentText = await fs.readFile(file, "utf8").catch(() => "");
      const parsed = safeJsonParse(currentText, { places: [] }) || { places: [] };
      const places = Array.isArray(parsed) ? parsed : (parsed.places || []);
      const next = {
        id: req.body.id || crypto.randomUUID(),
        label: String(req.body.label || req.body.name || path.basename(targetPath.replace(/[\\/]$/, "")) || targetPath),
        path: targetPath,
        icon: req.body.icon || "dns"
      };
      const index = places.findIndex((place) => place.id === next.id || String(place.path).toLowerCase() === next.path.toLowerCase());
      if (index >= 0) places[index] = next;
      else places.push(next);
      await fs.writeFile(file, `${JSON.stringify({ places }, null, 2)}\n`, "utf8");
      res.json({ ok: true, place: { ...next, network: true } });
    } catch (error) {
      res.status(400).json({ error: error.message });
    }
  });

  app.post("/api/connect", async (req, res) => {
    const configHost = req.body.configHost ? await resolveSshConfigHost(req.body.configHost) : null;
    const savedServer = req.body.serverId ? (await readServerRegistry()).find((server) => server.id === req.body.serverId) : null;
    const protocol = req.body.protocol || savedServer?.protocol || "sftp";
    const host = req.body.host || savedServer?.host || configHost?.host;
    const defaultPort = protocol === "sftp" ? 22 : 21;
    const port = req.body.port || savedServer?.port || configHost?.port || defaultPort;
    const username = req.body.username || savedServer?.username || configHost?.username;
    const endpoint = { protocol, host, port, username };
    const savedCredentials = matchesEndpoint(savedServer, endpoint) ? savedServer : null;
    const configCredentials = matchesEndpoint(configHost && { ...configHost, protocol: "sftp" }, endpoint) ? configHost : null;
    const password = req.body.password || savedCredentials?.password;
    const privateKey = req.body.privateKey || savedCredentials?.privateKey || configCredentials?.privateKey;
    const passphrase = req.body.passphrase || savedCredentials?.passphrase;
    const initialPath = req.body.initialPath || savedServer?.initialPath;
    if (!host || !username || (protocol === "sftp" && !password && !privateKey) || (protocol !== "sftp" && !password)) {
      return res.status(400).json({ error: "ホスト・ユーザー名・パスワード（または秘密鍵）が必要です。" });
    }

    let session;
    try {
      // Distribution lists describe routes, not permission to reuse a login.
      // Connect only to the endpoint whose credentials were resolved above.
      session = await createRemoteSession({
        ...endpoint, password, privateKey, passphrase,
        approvedKey: req.body.approvedKey, initialPath
      });
      session.server = savedServer || null;
      session.routeLabel = savedServer?.routeCandidates?.find(route =>
        route.host === host && Number(route.port) === Number(port))?.label;
      const sessionId = crypto.randomUUID();
      session.lastUsed = Date.now();
      sessions.set(sessionId, session);
      res.json({ sessionId, cwd: session.cwd, protocol: session.protocol, label: `${session.protocol.toUpperCase()} ${username}@${host}` });
    } catch (error) {
      await session?.close?.().catch(() => {});
      res.status(error.identityFailure ? 409 : 400).json({ error: error.message, challenge: error.challenge });
    }
  });

  // Observe only the current transport. Do not touch the idle timeout or probe saved hosts.
  app.post("/api/session/status", (req, res) => {
    const session = sessions.get(req.body.sessionId);
    const connected = Boolean(session && (session.protocol === "sftp" ? session.client.sftp : !session.client.closed));
    res.json({ connected });
  });

  app.post("/api/disconnect", async (req, res) => {
    const session = requireSession(req, res);
    if (!session) return;
    sessions.delete(req.body.sessionId);
    await session.close().catch(() => {});
    res.json({ ok: true });
  });

  const historyFile = path.join(os.homedir(), ".filnio", "recent-places.json");
  function readPlaces() {
    try { return JSON.parse(fsSync.readFileSync(historyFile, "utf8")); }
    catch (error) { if (error.code === "ENOENT") return []; throw error; }
  }
  app.get("/api/recent-places", (_req, res) => res.json(readPlaces()));
  app.post("/api/recent-places", (req, res) => {
    const {side, path: folder, remoteLabel = "", serverId = "", configHost = ""} = req.body || {};
    if (!["local", "remote"].includes(side) || !folder ||
        ![folder, remoteLabel, serverId, configHost].every(value => typeof value === "string" && value.length <= 4096)) {
      return res.sendStatus(400);
    }
    const place = {side, path: folder, remoteLabel, serverId, configHost};
    const same = other => other.side === side && other.path === folder && other.remoteLabel === remoteLabel &&
      other.serverId === serverId && other.configHost === configHost;
    const next = [place, ...readPlaces().filter(other => !same(other))].slice(0, 12);
    fsSync.mkdirSync(path.dirname(historyFile), {recursive:true, mode:0o700});
    const tmp = historyFile + "." + crypto.randomUUID();
    try {
      fsSync.writeFileSync(tmp, JSON.stringify(next), {flag:"wx",mode:0o600});
      fsSync.renameSync(tmp,historyFile);
    } finally { fsSync.rmSync(tmp,{force:true}); }
    res.json({ok:true});
  });

  // Store references and labels in the user's profile, never in the managed folder.
  // Apply one edit at a time so panes cannot overwrite one another's collections.
  const organizerFile = path.join(os.homedir(), ".filnio", "organizer.json");
  let organizerWrites = Promise.resolve();
  async function retargetOrganizer(source, destination) {
    const under = p => p===source || p.startsWith(source + path.sep);
    const updated = p => !under(p) ? p : destination ? destination + p.slice(source.length) : "";
    try {
      await editOrganizer(data=>{
        if (!data.tags.some(t=>t.paths.some(under)) && !data.searches.some(s=>under(s.path))) return false;
        for (const t of data.tags) t.paths = [...new Set(t.paths.map(updated).filter(Boolean))];
        data.tags = data.tags.filter(t=>t.paths.length);
        if (destination) for (const search of data.searches) search.path = updated(search.path);
      });
    } catch { /* The filesystem operation already succeeded. Never retry it on a metadata error. */ }
  }
  const validText = (s,n=4096) => typeof s === "string" && s.length <= n && !s.includes("\0");
  const validPath = p => validText(p) && path.isAbsolute(p);
  const validLabel = name => validText(name,36) && !!name.trim() && !/[\x00-\x1f]/.test(name);
  async function readOrganizer() {
    try {
      const data = JSON.parse(await fs.readFile(organizerFile,"utf8"));
      if (!Array.isArray(data.searches) || !Array.isArray(data.remote) || !Array.isArray(data.tags))
        throw Error("Invalid organizer");
      return data;
    } catch (error) {
      if (error.code === "ENOENT") return {searches:[],remote:[],tags:[]};
      throw error;
    }
  }
  function editOrganizer(edit) {
    const pending = organizerWrites.then(async()=>{
      const data = await readOrganizer();
      if (edit(data) === false) return data;
      await fs.mkdir(path.dirname(organizerFile),{recursive:true,mode:0o700});
      const temp = organizerFile + "." + crypto.randomUUID();
      try {
        await fs.writeFile(temp,JSON.stringify(data),{flag:"wx",mode:0o600});
        await fs.rename(temp,organizerFile);
      } finally { await fs.rm(temp,{force:true}); }
      return data;
    });
    organizerWrites = pending.catch(()=>{});
    return pending;
  }
  app.get("/api/organizer",async (_req,res)=>{
    try { await organizerWrites; res.set("Cache-Control","no-store").json(await readOrganizer()); }
    catch { res.status(500).json({error:"保存した整理情報を読み込めません。"}); }
  });
  app.post("/api/organizer",async (req,res)=>{
    const {kind,remove=false,query,recursive,path:folder,serverId="",configHost="",remoteLabel="",paths,add,drop} = req.body || {};
    if (typeof remove !== "boolean") return res.sendStatus(400);
    let apply;
    if (kind === "search" && validPath(folder) && validText(query,255) && query.trim() && typeof recursive === "boolean") {
      apply = data => {
        data.searches = data.searches.filter(s=>s.path!==folder || s.query!==query || s.recursive!==recursive);
        if (!remove) data.searches.unshift({path:folder,query,recursive});
      };
    } else if (kind === "remote" && validText(folder) && folder.startsWith("/") &&
        [serverId,configHost,remoteLabel].every(s=>validText(s,1024)) && !!serverId !== !!configHost) {
      apply = data => {
        data.remote = data.remote.filter(r=>r.serverId!==serverId || r.configHost!==configHost || r.path!==folder);
        if (!remove) data.remote.unshift({side:"remote",serverId,configHost,remoteLabel,path:folder});
      };
    } else if (kind === "tags" && Array.isArray(paths) && paths.length && paths.every(validPath) &&
        Array.isArray(add) && add.every(t=>validLabel(t?.name) && Number.isInteger(t.color) && t.color>=0 && t.color<7) &&
        Array.isArray(drop) && drop.every(validLabel)) {
      apply = data => {
        const selected = new Set(paths);
        for (const tag of data.tags) {
          if (drop.includes(tag.name)) tag.paths = tag.paths.filter(p=>!selected.has(p));
        }
        for (const {name,color} of add) {
          let tag = data.tags.find(t=>t.name===name);
          if (!tag) { tag = {name,color,paths:[]}; data.tags.push(tag); }
          tag.color = color;
          tag.paths = [...new Set([...tag.paths,...selected])];
        }
        data.tags = data.tags.filter(tag=>tag.paths.length);
      };
    }
    if (!apply) return res.status(400).json({error:"整理する項目と名前を確認してください。"});
    try { res.json(await editOrganizer(apply)); }
    catch { res.status(500).json({error:"整理情報を保存できません。"}); }
  });

  const favoritesFile = path.join(os.homedir(), ".filnio", "favorites.json");
  let favoriteWrites = Promise.resolve();
  async function readFavorites() {
    try {
      const saved = JSON.parse(await fs.readFile(favoritesFile, "utf8"));
      if (!Array.isArray(saved) || saved.some(p => typeof p !== "string" || !path.isAbsolute(p))) {
        throw new Error("Invalid favorites");
      }
      return saved;
    } catch (error) {
      if (error.code === "ENOENT") return [];
      throw new Error("お気に入りを読み込めませんでした。保存済みの内容は保持しています。");
    }
  }
  app.get("/api/favorites", async (_req, res) => {
    try { await favoriteWrites; res.json({ paths: await readFavorites() }); }
    catch (error) { res.status(500).json({error: error.message}); }
  });
  app.post("/api/favorites", async (req, res) => {
    const {path: raw, pin, moveTo} = req.body || {};
    if (typeof pin !== "boolean" || typeof raw !== "string" || !path.isAbsolute(raw) || raw.includes("\0")) {
      return res.status(400).json({error:"フォルダを指定してください。"});
    }
    const target = path.normalize(raw);
    const update = favoriteWrites.then(async () => {
      const paths = await readFavorites();
      const exists = paths.findIndex(p => path.relative(p, target) === "");
      if (moveTo !== undefined) {
        if (!pin || exists < 0 || !Number.isInteger(moveTo) || moveTo < 0 || moveTo >= paths.length)
          throw Error("お気に入りの順序を変更できません。");
        paths.splice(moveTo,0,paths.splice(exists,1)[0]);
      } else if (pin === (exists >= 0)) return paths;
      else if (pin) {
        if (!(await fs.stat(target).catch(() => null))?.isDirectory()) throw Error("フォルダを開けません。接続先を確認してください。");
        paths.push(target);
      } else paths.splice(exists, 1);
      await fs.mkdir(path.dirname(favoritesFile), {recursive:true});
      const temp = favoritesFile + "." + crypto.randomUUID();
      try {
        await fs.writeFile(temp, JSON.stringify(paths), {mode:0o600, flag:"wx"});
        await fs.rename(temp, favoritesFile);
      } finally { await fs.rm(temp, {force:true}); }
      return paths;
    });
    favoriteWrites = update.catch(() => {});
    try { res.json({ paths: await update }); }
    catch (error) { res.status(400).json({error:error.message}); }
  });

  const appearanceFile = path.join(os.homedir(), ".filnio", "appearance.json");
  let savingAppearance = Promise.resolve();
  async function readAppearance() {
    try { return JSON.parse(await fs.readFile(appearanceFile,"utf8")); }
    catch (error) { if (error.code === "ENOENT") return {}; throw error; }
  }
  function folderId(folder) {
    const value = process.platform === "win32" ? folder.toLowerCase() : folder;
    return crypto.createHash("sha256").update(value).digest("hex");
  }
  async function readSortPreference(target) {
    const id = folderId(target);
    try {
      await savingAppearance;
      const settings = await readAppearance();
      return settings.folderSorts?.find(item => item.id === id);
    } catch { return undefined; }
  }
  app.get("/api/appearance", async (_req,res) => {
    try { res.json(await readAppearance()); } catch { res.status(500).json({error:"表示設定を読み込めません。"}); }
  });
  app.post("/api/appearance", async (req,res) => {
    const limits = {font:[12,22],row:[36,76],tile:[96,256],sidebarW:[200,400],previewW:[240,480],foldersFirst:[0,1],groupBy:[0,5],fileView:[0,3]};
    const sort = req.body?.folderSort;
    if (sort && (typeof sort.path !== "string" || !path.isAbsolute(sort.path) ||
        !["name","modified","added","created","accessed","size","kind"].includes(sort.key) ||
        !["asc","desc"].includes(sort.dir))) return res.status(400).json({error:"並べ替えを確認してください。"});
    const patch = sort ? [] : Object.entries(req.body || {});
    if ((!patch.length && !sort) || patch.some(([k,v]) => !Object.hasOwn(limits,k) || !Number.isInteger(v) || v<limits[k][0] || v>limits[k][1])) {
      return res.status(400).json({error:"表示サイズが範囲外です。"});
    }
    const saving = savingAppearance.then(async () => {
      const updated = {...await readAppearance(),...Object.fromEntries(patch)};
      if (sort) {
        const id = folderId(localTarget(sort.path));
        const rest = (updated.folderSorts || []).filter(row=>row.id !== id).slice(0,99);
        updated.folderSorts = [{id,key:sort.key,dir:sort.dir},...rest];
      }
      await fs.mkdir(path.dirname(appearanceFile),{recursive:true});
      const temp = appearanceFile + "." + crypto.randomUUID();
      try { await fs.writeFile(temp,JSON.stringify(updated),{flag:"wx",mode:0o600}); await fs.rename(temp,appearanceFile); }
      finally { await fs.rm(temp,{force:true}); }
    });
    savingAppearance = saving.catch(() => {});
    try { await saving; res.json({ok:true}); } catch { res.status(500).json({error:"表示設定を保存できません。"}); }
  });

  app.get("/api/archive/tool",(_req,res) => {
    try { res.json({path:archiveTool(),selectable:Boolean(selectArchiveTool)}); }
    catch { res.json({path:"",selectable:Boolean(selectArchiveTool)}); }
  });
  app.post("/api/archive/tool", async (req,res) => {
    if (!selectArchiveTool) return res.sendStatus(403);
    try {
      if (req.body?.reset === true) await setArchiveTool(null);
      else {
        const file=await selectArchiveTool();
        if (file) await setArchiveTool(file);
      }
      res.json({path:archiveTool()});
    } catch(error) { res.status(400).json({error:error.message}); }
  });

  app.post("/api/local/archive", async (req,res)=>{
    try { res.json(await createArchive(req.body.paths,req.body.name)); }
    catch (error) { res.status(400).json({error:error.message}); }
  });
  app.post("/api/local/extract", async (req,res) => {
    try { res.json(await extractArchive(req.body.path)); }
    catch (error) { res.status(400).json({error:error.message}); }
  });

  app.get("/api/local/recent", async (req, res) => {
    try {
      const locations = (await readLocalLocations()).filter(item => ["downloads", "documents", "pictures", "videos", "music", "desktop"].includes(item.id));
      const groups = await Promise.all(locations.map(async location => {
        const names = await fs.readdir(location.path, { withFileTypes: true }).catch(() => []);
        return (await Promise.all(names.filter(item => item.isFile() && !item.name.startsWith(".") && !/\.(lnk|url|ini)$/i.test(item.name)).slice(0, 1000).map(async item => {
          const filePath = path.join(location.path, item.name);
          const stat = await fs.stat(filePath).catch(() => null);
          return stat ? {name: item.name, path: filePath, parent: location.path, directory: false, size: stat.size, modified: stat.mtimeMs} : null;
        }))).filter(Boolean);
      }));
      res.json({entries: groups.flat().sort((a, b) => b.modified - a.modified).slice(0, 40)});
    } catch (error) { res.status(400).json({error: error.message}); }
  });

  const managedStorage = createManagedStorage();
  app.get("/api/storage", async (req, res) => {
    try { res.setHeader('Cache-Control', 'private, no-store'); res.json({...await managedStorage.snapshot(), canSetupMac:Boolean(setupManagedNAS)}); }
    catch { res.status(503).json({error:'ストレージ設定を読み込めません。'}); }
  });
  app.post("/api/storage/setup", async (req, res) => {
    if (!setupManagedNAS) return res.sendStatus(404);
    try { res.json(await setupManagedNAS(req.body)); }
    catch (error) { res.status(409).json({error:error.message}); }
  });
  app.post("/api/storage/action", async (req, res) => {
    try { res.json(await managedStorage.action(req.body.action, req.body.path)); }
    catch(error) { res.status(409).json({error:error.message}); }
  });

  // Traverse names and directory attributes only. Never open a result to identify
  // its contents, generate a thumbnail or populate a cloud cache.
  app.post("/api/local/search", async (req, res) => {
    const {path: root, query, recursive = true, extended = false} = req.body || {};
    if (typeof root !== "string" || !path.isAbsolute(root) || root.includes("\0") ||
        typeof query !== "string" || !query.trim() || query.length > 255 ||
        typeof recursive !== "boolean" || typeof extended !== "boolean") {
      return res.status(400).json({error:"検索するフォルダと名前を確認してください。"});
    }
    const base = localTarget(root);
    const args = {base,query,recursive,extended};
    if (searchRunner) return searchRunner(args,res);
    // A stalled network filesystem read may outlive AbortSignal, including in
    // libuv's shared thread pool. A separate process owns every directory handle.
    res.set({"Content-Type":"application/x-ndjson; charset=utf-8","Cache-Control":"no-store"});
    const worker = fork(path.join(__dirnameFromImport,"search-worker.js"),["--filnio-search"],{
      env:{...process.env,ELECTRON_RUN_AS_NODE:"1"},silent:true,execArgv:[],windowsHide:true
    });
    const terminate = () => {
      clearTimeout(deadline);
      worker.stdout.destroy();
      worker.stderr.destroy();
      worker.stdin.destroy();
      if (worker.connected) worker.disconnect();
      if (worker.exitCode === null && !worker.killed) worker.kill("SIGKILL");
      worker.unref();
    };
    let last = {scanned:0,matched:0,skipped:0}, buffer = "";
    const finish = (error,limit="")=>{
      if (!res.destroyed && !res.writableEnded)
        res.end(JSON.stringify({...last,entries:[],done:true,limit,error})+"\n");
      terminate();
    };
    const deadline = setTimeout(()=>finish("","検索時間の上限に達しました。途中までの結果です。"),extended?182000:62000);
    res.once("close",terminate);
    worker.once("error",()=>finish("検索を開始できませんでした。"));
    worker.stdout.setEncoding("utf8");
    worker.stdout.on("data",chunk=>{
      if (res.destroyed || res.writableEnded) return;
      const lines = (buffer+chunk).split("\n");
      buffer = lines.pop();
      for (const line of lines) {
        const packet = JSON.parse(line);
        last = {scanned:packet.scanned,matched:packet.matched,skipped:packet.skipped};
        if (packet.done) {
          res.end(line+"\n");
          terminate();
          return;
        }
        if (!res.write(line+"\n") && !worker.stdout.isPaused()) {
          worker.stdout.pause();
          res.once("drain",()=>worker.stdout.resume());
        }
      }
    });
    worker.stdout.once("end",()=>finish("検索を完了できませんでした。"));
    worker.stderr.resume();
    worker.send(args,error=>{if (error) finish("検索処理が終了しました。");});
  });

  app.get("/api/local/list", async (req, res) => {
    const target = localTarget(req.query.path);
    try {
      if (req.query.refresh === "1") await managedStorage.refreshDirectory(target);
      const names = await fs.readdir(target);
      const entries = await Promise.allSettled(names.map((name) => localEntry(target, name)));
      const resolvedEntries = entries.filter((item) => item.status === "fulfilled").map((item) => item.value);
      await annotateDirectory(target, resolvedEntries,volumeLabels);
      res.json({
        path: target,
        parent: localParent(target),
        sortPreference: await readSortPreference(target),
        entries: await managedStorage.annotate(target, resolvedEntries)
      });
    } catch (error) {
      res.status(400).json({ error: error.message });
    }
  });

  app.post("/api/local/open", async (req, res) => {
    try {
      if (!openLocal) return res.status(501).json({ error: "この形式はダウンロードして開いてください。" });
      const target = localTarget(req.body.path);
      if (!(await fs.stat(target)).isFile()) return res.status(400).json({ error: "ファイルではありません。" });
      const error = await openLocal(target);
      if (error) return res.status(400).json({ error });
      res.json({ ok: true });
    } catch (error) {
      res.status(400).json({ error: error.message });
    }
  });

  app.get("/api/local/raw", async (req, res) => {
    try {
      const target = localTarget(req.query.path);
      const stat = await fs.stat(target);
      if (!stat.isFile()) return res.status(400).json({ error: "ファイルではありません。" });
      const range = sendRangeHeaders(req, res, target, stat.size);
      if (res.writableEnded) return;
      createReadStream(target, range ? { start: range.start, end: range.end } : undefined)
        .on("error", (error) => {
          if (!res.headersSent) res.status(400).json({ error: error.message });
          else res.destroy(error);
        })
        .pipe(res);
    } catch (error) {
      res.status(400).json({ error: error.message });
    }
  });

  // What can we do with this local media file? (frontend decides how to open it)
  app.get("/api/media/info", async (req, res) => {
    try {
      const target = localTarget(req.query.path);
      const kind = mediaKind(path.basename(target));
      const tools = toolStatus();
      let playable = "unsupported";
      if (kind === "native") playable = "native";
      else if (kind === "raw") playable = tools.redline ? "proxy" : "unsupported";
      else if (kind === "transcode") playable = tools.ffmpeg ? "proxy" : "unsupported";
      const thumb = kind === "raw" ? tools.redline : (kind ? tools.ffmpeg : false);
      res.json({ kind: kind || "other", playable, thumbnail: Boolean(thumb), tools });
    } catch (error) {
      res.status(400).json({ error: error.message });
    }
  });

  let installingMedia = null;
  app.post("/api/media/install", async (_req, res) => {
    if (!installMediaAddon) return res.sendStatus(403);
    try {
      if (!ffmpegPath()) {
        installingMedia ??= installMediaAddon().finally(() => { installingMedia = null; });
        await installingMedia;
      }
      if (!ffmpegPath()) throw new Error("FFmpegの実行ファイルを検出できません。設定でパスを指定してください。");
      res.json(toolStatus());
    } catch (error) { res.status(400).json({error:error.message}); }
  });

  app.get("/api/media/tools", (req, res) => res.json(toolStatus()));

  // Cached JPEG thumbnail (RED via REDline eighth-res frame; else ffmpeg).
  app.get("/api/media/thumbnail", async (req, res) => {
    try {
      const target = localTarget(req.query.path);
      const out = await ensureThumbnail(target);
      res.setHeader("Content-Type", "image/jpeg");
      res.setHeader("Cache-Control", "private, max-age=86400");
      createReadStream(out).on("error", () => { if (!res.headersSent) res.sendStatus(500); }).pipe(res);
    } catch (error) {
      res.status(422).json({ error: error.message });
    }
  });

  // Low-res H.264 proxy for playback of non-native formats. Range-served so the
  // player can seek. First request generates it (cached thereafter).
  app.get("/api/media/proxy", async (req, res) => {
    try {
      const target = localTarget(req.query.path);
      const out = await ensureProxy(target);
      const stat = await fs.stat(out);
      const range = sendRangeHeaders(req, res, out, stat.size);
      if (res.writableEnded) return;
      createReadStream(out, range ? { start: range.start, end: range.end } : undefined)
        .on("error", (error) => { if (!res.headersSent) res.status(400).json({ error: error.message }); else res.destroy(error); })
        .pipe(res);
    } catch (error) {
      if (!res.headersSent) res.status(422).json({ error: error.message });
    }
  });

  app.get("/api/remote/list", async (req, res) => {
    const session = requireSession(req, res);
    if (!session) return;
    const targetPath = req.query.path || session.cwd || "/";
    try {
      const entries = await session.list(targetPath);
      session.cwd = targetPath;
      res.json({
        path: targetPath,
        parent: remoteParent(targetPath),
        entries
      });
    } catch (error) {
      res.status(400).json({ error: error.message });
    }
  });

  app.get("/api/remote/raw", async (req, res) => {
    const session = requireSession(req, res);
    if (!session) return;
    try {
      const remotePath = req.query.path;
      await session.stream(remotePath, req, res);
    } catch (error) {
      if (!res.headersSent) res.status(400).json({ error: error.message });
      else if (!res.writableEnded) res.destroy(error);
    }
  });

  app.post("/api/mkdir", async (req, res) => {
    let session = null;
    try {
      const name = safeEntryName(req.body.name);
      if (req.body.side === "remote") {
        session = requireSession(req, res);
        if (!session) return;
        await session.mkdir(remoteJoin(req.body.path, name));
      } else {
        await fs.mkdir(path.join(localTarget(req.body.path), name), { recursive: false });
      }
      res.json({ ok: true });
    } catch (error) {
      res.status(400).json({ error: error.message });
    }
  });

  // Keep deleted remote objects in a sibling folder, with an independent
  // timestamped directory so names and extensions never need truncation.
  const binLabel = "FILNIO Trash";
  const validBatch = id=>typeof id==="string" && /^\d{13}-[a-f0-9]{24}$/.test(id);
  function validRemotePath(p) {
    if (typeof p!=="string" || !p.startsWith("/") || /[\\\r\n\0]/.test(p) ||
        p!==path.posix.normalize(p) || p.split("/").some(s=>s.toLowerCase()===binLabel.toLowerCase()))
      throw Error("元のフォルダを開いてください。");
    return p;
  }
  async function binPath(session,parent,create=false) {
    validRemotePath(parent);
    const dir=remoteJoin(parent,binLabel);
    const entry=(await session.list(parent)).find(e=>e.name===binLabel);
    if (entry && entry.type!=="directory") throw Error("復元用フォルダを利用できません。");
    if (!entry && !create) return null;
    if (!entry) await session.mkdir(dir);
    return dir;
  }
  async function recycleRemote(session,target) {
    if (validRemotePath(target)==="/" || target.endsWith("/")) throw Error("対象を選び直してください。");
    const dir=await binPath(session,remoteParent(target),true);
    const id=Date.now()+"-"+crypto.randomBytes(12).toString("hex");
    const batch=remoteJoin(dir,id);
    await session.mkdir(batch);
    try { await renameRemote(session,target,remoteJoin(batch,path.posix.basename(target))); }
    catch (error) {await session.removeEmptyDir(batch).catch(()=>{});throw error;}
  }
  app.post("/api/remote/trash",async(req,res)=>{
    const session=requireSession(req,res);
    if (!session) return;
    try {
      const {parent,id,name}=req.body;
      const dir=await binPath(session,parent);
      const batches=dir ? (await session.list(dir)).filter(e=>e.type==="directory" && validBatch(e.name)) : [];
      if (id!==undefined) {
        const batch=batches.find(e=>e.name===id);
        if (!batch) throw Error("復元する項目が見つかりません。");
        const items=await session.list(batch.path);
        if (items.length!==1 || items[0].name!==name || !name || /[\\/\r\n\0]/.test(name) || name==="." || name==="..")
          throw Error("内容が変更されました。復元する項目を確認してください。");
        await renameRemote(session,items[0].path,remoteJoin(parent,name));
        await session.removeEmptyDir(batch.path).catch(()=>{});
        return res.json({ok:true});
      }
      const entries=[];
      for (const batch of batches.sort((a,b)=>b.name.localeCompare(a.name))) {
        const items=await session.list(batch.path);
        if (items.length===1) entries.push({id:batch.name,name:items[0].name,date:Number(batch.name.slice(0,13))});
      }
      res.json({entries});
    } catch(error) { res.status(409).json({error:error.message}); }
  });

  app.post("/api/delete", async (req, res) => {
    let session = null;
    try {
      if (req.body.side === "remote") {
        session = requireSession(req, res);
        if (!session) return;
        await recycleRemote(session,req.body.path);
      } else {
        const target = localTarget(req.body.path);
        if (!trashLocal) return res.status(501).json({ error: "ローカル削除にはFILNIOデスクトップアプリのゴミ箱機能が必要です。" });
        await trashLocal(target);
        await retargetOrganizer(target,null);
      }
      res.json({ ok: true });
    } catch (error) {
      res.status(400).json({ error: error.message });
    }
  });

  app.post("/api/local/move-history",async(req,res)=>{
    if (!["undo","redo"].includes(req.body.action)) return res.sendStatus(400);
    try { await moveLocal(null,null,req.body.action); res.json({ok:true}); }
    catch(error) { res.status(409).json({error:error.message}); }
  });
  app.post("/api/rename", async (req, res) => {
    let session = null;
    try {
      if (req.body.side === "remote") {
        session = requireSession(req, res);
        if (!session) return;
        await renameRemote(session, req.body.from, req.body.to);
      } else {
        await moveLocal(req.body.from, req.body.to);
      }
      res.json({ ok: true });
    } catch (error) {
      res.status(400).json({ error: error.message });
    }
  });

  app.post("/api/copy", async (req, res) => {
    let session = null;
    try {
      if (req.body.side === "remote") {
        session = requireSession(req, res);
        if (!session) return;
        await copyRemoteItem(session, req.body.from, req.body.to, req.body.type);
      } else {
        // fs.cp merges directories even with errorOnExist. Reject a conflicting root first.
        const destination = localTarget(req.body.to);
        await requireLocalSpace(destination);
        await fs.cp(localTarget(req.body.from), destination, {
          recursive: req.body.type === "directory",
          errorOnExist: true,
          force: false
        });
      }
      res.json({ ok: true, path: req.body.to });
    } catch (error) {
      res.status(400).json({ error: error.message });
    }
  });

  app.post("/api/move", async (req, res) => {
    let session = null;
    try {
      if (req.body.side === "remote") {
        session = requireSession(req, res);
        if (!session) return;
        await renameRemote(session, req.body.from, req.body.to);
      } else {
        await moveLocal(req.body.from, req.body.to);
      }
      res.json({ ok: true, path: req.body.to });
    } catch (error) {
      res.status(400).json({ error: error.message });
    }
  });

  app.post("/api/upload-browser", (req, res, next) => {
    const session = requireSession(req, res);
    if (!session) return;
    req.uploadSession = session;
    next();
  }, upload.single("file"), async (req, res) => {
    const session = req.uploadSession;
    const localPath = req.file?.path;
    if (!localPath) return res.status(400).json({ error: "ファイルがアップロードされていません。" });

    try {
      const remotePath = remoteJoin(req.body.path || "/", safeDownloadName(req.file.originalname));
      await sendFile(session, {localPath, remotePath, size: req.file.size});
      res.json({ ok: true, path: remotePath });
    } catch (error) {
      res.status(400).json({ error: error.message });
    } finally {
      await fs.unlink(localPath).catch(() => {});
    }
  });

  // Check offline, recall-on-open/data-access and reparse point flags in one
  // metadata-only pass. Provider paths are never interpolated into commands.
  async function readableOnWindows(files,signal) {
    const approved = new Set();
    if (!files.length) return approved;
    try {
      const command = '[Console]::InputEncoding=[Text.UTF8Encoding]::new($false); ' +
        '$files=ConvertFrom-Json -InputObject ([Console]::In.ReadToEnd()); $i=0; ' +
        'foreach($file in $files){try{if(!([int][IO.File]::GetAttributes($file) -band 0x441400)){$i}}catch{};$i++}';
      const {stdout} = await new Promise((resolve,reject)=>{
        const child = execFile("powershell.exe",["-NoProfile","-NonInteractive","-Command",command],
          {windowsHide:true,signal,timeout:15000},(error,stdout)=>error?reject(error):resolve({stdout}));
        child.stdin.on("error",reject);
        child.stdin.end(JSON.stringify(files.map(file=>file.path)));
      });
      for (const index of stdout.split(/\s+/)) if (/^\d+$/.test(index)) approved.add(files[Number(index)]?.path);
    } catch { /* Unknown flags mean no content read. */ }
    return approved;
  }

  // Both comparisons and duplicate searches start with metadata only. Content
  // checks are opt-in, exclude managed storage and don't follow symlinks.
  app.post("/api/local/inspect",async (req,res)=>{
    const controller = new AbortController();
    const signal = controller.signal;
    res.once("close",()=>controller.abort());
    try {
      const {folder,mode} = req.body;
      if (!path.isAbsolute(folder) || !["index","verify"].includes(mode)) throw Error("フォルダを指定してください。");
      const root = await fs.realpath(folder);
      const files = [], dirs = [root];
      const limit = 12000;
      let visited = 0, skipped = 0, ignored = 0;
      while (dirs.length) {
        signal.throwIfAborted();
        const dir = dirs.pop();
        let names;
        try {
          if (!(await fs.lstat(dir)).isDirectory()) { skipped++; continue; }
          names = await fs.readdir(dir,{withFileTypes:true});
        } catch (error) {
          if (dir===root) throw error;
          skipped++;
          continue;
        }
        if ((visited+=names.length)>limit) throw Error("12,000件を超えました。対象フォルダを絞ってください。");
        for (const item of names) {
          signal.throwIfAborted();
          if (item.isDirectory()) dirs.push(path.join(dir,item.name));
          else if (item.isFile()) {
            const filename = path.join(dir,item.name);
            try {
              const stat = await fs.lstat(filename);
              if (!stat.isFile()) { skipped++; continue; }
              files.push({path:filename,name:item.name,relative:path.relative(root,filename),size:stat.size,
                modified:stat.mtimeMs,stamp:localStamp(stat)});
            } catch { skipped++; }
          } else skipped++;
        }
      }
      if (mode === "index") return res.json({files,skipped,root});
      const sizes = new Map(), groups = new Map();
      for (const file of files) sizes.set(file.size,(sizes.get(file.size)||0)+1);
      const mount = (await managedStorage.snapshot()).mountRoot;
      const folders = new Map();
      for (const file of files) {
        if (sizes.get(file.size)<2) continue;
        const dir = path.dirname(file.path);
        if (!folders.has(dir)) folders.set(dir,[]);
        folders.get(dir).push(file);
      }
      const readable = process.platform==="win32" ? await readableOnWindows([...folders.values()].flat(),signal) : null;
      for (const [dir,candidates] of folders) {
        signal.throwIfAborted();
        const drive = path.parse(dir).root.slice(0,2).toUpperCase();
        if ((mount && (dir===mount || dir.startsWith(mount+path.sep))) ||
            (process.platform==="win32" && (!volumeLabels.has(drive) || dir.startsWith("\\\\")))) {
          ignored += candidates.length;
          continue;
        }
        const labels = [];
        for (const file of candidates) {
          const entry = await localEntry(dir,file.name).catch(()=>null);
          if (entry) labels.push(entry);
        }
        await annotateDirectory(dir,labels,volumeLabels);
        const entries = await managedStorage.annotate(dir,labels);
        const local = new Set(entries.filter(e=>!e.providerManaged && !e.cloud).map(e=>e.name));
        for (const file of candidates) {
          signal.throwIfAborted();
          if (!local.has(file.name) || (readable && !readable.has(file.path))) { ignored++; continue; }
          try {
            const stat = await fs.lstat(file.path);
            if (!stat.isFile() || localStamp(stat)!==file.stamp) { skipped++; continue; }
            const digest = crypto.createHash("sha256");
            const stream = createReadStream(file.path,{signal,flags:fsSync.constants.O_RDONLY | (fsSync.constants.O_NOFOLLOW || 0)});
            for await (const chunk of stream) digest.update(chunk);
            if (localStamp(await fs.lstat(file.path))!==file.stamp) { skipped++; continue; }
            const key = digest.digest("hex");
            if (!groups.has(key)) groups.set(key,[]);
            groups.get(key).push(file);
          } catch { skipped++; }
        }
      }
      signal.throwIfAborted();
      res.json({groups:[...groups.values()].filter(group=>group.length>1),ignored,skipped});
    } catch (error) {
      if (!signal.aborted) res.status(400).json({error:error.message});
    }
  });

  app.post("/api/local/transfer", async (req,res)=>{
    try {
      const {items,move=false,destinationDir,sync=false} = req.body;
      if (!Array.isArray(items) || !items.length || !path.isAbsolute(destinationDir) ||
          (sync && move) || typeof move !== "boolean") throw Error("転送内容を確認してください。");
      const root = localTarget(destinationDir);
      const reserved = new Set(), plan = [];
      for (const item of items) {
        if (!path.isAbsolute(item.from) || !item.name || item.name !== path.basename(item.name) ||
            item.name === "." || item.name === ".." || (process.platform === "win32" && /[:\\\/]/.test(item.name))) {
          throw Error("名前またはパスが無効です。");
        }
        const from = localTarget(item.from);
        const relative = sync ? item.relative : item.name;
        if (!relative || path.isAbsolute(relative) || path.basename(relative)!==item.name ||
            relative.split(path.sep).some(part=>!part || part==="." || part==="..")) throw Error("転送先を確認してください。");
        const to = path.resolve(root,relative);
        if (path.relative(root,to)!==relative || to === from || to.startsWith(from + path.sep)) throw Error("同じ場所やその配下に転送できません。");
        const key = to.normalize("NFC").toLowerCase();
        if (reserved.has(key)) throw collision(item.name);
        reserved.add(key);
        const stat = await fs.lstat(from);
        const stamp = localStamp(stat);
        if (sync && (!stat.isFile() || item.stamp!==stamp)) throw Error("比較後に転送元が変更されました。再度比較してください。");
        plan.push({from,to,stamp,relative:sync ? relative : ""});
      }
      const job = {id:crypto.randomUUID(),direction:"local",move,items:plan,destinationDir:root,
        label:(sync ? "差分コピー" : move ? "移動" : "コピー")+" ("+items.length+"件)",
        status:"queued",totalBytes:0,transferredBytes:0,doneCount:0,currentName:"",
        abort:new AbortController(),createdAt:new Date().toISOString()};
      transfers.set(job.id,job);
      transferQueue.push(job.id);
      emitJob(job,true);
      void pumpTransferQueue();
      res.json({jobId:job.id,job:publicJob(job)});
    } catch (error) { res.status(400).json({error:error.message}); }
  });

  app.post("/api/transfer/control",(req,res)=>{
    const {action,jobId} = req.body;
    const job = transfers.get(jobId);
    if (!job) return res.status(404).json({error:"転送が見つかりません。"});
    if (action==="retry" && publicJob(job).retryable) {
      job.abort = new AbortController();
      job.status = "queued";
      job.error = null;
      transferQueue.push(job.id);
      emitJob(job,true);
      void pumpTransferQueue();
    } else {
      const from = transferQueue.indexOf(jobId);
      const to = from + (action==="up" ? -1 : 1);
      if (!["up","down"].includes(action) || from<0 || to<0 || to>=transferQueue.length)
        return res.status(409).json({error:"待機順が変わりました。"});
      [transferQueue[from],transferQueue[to]] = [transferQueue[to],transferQueue[from]];
      notifyQueueOrder();
    }
    res.json({ok:true});
  });

  // Enqueue a transfer job. Body: { sessionId, direction: "upload"|"download",
  // items: [{ path, type, name }], destinationDir }
  app.post("/api/transfer", async (req, res) => {
    const session = requireSession(req, res);
    if (!session) return;
    const direction = req.body.direction;
    if (!["upload", "download"].includes(direction)) return res.status(400).json({ error: "転送方向を指定してください。" });
    const move = req.body.move === true;
    if (move && direction === "upload" && !trashLocal) return res.status(400).json({ error: "移動にはデスクトップアプリのゴミ箱機能が必要です。" });
    const items = Array.isArray(req.body.items) ? req.body.items.filter((item) => item && item.path) : [];
    if (!items.length) return res.status(400).json({ error: "転送する項目がありません。" });
    const destinationDir = String(req.body.destinationDir || "");
    if (!destinationDir) return res.status(400).json({ error: "転送先フォルダが指定されていません。" });

    const job = {
      id: crypto.randomUUID(),
      sessionId: req.body.sessionId,
      direction,
      move,
      items,
      destinationDir,
      label: req.body.label || (direction === "upload" ? "アップロード" : "ダウンロード"),
      status: "queued",
      totalBytes: 0,
      transferredBytes: 0,
      doneCount: 0,
      currentName: "",
      files: null,
      error: null,
      abort: new AbortController(),
      createdAt: new Date().toISOString()
    };
    transfers.set(job.id, job);
    transferQueue.push(job.id);
    emitJob(job, true);
    void pumpTransferQueue();
    res.json({ ok: true, jobId: job.id, job: publicJob(job) });
  });

  app.post("/api/transfer/cancel", (req, res) => {
    const job = transfers.get(req.body.jobId);
    if (!job) return res.status(404).json({ error: "転送ジョブが見つかりません。" });
    if (job.phase === "cleaning" || !["queued","running"].includes(job.status)) return res.json({ ok: false });
    if (job.status === "queued") {
      job.status = "canceled";
      const index = transferQueue.indexOf(job.id);
      if (index>=0) transferQueue.splice(index,1);
      notifyQueueOrder();
    }
    job.abort.abort();
    emitJob(job, true);
    res.json({ ok: true });
  });

  app.get("/api/transfer/jobs", (req, res) => {
    res.json({ jobs: [...transfers.values()].map(publicJob) });
  });

  // Server-Sent Events stream of live job progress.
  app.get("/api/transfer/stream", (req, res) => {
    res.writeHead(200, {
      "Content-Type": "text/event-stream",
      "Cache-Control": "no-cache, no-transform",
      Connection: "keep-alive"
    });
    res.write("retry: 3000\n\n");
    res.write(`data: ${JSON.stringify({ type: "snapshot", jobs: [...transfers.values()].map(publicJob) })}\n\n`);
    transferSseClients.add(res);
    const keepAlive = setInterval(() => {
      try { res.write(": ping\n\n"); } catch { /* closed */ }
    }, 25000);
    // Do not let the heartbeat keep the process alive on its own.
    keepAlive.unref?.();
    req.on("close", () => {
      clearInterval(keepAlive);
      transferSseClients.delete(res);
    });
  });

  app.get("/api/download", async (req, res) => {
    const session = requireSession(req, res);
    if (!session) return;
    const remotePath = req.query.path;
    try {
      const filename = encodeURIComponent(path.posix.basename(remotePath || "download"));
      res.setHeader("Content-Disposition", `attachment; filename*=UTF-8''${filename}`);
      res.setHeader("Content-Type", "application/octet-stream");
      await session.streamDownload(remotePath, res);
    } catch (error) {
      if (!res.headersSent) res.status(400).json({ error: error.message });
      else res.destroy(error);
    }
  });

  return {
    app,
    migrateCredentials: migratePlaintextCredentials,
    close: async () => {
      clearInterval(sessionSweeper);
      for (const job of transfers.values()) job.abort.abort();
      for (const client of transferSseClients) {
        try { client.end(); } catch { /* already closed */ }
      }
      transferSseClients.clear();
      for (const session of sessions.values()) {
        await session.close().catch(() => {});
      }
      sessions.clear();
    }
  };
}

export async function startFILNIOServer({
  host = "127.0.0.1",
  port = 0,
  staticDir,
  accessToken = "",
  tlsOptions = null,
  credentialCipher = null,
  installMediaAddon = null,
  searchRunner = null,
  selectArchiveTool = null,
  setupManagedNAS = null,
  enforceLoopbackHost = false,
  trashLocal = null,
  openLocal = null
} = {}) {
  const isLoopbackHost = ["127.0.0.1", "localhost", "::1"].includes(host);
  if (!isLoopbackHost && (!tlsOptions || accessToken.length < 16)) {
    throw new Error("LAN接続にはTLSと16文字以上のアクセストークンが必要です。");
  }
  const fileHub = createFILNIOServer({ searchRunner, staticDir, accessToken, credentialCipher, installMediaAddon, selectArchiveTool, setupManagedNAS, enforceLoopbackHost: enforceLoopbackHost || isLoopbackHost, trashLocal, openLocal });
  await fileHub.migrateCredentials().catch(() => {});
  const server = await new Promise((resolve, reject) => {
    const listener = tlsOptions
      ? https.createServer(tlsOptions, fileHub.app).listen(port, host, () => resolve(listener))
      : fileHub.app.listen(port, host, () => resolve(listener));
    listener.on("error", reject);
  });

  return {
    url: `${tlsOptions ? "https" : "http"}://${host.includes(":") ? `[${host}]` : host}:${server.address().port}`,
    close: async () => {
      await fileHub.close();
      // Drop lingering keep-alive/SSE sockets so the listener actually stops.
      server.closeAllConnections?.();
      await new Promise((resolve) => server.close(resolve));
    }
  };
}
