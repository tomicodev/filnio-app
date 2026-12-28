# FILNIO notices

Copyright © 2026 TOMICO

## Source code

SPDX-License-Identifier: MPL-2.0

This Source Code Form is subject to the terms of the Mozilla Public
License, v. 2.0. If a copy of the MPL was not distributed with this
file, You can obtain one at https://mozilla.org/MPL/2.0/.

This notice applies to the original FILNIO code, tests, build scripts and configuration in this source tree, except where a file indicates different terms. See [LICENSE](LICENSE). Corresponding source for this version is in this tree, including the [desktop](desktop), [storage helper](storage-engine), and [Android](android) directories.

## Marks and artwork

The FILNIO and TOMICO names and logos identify the original project. The source license does not grant trademark rights. The FILNIO product mark, application icons, and logo artwork are separate from the code. These include `desktop/build/icon.*`, `desktop/public/icon.png`, `desktop/public/filnio-mark.svg`, and the FILNIO launcher graphics in `android/app/src/main/res`. Builds made for personal use can retain these assets. Do not present an independent build as an official release.

## Third-party materials

- rclone and portions derived from rclone retain [their license](storage-engine/COPYING.rclone). The build script pins the upstream revision and collects notices for Go dependencies.
- Inter and Material Symbols are distributed with the [font licenses](desktop/build/licenses/).
- Android dependencies and Filament have [notices in the app](android/app/src/main/assets/licenses). See also the [Android license information](android/LICENSE.txt) and [license inputs](android/tools/licenses/).
- Electron, Chromium, Node.js, FFmpeg, npm packages, and other dependencies retain their respective terms. The desktop dependency versions are recorded in [package-lock.json](desktop/package-lock.json). For the official Windows package, see the [third-party notices](https://github.com/tomicodev/filnio-app/releases/download/v0.6.4/Windows-THIRD-PARTY.txt) and the [corresponding FFmpeg source archive](https://github.com/tomicodev/filnio-app/releases/download/v0.6.4/FILNIO-0.6.4-FFmpeg-source.zip).
