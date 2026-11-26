import hashlib
import json
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

from tools.build_turkish_language_pack import build_archive

EXPECTED_ARCHIVE_SHA256 = "547d43483a79dfb88c8af1c519c7303451cfc41e7950300b1b43e65360a34df5"
EXPECTED_ENTRIES = {
    "turkish_lemmas_10000.txt",
    "turkish_suggestions_10000.txt",
    "NOTICE.txt",
    "LICENSE-CC-BY-SA-4.0.txt",
    "manifest.json",
}


class TurkishLanguagePackBuildTest(unittest.TestCase):
    def test_archive_is_deterministic_pinned_and_complete(self):
        with tempfile.TemporaryDirectory() as temporary_directory:
            first = Path(temporary_directory) / "first.zip"
            second = Path(temporary_directory) / "second.zip"
            self.assertEqual(EXPECTED_ARCHIVE_SHA256, build_archive(first))
            self.assertEqual(EXPECTED_ARCHIVE_SHA256, build_archive(second))
            self.assertEqual(first.read_bytes(), second.read_bytes())
            self.assertEqual(EXPECTED_ARCHIVE_SHA256, hashlib.sha256(first.read_bytes()).hexdigest())

            with ZipFile(first) as archive:
                self.assertEqual(EXPECTED_ENTRIES, set(archive.namelist()))
                lemmas = archive.read("turkish_lemmas_10000.txt").decode("utf-8").splitlines()
                suggestions = archive.read("turkish_suggestions_10000.txt").decode("utf-8").splitlines()
                self.assertEqual(10_000, len(lemmas))
                self.assertEqual(10_000, len(set(lemmas)))
                self.assertEqual(48_524, len(suggestions))
                self.assertEqual(48_524, len(set(suggestions)))
                self.assertIn(b"CC BY-SA 4.0", archive.read("NOTICE.txt"))
                self.assertIn(b"Creative Commons", archive.read("LICENSE-CC-BY-SA-4.0.txt"))
                manifest = json.loads(archive.read("manifest.json"))
                self.assertEqual("Turkish (standard Türkiye Turkish)", manifest["language"])
                self.assertEqual("CC BY-SA 4.0", manifest["license"])


if __name__ == "__main__":
    unittest.main()
