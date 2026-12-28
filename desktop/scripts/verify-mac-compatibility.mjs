// Inspect the shipped application, including framework and NAS executables.
// A matching deployment target is necessary, but does not prove runtime QA.
import { execFileSync } from "node:child_process";
import { closeSync, openSync, readFileSync, readSync, readdirSync, writeFileSync } from "node:fs";
import { join, resolve } from "node:path";
import { pathToFileURL } from "node:url";

const arches = ["arm64", "x86_64"];
const standardMinimum = "13.0"; // Electron 44 and the FILNIO standard build.
const machMagic = new Set(["feedface", "feedfacf", "cefaedfe", "cffaedfe",
  "cafebabe", "cafebabf", "bebafeca", "bfbafeca"]);

function version(value) {
  if (typeof value !== "string" || !/^\d+(?:\.\d+){0,2}$/.test(value))
    throw Error("Invalid macOS version " + value);
  const [major, minor = 0, patch = 0] = value.split(".").map(Number);
  return (major * 1000 + minor) * 1000 + patch;
}

export function deploymentTarget(output) {
  const modern = /^\s*platform\s+MACOS\s*$/m.test(output)
    && output.match(/^\s*minos\s+([\d.]+)\s*$/m);
  const legacy = output.match(/cmd LC_VERSION_MIN_MACOSX\s+cmdsize \d+\s+version ([\d.]+)/);
  if (!modern && !legacy) throw Error("Missing macOS deployment target");
  return (modern || legacy)[1];
}

export function checkTargets({minimum, declared, binaries, bundleTargets}) {
  if (version(minimum) !== version(standardMinimum) || version(declared) !== version(minimum))
    throw Error("Standard target, build.mac.minimumSystemVersion and Info.plist must agree at " + standardMinimum);
  for (const arch of arches) {
    for (const item of [...binaries, ...bundleTargets]) {
      if (version(item[arch]) > version(minimum))
        throw Error(item.path + " requires macOS " + item[arch] + " on " + arch);
      if (item.all !== undefined && version(item.all) > version(minimum))
        throw Error(item.path + " requires macOS " + item.all);
    }
  }
}

function* files(root, prefix = "") {
  for (const item of readdirSync(join(root, prefix), {withFileTypes:true})) {
    const name = join(prefix, item.name);
    if (item.isDirectory()) yield* files(root, name);
    else if (item.isFile()) yield name; // avoid framework symlink aliases
  }
}

function machO(file) {
  const fd = openSync(file, "r");
  const magic = Buffer.alloc(4);
  try {
    return readSync(fd, magic) === 4 && machMagic.has(magic.toString("hex"));
  } finally { closeSync(fd); }
}

function inspect(app) {
  const run = (tool, ...args) => execFileSync(tool, args, {encoding:"utf8"}).trim();
  const root = resolve(app, "Contents");
  const pkg = JSON.parse(readFileSync(new URL("../package.json", import.meta.url)));
  const lock = JSON.parse(readFileSync(new URL("../package-lock.json", import.meta.url)));
  const minimum = pkg.build.mac.minimumSystemVersion;
  const binaries = [], bundleTargets = [];
  const framework = "Frameworks/Electron Framework.framework/Versions/A/";
  let electron, declared, bundleVersion;
  for (const path of files(root)) {
    const file = join(root, path);
    if (path.endsWith("Info.plist")) {
      const plist = JSON.parse(run("/usr/bin/plutil", "-convert", "json", "-o", "-", file));
      if (path === "Info.plist") {
        declared = plist.LSMinimumSystemVersion;
        bundleVersion = plist.CFBundleShortVersionString;
      }
      if (path === framework + "Resources/Info.plist") electron = plist.CFBundleVersion;
      if (plist.LSMinimumSystemVersion || plist.LSMinimumSystemVersionByArchitecture) {
        const item = {path, all:plist.LSMinimumSystemVersion};
        for (const arch of arches) item[arch] = plist.LSMinimumSystemVersionByArchitecture?.[arch]
          ?? plist.LSMinimumSystemVersion ?? minimum;
        bundleTargets.push(item);
      }
    }
    if (!machO(file)) continue;
    const found = run("/usr/bin/lipo", "-archs", file).split(/\s+/);
    for (const arch of arches) {
      if (!found.includes(arch)) throw Error(path + " is missing the " + arch + " slice");
    }
    const item = {path};
    for (const arch of arches) {
      const output = run("/usr/bin/xcrun", "vtool", "-arch", arch, "-show-build", file);
      item[arch] = deploymentTarget(output);
    }
    binaries.push(item);
  }
  if (bundleVersion !== pkg.version) throw Error("Shipped app version differs from package.json");
  if (!electron || electron !== lock.packages["node_modules/electron"].version)
    throw Error("Shipped Electron version differs from package-lock.json");
  const helpers = ["", " (GPU)", " (Plugin)", " (Renderer)"].map(suffix => {
    const name = "FILNIO Helper" + suffix;
    return "Frameworks/" + name + ".app/Contents/MacOS/" + name;
  });
  for (const path of ["MacOS/FILNIO", framework + "Electron Framework", ...helpers,
    "Resources/nas/filnio-engine", "Resources/nas/filnio-mount", "Resources/nas/filnio-metadata"]) {
    if (!binaries.some(item => item.path === path)) throw Error("Missing Mach-O binary " + path);
  }
  const result = {version:pkg.version, electron, minimum, declared, arches, binaries, bundleTargets};
  checkTargets(result);
  return result;
}

if (process.argv[1] && pathToFileURL(process.argv[1]).href === import.meta.url) {
  const [app, report] = process.argv.slice(2);
  if (!app || !report) throw Error("Expected a mounted app path and an output JSON path");
  const result = inspect(app);
  writeFileSync(report, JSON.stringify(result, null, 2) + "\n");
  console.log("Verified macOS " + result.minimum + " target on " + result.binaries.length +
    " Universal binaries, Electron " + result.electron);
}
