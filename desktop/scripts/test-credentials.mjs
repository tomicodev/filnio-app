// Isolated test for credential-at-rest encryption + API auth (token, Host).
// Runs with USERPROFILE/HOME pointed at a throwaway directory so it never
// touches the real ~/.filnio. Invoked by smoke-desktop.mjs in a child process.
import fs from "node:fs/promises";
import http from "node:http";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { startFILNIOServer } from "../app-server.js";

// Raw request so we can set a forbidden header (Host) that fetch/undici blocks.
function rawRequest(baseUrl, urlPath, hostHeader) {
  const { hostname, port } = new URL(baseUrl);
  return new Promise((resolve, reject) => {
    const req = http.request(
      { hostname, port, path: urlPath, method: "GET", headers: { host: hostHeader } },
      (res) => {
        res.resume();
        resolve(res.statusCode);
      }
    );
    req.on("error", reject);
    req.end();
  });
}

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const publicDir = path.join(root, "public");
const home = os.homedir();
const filehubDir = path.join(home, ".filnio");
const serversFile = path.join(filehubDir, "servers.json");
const TOKEN = "creds-test-token-abcdef";

function assert(condition, message) {
  if (!condition) throw new Error(message);
}

// このスクリプトは ~/.filnio を作って消す。隔離HOMEを渡さずに直接実行すると
// 本物の ~/.filnio（LifeOSトークン等）を消してしまうので、必ず入口で止める。
// 起動は npm run smoke 経由（smoke-desktop.mjs が使い捨てHOMEを渡して子プロセスで呼ぶ）。
if (process.env.FILEHUB_TEST_HOME_OK !== "1") {
  console.error("refusing to run: this test deletes ~/.filnio.");
  console.error(`homedir would be: ${home}`);
  console.error('run it through "npm run smoke" (it points HOME/USERPROFILE at a throwaway dir),');
  console.error("or set FILEHUB_TEST_HOME_OK=1 only when HOME is already disposable.");
  process.exit(2);
}

// A reversible stand-in for Electron safeStorage (not real crypto — test only).
const fakeCipher = {
  encrypt: (value) => Buffer.from(value, "utf8").toString("base64"),
  decrypt: (base64) => Buffer.from(base64, "base64").toString("utf8")
};

async function withServer(fn) {
  const server = await startFILNIOServer({
    host: "127.0.0.1",
    port: 0,
    staticDir: publicDir,
    accessToken: TOKEN,
    credentialCipher: fakeCipher,
    enforceLoopbackHost: true
  });
  try {
    await fn(server.url);
  } finally {
    await server.close();
  }
}

async function main() {
  await fs.rm(filehubDir, { recursive: true, force: true }).catch(() => {});
  await fs.mkdir(filehubDir, { recursive: true });

  const SECRET = "sup3r-secret-pw-9Z";

  // 1) Save a server with a password; it must be encrypted at rest.
  await withServer(async (baseUrl) => {
    // Auth token required.
    const noToken = await fetch(`${baseUrl}/api/servers`);
    assert(noToken.status === 401, "API without token must be 401");

    // Host header enforcement (DNS-rebinding guard).
    const badHost = await rawRequest(baseUrl, `/api/servers?token=${TOKEN}`, "evil.example.com");
    assert(badHost === 403, `non-loopback Host must be rejected with 403 (got ${badHost})`);
    const goodHost = await rawRequest(baseUrl, `/api/servers?token=${TOKEN}`, "127.0.0.1");
    assert(goodHost === 200, `loopback Host must be accepted (got ${goodHost})`);

    const save = await fetch(`${baseUrl}/api/servers?token=${TOKEN}`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ protocol: "sftp", name: "Test", host: "10.0.0.9", username: "me", password: SECRET, initialPath: "/" })
    });
    assert(save.ok, "saving a server with a token must succeed");
    const saved = await save.json();
    assert(saved.server.password === "", "save response must not echo the password");

    const list = await (await fetch(`${baseUrl}/api/servers?token=${TOKEN}`)).json();
    const entry = list.servers.find((server) => server.name === "Test");
    assert(entry, "saved server must appear in the list");
    assert(entry.hasPassword === true, "saved server must report hasPassword");
    assert(!("password" in entry), "server list must not expose the password field");
  });

  // 2) On disk: no plaintext secret, credential is wrapped as enc:v1:
  const raw = await fs.readFile(serversFile, "utf8");
  assert(!raw.includes(SECRET), "plaintext password must NOT be present on disk");
  assert(raw.includes("enc:v1:"), "stored password must be wrapped as enc:v1:");

  // 3) Migration: a legacy plaintext file must be re-encrypted on startup.
  await fs.writeFile(serversFile, `${JSON.stringify({ servers: [
    { id: "legacy", protocol: "sftp", name: "Legacy", host: "10.0.0.1", username: "u", password: "PLAINTEXT-LEGACY-PW", privateKey: "", passphrase: "", initialPath: "/" }
  ] }, null, 2)}\n`, "utf8");
  await withServer(async () => { /* startup runs migrateCredentials */ });
  const migrated = await fs.readFile(serversFile, "utf8");
  assert(!migrated.includes("PLAINTEXT-LEGACY-PW"), "legacy plaintext password must be migrated away");
  assert(migrated.includes("enc:v1:"), "migrated password must be encrypted");

  // 4) Corrupt config must not crash the servers API (JSON.parse resilience).
  await fs.writeFile(serversFile, "{ this is not valid json ", "utf8");
  await withServer(async (baseUrl) => {
    const list = await fetch(`${baseUrl}/api/servers?token=${TOKEN}`);
    assert(list.ok, "servers API must survive a corrupt servers.json");
    const payload = await list.json();
    assert(Array.isArray(payload.servers), "servers API must still return an array");
  });

  // 5) 課題A の回帰: LifeOS配布サーバーに資格情報を保存したら、次回は自動マージで
  //    hasPassword=true になること。serverMergeKey は protocol|name|username|initialPath の
  //    4つで一致判定するので、保存側がこのどれかをずらすと永遠に「パスワードが必要」に戻る。
  await fs.rm(filehubDir, { recursive: true, force: true }).catch(() => {});
  await fs.mkdir(filehubDir, { recursive: true });
  const DISTRIBUTED = {
    id: "nas-library",
    protocol: "sftp",
    displayName: "PC NAS Library",
    loginUser: "filehub",
    defaultPath: "/volume1/library",
    routes: [{ host: "192.0.2.10", port: 22, label: "LAN" }]
  };
  const lifeOs = http.createServer((req, res) => {
    if (!req.url.startsWith("/api/filehub/client-config")) {
      res.writeHead(404).end();
      return;
    }
    res.writeHead(200, { "Content-Type": "application/json" });
    // 配布契約は { data: {...} } で包まれている（app-server.js の fetchLifeOsClientConfig）
    res.end(JSON.stringify({
      data: {
        contractVersion: 1,
        policy: { secretsIncluded: false },
        sources: [DISTRIBUTED]
      }
    }));
  });
  await new Promise((resolve) => lifeOs.listen(0, "127.0.0.1", resolve));
  process.env.LIFEOS_BASE_URL = `http://127.0.0.1:${lifeOs.address().port}`;
  try {
    await withServer(async (baseUrl) => {
      const before = await (await fetch(`${baseUrl}/api/servers?token=${TOKEN}`)).json();
      const distributed = before.servers.find((server) => server.id === "lifeos:nas-library");
      assert(distributed, "LifeOS distributed server must appear in the registry");
      assert(distributed.hasPassword === false, "distributed server must start without a password");
      assert(distributed.initialPath === DISTRIBUTED.defaultPath, "distributed initialPath must come from LifeOS");

      // フロントの資格情報プロンプトが送る形（配布値をそのまま引き継ぐ）
      const save = await fetch(`${baseUrl}/api/servers?token=${TOKEN}`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          id: distributed.id,
          protocol: distributed.protocol,
          name: distributed.name,
          host: distributed.host,
          port: distributed.port,
          username: distributed.username,
          initialPath: distributed.initialPath,
          password: "merge-key-test-pw"
        })
      });
      assert(save.ok, "saving credentials for a distributed server must succeed");

      const after = await (await fetch(`${baseUrl}/api/servers?token=${TOKEN}`)).json();
      const merged = after.servers.find((server) => server.id === "lifeos:nas-library");
      assert(merged, "distributed server must still be listed after saving credentials");
      assert(merged.hasPassword === true, "saved credentials must merge back onto the distributed server");
      assert(merged.source === "lifeos", "the merged entry must remain the LifeOS one");
      const duplicates = after.servers.filter((server) => server.name === DISTRIBUTED.displayName);
      assert(duplicates.length === 1, `saving must not create a duplicate row (got ${duplicates.length})`);
    });

    // LifeOSが落ちていても、保存済みの資格情報で接続先が残ること（オフライン動作）
    await new Promise((resolve) => lifeOs.close(resolve));
    delete process.env.LIFEOS_BASE_URL;
    await withServer(async (baseUrl) => {
      const offline = await (await fetch(`${baseUrl}/api/servers?token=${TOKEN}`)).json();
      const local = offline.servers.find((server) => server.name === DISTRIBUTED.displayName);
      assert(local, "the saved server must remain usable while LifeOS is down");
      assert(local.hasPassword === true, "the offline copy must keep its credentials");
    });
  } finally {
    lifeOs.close();
    delete process.env.LIFEOS_BASE_URL;
  }

  await fs.rm(filehubDir, { recursive: true, force: true }).catch(() => {});
  console.log("credential/auth test passed");
}

main().catch((error) => {
  console.error(error.stack || error.message);
  process.exit(1);
});
