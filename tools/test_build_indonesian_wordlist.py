import gzip
import json
import tempfile
import unittest
from pathlib import Path

from tools.blocklist_utils import (
    contains_blocked_fragment,
    is_blocklisted_word,
    is_excluded_word,
    load_blocked_fragment_keys,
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

    def test_whole_word_and_letter_sequence_filters_are_separate(self):
        blocked_words = {"kota"}
        blocked_fragments = {"xyz"}
        self.assertTrue(is_blocklisted_word("KOTA", blocked_words))
        self.assertFalse(is_blocklisted_word("antar-kota", blocked_words))
        self.assertTrue(contains_blocked_fragment("antar-xyz-kota", blocked_fragments))
        self.assertTrue(is_excluded_word("antar-xyz-kota", blocked_words, blocked_fragments))
        self.assertTrue(valid_and_unblocked("antar-kota", blocked_words, set()))
        self.assertFalse(valid_and_unblocked("antar-kota", set(), {"kota"}))
        self.assertTrue(valid_and_unblocked("antar-kota", set(), {"xyz"}))

    def test_local_loaders_add_the_requested_arabic_spelling_variant(self):
        with tempfile.TemporaryDirectory() as temporary:
            whole_words = Path(temporary) / "words.txt"
            fragments = Path(temporary) / "fragments.txt"
            whole_words.write_text("مدينة\n", encoding="utf-8")
            fragments.write_text("مدينة\n", encoding="utf-8")
            self.assertEqual({"مدينة", "مدينه"}, load_blocked_word_keys(whole_words))
            self.assertEqual({"مدينة", "مدينه"}, load_blocked_fragment_keys(fragments))

    def test_source_quality_filter_excludes_marked_nonstandard_entries(self):
        self.assertTrue(has_excluded_quality(["informal"]))
        self.assertFalse(has_excluded_quality(["standard"]))
        self.assertTrue(usable_entry({"lang_code": "id", "pos": "verb", "tags": [], "senses": [{"tags": []}]}))
        self.assertTrue(usable_entry({"lang_code": "id", "pos": "noun", "tags": [], "senses": [{"tags": []}]}))
        self.assertFalse(usable_entry({"lang_code": "id", "pos": "noun", "tags": ["informal"], "senses": [{"tags": []}]}))
        self.assertFalse(usable_entry({"lang_code": "en", "pos": "noun", "tags": [], "senses": [{"tags": []}]}))

    def test_wiktionary_collection_applies_word_and_fragment_filters_to_headwords_and_forms(self):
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
            collect_wiktionary(source, lemmas, suggestions, {"kota"}, {"xyz"}, frequency_ceiling=1000)
        self.assertIn("antar-kota", lemmas)
        self.assertIn("anak-anak", suggestions)
        self.assertNotIn("antar-xyz", lemmas)
        self.assertNotIn("xyz", suggestions)


if __name__ == "__main__":
    unittest.main()
