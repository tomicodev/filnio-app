#!/bin/sh
# Local checks shared by the private (ad hoc) and Developer ID builds.
set -eu
cd "$(dirname "$0")/.."
version=$(node -p "require('./package.json').version")
bundle=$(node -p "require('./package.json').build.appId")
image="release/FILNIO-$version-universal.dmg"
staged="release/mac-universal/FILNIO.app"

codesign --verify --deep --strict "$staged"
hdiutil verify "$image"
mount=$(mktemp -d "${TMPDIR:-/tmp}/filnio-dmg.XXXXXXXX")
attached=false
cleanup() {
  if [ "$attached" = true ]; then
    hdiutil detach "$mount" >/dev/null || return 1
  fi
  # hdiutil may already have removed our mount point.
  if [ -d "$mount" ]; then rmdir "$mount"; fi
}
trap cleanup EXIT
trap 'exit 1' HUP INT TERM
hdiutil attach -readonly -nobrowse -noautoopen -mountpoint "$mount" "$image" >/dev/null
attached=true
app="$mount/FILNIO.app"
test -d "$app" && test ! -L "$app" || { echo "Missing FILNIO app bundle on DMG" >&2; exit 1; }
codesign --verify --deep --strict "$app"
plist="$app/Contents/Info.plist"
if [ "$(plutil -extract CFBundleShortVersionString raw "$plist")" != "$version" ] ||
   [ "$(plutil -extract CFBundleIdentifier raw "$plist")" != "$bundle" ]; then
  echo "The mounted app version or bundle ID differs from package.json" >&2
  exit 1
fi
# A valid checksum alone also accepts an unrelated or stale disk image.
for item in Info.plist MacOS/FILNIO Resources/app.asar \
  Resources/nas/filnio-engine Resources/nas/filnio-mount Resources/nas/filnio-metadata \
  Resources/nas/COPYING.rclone Resources/nas/ThirdPartyNotices.txt; do
  test -s "$app/Contents/$item"
  cmp "$staged/Contents/$item" "$app/Contents/$item"
done
for item in MacOS/FILNIO Resources/nas/filnio-engine Resources/nas/filnio-mount Resources/nas/filnio-metadata; do
  exe="$app/Contents/$item"
  test -x "$exe"
  lipo "$exe" -verify_arch arm64 x86_64
  codesign --verify --strict "$exe"
done
node scripts/verify-mac-compatibility.mjs "$app" "$image.compatibility.json"
echo "Verified mounted FILNIO $version universal app, resources and NAS helpers"
