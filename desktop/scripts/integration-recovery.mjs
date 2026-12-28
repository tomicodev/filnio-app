// Run through qa-protocols.py. No network settings or user accounts are touched.
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { setTimeout as delay } from 'node:timers/promises';
import { startFILNIOServer } from '../app-server.js';

const configPath = process.env.FILNIO_QA_CONFIG;
const cfg = JSON.parse(await fs.readFile(configPath, 'utf8'));
assert.equal(cfg.host, '127.0.0.1');
assert.equal(path.dirname(configPath), os.homedir());
assert.equal(cfg.root, path.join(os.homedir(), 'servers'));
assert.match(path.basename(os.homedir()), /^filnio-protocol-/);
const approvedKey = {
  endpoint: JSON.stringify([cfg.host, Number(cfg.sftp)]),
  fingerprint: (await fs.readFile(configPath + '.sftp-fingerprint', 'utf8')).trim()
};
const target = await fs.mkdtemp(path.join(os.homedir(), 'Downloads', 'recovery-'));
const file = 'fixture-recovery.bin';
const remote = path.join(cfg.root, 'sftp', file);
const payload = crypto.randomBytes(4 * 1024 * 1024);
const control = crypto.randomBytes(4096);
const digest = bytes => crypto.createHash('sha256').update(bytes).digest('hex');
const flag = action => path.join(cfg.root, 'recovery-' + action);
const sessions = new Set();
const server = await startFILNIOServer({host: cfg.host, port: 0});

async function api(route, body) {
  const options = body ? { method: 'POST', headers: {'content-type':'application/json'}, body: JSON.stringify(body) } : {};
  const res = await fetch(server.url + route, {...options, signal: AbortSignal.timeout(10000)});
  assert.ok(res.ok, route.split('?')[0] + ' returned ' + res.status);
  return res.json();
}

async function connect(protocol) {
  const {sessionId} = await api('/api/connect', {
    protocol, approvedKey, host: cfg.host, port: cfg[protocol],
    username: cfg.username, password: cfg.password
  });
  assert.ok(sessionId && !sessions.has(sessionId));
  sessions.add(sessionId);
  return sessionId;
}

const connected = async sessionId => (await api('/api/session/status', {sessionId})).connected;
const job = async id => (await api('/api/transfer/jobs')).jobs.find(j => j.id === id);
const queue = async (sessionId, move) => (await api('/api/transfer', {
  sessionId, direction: 'download', move, destinationDir: target,
  items: [{path: '/' + file, type: 'file', name: file}]
})).jobId;

async function until(description, probe) {
  const deadline = Date.now() + 15000;
  do {
    const result = await probe();
    if (result) return result;
    await delay(25);
  } while (Date.now() < deadline);
  throw Error('Timed out waiting for ' + description);
}

async function finished(id) {
  return until('terminal job state', async () => {
    const current = await job(id);
    return ['completed', 'canceled', 'error'].includes(current.status) && current;
  });
}

async function verifyPeer(id) {
  assert.equal(await connected(id), true);
  const entries = (await api('/api/remote/list?sessionId=' + id + '&path=/')).entries;
  assert.ok(entries.some(e => e.name === 'control.bin'));
  const res = await fetch(server.url + '/api/remote/raw?sessionId=' + id + '&path=/control.bin',
    {signal: AbortSignal.timeout(10000)});
  assert.ok(res.ok);
  assert.equal(digest(Buffer.from(await res.arrayBuffer())), digest(control));
}

const report = {name: 'SFTP disconnect during move, concurrent FTPS, reconnect and retry', status: 'FAIL'};
const start = Date.now();
try {
  await fs.writeFile(remote, payload, {flag: 'wx'});
  await fs.writeFile(path.join(cfg.root, 'ftps', 'control.bin'), control, {flag: 'wx'});
  const [sftp, ftps] = await Promise.all([connect('sftp'), connect('ftps')]);
  assert.equal(await connected(sftp), true);
  assert.equal(await connected(ftps), true);
  await fs.writeFile(flag('arm'), '', {flag: 'wx'});
  const id = await queue(sftp, true);
  await until('server to pause mid-read', async () => {
    assert.ok(['queued', 'running'].includes((await job(id)).status), 'transfer stopped before disconnect');
    return fs.stat(flag('paused')).catch(() => false);
  });
  report.partialBytes = await until('partial local download', async () => {
    const part = (await fs.readdir(target)).find(name => name.endsWith('.part'));
    return part && (await fs.stat(path.join(target, part))).size;
  });
  assert.ok(report.partialBytes > 0 && report.partialBytes < payload.length);
  await verifyPeer(ftps);
  assert.equal((await job(id)).status, 'running');
  await fs.writeFile(flag('drop'), '', {flag: 'wx'});
  await until('server-side SSH abort', () => fs.stat(flag('aborted')).catch(() => false));
  await verifyPeer(ftps);
  const failed = await finished(id);
  assert.equal(failed.status, 'error');
  assert.equal(failed.doneCount, 0);
  await until('disconnected SFTP session', async () => !await connected(sftp));
  assert.deepEqual(await fs.readdir(target), [], 'incomplete file left behind');
  assert.equal(digest(await fs.readFile(remote)), digest(payload));
  report.sourceIntact = true;
  const replacement = await connect('sftp');
  const retry = await finished(await queue(replacement, false));
  assert.equal(retry.status, 'completed');
  assert.equal(retry.transferredBytes, payload.length);
  assert.deepEqual(await fs.readdir(target), [file]);
  assert.equal(digest(await fs.readFile(path.join(target, file))), digest(payload));
  assert.equal(digest(await fs.readFile(remote)), digest(payload));
  await verifyPeer(ftps);
  report.peerReads = 3;
  report.retryBytesVerified = payload.length;
  report.status = 'PASS';
} catch (error) {
  report.error = error.message;
  process.exitCode = 1;
} finally {
  report.ms = Date.now() - start;
  console.log(JSON.stringify(report));
  await fs.writeFile(process.env.FILNIO_QA_REPORT, JSON.stringify([report], null, 2));
  for (const sessionId of sessions) await api('/api/disconnect', {sessionId}).catch(() => {});
  await server.close();
}
