from __future__ import annotations

import json
import tempfile
import unittest
import zipfile
from pathlib import Path

from tools.build_language_pack_index import create_index, sha256


LANGUAGES = {
    "turkish": "Turkish (standard Türkiye Turkish)",
    "indonesian": "Indonesian (Bahasa Indonesia)",
    "chinese": "Chinese (Simplified and Traditional)",
    "korean": "Korean (한국어, Hangul)",
    "japanese": "Japanese (日本語, Romaji/Hiragana input)",
    "french": "french",
    "spanish": "spanish",
}


class LanguagePackIndexTest(unittest.TestCase):
    def make_archive(self, path: Path, language: str) -> bytes:
        manifest = json.dumps(
            {"language": language, "files": {"words.txt": {"entries": 1, "sha256": "a" * 64}}},
            sort_keys=True,
        ).encode("utf-8")
        with zipfile.ZipFile(path, "w", compression=zipfile.ZIP_DEFLATED) as archive:
            archive.writestr("manifest.json", manifest)
        return manifest

    def make_archives(self, root: Path, overrides: dict[str, str] | None = None):
        paths = {}
        manifests = {}
        for language, expected_name in LANGUAGES.items():
            path = root / f"{language}.zip"
            paths[language] = path
            manifests[language] = self.make_archive(path, (overrides or {}).get(language, expected_name))
        return paths, manifests

    def test_index_pins_archives_and_embedded_manifests_for_all_packs(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            paths, manifests = self.make_archives(Path(tmp))
            index = create_index(*(paths[name] for name in LANGUAGES))

            self.assertEqual(1, index["schema"])
            self.assertEqual(set(LANGUAGES), set(index["packs"]))
            for language in LANGUAGES:
                record = index["packs"][language]
                self.assertEqual(sha256(paths[language].read_bytes()), record["archive_sha256"])
                self.assertEqual(sha256(manifests[language]), record["manifest_sha256"])
                self.assertEqual(paths[language].stat().st_size, record["archive_bytes"])

    def test_rejects_archive_for_wrong_language(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            paths, _ = self.make_archives(Path(tmp), overrides={"japanese": LANGUAGES["korean"]})
            with self.assertRaises(ValueError):
                create_index(*(paths[name] for name in LANGUAGES))

    def test_french_and_spanish_archives_must_be_supplied_together(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            paths, _ = self.make_archives(Path(tmp))
            with self.assertRaisesRegex(ValueError, "supplied together"):
                create_index(*(paths[name] for name in list(LANGUAGES)[:5]), paths["french"])


if __name__ == "__main__":
    unittest.main()
