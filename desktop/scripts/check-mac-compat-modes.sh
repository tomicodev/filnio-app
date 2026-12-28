#!/bin/sh
# Running as the build user cannot detect missing group/other execute bits.
set -eu
for name in FILNIO node filnio-metadata; do
  tool="$1/Contents/MacOS/$name"
  if [ ! -f "$tool" ] || [ -L "$tool" ]; then
    echo "Expected a regular binary at $tool" >&2
    exit 1
  fi
  mode=$(stat -f '%OLp' "$tool")
  if [ "$mode" != 755 ]; then
    echo "Expected mode 755 on $tool, got $mode" >&2
    exit 1
  fi
done
