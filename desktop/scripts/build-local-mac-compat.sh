#!/bin/sh
# From the repository root: sh desktop/scripts/build-local-mac-compat.sh
# Build an app for this Mac. No DMG, publication, global installs or launch.
set -eu
PATH=/usr/bin:/bin:/usr/sbin:/sbin
export PATH
die() { printf '%s\n' "$1" >&2; exit 1; }

[ "$#" -eq 0 ] || die 'Usage: sh desktop/scripts/build-local-mac-compat.sh'
[ "$(uname -s)" = Darwin ] || die 'macOS 11 or later is required.'
major=$(sw_vers -productVersion | cut -d. -f1)
case "$major" in ''|*[!0-9]*) die 'Cannot determine macOS version.';; esac
[ "$major" -ge 11 ] || die 'macOS 10 and earlier cannot run the bundled Node.js.'
case "$(uname -m)" in
  arm64) native=arm64;;
  x86_64) native=x64;;
  *) die 'An Apple Silicon or Intel x86_64 Mac is required.';;
esac
xcode-select -p >/dev/null 2>&1 || die 'Install Apple Command Line Tools or Xcode first.'
for tool in clang lipo vtool; do
  xcrun --find "$tool" >/dev/null 2>&1 || die "Apple tool unavailable: $tool"
done

cd "$(dirname "$0")/.."
src=$(pwd -P)
release="$src/release"
[ ! -L "$release" ] || die 'Refusing a symlink at desktop/release.'
mkdir -p "$release"
umask 077
work=$(mktemp -d "$release/.compat-build.XXXXXXXX")
cleanup() {
  case "$work" in
    "$release"/.compat-build.????????) [ -L "$work" ] || find "$work" -xdev -depth -delete;;
  esac
}
trap cleanup EXIT
trap 'exit 1' INT HUP TERM
mkdir "$work/home" "$work/tmp" "$work/runtime" "$work/desktop"
runtime="$work/runtime"
version=22.24.0
fetch_node() {
  arch=$1
  expected=$2
  name="node-v$version-darwin-$arch"
  archive="$work/$name.tar.gz"
  printf 'Downloading and checking %s\n' "$name"
  curl -q --fail --silent --show-error --proto '=https' --tlsv1.2 \
    --connect-timeout 20 --max-time 300 --retry 2 --output "$archive" \
    "https://nodejs.org/dist/v$version/$name.tar.gz"
  [ "$(shasum -a 256 "$archive" | awk '{print $1}')" = "$expected" ] ||
    die "Node.js archive checksum mismatch: $arch"
  mkdir "$runtime/$arch"
  set -- "$name/bin/node" "$name/LICENSE"
  if [ "$arch" = "$native" ]; then set -- "$@" "$name/lib/node_modules/npm"; fi
  tar -xzf "$archive" --strip-components=1 -C "$runtime/$arch" "$@"
}
# https://nodejs.org/dist/v22.24.0/SHASUMS256.txt
fetch_node arm64 3c50870c74752340f1413be9b5005f1b1d71dbbe8e1a890a9425568614a75b5b
fetch_node x64 c31d8e8e0312aa534472f9bbc08745cc00df11ec32038a29a52c34a486478741

# Only the host CPU's runtime runs. Both slices are included in the app.
isolated() {
  env -i HOME="$work/home" USERPROFILE="$work/home" TMPDIR="$work/tmp" \
    PATH="$runtime/$native/bin:$PATH" LC_ALL=en_US.UTF-8 \
    CLANG_MODULE_CACHE_PATH="$work/modules" npm_config_userconfig=/dev/null \
    npm_config_cache="$work/home/.npm" npm_config_update_notifier=false "$@"
}
# Copy only build inputs. In particular, keep an existing node_modules,
# release, npm configuration and any local connection data out of the build.
mkdir "$work/desktop/scripts" "$work/desktop/build"
cp package.json package-lock.json app-server.js search-worker.js archives.js media-addon.js \
  managed-storage.js macos-storage.js "$work/desktop/"
cp -R public "$work/desktop/"
cp -R build/icon.icns build/licenses "$work/desktop/build/"
cp scripts/build-mac-compat.sh scripts/check-mac-compat-modes.sh \
  scripts/compat-readme.txt scripts/launch-mac-compat.c scripts/file-metadata.m \
  scripts/start-mac-compat.mjs scripts/test-mac-compat.mjs "$work/desktop/scripts/"
(
  cd "$work/desktop"
  isolated node -e '
    const lock = require("./package-lock.json");
    for (const [name, pkg] of Object.entries(lock.packages)) {
      if (!name || pkg.dev || pkg.optional) continue;
      if (!pkg.resolved?.startsWith("https://registry.npmjs.org/") ||
          !pkg.integrity?.startsWith("sha512-")) throw Error("Unexpected dependency: " + name);
    }
  '
  isolated node "$runtime/$native/lib/node_modules/npm/bin/npm-cli.js" ci \
    --omit=dev --omit=optional --ignore-scripts --no-audit --no-fund \
    --registry=https://registry.npmjs.org/
  isolated /bin/sh scripts/build-mac-compat.sh "$runtime" "$work/build" --local-app
)
dest=$(mktemp -d "$release/FILNIO-Compat-local.XXXXXXXX")
mv "$work/build/image/FILNIO Compat.app" "$dest/"
cp "$work/build/image/はじめに.txt" "$dest/"
isolated /bin/sh scripts/check-mac-compat-modes.sh "$dest/FILNIO Compat.app"
isolated codesign --verify --deep --strict "$dest/FILNIO Compat.app"
printf 'Local build only (ad hoc signature, no notarization).\n%s\n' "$dest/FILNIO Compat.app"
