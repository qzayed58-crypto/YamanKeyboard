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
EXPECTED_BASE_ENTRIES = 16258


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
        # Source words in order, except exactly these user-decided spelling
        # corrections (2026-12-16 و review). Checked as an order-preserving
        # subsequence, not positionally: deletions/additions elsewhere shift
        # the base/tail boundary, so a positional zip would misalign and
        # report thousands of false diffs. Any other missing or reordered
        # source word fails.
        substitutions = {
            "وأيضا": "وأيضاً",
            "واحدا": "واحد",
            "وخصوصا": "وخصوصاً",
            "واعدة": "وأعده",
            "وحاليا": "وحالياً",
            "واب": "وأب",
            "وفعلا": "وفعلاً",
            "وٱلعملين": "والعالمين",
        }
        self.assertTrue(
            all(original in self.source_words for original in substitutions),
            "every documented substitution must come from the source",
        )
        self.assertTrue(
            all(
                original not in self.asset_words and replacement in self.asset_words
                for original, replacement in substitutions.items()
            ),
            "substituted originals must be gone and replacements present",
        )
        # User-ordered deletions (2026-12-16 و review): these source forms
        # were removed from the asset entirely; وبأليوم was corrected to
        # باليوم, which already existed, so it collapsed away.
        deletions = {
            "وات", "واعف", "وآكده", "وأنهما", "واس",
            "وبٱليوم", "وج", "ونال", "وول",
            # Later 2026-12-16 review (see Kotlin integration test).
            "وذروا", "وضوحا", "واضحا", "وثقت", "وحيدا", "وضعا",
            "واقعيا", "واقفا", "وانغ", "واتسون", "ويليام",
            "وبوركينا", "وجوليان", "ورزازات",
        }
        self.assertNotIn("", self.asset_words)
        self.assertTrue(
            all(word in self.source_words for word in deletions),
            "every documented deletion must come from the source",
        )
        self.assertTrue(
            all(word not in self.asset_words for word in deletions),
            "deleted forms must be absent from the asset",
        )
        self.assertIn("باليوم", self.asset_words)
        mapped_source_words = [
            substitutions.get(word, word)
            for word in self.source_words
            if word and word not in deletions
        ]
        asset_positions = {
            word: index for index, word in enumerate(self.asset_words)
        }
        last_position = -1
        missing_source_words = []
        for word in mapped_source_words:
            position = asset_positions.get(word)
            if position is None or position <= last_position:
                missing_source_words.append(word)
            else:
                last_position = position
        self.assertEqual(
            [],
            missing_source_words,
            "source words (with the 8 documented substitutions, minus the "
            "9 documented deletions and the empty entry) must appear "
            "in the asset in order",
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
            if word
        )
        self.assertEqual(0, excluded_count, f"{excluded_count} source entries are excluded")


if __name__ == "__main__":
    unittest.main()
