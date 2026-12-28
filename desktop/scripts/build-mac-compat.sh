#!/bin/sh
# Browser-based compatibility edition. Inputs: sibling runtime/{arm64,x64}/{bin/node,LICENSE}
# and desktop/node_modules from npm ci --omit=dev --omit=optional --ignore-scripts.
set -eu
cd "$(dirname "$0")/.."
runtime="${1:-../runtime}"
out="${2:-release/compat}"
mode="${3:---dmg}"
case "$mode" in --dmg|--local-app) ;; *) echo "Unknown build mode" >&2; exit 1;; esac
test "$(uname -s)" = Darwin
test -d node_modules/express && test ! -d node_modules/electron
check_node() {
  actual=$(shasum -a 256 "$runtime/$1/bin/node" | awk '{print $1}')
  test "$actual" = "$2" || { echo "Unexpected Node.js 22.24.0 binary for $1" >&2; exit 1; }
}
check_node x64 87ba859040228b40d4c9ed4d909a7eab498480c1eb731b4f2eb8f1576221469e
check_node arm64 4f84c06153e97c218e58201e9730761b0b7490aabc7eb176b3c358eca045ea92
# The raw format for plutil -extract is not available on all Big Sur hosts.
case "$(uname -m)" in
  arm64) host=arm64;;
  x86_64) host=x64;;
  *) exit 1;;
esac
version=$("$runtime/$host/bin/node" -p 'require("./package.json").version')
case "$version" in *[!a-z0-9.-]*|'') exit 1;; esac
stage="$out/image"
app="$stage/FILNIO Compat.app"
bin="$app/Contents/MacOS"
res="$app/Contents/Resources"
dmg="$out/FILNIO-Compat-$version-universal.dmg"
test ! -e "$stage" && test ! -e "$dmg" || { echo "Use a new output directory" >&2; exit 1; }
mkdir -p "$bin" "$res/desktop/scripts" "$res/desktop/build"
# Do not ship development fixtures, sample SSH private keys or Windows helpers.
# Exclude only package-root tests and examples. Preserve nested license files.
tar -cf "$out/dependencies.tar" --exclude 'node_modules/.bin' --exclude 'node_modules/.package-lock.json' \
  --exclude 'node_modules/*/test' --exclude 'node_modules/*/examples' \
  --exclude 'node_modules/ssh2/util/pagent.exe' node_modules
tar -xf "$out/dependencies.tar" -C "$res/desktop"
test ! -e "$res/desktop/node_modules/ssh2/test"
test ! -e "$res/desktop/node_modules/ssh2/util/pagent.exe"
cp -R public "$res/desktop/"
cp -R build/licenses "$res/desktop/build/"
cp package.json app-server.js search-worker.js archives.js media-addon.js managed-storage.js macos-storage.js "$res/desktop/"
cp scripts/start-mac-compat.mjs scripts/test-mac-compat.mjs "$res/desktop/scripts/"
cp build/icon.icns "$res/"
cmp "$runtime/arm64/LICENSE" "$runtime/x64/LICENSE"
cp "$runtime/arm64/LICENSE" "$res/Node-LICENSE.txt"
cat > "$app/Contents/Info.plist" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<plist version="1.0"><dict>
<key>CFBundleIdentifier</key><string>app.filnio.compat</string>
<key>CFBundleName</key><string>FILNIO Compat</string>
<key>CFBundlePackageType</key><string>APPL</string>
<key>CFBundleExecutable</key><string>FILNIO</string>
<key>CFBundleIconFile</key><string>icon</string>
<key>CFBundleShortVersionString</key><string>$version</string>
<key>CFBundleVersion</key><string>${version%%-*}</string>
<key>LSMinimumSystemVersion</key><string>11.0</string>
<key>LSUIElement</key><true/>
</dict></plist>
EOF
plutil -lint "$app/Contents/Info.plist"
xcrun clang -Wall -Werror -arch arm64 -arch x86_64 -mmacosx-version-min=11.0 -Os scripts/launch-mac-compat.c -o "$bin/FILNIO"
lipo -create "$runtime/arm64/bin/node" "$runtime/x64/bin/node" -output "$bin/node"
# clang inherits the build host's umask. Set both modes before signing.
xcrun clang -Wall -Werror -arch arm64 -arch x86_64 -mmacosx-version-min=11.0 -Os -fobjc-arc -framework Foundation scripts/file-metadata.m -o "$bin/filnio-metadata"
chmod 755 "$bin/FILNIO" "$bin/node" "$bin/filnio-metadata"
for tool in "$bin/node" "$bin/FILNIO" "$bin/filnio-metadata"; do
  lipo "$tool" -verify_arch x86_64 arm64
  for cpu in arm64 x86_64; do
    floor=$(xcrun vtool -arch "$cpu" -show-build "$tool" | awk '/minos/ {print $2}')
    echo "$(basename "$tool") $cpu minos=$floor"
    test "$floor" = 11.0 || test "$floor" = 11.0.0
  done
done
codesign --force --sign - "$bin/filnio-metadata"
codesign --force --sign - "$bin/node"
codesign --force --sign - "$app"
codesign --verify --deep --strict "$app"
sh scripts/check-mac-compat-modes.sh "$app"
cp scripts/compat-readme.txt "$stage/はじめに.txt"
if [ "$mode" = --local-app ]; then
  # Exercise only the native slice. No Rosetta requirement on Apple Silicon.
  "$bin/FILNIO" --self-test
  exit 0
fi
hdiutil create -quiet -fs HFS+ -format UDZO -volname "FILNIO Compat" -srcfolder "$stage" "$dmg"
hdiutil verify -quiet "$dmg"
mount=$(mktemp -d)
trap 'hdiutil detach -quiet "$mount" 2>/dev/null || true; rmdir "$mount" 2>/dev/null || true' EXIT
hdiutil attach -quiet -readonly -nobrowse -noautoopen -mountpoint "$mount" "$dmg"
mounted="$mount/FILNIO Compat.app"
codesign --verify --deep --strict "$mounted"
sh scripts/check-mac-compat-modes.sh "$mounted"
for cpu in arm64 x86_64; do
  /usr/bin/arch -"$cpu" "$mounted/Contents/MacOS/FILNIO" --self-test
done
shasum -a 256 "$dmg"
