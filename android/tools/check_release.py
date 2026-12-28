"""Inspect an already built APK. No installation, signing, or publishing."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import struct
import subprocess
from zipfile import ZipFile

from android_notices import verify_apk


def check_loads(data, name):
    if data[:4] != b'\x7fELF' or data[4] not in (1, 2) or data[5] != 1:
        raise ValueError(f"Unexpected Android ELF header in {name}")
    wide = data[4] == 2
    offset, = struct.unpack_from('<Q' if wide else '<I', data, 32 if wide else 28)
    size, count = struct.unpack_from('<HH', data, 54 if wide else 42)
    loads = 0
    for index in range(count):
        fields = struct.unpack_from('<IIQQQQQQ' if wide else '<IIIIIIII', data, offset + index * size)
        if fields[0] == 1:  # PT_LOAD
            loads += 1
            file_pos, address = fields[2:4] if wide else fields[1:3]
            if fields[-1] < 16384 or (address - file_pos) % 16384:
                raise ValueError(f"Not 16 KiB aligned: {name}")
    if not loads:
        raise ValueError(f"Missing PT_LOAD segments: {name}")


def native_libs(archive, prefix=''):
    with ZipFile(archive) as z:
        libs = {}
        for name in z.namelist():
            if name.startswith(prefix + 'lib/') and name.endswith('.so'):
                data = z.read(name)
                check_loads(data, name)
                key = name[len(prefix):]
                if key in libs:
                    raise ValueError(f"Duplicate library: {key}")
                libs[key] = hashlib.sha256(data).digest()
        if not any(k.startswith('lib/arm64-v8a/') for k in libs):
            raise ValueError('Missing ARM64 native libraries')
        return libs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('apk', type=Path)
    parser.add_argument('--build-tools', type=Path, required=True)
    parser.add_argument('--bundle', type=Path, help='Compare the native payload in this AAB')
    parser.add_argument('--private-preview', action='store_true', help='Permit private QA signing')
    parser.add_argument('--previous', type=Path, help='Require matching APK signing certificates and a higher versionCode')
    args = parser.parse_args()

    def tool(name, *params):
        ext = ('.bat' if name == 'apksigner' else '.exe') if os.name == 'nt' else ''
        return subprocess.check_output([str(args.build_tools / (name + ext)), *params],
                                       encoding='utf-8', errors='replace')

    def signed_info(apk):
        info = tool('apksigner', 'verify', '--print-certs', str(apk))
        digests = sorted(re.findall(r'^Signer #\d+ certificate SHA-256 digest: (\w+)', info, re.M))
        if not digests:
            raise ValueError('Missing signer')
        if not args.private_preview and re.search(r'CN\s*=\s*Android Debug\b', info, re.I):
            raise SystemExit('Public candidate rejected: Android Debug signing certificate')
        return digests

    def metadata(apk):
        badging = tool('aapt', 'dump', 'badging', str(apk))
        match = re.search(r"package: name='app\.filnio\.android' versionCode='(\d+)' versionName='([^']+)'", badging)
        if not match:
            raise ValueError("Incorrect package")
        return int(match[1]), match[2], badging

    code, version, info = metadata(args.apk)
    source = (Path(__file__).resolve().parents[1] / 'app/build.gradle').read_text('utf-8')
    if not re.search(rf'(?m)^\s*versionCode\s+{code}\s*$', source) or f'versionName "{version}"' not in source:
        raise ValueError("Version does not match the checkout")
    target = int(re.search(r"targetSdkVersion:'(\d+)'", info)[1])
    if target < 36 or any(x in info for x in ('application-debuggable', 'REQUEST_INSTALL_PACKAGES',
                                               'REQUEST_IGNORE_BATTERY_OPTIMIZATIONS')):
        raise ValueError('Unexpected target, debug flag or permissions')
    verify_apk(args.apk)
    tool('zipalign', '-c', '-P', '16', '4', str(args.apk))
    libs = native_libs(args.apk)
    if args.bundle and libs != native_libs(args.bundle, 'base/'):
        raise ValueError('Native APK and AAB libraries differ')
    signer = signed_info(args.apk)
    if args.previous and (signed_info(args.previous) != signer or metadata(args.previous)[0] >= code):
        raise ValueError("Not an in-place update from the supplied APK")
    mode = 'private QA' if args.private_preview else 'distribution preflight'
    print(f'{mode}: {version} ({code}), target {target}, {len(libs)} native libraries, '
          f'16 KiB alignment, notices, permissions and APK signature OK')
    if args.bundle:
        print('AAB native library set and bytes match the APK. AAB signing is a separate check.')
    if args.previous:
        print('APK signer matches previous version and versionCode increased.')


if __name__ == '__main__':
    main()
