#!/bin/sh
# Build from source for this Mac. No downloads of FILNIO binaries or DMGs.
set -eu
PATH=/usr/bin:/bin:/usr/sbin:/sbin
export PATH
fail() { printf '%s\n' "$1" >&2; exit 1; }
[ "$#" = 0 ] || fail 'Usage: sh desktop/scripts/build-local-mac.sh'
[ "$(uname -s)" = Darwin ] || fail 'This script requires macOS.'
cd "$(dirname "$0")/.."
src=$(pwd -P)
major=$(sw_vers -productVersion | cut -d. -f1)
case "$major" in
  11|12) exec /bin/sh "$src/scripts/build-local-mac-compat.sh" ;;
  ''|*[!0-9]*) fail 'Unknown macOS version.' ;;
esac
[ "$major" -ge 13 ] || fail 'macOS 11 or later is required.'
for tool in clang lipo git python3; do
  xcrun --find "$tool" >/dev/null 2>&1 || fail 'Install the Apple Command Line Tools or Xcode first.'
done
case "$(uname -m)" in
  arm64)
    cpu=arm64; go_cpu=arm64
    node_sha=3c50870c74752340f1413be9b5005f1b1d71dbbe8e1a890a9425568614a75b5b
    go_sha=8b4ad658d0e26c675a8ea1577dd19720e0abaa71d1b74745fb780e271889674d ;;
  x86_64)
    cpu=x64; go_cpu=amd64
    node_sha=c31d8e8e0312aa534472f9bbc08745cc00df11ec32038a29a52c34a486478741
    go_sha=2fe7122cfcb50fd1e41e804402900c9ff142bd00aa9e4ffaa0de4f0340b0b5e6 ;;
  *) fail 'An Apple Silicon or Intel x86_64 Mac is required.' ;;
esac

release="$src/release"
[ ! -L "$release" ] || fail 'Refusing a symlink at desktop/release.'
mkdir -p "$release"
umask 077
work=$(mktemp -d /private/tmp/filnio-local.XXXXXXXX)
cleanup() {
  case "$work" in
    /private/tmp/filnio-local.????????) [ -L "$work" ] || find "$work" -xdev -depth -delete ;;
  esac
}
trap cleanup EXIT
trap 'exit 1' INT HUP TERM
# All build products are inside a private workspace, with normal executable modes.
umask 022
mkdir "$work/home" "$work/tmp" "$work/node" "$work/desktop" "$work/storage-engine"
cp package.json package-lock.json main.js server.js app-server.js search-worker.js archives.js file-input.cjs \
  media-addon.js managed-storage.js managed-storage.ps1 file-metadata.ps1 macos-storage.js "$work/desktop/"
cp -R build public "$work/desktop/"
mkdir "$work/desktop/scripts" "$work/storage-engine/macos"
cp scripts/file-metadata.m scripts/check-mac-storage.sh "$work/desktop/scripts/"
cp ../storage-engine/COPYING.rclone ../storage-engine/main_darwin.go \
  ../storage-engine/rclone-v1.76.0-filnio.patch "$work/storage-engine/"
cp ../storage-engine/macos/build.py ../storage-engine/macos/mount.m "$work/storage-engine/macos/"

fetch() {
  printf 'Downloading and verifying %s\n' "$1"
  curl -q -fsSL --proto '=https' --proto-redir '=https' --tlsv1.2 \
    --retry 2 --connect-timeout 20 --max-time 300 -o "$work/$1" "$2"
  [ "$(shasum -a 256 "$work/$1" | awk '{print $1}')" = "$3" ] || fail "Checksum mismatch for $1"
}
# Digests from nodejs.org/dist/v22.24.0/SHASUMS256.txt and go.dev/dl/.
fetch node.tar.gz "https://nodejs.org/dist/v22.24.0/node-v22.24.0-darwin-$cpu.tar.gz" "$node_sha"
fetch go.tar.gz "https://go.dev/dl/go1.26.12.darwin-$go_cpu.tar.gz" "$go_sha"
tar -xzf "$work/node.tar.gz" --strip-components=1 -C "$work/node"
tar -xzf "$work/go.tar.gz" -C "$work"

isolated() {
  env -i PATH="$work/node/bin:$work/go/bin:$PATH" HOME="$work/home" \
    USERPROFILE="$work/home" TMPDIR="$work/tmp" LC_ALL=en_US.UTF-8 \
    GOTOOLCHAIN=local GOFLAGS=-modcacherw GOPATH="$work/gopath" GOCACHE="$work/gocache" \
    GIT_TERMINAL_PROMPT=0 CLANG_MODULE_CACHE_PATH="$work/modules" \
    npm_config_cache="$work/home/.npm" npm_config_userconfig=/dev/null \
    npm_config_update_notifier=false CSC_IDENTITY_AUTO_DISCOVERY=false \
    ELECTRON_CACHE="$work/home/Library/Caches/electron" \
    ELECTRON_BUILDER_CACHE="$work/home/Library/Caches/electron-builder" "$@"
}
cd "$work/desktop"
printf 'Building the storage engine and mount helper from source\n'
isolated python3 ../storage-engine/macos/build.py
isolated sh scripts/check-mac-storage.sh
printf 'Building FILNIO for %s\n' "$cpu"
isolated npm ci --omit=optional --no-fund --no-audit
isolated ./node_modules/.bin/electron-builder --mac dir "--$cpu" --publish never \
  -c.mac.identity=- -c.mac.notarize=false
case "$cpu" in
  arm64) app=release/mac-arm64/FILNIO.app ;;
  x64) app=release/mac/FILNIO.app ;;
esac
test -x "$app/Contents/MacOS/FILNIO"
codesign --verify --deep --strict "$app"
lipo "$app/Contents/MacOS/FILNIO" -verify_arch "$(uname -m)"
# electron-builder signs the nested Mach-O files again at packaging time.
for tool in filnio-engine filnio-mount filnio-metadata; do
  exe="$app/Contents/Resources/nas/$tool"
  test -x "$exe" && test ! -L "$exe" || fail "Missing executable $tool"
  lipo "$exe" -verify_arch "$(uname -m)"
  codesign --verify --strict "$exe"
done
for file in COPYING.rclone ThirdPartyNotices.txt; do
  cmp "nas-build/$file" "$app/Contents/Resources/nas/$file"
done
dest=$(mktemp -d "$release/FILNIO-local.XXXXXXXX")
mv "$app" "$dest/"
printf 'Local build only (ad hoc signature, no Apple notarization).\n%s\n' "$dest/FILNIO.app"
