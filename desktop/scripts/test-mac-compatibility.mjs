import assert from "node:assert/strict";
import {spawnSync} from "node:child_process";
import {chmodSync, mkdirSync, mkdtempSync, rmSync, writeFileSync} from "node:fs";
import {tmpdir} from "node:os";
import {join} from "node:path";
import {test} from "node:test";
import {fileURLToPath} from "node:url";
import {checkTargets, deploymentTarget} from "./verify-mac-compatibility.mjs";

function fixture() {
  return {
    minimum: "13.0", declared: "13.0.0",
    binaries: [{path:"Launcher", arm64:"13.0", x86_64:"13.0"},
      {path:"Framework", arm64:"12.0", x86_64:"12.6"}],
    bundleTargets: [{path:"Helper.app", arm64:"13.0", x86_64:"13.0"}]
  };
}

test("check all compatibility executables even when the owner can run them", {skip:process.platform !== "darwin"}, t => {
  const root = mkdtempSync(join(tmpdir(), "filnio-modes-"));
  t.after(() => rmSync(root, {recursive:true, force:true}));
  const app = join(root, "FILNIO Compat.app");
  const bin = join(app, "Contents", "MacOS");
  mkdirSync(bin, {recursive:true});
  const script = fileURLToPath(new URL("./check-mac-compat-modes.sh", import.meta.url));
  const check = () => spawnSync("/bin/sh", [script, app], {encoding:"utf8"});
  const files = [join(bin, "FILNIO"), join(bin, "node"), join(bin, "filnio-metadata")];
  for (const file of files) {
    writeFileSync(file, "fixture");
    chmodSync(file, 0o755);
  }
  assert.equal(check().status, 0);
  for (const file of files) {
    chmodSync(file, 0o700);
    const result = check();
    assert.equal(result.status, 1);
    assert.ok(result.stderr.includes(file + ", got 700"));
    chmodSync(file, 0o755);
  }
  assert.equal(check().status, 0);
});

test("read vtool macOS deployment targets without using the SDK version", () => {
  assert.equal(deploymentTarget("  cmd LC_BUILD_VERSION\n platform MACOS\n minos 13.0\n sdk 26.5"),"13.0");
  assert.equal(deploymentTarget("  cmd LC_VERSION_MIN_MACOSX\n cmdsize 16\n version 10.15\n sdk 13.0"),"10.15");
  assert.throws(() => deploymentTarget("platform IOS\n minos 12.0"), /Missing macOS/);
  assert.throws(() => deploymentTarget("platform MACOS\n sdk 13.0"), /Missing macOS/);
});

test("an older helper is acceptable when all supported slices meet the target", () => {
  checkTargets(fixture());
});

test("refuse lower declarations and unannounced increases of the OS floor", () => {
  for (const declared of ["11.7.11", "12.7", "13.1", "14.0"]) {
    assert.throws(() => checkTargets({...fixture(), declared}), /must agree/);
    assert.throws(() => checkTargets({...fixture(), declared, minimum:declared}), /must agree/);
  }
});

test("refuse a missing architecture or a higher minimum on one architecture", () => {
  const nested = fixture();
  nested.bundleTargets[0].all = "14.0";
  assert.throws(() => checkTargets(nested), /requires macOS 14.0/);
  for (const arch of ["arm64", "x86_64"]) {
    for (const key of ["binaries","bundleTargets"]) {
      const sample = fixture();
      const item = sample[key].at(-1);
      item[arch] = "13.0.1";
      assert.throws(() => checkTargets(sample), new RegExp("requires macOS 13.0.1 on " + arch));
      delete item[arch];
      assert.throws(() => checkTargets(sample), /Invalid macOS/);
    }
  }
});
