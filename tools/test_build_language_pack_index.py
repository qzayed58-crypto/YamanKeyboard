from __future__ import annotations

import json
import tempfile
import unittest
import zipfile
from pathlib import Path

from tools.build_language_pack_index import create_index, sha256


class LanguagePackIndexTest(unittest.TestCase):
    def make_archive(self, path: Path, language: str) -> bytes:
        manifest = json.dumps(
            {"language": language, "files": {"words.txt": {"entries": 1, "sha256": "a" * 64}}},
            sort_keys=True,
        ).encode("utf-8")
        with zipfile.ZipFile(path, "w", compression=zipfile.ZIP_DEFLATED) as archive:
            archive.writestr("manifest.json", manifest)
        return manifest

    def test_index_pins_archive_and_embedded_manifest(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            turkish = root / "turkish.zip"
            indonesian = root / "indonesian.zip"
            chinese = root / "chinese.zip"
            turkish_manifest = self.make_archive(turkish, "Turkish (standard Türkiye Turkish)")
            indonesian_manifest = self.make_archive(indonesian, "Indonesian (Bahasa Indonesia)")
            chinese_manifest = self.make_archive(chinese, "Chinese (Simplified and Traditional)")

            index = create_index(turkish, indonesian, chinese)

            self.assertEqual(1, index["schema"])
            self.assertEqual(sha256(turkish.read_bytes()), index["packs"]["turkish"]["archive_sha256"])
            self.assertEqual(sha256(turkish_manifest), index["packs"]["turkish"]["manifest_sha256"])
            self.assertEqual(sha256(indonesian.read_bytes()), index["packs"]["indonesian"]["archive_sha256"])
            self.assertEqual(sha256(indonesian_manifest), index["packs"]["indonesian"]["manifest_sha256"])
            self.assertEqual(sha256(chinese.read_bytes()), index["packs"]["chinese"]["archive_sha256"])
            self.assertEqual(sha256(chinese_manifest), index["packs"]["chinese"]["manifest_sha256"])

    def test_rejects_archive_for_wrong_language(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            turkish = root / "turkish.zip"
            indonesian = root / "indonesian.zip"
            chinese = root / "chinese.zip"
            self.make_archive(turkish, "Indonesian (Bahasa Indonesia)")
            self.make_archive(indonesian, "Indonesian (Bahasa Indonesia)")
            self.make_archive(chinese, "Chinese (Simplified and Traditional)")
            with self.assertRaises(ValueError):
                create_index(turkish, indonesian, chinese)


if __name__ == "__main__":
    unittest.main()
