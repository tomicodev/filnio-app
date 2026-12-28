import { startFILNIOServer } from "./app-server.js";
import fs from "node:fs";

const port = Number(process.env.PORT || 4173);
const requestedHost = process.env.FILEHUB_HOST || "127.0.0.1";
const allowLan = process.env.FILEHUB_ALLOW_LAN === "1";
const accessToken = process.env.FILEHUB_ACCESS_TOKEN || "";
const isLoopbackHost = ["127.0.0.1", "localhost", "::1"].includes(requestedHost);

if (!isLoopbackHost && !allowLan) {
  throw new Error("LAN公開は無効です。必要な場合だけ FILEHUB_ALLOW_LAN=1 を指定してください。");
}

if (!isLoopbackHost && accessToken.length < 16) {
  throw new Error("LAN公開には16文字以上の FILEHUB_ACCESS_TOKEN が必要です。");
}
if (!isLoopbackHost && (!process.env.FILEHUB_TLS_KEY || !process.env.FILEHUB_TLS_CERT)) {
  throw new Error("LAN公開には FILEHUB_TLS_KEY と FILEHUB_TLS_CERT が必要です。");
}

const tlsOptions = isLoopbackHost ? null : {
  key: fs.readFileSync(process.env.FILEHUB_TLS_KEY || ""),
  cert: fs.readFileSync(process.env.FILEHUB_TLS_CERT || "")
};
const server = await startFILNIOServer({ host: requestedHost, port, accessToken, tlsOptions });

console.log(`FILNIO running at ${server.url}`);
if (accessToken) {
  console.log("Access token protection is enabled. Open with ?token=... on the first request.");
}

for (const signal of ["SIGINT", "SIGTERM"]) {
  process.on(signal, async () => {
    await server.close();
    process.exit(0);
  });
}
