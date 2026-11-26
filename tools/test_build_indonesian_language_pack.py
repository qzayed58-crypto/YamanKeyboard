import hashlib
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

from tools.build_indonesian_language_pack import FILES, build_archive, checked_payloads


class IndonesianLanguagePackTest(unittest.TestCase):
    def test_payloads_match_pinned_word_counts_and_checksums(self):
        payloads = checked_payloads()
        self.assertEqual(
            {"indonesian_lemmas_expanded.txt", "indonesian_suggestions_expanded.txt"},
            {name for name, *_ in FILES},
        )
        for name, _source, expected_count, expected_sha in FILES:
            data = payloads[name]
            words = data.decode("utf-8").splitlines()
            self.assertEqual(expected_count, len(words), name)
            self.assertEqual(expected_count, len(set(words)), name)
            self.assertTrue(data.endswith(b"\n"), name)
            self.assertEqual(expected_sha, hashlib.sha256(data).hexdigest(), name)

    def test_zip_is_deterministic_and_contains_only_verified_payloads(self):
        expected = checked_payloads()
        with tempfile.TemporaryDirectory() as temporary:
            first = Path(temporary) / "first.zip"
            second = Path(temporary) / "second.zip"
            first_hash = build_archive(first)
            second_hash = build_archive(second)
            self.assertEqual(first_hash, second_hash)
            self.assertEqual(first.read_bytes(), second.read_bytes())
            with ZipFile(first) as archive:
                self.assertIsNone(archive.testzip())
                self.assertEqual(sorted(expected), archive.namelist())
                self.assertEqual((2020, 1, 1, 0, 0, 0), archive.infolist()[0].date_time)
                for name, data in expected.items():
                    self.assertEqual(data, archive.read(name), name)


if __name__ == "__main__":
    unittest.main()
