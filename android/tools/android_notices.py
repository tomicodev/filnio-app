"""Build or verify FILNIO's offline Android notices using the resolved release classpath."""
import argparse
import hashlib
import io
import json
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
from xml.etree import ElementTree as ET
from zipfile import ZipFile

TOOLS = Path(__file__).resolve().parent
ROOT = TOOLS.parent
ASSETS = ROOT / "app/src/main/assets/licenses"
OUTPUT = ASSETS / "Android-notices.txt"
FILAMENT = {
    "Filament.txt": "02d70b593dd8e9355dd8e1ca8d13c303bee5bcaf3065b66ff6e4f534e1e6a2c1",
    "Filament-third-party.txt": "375006f08055f73dfb5a8807a0b01fa86439d6507a71c1a7a360db2ff4ed0072",
}
JSCH = "com.github.mwiede:jsch:0.2.20"
BC = "org.bouncycastle:bcprov-jdk18on:1.87"
JCIFS = "eu.agno3.jcifs:jcifs-ng:2.1.10"
SLF4J = "org.slf4j:slf4j-api:1.7.36"
SPECIAL = {
    JSCH: (["Revised BSD", "Revised BSD", "ISC"], "Revised BSD (JSch, JZlib) and ISC (jBCrypt)"),
    BC: (["Bouncy Castle Licence"], "Bouncy Castle Licence (MIT)"),
    JCIFS: (["LGPL"], "GNU Lesser General Public License (see below)"),
    SLF4J: (["MIT License"], "MIT License"),
}


def resolve(gradle):
    with tempfile.TemporaryDirectory() as work:
        inventory = Path(work) / "inputs.json"
        subprocess.run([gradle, "--offline", "--no-configuration-cache", "-q", "-I",
                        str(TOOLS / "notice-inputs.gradle"), f"-PfilnioNoticeInputsFile={inventory}",
                        ":app:filnioNoticeInputs"], check=True, cwd=ROOT)
        artifacts = {}
        for row in json.loads(inventory.read_text("utf-8")):
            key, path = row["id"], Path(row["path"])
            if artifacts.setdefault(key, path) != path:
                raise ValueError(f"Review multiple artifacts for {key}")
        if not artifacts:
            raise ValueError("No runtime artifacts")
        return dict(sorted(artifacts.items()))


def pom_licenses(key, path):
    # Resolve the selected artifact and inherited parent POMs in Gradle's Maven cache.
    cache = path.parents[4]
    group, name, version = key.split(":")
    if path.parents[1] != cache / group / name / version:
        raise ValueError(f"Review artifact outside expected Maven cache for {key}")
    visited = set()
    while (group, name, version) not in visited:
        visited.add((group, name, version))
        files = list((cache / group / name / version).glob(f"*/{name}-{version}.pom"))
        if len(files) != 1:
            raise ValueError(f"Missing or ambiguous POM for {group}:{name}:{version}")
        pom = ET.parse(files[0])
        declared = pom.findall("{*}licenses/{*}license")
        if declared:
            return [(item.findtext("{*}name"), item.findtext("{*}url")) for item in declared]
        parent = pom.find("{*}parent")
        if parent is None:
            break
        group, name, version = (parent.findtext("{*}" + field)
                                for field in ("groupId", "artifactId", "version"))
    raise ValueError(f"No license found in POM chain for {key}")


def classification(key, declared):
    if key in SPECIAL:
        names, label = SPECIAL[key]
        if names == [name for name, url in declared]:
            return label
    elif len(declared) == 1 and re.fullmatch(
            r"https?://www\.apache\.org/licenses/LICENSE-2\.0\.txt", declared[0][1] or ""):
        if key.startswith("com.google.android.filament:") and not key.endswith(":1.74.0"):
            raise ValueError("Review Filament's upstream third-party notices for the new version")
        return "Apache License 2.0"
    raise ValueError(f"Review unsupported license or changed version for {key}")


def embedded(archive, prefix=""):
    for name in sorted(archive.namelist()):
        if name.lower().endswith(".jar"):
            with ZipFile(io.BytesIO(archive.read(name))) as nested:
                yield from embedded(nested, prefix + name + "/")
        elif re.match(r"(?i)^(licen[sc]e|notice|copying|copyright)([._-].+)?$", name.split("/")[-1]):
            if not name.lower().endswith(".class"):
                yield prefix + name, archive.read(name).decode("utf-8").replace("\r\n", "\n")


def pinned(path, digest):
    value = path.read_text("utf-8")
    if hashlib.sha256(value.encode()).hexdigest() != digest:
        raise ValueError(f"Review changed notice source {path.name}")
    return value


def render(artifacts):
    groups = {}
    texts = {}
    for key, path in artifacts.items():
        label = classification(key, pom_licenses(key, path))
        groups.setdefault(label, []).append(key)
        with ZipFile(path) as archive:
            for name, body in embedded(archive):
                texts.setdefault(body, []).append(f"{key} / {name}")

    sections = ["FILNIO Android — Open source notices",
                "Libraries in the Android release runtime configuration\n"
                "Additional Google Filament notices: Filament.txt and Filament-third-party.txt"]
    sections.extend(label + "\n" + "\n".join(keys) for label, keys in groups.items())
    if "Apache License 2.0" in groups and not any("Apache License" in t and
            "APPENDIX: How to apply" in t for t in texts):
        raise ValueError("Full Apache 2.0 text was not found in the runtime archives")
    sections += ["\n".join(labels) + "\n\n" + body for body, labels in texts.items()]
    if SLF4J in artifacts:
        sections.append(SLF4J + "\n\n" + pinned(TOOLS / "licenses/slf4j-api-1.7.36.txt",
            "6fbe2eaf44b193b8a40eed9208f52848572224ad8d7672dd09418aa174847e73"))
    if JCIFS in artifacts:
        sections.append(JCIFS + "\n"
            "FILNIO uses the jcifs-ng library for SMB. It is covered by the GNU LGPL.\n"
            "Upstream source: https://github.com/AgNO3/jcifs-ng/tree/jcifs-ng-2.1.10\n\n"
            + pinned(TOOLS / "licenses/jcifs-ng-2.1.10-authors.txt",
                     "889bc029c25b4b10386c79984475da9ed84066b6389d4fd5a8bf6c4e2ce264c7")
            + "\n" + pinned(TOOLS / "licenses/jcifs-ng-2.1.10.txt",
                            "9b872a8a070b8ad329c4bd380fb1bf0000f564c75023ec8e1e6803f15364b9e9"))
    return "\n\n".join(sections) + "\n"


def verify_apk(apk):
    with ZipFile(apk) as archive:
        for name in [OUTPUT.name, *FILAMENT]:
            entry = f"assets/licenses/{name}"
            if archive.namelist().count(entry) != 1 or archive.read(entry) != (ASSETS / name).read_bytes():
                raise ValueError(f"Missing, duplicated or changed APK entry {entry}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--gradle", default=shutil.which("gradle"))
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--write", action="store_true")
    mode.add_argument("--check", action="store_true")
    parser.add_argument("--apk", type=Path, help="Also compare all notice assets in this APK")
    args = parser.parse_args()
    if not args.gradle:
        parser.error("Specify --gradle or put gradle on PATH")
    if args.apk and args.write:
        parser.error("Build the APK after --write, then use --check --apk")
    for name, digest in FILAMENT.items():
        pinned(ASSETS / name, digest)
    artifacts = resolve(args.gradle)
    expected = render(artifacts)
    if args.write:
        OUTPUT.write_bytes(expected.encode("utf-8"))
    elif not OUTPUT.exists() or OUTPUT.read_text("utf-8") != expected:
        raise SystemExit("Stale Android notices. Review dependency changes, then rerun with --write.")
    if args.apk:
        verify_apk(args.apk)
    print(f"{len(artifacts)} runtime modules, {len(FILAMENT)} Filament assets, "
          f"{'APK verified' if args.apk else 'APK not checked'}")


if __name__ == "__main__":
    main()
