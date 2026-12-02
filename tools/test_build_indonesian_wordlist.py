import gzip
import json
import tempfile
import unittest
from pathlib import Path

from tools.blocklist_utils import (
    is_blocklisted_word,
    load_blocked_word_keys,
)
from tools.build_indonesian_wordlist import (
    collect_wiktionary,
    has_excluded_quality,
    normalize_indonesian_word,
    usable_entry,
    valid_and_unblocked,
    valid_indonesian_word,
)


class IndonesianWordlistTest(unittest.TestCase):
    def test_normalization_preserves_indonesian_reduplication_as_one_word(self):
        self.assertEqual("buku-buku", normalize_indonesian_word("BUKU‐BUKU"))
        self.assertTrue(valid_indonesian_word("buku-buku"))
        self.assertTrue(valid_indonesian_word("anak-anak"))
        self.assertFalse(valid_indonesian_word("-buku"))
        self.assertFalse(valid_indonesian_word("buku--buku"))
        self.assertFalse(valid_indonesian_word("buku_"))
        self.assertFalse(valid_indonesian_word("словo"))

    def test_only_complete_word_matches_are_excluded(self):
        blocked_words = {"kota"}
        self.assertTrue(is_blocklisted_word("kota", blocked_words))
        self.assertFalse(is_blocklisted_word("antar-kota", blocked_words))
        self.assertTrue(valid_and_unblocked("antar-kota", blocked_words))
        self.assertFalse(valid_and_unblocked("kota", blocked_words))

    def test_local_loaders_add_the_requested_arabic_spelling_variant(self):
        with tempfile.TemporaryDirectory() as temporary:
            whole_words = Path(temporary) / "words.txt"
            whole_words.write_text("اختبارُة\n", encoding="utf-8")
            self.assertEqual({"اختبارة", "اختباره"}, load_blocked_word_keys(whole_words))

    def test_source_quality_filter_excludes_marked_nonstandard_entries(self):
        self.assertTrue(has_excluded_quality(["informal"]))
        self.assertFalse(has_excluded_quality(["standard"]))
        self.assertTrue(usable_entry({"lang_code": "id", "pos": "verb", "tags": [], "senses": [{"tags": []}]}))
        self.assertTrue(usable_entry({"lang_code": "id", "pos": "noun", "tags": [], "senses": [{"tags": []}]}))
        self.assertFalse(usable_entry({"lang_code": "id", "pos": "noun", "tags": ["informal"], "senses": [{"tags": []}]}))
        self.assertFalse(usable_entry({"lang_code": "en", "pos": "noun", "tags": [], "senses": [{"tags": []}]}))

    def test_wiktionary_collection_excludes_only_exact_blocked_headwords_and_forms(self):
        records = [
            {"lang_code": "id", "pos": "noun", "word": "antar-kota", "senses": [], "forms": [{"form": "anak-anak", "tags": []}]},
            {"lang_code": "id", "pos": "noun", "word": "antar-xyz", "senses": [], "forms": []},
            {"lang_code": "id", "pos": "noun", "word": "pohon", "senses": [], "forms": [{"form": "xyz", "tags": []}]},
        ]
        with tempfile.TemporaryDirectory() as temporary:
            source = Path(temporary) / "id.jsonl.gz"
            with gzip.open(source, "wt", encoding="utf-8") as output:
                for record in records:
                    output.write(json.dumps(record, ensure_ascii=False) + "\n")
            lemmas = {}
            suggestions = {}
            collect_wiktionary(source, lemmas, suggestions, {"kota", "xyz"}, frequency_ceiling=1000)
        self.assertIn("antar-kota", lemmas)
        self.assertIn("antar-xyz", lemmas)
        self.assertIn("anak-anak", suggestions)
        self.assertNotIn("xyz", suggestions)


if __name__ == "__main__":
    unittest.main()
