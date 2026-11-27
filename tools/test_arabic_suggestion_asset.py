#!/usr/bin/env python3
"""Regression checks for the unified Arabic suggestions vocabulary."""
from __future__ import annotations

import gzip
import hashlib
from pathlib import Path
import sys
import unittest

ROOT = Path(__file__).resolve().parents[1]
ASSET = ROOT / "app/src/main/assets/suggestion_words_ar.txt"
SOURCE = ROOT / "tools/data/arabic_suggestions_expanded.txt.gz"
CONTEXT_SOURCE = ROOT / "app/src/main/assets/suggestion_words_ar_corpus.txt"
ARTICLE_EXPANSION = ROOT / "tools/data/arabic_article_vocabulary_expansion.txt.gz"
EXPECTED_SOURCE_ENTRIES = 18_758
EXPECTED_BASE_ENTRIES = 19_070
EXPECTED_CONTEXT_MIGRATIONS = 12_080
EXPECTED_ARTICLE_ENTRIES = 10_000
EXPECTED_TOTAL_ENTRIES = EXPECTED_BASE_ENTRIES + EXPECTED_CONTEXT_MIGRATIONS + EXPECTED_ARTICLE_ENTRIES
BASE_ASSET_SHA256 = "367c66070d2d2c64600ed486f82623007affebb1ded296b6243e577913c45eb8"


class ArabicSuggestionAssetTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        sys.dont_write_bytecode = True
        sys.path.insert(0, str(ROOT / "tools"))
        from build_arabic_article_vocabulary import clean_surface, is_arabic_word, normalize_suggestion
        import blocklist_utils

        cls.clean_surface = staticmethod(clean_surface)
        cls.is_arabic_word = staticmethod(is_arabic_word)
        cls.normalize = staticmethod(normalize_suggestion)
        cls.blocklist_utils = blocklist_utils
        cls.asset_bytes = ASSET.read_bytes()
        cls.asset_words = cls.asset_bytes.decode("utf-8").splitlines()
        cls.context_words = CONTEXT_SOURCE.read_text(encoding="utf-8").splitlines()
        with gzip.open(SOURCE, "rt", encoding="utf-8") as source:
            cls.source_words = source.read().splitlines()
        with gzip.open(ARTICLE_EXPANSION, "rt", encoding="utf-8") as expansion:
            cls.article_words = expansion.read().splitlines()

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

    def test_original_entries_and_order_are_preserved_before_additions(self) -> None:
        self.assertEqual(EXPECTED_SOURCE_ENTRIES, len(self.source_words))
        self.assertEqual(EXPECTED_SOURCE_ENTRIES, len(set(self.source_words)))
        self.assertGreaterEqual(len(self.asset_words), EXPECTED_BASE_ENTRIES)
        self.assertEqual(self.source_words, self.asset_words[EXPECTED_BASE_ENTRIES - EXPECTED_SOURCE_ENTRIES:EXPECTED_BASE_ENTRIES])
        original_prefix = ("\n".join(self.asset_words[:EXPECTED_BASE_ENTRIES]) + "\n").encode("utf-8")
        self.assertEqual(BASE_ASSET_SHA256, hashlib.sha256(original_prefix).hexdigest())
        self.assertTrue(self.asset_bytes.endswith(b"\n"))

    def test_all_useful_context_forms_are_migrated_in_source_order(self) -> None:
        expected = self.expected_context_migrations()
        self.assertEqual(EXPECTED_CONTEXT_MIGRATIONS, len(expected))
        migrated = self.asset_words[EXPECTED_BASE_ENTRIES:EXPECTED_BASE_ENTRIES + EXPECTED_CONTEXT_MIGRATIONS]
        self.assertEqual(expected, migrated)
        self.assertIn("الأيام", migrated)

    def test_article_batch_has_exact_size_and_no_normalized_collisions(self) -> None:
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES, len(self.article_words))
        self.assertEqual(self.article_words, self.asset_words[-EXPECTED_ARTICLE_ENTRIES:])
        self.assertEqual(EXPECTED_TOTAL_ENTRIES, len(self.asset_words))
        self.assertEqual(len(self.asset_words), len(set(self.asset_words)))
        old_identities = {self.normalize(word) for word in self.asset_words[:EXPECTED_BASE_ENTRIES + EXPECTED_CONTEXT_MIGRATIONS]}
        article_identities = [self.normalize(word) for word in self.article_words]
        self.assertEqual(len(article_identities), len(set(article_identities)))
        self.assertTrue(old_identities.isdisjoint(article_identities))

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
