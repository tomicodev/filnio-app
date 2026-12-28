#!/bin/sh
# Run on a Mac with the Developer ID signing and notary credentials provisioned.
set -eu
cd "$(dirname "$0")/.."
version=$(node -p "require('./package.json').version")
image="release/FILNIO-$version-universal.dmg"
app="release/mac-universal/FILNIO.app"
sh scripts/verify-mac-package.sh
codesign --verify --strict "$image"
for product in "$app" "$image"; do
  codesign -dv --verbose=4 "$product" 2>&1 | grep -q '^Authority=Developer ID Application:' || {
    echo "Developer ID Application signature required on $product" >&2
    exit 1
  }
done
team=$(codesign -dv --verbose=4 "$app" 2>&1 | sed -n 's/^TeamIdentifier=//p')
if [ -z "$team" ] || [ "$team" = "not set" ]; then
  echo "Missing Apple team identifier" >&2
  exit 1
fi
test "$(codesign -dv --verbose=4 "$image" 2>&1 | sed -n 's/^TeamIdentifier=//p')" = "$team"
for helper in filnio-engine filnio-mount filnio-metadata; do
  executable="$app/Contents/Resources/nas/$helper"
  lipo "$executable" -verify_arch arm64 x86_64
  codesign --verify --strict "$executable"
  codesign -dv --verbose=4 "$executable" 2>&1 | grep -q '^Authority=Developer ID Application:'
  test "$(codesign -dv --verbose=4 "$executable" 2>&1 | sed -n 's/^TeamIdentifier=//p')" = "$team"
done
xcrun stapler validate "$app"
spctl --assess --type execute "$app"
set -- --keychain-profile "${APPLE_KEYCHAIN_PROFILE:?Set a notarytool keychain profile}"
if [ -n "${APPLE_KEYCHAIN:-}" ]; then set -- "$@" --keychain "$APPLE_KEYCHAIN"; fi
result=$(xcrun notarytool submit "$image" "$@" --wait --output-format json)
printf '%s' "$result" | node -e '
  if (JSON.parse(require("node:fs").readFileSync(0, "utf8")).status !== "Accepted") {
    console.error("Apple did not accept the disk image for notarization.");
    process.exit(1);
  }'
xcrun stapler staple "$image"
xcrun stapler validate "$image"
codesign --verify --strict "$image"
spctl --assess --type open --context context:primary-signature "$image"
shasum -a 256 "$image" > "$image.sha256"
