#!/usr/bin/env python3
"""Regression checks for the unified Arabic suggestions vocabulary."""
from __future__ import annotations

import gzip
import hashlib
import json
from pathlib import Path
import sys
import unittest

ROOT = Path(__file__).resolve().parents[1]
ASSET = ROOT / "app/src/main/assets/suggestion_words_ar.txt"
SOURCE = ROOT / "tools/data/arabic_suggestions_expanded.txt.gz"
CONTEXT_SOURCE = ROOT / "app/src/main/assets/suggestion_words_ar_corpus.txt"
ARTICLE_EXPANSION_1 = ROOT / "tools/data/arabic_article_vocabulary_expansion.txt.gz"
AUTHORED_EXPANSION_2 = ROOT / "tools/data/arabic_authored_vocabulary_expansion_batch_02.txt.gz"
AUTHORED_MANIFEST_2 = ROOT / "tools/data/arabic_authored_vocabulary_sources_batch_02_2026-11.json"
REVIEW_TEXT_2 = ROOT.parent / "YamanKeyboard-Arabic-vocabulary-batch-02-10000.txt"
EXPECTED_SOURCE_ENTRIES = 18_758
RAW_BASE_ENTRIES = 19_070
EXPECTED_BASE_ENTRIES = 19_066
EXPECTED_BASE_DUPLICATES_REMOVED = 4
EXPECTED_CONTEXT_MIGRATIONS = 12_080
EXPECTED_ARTICLE_ENTRIES_PER_BATCH = 10_000
EXPECTED_TOTAL_ENTRIES = EXPECTED_BASE_ENTRIES + EXPECTED_CONTEXT_MIGRATIONS + 2 * EXPECTED_ARTICLE_ENTRIES_PER_BATCH
BASE_ASSET_SHA256 = "a226b96a4e893713d7302440f56d9cfb89af31d09f970f369a44ed843eebafc0"


class ArabicSuggestionAssetTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        sys.dont_write_bytecode = True
        sys.path.insert(0, str(ROOT / "tools"))
        from build_arabic_article_vocabulary import clean_surface, is_arabic_word, normalize_suggestion
        from build_arabic_authored_vocabulary import build_family
        import blocklist_utils

        cls.clean_surface = staticmethod(clean_surface)
        cls.is_arabic_word = staticmethod(is_arabic_word)
        cls.normalize = staticmethod(normalize_suggestion)
        cls.build_family = staticmethod(build_family)
        cls.blocklist_utils = blocklist_utils
        cls.asset_bytes = ASSET.read_bytes()
        cls.asset_words = cls.asset_bytes.decode("utf-8").splitlines()
        cls.context_words = CONTEXT_SOURCE.read_text(encoding="utf-8").splitlines()
        with gzip.open(SOURCE, "rt", encoding="utf-8") as source:
            cls.source_words = source.read().splitlines()
        with gzip.open(ARTICLE_EXPANSION_1, "rt", encoding="utf-8") as expansion:
            cls.article_words_1 = expansion.read().splitlines()
        with gzip.open(AUTHORED_EXPANSION_2, "rt", encoding="utf-8") as expansion:
            cls.article_words_2 = expansion.read().splitlines()
        cls.manifest_2 = json.loads(AUTHORED_MANIFEST_2.read_text(encoding="utf-8"))
        cls.review_words_2 = REVIEW_TEXT_2.read_text(encoding="utf-8").splitlines()

    def expected_context_migrations(self) -> list[str]:
        blocked = self.blocklist_utils.load_blocked_word_keys()
        fragments = self.blocklist_utils.load_blocked_fragment_keys()
        used = {self.normalize(word) for word in self.asset_words[:EXPECTED_BASE_ENTRIES]}
        result: list[str] = []
        for candidate in self.context_words:
            surface = self.clean_surface(candidate)
            if not self.is_arabic_word(surface):
                continue
            if self.blocklist_utils.is_excluded_word(surface, blocked, fragments):
                continue
            identity = self.normalize(surface)
            if identity in used:
                continue
            used.add(identity)
            result.append(surface)
        return result

    def test_base_keeps_first_occurrences_and_all_source_identities(self) -> None:
        self.assertEqual(EXPECTED_SOURCE_ENTRIES, len(self.source_words))
        self.assertEqual(EXPECTED_SOURCE_ENTRIES, len(set(self.source_words)))
        self.assertEqual(RAW_BASE_ENTRIES - EXPECTED_BASE_ENTRIES, EXPECTED_BASE_DUPLICATES_REMOVED)
        base = self.asset_words[:EXPECTED_BASE_ENTRIES]
        identities = [self.normalize(word) for word in base]
        self.assertEqual(EXPECTED_BASE_ENTRIES, len(base))
        self.assertEqual(len(base), len(set(identities)))
        source_identities = {self.normalize(word) for word in self.source_words}
        self.assertTrue(source_identities.issubset(set(identities)))
        prefix = ("\n".join(base) + "\n").encode("utf-8")
        self.assertEqual(BASE_ASSET_SHA256, hashlib.sha256(prefix).hexdigest())
        self.assertTrue(self.asset_bytes.endswith(b"\n"))

    def test_all_useful_context_forms_are_migrated_in_source_order(self) -> None:
        expected = self.expected_context_migrations()
        self.assertEqual(EXPECTED_CONTEXT_MIGRATIONS, len(expected))
        migrated = self.asset_words[EXPECTED_BASE_ENTRIES:EXPECTED_BASE_ENTRIES + EXPECTED_CONTEXT_MIGRATIONS]
        self.assertEqual(expected, migrated)
        self.assertIn("الأيام", migrated)

    def test_both_batches_are_exact_and_appended_without_reordering(self) -> None:
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_PER_BATCH, len(self.article_words_1))
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_PER_BATCH, len(self.article_words_2))
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_PER_BATCH, len(self.review_words_2))
        batch_1_start = EXPECTED_BASE_ENTRIES + EXPECTED_CONTEXT_MIGRATIONS
        batch_2_start = batch_1_start + EXPECTED_ARTICLE_ENTRIES_PER_BATCH
        self.assertEqual(self.article_words_1, self.asset_words[batch_1_start:batch_2_start])
        self.assertEqual(self.article_words_2, self.asset_words[batch_2_start:])
        self.assertEqual(self.article_words_2, self.review_words_2)
        self.assertEqual(EXPECTED_TOTAL_ENTRIES, len(self.asset_words))
        identities = [self.normalize(word) for word in self.asset_words]
        self.assertEqual(len(self.asset_words), len(set(identities)))
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_PER_BATCH, self.manifest_2["new_entries"])
        self.assertEqual(EXPECTED_TOTAL_ENTRIES, self.manifest_2["after_core_entries"])
        self.assertEqual("originally authored Modern Standard Arabic articles; no external article text used",
                         self.manifest_2["source_type"])
        self.assertGreater(self.manifest_2["forms_with_initial_al"], 0)
        self.assertGreater(self.manifest_2["forms_with_conjunction_waw"], 0)

    def test_waw_and_definite_article_are_saved_as_distinct_flat_forms(self) -> None:
        available = {self.normalize(word) for word in ("الكتاب", "والكتاب")}
        base, variants = self.build_family("والكتاب", available, self.normalize, self.is_arabic_word)
        self.assertEqual("كتاب", base)
        self.assertEqual({self.normalize(word) for word in ("كتاب", "الكتاب", "وكتاب", "والكتاب")},
                         set(variants))
        fixed_base, fixed_variants = self.build_family("الآن", set(), self.normalize, self.is_arabic_word)
        self.assertEqual("الآن", fixed_base)
        self.assertEqual({self.normalize("الآن")}, set(fixed_variants))

    def test_all_new_entries_pass_the_local_exclusion_filter(self) -> None:
        blocked = self.blocklist_utils.load_blocked_word_keys()
        fragments = self.blocklist_utils.load_blocked_fragment_keys()
        new_words = self.asset_words[EXPECTED_BASE_ENTRIES:]
        excluded_count = sum(
            self.blocklist_utils.is_excluded_word(word, blocked, fragments)
            for word in new_words
        )
        self.assertEqual(0, excluded_count, f"{excluded_count} new entries are excluded")


if __name__ == "__main__":
    unittest.main()
