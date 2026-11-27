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
AUTHORED_EXPANSION_4 = ROOT / "tools/data/arabic_authored_vocabulary_expansion_batch_04.txt.gz"
AUTHORED_MANIFEST_4 = ROOT / "tools/data/arabic_authored_vocabulary_sources_batch_04_2026-11.json"
REVIEW_TEXT_4 = ROOT / "tools/data/arabic_authored_vocabulary_expansion_batch_04_review.txt"
AUTHORED_EXPANSION_5 = ROOT / "tools/data/arabic_authored_vocabulary_expansion_batch_05.txt.gz"
AUTHORED_MANIFEST_5 = ROOT / "tools/data/arabic_authored_vocabulary_sources_batch_05_2026-11.json"
REVIEW_TEXT_5 = ROOT / "tools/data/arabic_authored_vocabulary_expansion_batch_05_review.txt"
AUTHORED_ARTICLES_DIR_4 = ROOT / "tools/data/arabic_authored_articles_batch_04"
AUTHORED_EXPANSION_6 = ROOT / "tools/data/arabic_authored_vocabulary_expansion_batch_06.txt.gz"
AUTHORED_MANIFEST_6 = ROOT / "tools/data/arabic_authored_vocabulary_sources_batch_06_2026-11.json"
REVIEW_TEXT_6 = ROOT / "tools/data/arabic_authored_vocabulary_expansion_batch_06_review.txt"
AUTHORED_ARTICLES_DIR_5 = ROOT / "tools/data/arabic_authored_articles_batch_05"
EXPECTED_SOURCE_ENTRIES = 18_434
RAW_BASE_ENTRIES = 18_746
EXPECTED_BASE_ENTRIES = 18_742
EXPECTED_BASE_DUPLICATES_REMOVED = 4
EXPECTED_CONTEXT_MIGRATIONS = 12_080
EXPECTED_ARTICLE_ENTRIES_BATCH_01 = 9_339
EXPECTED_ARTICLE_ENTRIES_BATCH_02 = 9_922
EXPECTED_ARTICLE_ENTRIES_BATCH_03 = 296
EXPECTED_ARTICLE_ENTRIES_BATCH_04 = 828
EXPECTED_ARTICLE_ENTRIES_BATCH_05 = 8_793
EXPECTED_REVIEWED_ADDITIONS = 38_758
EXPECTED_AUDIT_REMOVALS = 1_063
EXPECTED_TOTAL_ENTRIES_THROUGH_BATCH_03 = (
    EXPECTED_BASE_ENTRIES + EXPECTED_CONTEXT_MIGRATIONS
    + EXPECTED_ARTICLE_ENTRIES_BATCH_01 + EXPECTED_ARTICLE_ENTRIES_BATCH_02
    + EXPECTED_ARTICLE_ENTRIES_BATCH_03
)
EXPECTED_TOTAL_ENTRIES_BEFORE_BATCH_05 = (
    EXPECTED_TOTAL_ENTRIES_THROUGH_BATCH_03 + EXPECTED_ARTICLE_ENTRIES_BATCH_04
)
EXPECTED_TOTAL_ENTRIES_THROUGH_BATCH_05 = (
    EXPECTED_TOTAL_ENTRIES_BEFORE_BATCH_05 + EXPECTED_ARTICLE_ENTRIES_BATCH_05
)
EXPECTED_ARTICLE_ENTRIES_BATCH_06 = 10_000
EXPECTED_TOTAL_ENTRIES = EXPECTED_TOTAL_ENTRIES_THROUGH_BATCH_05 + EXPECTED_ARTICLE_ENTRIES_BATCH_06
BASE_ASSET_SHA256 = "81ef35c5e894f70f9be1de36c269cd9fac3a94462e307095765af2182b862a9d"


class ArabicSuggestionAssetTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        sys.dont_write_bytecode = True
        sys.path.insert(0, str(ROOT / "tools"))
        from build_arabic_article_vocabulary import clean_surface, is_arabic_word, normalize_suggestion
        from build_arabic_authored_vocabulary import choose_attested_surface_forms, rank_attested_forms
        import blocklist_utils

        cls.clean_surface = staticmethod(clean_surface)
        cls.is_arabic_word = staticmethod(is_arabic_word)
        cls.normalize = staticmethod(normalize_suggestion)
        cls.choose_attested_surface_forms = staticmethod(choose_attested_surface_forms)
        cls.rank_attested_forms = staticmethod(rank_attested_forms)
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
        with gzip.open(AUTHORED_EXPANSION_4, "rt", encoding="utf-8") as expansion:
            cls.article_words_4 = expansion.read().splitlines()
        cls.manifest_4 = json.loads(AUTHORED_MANIFEST_4.read_text(encoding="utf-8"))
        cls.review_words_4 = REVIEW_TEXT_4.read_text(encoding="utf-8").splitlines()
        with gzip.open(AUTHORED_EXPANSION_5, "rt", encoding="utf-8") as expansion:
            cls.article_words_5 = expansion.read().splitlines()
        cls.manifest_5 = json.loads(AUTHORED_MANIFEST_5.read_text(encoding="utf-8"))
        cls.review_words_5 = REVIEW_TEXT_5.read_text(encoding="utf-8").splitlines()
        with gzip.open(AUTHORED_EXPANSION_6, "rt", encoding="utf-8") as expansion:
            cls.article_words_6 = expansion.read().splitlines()
        cls.manifest_6 = json.loads(AUTHORED_MANIFEST_6.read_text(encoding="utf-8"))
        cls.review_words_6 = REVIEW_TEXT_6.read_text(encoding="utf-8").splitlines()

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

    def test_single_literal_attestation_is_eligible_for_ranking(self) -> None:
        surface = "والكتاب"
        identity = self.normalize(surface)
        ranked = self.rank_attested_forms(
            {identity: surface},
            {identity: {"one-article-section"}},
            {identity: {"one-topic"}},
            Counter({identity: 1}),
        )
        self.assertEqual([identity], [row[4] for row in ranked])
        self.assertEqual(surface, ranked[0][3])

    def test_all_batches_are_exact_and_appended_without_reordering(self) -> None:
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_01, len(self.article_words_1))
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_02, len(self.article_words_2))
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_03, len(self.article_words_3))
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_04, len(self.article_words_4))
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_05, len(self.article_words_5))
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_06, len(self.article_words_6))
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_02, len(self.review_words_2))
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_03, len(self.review_words_3))
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_04, len(self.review_words_4))
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_05, len(self.review_words_5))
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_06, len(self.review_words_6))
        batch_1_start = EXPECTED_BASE_ENTRIES + EXPECTED_CONTEXT_MIGRATIONS
        batch_1_end = batch_1_start + EXPECTED_ARTICLE_ENTRIES_BATCH_01
        batch_2_end = batch_1_end + EXPECTED_ARTICLE_ENTRIES_BATCH_02
        batch_3_end = batch_2_end + EXPECTED_ARTICLE_ENTRIES_BATCH_03
        batch_4_end = batch_3_end + EXPECTED_ARTICLE_ENTRIES_BATCH_04
        batch_5_end = batch_4_end + EXPECTED_ARTICLE_ENTRIES_BATCH_05
        batch_6_end = batch_5_end + EXPECTED_ARTICLE_ENTRIES_BATCH_06
        self.assertEqual(self.article_words_1, self.asset_words[batch_1_start:batch_1_end])
        self.assertEqual(self.article_words_2, self.asset_words[batch_1_end:batch_2_end])
        self.assertEqual(self.article_words_3, self.asset_words[batch_2_end:batch_3_end])
        self.assertEqual(self.article_words_4, self.asset_words[batch_3_end:batch_4_end])
        self.assertEqual(self.article_words_5, self.asset_words[batch_4_end:batch_5_end])
        self.assertEqual(self.article_words_6, self.asset_words[batch_5_end:batch_6_end])
        self.assertEqual(self.article_words_2, self.review_words_2)
        self.assertEqual(self.article_words_3, self.review_words_3)
        self.assertEqual(self.article_words_4, self.review_words_4)
        self.assertEqual(self.article_words_5, self.review_words_5)
        self.assertEqual(self.article_words_6, self.review_words_6)
        self.assertEqual(EXPECTED_TOTAL_ENTRIES_BEFORE_BATCH_05, batch_4_end)
        self.assertEqual(EXPECTED_TOTAL_ENTRIES, len(self.asset_words))
        identities = [self.normalize(word) for word in self.asset_words]
        self.assertEqual(len(self.asset_words), len(set(identities)))

        manifest_3 = self.manifest_3
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_03, manifest_3["new_entries"])
        self.assertEqual(EXPECTED_TOTAL_ENTRIES_THROUGH_BATCH_03, manifest_3["after_core_entries"])
        self.assertTrue(manifest_3["source_attested_surface_forms_only"])
        self.assertEqual(0, manifest_3["generated_prefix_or_article_variants"])
        self.assertEqual(18, manifest_3["source_file_count"])
        source_surfaces_3: set[str] = set()
        for record in manifest_3["source_files"]:
            source_path = AUTHORED_ARTICLES_DIR_3 / record["source_file"]
            self.assertTrue(source_path.is_file())
            source_surfaces_3.update(re.findall(
                r"[\u0621-\u063a\u0641-\u064a\u066e-\u06d3\u06fa-\u06fc\u0750-\u077f\u08a0-\u08ff]+",
                source_path.read_text(encoding="utf-8"),
            ))
        self.assertTrue(set(self.article_words_3).issubset(source_surfaces_3))

        manifest_4 = self.manifest_4
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_04, manifest_4["new_entries"])
        self.assertEqual(EXPECTED_TOTAL_ENTRIES_BEFORE_BATCH_05, manifest_4["after_core_entries"])
        self.assertTrue(manifest_4["source_attested_surface_forms_only"])
        source_surfaces_4: set[str] = set()
        for record in manifest_4["source_files"]:
            source_path = AUTHORED_ARTICLES_DIR_4 / record["source_file"]
            self.assertTrue(source_path.is_file())
            source_surfaces_4.update(re.findall(
                r"[\u0621-\u063a\u0641-\u064a\u066e-\u06d3\u06fa-\u06fc\u0750-\u077f\u08a0-\u08ff]+",
                source_path.read_text(encoding="utf-8"),
            ))
        self.assertTrue(set(self.article_words_4).issubset(source_surfaces_4))

        manifest_5 = self.manifest_5
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_05, manifest_5["new_entries"])
        self.assertEqual(EXPECTED_TOTAL_ENTRIES_THROUGH_BATCH_05, manifest_5["after_core_entries"])
        self.assertTrue(manifest_5["source_attested_surface_forms_only"])
        self.assertEqual(1, manifest_5["minimum_literal_source_occurrences"])
        self.assertEqual(1, manifest_5["minimum_distinct_source_sections"])
        self.assertEqual(0, manifest_5["generated_prefix_or_article_variants"])
        self.assertEqual(44, manifest_5["source_file_count"])
        source_surfaces_5: set[str] = set()
        for record in manifest_5["source_files"]:
            source_path = AUTHORED_ARTICLES_DIR_4 / record["source_file"]
            self.assertTrue(source_path.is_file())
            source_surfaces_5.update(re.findall(
                r"[\u0621-\u063a\u0641-\u064a\u066e-\u06d3\u06fa-\u06fc\u0750-\u077f\u08a0-\u08ff]+",
                source_path.read_text(encoding="utf-8"),
            ))
        self.assertTrue(set(self.article_words_5).issubset(source_surfaces_5))

        manifest_6 = self.manifest_6
        self.assertEqual(EXPECTED_TOTAL_ENTRIES_THROUGH_BATCH_05, manifest_6["before_core_entries"])
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_06, manifest_6["new_entries"])
        self.assertEqual(EXPECTED_TOTAL_ENTRIES, manifest_6["after_core_entries"])
        self.assertTrue(manifest_6["source_attested_surface_forms_only"])
        self.assertEqual(1, manifest_6["minimum_literal_source_occurrences"])
        self.assertEqual(0, manifest_6["generated_prefix_or_article_variants"])
        self.assertEqual(97, manifest_6["source_file_count"])
        source_surfaces_6: set[str] = set()
        for record in manifest_6["source_files"]:
            source_path = AUTHORED_ARTICLES_DIR_5 / record["source_file"]
            self.assertTrue(source_path.is_file())
            source_surfaces_6.update(re.findall(
                r"[\u0621-\u063a\u0641-\u064a\u066e-\u06d3\u06fa-\u06fc\u0750-\u077f\u08a0-\u08ff]+",
                source_path.read_text(encoding="utf-8"),
            ))
        self.assertTrue(set(self.article_words_6).issubset(source_surfaces_6))

        audit = self.manifest_2["post_audit"]
        self.assertEqual(EXPECTED_REVIEWED_ADDITIONS, audit["reviewed_entries"])
        self.assertEqual(EXPECTED_AUDIT_REMOVALS, audit["removed_entries"])
        self.assertEqual(EXPECTED_ARTICLE_ENTRIES_BATCH_02, audit["retained_batch_entries"])
        self.assertEqual(
            EXPECTED_TOTAL_ENTRIES_THROUGH_BATCH_03 - EXPECTED_ARTICLE_ENTRIES_BATCH_03,
            audit["final_core_entries"],
        )
        self.assertEqual("originally authored Modern Standard Arabic articles; no external article text used",
                         self.manifest_2["source_type"])
        self.assertFalse(self.manifest_2.get("source_text_available_for_audit", True))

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
