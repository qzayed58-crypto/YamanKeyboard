#!/usr/bin/env python3
"""Regression checks for the Arabic vocabulary bundled for suggestions."""
from __future__ import annotations

import gzip
from pathlib import Path
import sys
import unittest

ROOT = Path(__file__).resolve().parents[1]
ASSET = ROOT / "app/src/main/assets/suggestion_words_ar.txt"
SOURCE = ROOT / "tools/data/arabic_suggestions_expanded.txt.gz"
EXPECTED_SOURCE_ENTRIES = 18_758
EXPECTED_BASE_ENTRIES = 16272


class ArabicSuggestionAssetTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.asset_words = ASSET.read_text(encoding="utf-8").splitlines()
        with gzip.open(SOURCE, "rt", encoding="utf-8") as source:
            cls.source_words = source.read().splitlines()

    def test_full_source_is_appended_to_the_runtime_asset_in_order(self) -> None:
        self.assertEqual(EXPECTED_SOURCE_ENTRIES, len(self.source_words))
        self.assertEqual(EXPECTED_SOURCE_ENTRIES, len(set(self.source_words)))
        self.assertEqual(EXPECTED_BASE_ENTRIES + EXPECTED_SOURCE_ENTRIES, len(self.asset_words))
        self.assertEqual(len(self.asset_words), len(set(self.asset_words)))
        # Source tail in order, except exactly these user-decided spelling
        # corrections (2026-12-16 و review); any other tail diff fails.
        tail_diffs = {
            (source, asset)
            for source, asset in zip(
                self.source_words, self.asset_words[-EXPECTED_SOURCE_ENTRIES:]
            )
            if source != asset
        }
        self.assertEqual(
            {
                ("وأيضا", "وأيضاً"),
                ("واحدا", "واحد"),
                ("وخصوصا", "وخصوصاً"),
                ("واعدة", "وأعده"),
                ("وحاليا", "وحالياً"),
                ("واب", "وأب"),
                ("وفعلا", "وفعلاً"),
                ("وٱلعملين", "والعالمين"),
            },
            tail_diffs,
        )
        self.assertTrue(ASSET.read_bytes().endswith(b"\n"))

    def test_source_entries_pass_the_local_complete_word_filter(self) -> None:
        sys.dont_write_bytecode = True
        sys.path.insert(0, str(ROOT / "tools"))
        import blocklist_utils

        blocked = blocklist_utils.load_blocked_word_keys()
        excluded_count = sum(
            blocklist_utils.is_blocklisted_word(word, blocked)
            for word in self.source_words
        )
        self.assertEqual(0, excluded_count, f"{excluded_count} source entries are excluded")


if __name__ == "__main__":
    unittest.main()
