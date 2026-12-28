"""Build universal FILNIO storage helpers and include upstream license notices."""
import os
from pathlib import Path
import subprocess
import sys
import tempfile

here = Path(__file__).resolve().parent
entry = here.parent / "main_darwin.go"
out = here.parents[1] / "desktop" / "nas-build"
go = os.environ.get("GO_BINARY", "go")
env = dict(os.environ, GOOS="darwin", GOARCH="arm64", CGO_ENABLED="0")

def notices(source, dest):
    template = "{{with .Module}}{{.Path}}|{{.Version}}|{{.Dir}}{{end}}"
    rows = subprocess.check_output([go, "list", "-deps", "-f", template, str(entry)], env=env, cwd=source, text=True)
    goroot = subprocess.check_output([go, "env", "GOROOT"], text=True).strip()
    texts = ["Go runtime", (Path(goroot) / "LICENSE").read_text(encoding="utf8")]
    for row in sorted(set(rows.splitlines()) - {""}):
        name, version, folder = row.split("|", 2)
        files = sorted(f for f in Path(folder).iterdir() if f.is_file() and
                       f.name.upper().startswith(("LICENSE", "LICENCE", "COPYING", "NOTICE", "COPYRIGHT")))
        if not files:
            raise RuntimeError("Missing license for " + name)
        texts.append(name + " " + version)
        for f in files:
            texts.extend((f.name, f.read_text(encoding="utf8")))
    dest.write_bytes(("\n\n".join(texts) + "\n").encode("utf8"))

def build(work):
    source = work / "source"
    subprocess.run(["git","clone","--depth","1","--branch","v1.76.0","https://github.com/rclone/rclone.git",source],check=True)
    head = subprocess.check_output(["git","rev-parse","HEAD"],cwd=source,text=True).strip()
    if head != "e982ff36668f5130d94b4f70409babb3d964df42":
        raise RuntimeError("Unexpected upstream commit")
    subprocess.run(["git","apply",here.parent / "rclone-v1.76.0-filnio.patch"],cwd=source,check=True)
    out.mkdir(exist_ok=True)
    for arch in ("amd64","arm64"):
        subprocess.run([go,"build","-trimpath","-buildvcs=false","-o",work / arch,entry],cwd=source,env=dict(env,GOARCH=arch),check=True)
    subprocess.run(["lipo","-create",work / "arm64",work / "amd64","-output",out / "filnio-engine"],check=True)
    subprocess.run(["clang","-fobjc-arc","-mmacosx-version-min=13.0","-arch","arm64","-arch","x86_64",
                    "-framework","Foundation","-framework","NetFS",here / "mount.m","-o",out / "filnio-mount"],check=True)
    subprocess.run(["clang","-fobjc-arc","-mmacosx-version-min=13.0","-arch","arm64","-arch","x86_64",
                    "-framework","Foundation",out.parent / "scripts/file-metadata.m","-o",out / "filnio-metadata"],check=True)
    for name in ("filnio-engine","filnio-mount","filnio-metadata"):
        (out / name).chmod(0o755)
        subprocess.run(["codesign","--force","-s","-",out / name],check=True)
    (out / "COPYING.rclone").write_bytes((here.parent / "COPYING.rclone").read_bytes())
    notices(source,out / "ThirdPartyNotices.txt")

if __name__ == "__main__":
    if len(sys.argv) == 4 and sys.argv[1] == "--notices":
        notices(Path(sys.argv[2]),Path(sys.argv[3]))
    else:
        with tempfile.TemporaryDirectory(prefix="filnio-build-") as folder:
            build(Path(folder))
