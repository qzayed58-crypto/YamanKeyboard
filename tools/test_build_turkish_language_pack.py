import hashlib
import json
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

from tools.build_turkish_language_pack import build_archive

EXPECTED_ARCHIVE_SHA256 = "5e72c9a7e8cb2ca8a3866c9e1340cf339fa4a703153c74a083b9a2dd968d1448"
EXPECTED_ENTRIES = {
    "turkish_lemmas_expanded.txt",
    "turkish_suggestions_expanded.txt",
    "NOTICE.txt",
    "LICENSE-CC-BY-SA-4.0.txt",
    "LICENSE-TRMORPH-MIT.txt",
    "LICENSE-UNICODE-V3.txt",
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
                lemmas = archive.read("turkish_lemmas_expanded.txt").decode("utf-8").splitlines()
                suggestions = archive.read("turkish_suggestions_expanded.txt").decode("utf-8").splitlines()
                self.assertEqual(84_657, len(lemmas))
                self.assertEqual(84_657, len(set(lemmas)))
                self.assertEqual(420_318, len(suggestions))
                self.assertEqual(420_318, len(set(suggestions)))
                self.assertIn(b"CC BY-SA 4.0", archive.read("NOTICE.txt"))
                self.assertIn(b"Creative Commons", archive.read("LICENSE-CC-BY-SA-4.0.txt"))
                self.assertIn(b"Permission is hereby granted", archive.read("LICENSE-TRMORPH-MIT.txt"))
                self.assertIn(b"Unicode", archive.read("LICENSE-UNICODE-V3.txt"))
                manifest = json.loads(archive.read("manifest.json"))
                self.assertEqual("Turkish (standard Türkiye Turkish)", manifest["language"])
                self.assertEqual(420_318, manifest["files"]["turkish_suggestions_expanded.txt"]["entries"])
                source_names = {source["name"] for source in manifest["sources"]}
                self.assertIn("TRmorph Turkish lexicon and morphology", source_names)
                self.assertIn("Curated geographic, landmark, waterway, and specialist terms", source_names)
                self.assertLessEqual(sum(entry.file_size for entry in archive.infolist()), 6_500_000)
                self.assertLessEqual(first.stat().st_size, 2_000_000)


if __name__ == "__main__":
    unittest.main()
