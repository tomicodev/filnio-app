#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
for exe in nas-build/filnio-engine nas-build/filnio-mount nas-build/filnio-metadata; do
  if [ ! -f "$exe" ] || [ ! -x "$exe" ]; then
    echo "A Universal executable is required at $exe" >&2
    exit 1
  fi
  lipo "$exe" -verify_arch arm64 x86_64
  codesign --verify --strict "$exe"
done
for notice in nas-build/COPYING.rclone nas-build/ThirdPartyNotices.txt; do
  if [ ! -f "$notice" ] || [ ! -s "$notice" ]; then
    echo "Missing NAS distribution notice at $notice" >&2
    exit 1
  fi
done
