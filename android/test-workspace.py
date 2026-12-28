"""Run the three interactive workspace checks on an isolated English Android emulator.

Install both debug APKs, grant their requested media permissions, and enable FILNIO's
all-files access on the emulator. Requires adb on PATH and pyftpdlib in this Python.
Usage: python test-workspace.py emulator-5554
"""
import argparse
import base64
import math
import struct
import subprocess
import tempfile
import threading
import uuid
import wave
from pathlib import Path

from pyftpdlib.authorizers import DummyAuthorizer
from pyftpdlib.handlers import FTPHandler
from pyftpdlib.servers import FTPServer


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("serial")
    args = parser.parse_args()
    adb = ["adb", "-s", args.serial]
    emulator = subprocess.check_output(adb + ["shell", "getprop", "ro.kernel.qemu"], text=True)
    if emulator.strip() != "1":
        parser.error("Use a disposable Android emulator")

    with tempfile.TemporaryDirectory() as work:
        root = Path(work)
        source = root / ("FILNIO-Workspace-" + uuid.uuid4().hex[:12])
        (source / "Other").mkdir(parents=True)
        for i, name in enumerate(["01-tone.wav", "02-tone.wav", "Other/03-tone.wav"]):
            with wave.open(str(source / name), "wb") as tone:
                tone.setparams((1, 2, 8000, 0, "NONE", "not compressed"))
                tone.writeframes(b"".join(struct.pack("<h", int(350 * math.sin(n * (i + 1) / 4)))
                                          for n in range(240000)))
        (source / "04-image.png").write_bytes(base64.b64decode(
            "iVBORw0KGgoAAAANSUhEUgAAABAAAAAQCAIAAACQkWg2AAAAFklEQVR4nGNQaDhDEmIY1TCqYfhqAADXpGwQFJ6dzwAAAABJRU5ErkJggg=="))
        (source / "tray-demo.txt").write_text("FILNIO 転送デモ\n", encoding="utf-8")
        destination = root / "destination"
        destination.mkdir()
        auth = DummyAuthorizer()
        auth.add_anonymous(str(destination), perm="elradfmwMT")

        class DemoFTP(FTPHandler):
            authorizer = auth

        server = FTPServer(("127.0.0.1", 0), DemoFTP)
        port = server.socket.getsockname()[1]
        worker = threading.Thread(target=server.serve_forever, daemon=True)
        worker.start()
        try:
            subprocess.run(adb + ["push", str(source), "/sdcard/Documents/"], check=True)
            result = subprocess.check_output(adb + ["shell", "am", "instrument", "-w", "-e",
                "suite", "workspace", "-e", "ftpPort", str(port), "-e", "folder", source.name,
                "app.filnio.android.test/local.filehub.android.FilnioTestRunner"], text=True)
            print(result)
            if "FAIL" in result or result.count("PASS ") != 3:
                raise SystemExit(1)
        finally:
            server.close_all()
            worker.join(timeout=2)


if __name__ == "__main__":
    main()
