"""Regression tests for the offline notice checker. No SDK or Gradle required."""
from io import BytesIO
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import warnings
from zipfile import ZipFile

import android_notices as notices


class NoticeTests(unittest.TestCase):
    def test_nested_aar_metadata(self):
        jar, aar = BytesIO(), BytesIO()
        with ZipFile(jar, "w") as classes:
            classes.writestr("META-INF/NOTICE.txt", "holder\r\n")
            classes.writestr("example/LICENSE.class", b"\xff")
        with ZipFile(aar, "w") as archive:
            archive.writestr("classes.jar", jar.getvalue())
        with ZipFile(aar) as archive:
            self.assertEqual(list(notices.embedded(archive)),
                             [("classes.jar/META-INF/NOTICE.txt", "holder\n")])

    def test_missing_or_unsupported_declarations_block_regeneration(self):
        for entries in ([], [("Proprietary", "")], [("LGPL", None)]):
            with self.subTest(entries=entries), self.assertRaises(ValueError):
                notices.classification("example:unknown:1", entries)

    def test_new_filament_version_needs_review(self):
        with self.assertRaises(ValueError):
            notices.classification("com.google.android.filament:gltfio-android:2.0.0",
                                   [("Apache", "https://www.apache.org/licenses/LICENSE-2.0.txt")])

    def test_apk_requires_exactly_one_unchanged_copy(self):
        names = [notices.OUTPUT.name, *notices.FILAMENT]
        for issue in ("none", "missing", "duplicate", "changed"):
            with self.subTest(issue=issue), tempfile.TemporaryDirectory() as temp:
                apk = Path(temp) / "test.apk"
                with ZipFile(apk, "w") as archive:
                    for name in names:
                        asset = notices.ASSETS / name
                        if issue == "missing" and name == names[0]:
                            continue
                        archive.writestr("assets/licenses/" + name,
                                         b"changed" if issue == "changed" else asset.read_bytes())
                    if issue == "duplicate":
                        with warnings.catch_warnings():
                            warnings.simplefilter("ignore", UserWarning)
                            archive.writestr("assets/licenses/" + names[0], notices.OUTPUT.read_bytes())
                if issue == "none":
                    notices.verify_apk(apk)
                else:
                    with self.assertRaises(ValueError):
                        notices.verify_apk(apk)

    def test_stale_checked_in_notices_are_refused(self):
        with patch.object(notices, "resolve", return_value={}), \
             patch.object(notices, "render", return_value="changed"), \
             patch("sys.argv", ["tool", "--gradle", "stub", "--check"]), \
             self.assertRaisesRegex(SystemExit, "Stale"):
            notices.main()


if __name__ == "__main__":
    unittest.main()
