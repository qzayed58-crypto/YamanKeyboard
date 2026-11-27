#!/usr/bin/env python3
"""Regression checks for the unified Arabic suggestions vocabulary."""
from __future__ import annotations

import gzip
import hashlib
import json
import re
from collections import Counter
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
REVIEW_TEXT_2 = ROOT / "tools/data/arabic_authored_vocabulary_expansion_batch_02_review.txt"
AUTHORED_EXPANSION_3 = ROOT / "tools/data/arabic_authored_vocabulary_expansion_batch_03.txt.gz"
AUTHORED_MANIFEST_3 = ROOT / "tools/data/arabic_authored_vocabulary_sources_batch_03_2026-11.json"
REVIEW_TEXT_3 = ROOT / "tools/data/arabic_authored_vocabulary_expansion_batch_03_review.txt"
AUTHORED_ARTICLES_DIR_3 = ROOT / "tools/data/arabic_authored_articles_batch_03"
EXPECTED_SOURCE_ENTRIES = 18_434
RAW_BASE_ENTRIES = 18_746
EXPECTED_BASE_ENTRIES = 18_742
EXPECTED_BASE_DUPLICATES_REMOVED = 4
EXPECTED_CONTEXT_MIGRATIONS = 12_080
EXPECTED_ARTICLE_ENTRIES_BATCH_01 = 9_339
EXPECTED_ARTICLE_ENTRIES_BATCH_02 = 9_922
EXPECTED_ARTICLE_ENTRIES_BATCH_03 = 296
EXPECTED_REVIEWED_ADDITIONS = 38_758
EXPECTED_AUDIT_REMOVALS = 1_063
EXPECTED_TOTAL_ENTRIES = (EXPECTED_BASE_ENTRIES + EXPECTED_CONTEXT_MIGRATIONS +
                          EXPECTED_ARTICLE_ENTRIES_BATCH_01 + EXPECTED_ARTICLE_ENTRIES_BATCH_02 +
                          EXPECTED_ARTICLE_ENTRIES_BATCH_03)
BASE_ASSET_SHA256 = "81ef35c5e894f70f9be1de36c269cd9fac3a94462e307095765af2182b862a9d"


class ArabicSuggestionAssetTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        sys.dont_write_bytecode = True
        sys.path.insert(0, str(ROOT / "tools"))
        from build_arabic_article_vocabulary import clean_surface, is_arabic_word, normalize_suggestion
        from build_arabic_authored_vocabulary import choose_attested_surface_forms
        import blocklist_utils

        cls.clean_surface = staticmethod(clean_surface)
        cls.is_arabic_word = staticmethod(is_arabic_word)
        cls.normalize = staticmethod(normalize_suggestion)
        cls.choose_attested_surface_forms = staticmethod(choose_attested_surface_forms)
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
        with gzip.open(AUTHORED_EXPANSION_3, "rt", encoding="utf-8") as expansion:
            cls.article_words_3 = expansion.read().splitlines()
        cls.manifest_3 = json.loads(AUTHORED_MANIFEST_3.read_text(encoding="utf-8"))
        cls.review_words_3 = REVIEW_TEXT_3.read_text(encoding="utf-8").splitlines()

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

    def test_all_batches_are_exact_and_appended_without_reordering(self) -> None:
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_01, len(self.article_words_1))
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_02, len(self.article_words_2))
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_03, len(self.article_words_3))
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_02, len(self.review_words_2))
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_03, len(self.review_words_3))
        batch_1_start = EXPECTED_BASE_ENTRIES + EXPECTED_CONTEXT_MIGRATIONS
        batch_1_end = batch_1_start + EXPECTED_ARTICLE_ENTRIES_BATCH_01
        batch_2_end = batch_1_end + EXPECTED_ARTICLE_ENTRIES_BATCH_02
        batch_3_end = batch_2_end + EXPECTED_ARTICLE_ENTRIES_BATCH_03
        self.assertEqual(self.article_words_1, self.asset_words[batch_1_start:batch_1_end])
        self.assertEqual(self.article_words_2, self.asset_words[batch_1_end:batch_2_end])
        self.assertEqual(self.article_words_3, self.asset_words[batch_2_end:batch_3_end])
        self.assertEqual(self.article_words_2, self.review_words_2)
        self.assertEqual(self.article_words_3, self.review_words_3)
        self.assertEqual(EXPECTED_TOTAL_ENTRIES, len(self.asset_words))
        identities = [self.normalize(word) for word in self.asset_words]
        self.assertEqual(len(self.asset_words), len(set(identities)))
        manifest = self.manifest_3
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_03, manifest["new_entries"])
        self.assertEqual(EXPECTED_TOTAL_ENTRIES, manifest["after_core_entries"])
        self.assertTrue(manifest["source_attested_surface_forms_only"])
        self.assertEqual(0, manifest["generated_prefix_or_article_variants"])
        self.assertEqual(18, manifest["source_file_count"])
        source_surfaces: set[str] = set()
        for record in manifest["source_files"]:
            source_path = AUTHORED_ARTICLES_DIR_3 / record["source_file"]
            self.assertTrue(source_path.is_file())
            source_surfaces.update(re.findall(
                r"[\u0621-\u063a\u0641-\u064a\u066e-\u06d3\u06fa-\u06fc\u0750-\u077f\u08a0-\u08ff]+",
                source_path.read_text(encoding="utf-8"),
            ))
        self.assertTrue(set(self.article_words_3).issubset(source_surfaces))
        audit = self.manifest_2["post_audit"]
        self.assertEqual(EXPECTED_REVIEWED_ADDITIONS, audit["reviewed_entries"])
        self.assertEqual(EXPECTED_AUDIT_REMOVALS, audit["removed_entries"])
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_02, audit["retained_batch_entries"])
        self.assertEqual(EXPECTED_TOTAL_ENTRIES - EXPECTED_ARTICLE_ENTRIES_BATCH_03, audit["final_core_entries"])
        self.assertEqual("originally authored Modern Standard Arabic articles; no external article text used",
                         self.manifest_2["source_type"])
        self.assertFalse(self.manifest_2.get("source_text_available_for_audit", True))

    def test_generator_only_selects_literal_source_forms(self) -> None:
        surface = "والكتاب"
        identity = self.normalize(surface)
        forms = {identity: Counter({surface: 1})}
        blocked = self.blocklist_utils.load_blocked_word_keys()
        fragments = self.blocklist_utils.load_blocked_fragment_keys()
        selected = self.choose_attested_surface_forms(
            forms, set(), self.normalize, self.is_arabic_word,
            self.blocklist_utils, blocked, fragments,
        )
        self.assertEqual({identity: surface}, selected)
        self.assertNotIn(self.normalize("كتاب"), selected)
        self.assertNotIn(self.normalize("الكتاب"), selected)
        self.assertNotIn(self.normalize("وكتاب"), selected)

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
