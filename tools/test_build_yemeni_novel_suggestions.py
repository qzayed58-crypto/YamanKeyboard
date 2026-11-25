#!/usr/bin/env python3
import gzip
import importlib.util
import tempfile
import unittest
from collections import Counter
from pathlib import Path

MODULE_PATH = Path(__file__).with_name("build_yemeni_novel_suggestions.py")
SPEC = importlib.util.spec_from_file_location("yemeni_novel_builder", MODULE_PATH)
BUILDER = importlib.util.module_from_spec(SPEC)
assert SPEC.loader is not None
SPEC.loader.exec_module(BUILDER)


class YemeniNovelWordBuilderTest(unittest.TestCase):
    def test_exact_forms_keep_diacritics_and_repetition_counts(self):
        counts = BUILDER.build_vocabulary_from_pages(["أحمد أَحمد أحمد\nيَكْتُبُ"])
        self.assertEqual(2, counts["أحمد"])
        self.assertEqual(1, counts["أَحمد"])
        self.assertEqual(1, counts["يَكْتُبُ"])
        self.assertNotIn("أحمد أَحمد", counts)

    def test_parenthetical_arabic_words_are_retained_as_individual_words(self):
        counts = BUILDER.build_vocabulary_from_pages(["قالت حنان(أخت منذر)زوج هدى"])
        self.assertNotIn("حنان", counts)
        self.assertTrue({"أخت", "منذر", "زوج", "هدى"}.issubset(counts))
        self.assertTrue(all(BUILDER.is_single_arabic_word(word) for word in counts))

    def test_only_exact_existing_forms_are_deduplicated(self):
        counts = Counter({"أحمد": 5, "أَحمد": 4, "آمن": 3, "امن": 2})
        with tempfile.TemporaryDirectory() as directory:
            out = Path(directory) / "words"
            stats = BUILDER.write_word_shards(counts, {"أحمد", "آمن"}, out)
            two_letter_words = set()
            for path in (out / "two").glob("*.txt.gz"):
                two_letter_words.update(gzip.decompress(path.read_bytes()).decode("utf-8").splitlines())
            self.assertEqual({"أَحمد", "امن"}, two_letter_words)
            self.assertEqual(2, stats["new_words"])

    def test_prefix_shards_preserve_spellings_and_preview_is_bounded(self):
        counts = Counter({
            "أحمد": 12,
            "أحمر": 10,
            "أدهم": 9,
            "إبراهيم": 8,
            "آية": 7,
            "أَحمد": 6,
            "أُحمد": 5,
            "أحمدان": 4,
            "أحلى": 3,
            "بدر": 2,
        })
        with tempfile.TemporaryDirectory() as directory:
            out = Path(directory) / "novel_words_ar"
            stats = BUILDER.write_word_shards(counts, set(), out, preview_limit=4)
            one = out / "one" / "0627.txt.gz"
            self.assertTrue(one.is_file())
            preview = gzip.decompress(one.read_bytes()).decode("utf-8").splitlines()
            self.assertEqual(["أحمد", "أحمر", "أدهم", "إبراهيم"], preview)
            self.assertLessEqual(len(preview), 4)

            two = out / "two" / "0627_062d.txt.gz"
            self.assertTrue(two.is_file())
            decoded = gzip.decompress(two.read_bytes()).decode("utf-8").splitlines()
            self.assertEqual(["أحمد", "أحمر", "أَحمد", "أُحمد", "أحمدان", "أحلى"], decoded)
            self.assertGreater(stats["two_letter_shards"], 0)
            self.assertEqual(len(list((out / "two").glob("*.txt.gz"))), stats["two_letter_shards"])

    def test_existing_asset_reader_collects_only_single_word_context_values(self):
        with tempfile.TemporaryDirectory() as directory:
            assets = Path(directory)
            (assets / "suggestion_words_ar.txt").write_text("أنا\nأَحمد\n", encoding="utf-8")
            (assets / "suggestion_words_ar_corpus.txt").write_text("صنعاء\n", encoding="utf-8")
            (assets / "arabic_dialect_phrases.txt").write_text("كيفش\n",
                                                               encoding="utf-8")
            (assets / "next_words_ar_corpus.json").write_text(
                '{"أنا": ["بخير", "أحب صنعاء"]}', encoding="utf-8"
            )
            existing = BUILDER.existing_arabic_suggestion_words(assets)
            self.assertTrue({"أنا", "أَحمد", "صنعاء", "كيفش", "بخير"}.issubset(existing))
            self.assertNotIn("أحب صنعاء", existing)

    def test_all_single_character_vocalized_forms_are_retained(self):
        forms = ["و", "وَ", "وُ", "وِ", "وْ", "وّ", "وً", "وٍ", "وٌ"]
        counts = Counter({word: len(forms) - index for index, word in enumerate(forms)})
        with tempfile.TemporaryDirectory() as directory:
            out = Path(directory) / "novel_words_ar"
            BUILDER.write_word_shards(counts, set(), out, preview_limit=2)
            retained = set()
            for path in out.rglob("*.txt.gz"):
                retained.update(gzip.decompress(path.read_bytes()).decode("utf-8").splitlines())
            self.assertEqual(set(forms), retained)

    def test_gzip_output_is_deterministic_and_contains_only_word_lines(self):
        words = ["يَكْتُبُ", "أَحمدُ"]
        with tempfile.TemporaryDirectory() as directory:
            first = Path(directory) / "one.gz"
            second = Path(directory) / "two.gz"
            BUILDER.write_gzip_lines(first, words)
            BUILDER.write_gzip_lines(second, words)
            self.assertEqual(first.read_bytes(), second.read_bytes())
            self.assertEqual(words, gzip.decompress(first.read_bytes()).decode("utf-8").splitlines())
            self.assertNotIn("{", gzip.decompress(first.read_bytes()).decode("utf-8"))

    def test_single_word_validation_rejects_sentences_and_leading_marks(self):
        self.assertTrue(BUILDER.is_single_arabic_word("صنعاء"))
        self.assertFalse(BUILDER.is_single_arabic_word("صنعاء القديمة"))
        self.assertFalse(BUILDER.is_single_arabic_word("َأحمد"))


if __name__ == "__main__":
    unittest.main()
