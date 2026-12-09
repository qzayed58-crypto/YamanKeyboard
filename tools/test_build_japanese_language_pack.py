from __future__ import annotations

import gzip
import json
import unittest

import msgpack

from tools.build_japanese_language_pack import (
    READINGS_FILE,
    WORD_FILE,
    build_payloads,
    contains_kanji,
    katakana_to_hiragana,
    parse_jmdict_common_pairs,
    valid_japanese_reading,
    valid_japanese_word,
    wordfreq_ranks,
)


def wordfreq_fixture(*buckets: list[str]) -> bytes:
    packed = [{"format": "cB", "language": "ja", "version": 1}, *buckets]
    return gzip.compress(msgpack.packb(packed, use_bin_type=True), mtime=0)


class JapaneseLanguagePackTests(unittest.TestCase):
    def setUp(self) -> None:
        self.source = json.dumps({
            "metadata": {"source": "synthetic test fixture"},
            "words": [
                {
                    "kanji": [{"common": True, "text": "猫"}, {"common": False, "text": "貓"}],
                    "kana": [
                        {"common": True, "text": "ネコ", "appliesToKanji": ["猫"]},
                        {"common": False, "text": "ねこ", "appliesToKanji": ["猫"]},
                    ],
                    "sense": [{"gloss": ["must not be copied"]}],
                },
                {
                    "kanji": [{"common": True, "text": "犬"}],
                    "kana": [{"common": True, "text": "いぬ", "appliesToKanji": ["犬"]}],
                },
                {
                    "kanji": [],
                    "kana": [{"common": True, "text": "おはよう", "appliesToKanji": []}],
                },
                {
                    "kanji": [{"common": True, "text": "ＣＤプレーヤー"}],
                    "kana": [{"common": True, "text": "シーディープレーヤー", "appliesToKanji": ["ＣＤプレーヤー"]}],
                },
            ],
        }, ensure_ascii=False).encode("utf-8")
        self.attribution = b"Synthetic attribution fixture\n"
        self.source_license = b"Synthetic source license fixture\n"
        self.frequency = wordfreq_fixture(["犬"], ["猫"], ["いぬ", "ねこ", "おはよう"])

    def test_normalizes_katakana_readings_to_hiragana(self) -> None:
        self.assertEqual("ねこ", katakana_to_hiragana("ネコ"))
        self.assertEqual("ねこ", katakana_to_hiragana("ﾈｺ"))
        self.assertTrue(valid_japanese_reading("ねこ"))
        self.assertTrue(valid_japanese_reading("カタカナー"))
        self.assertFalse(valid_japanese_reading("猫"))
        self.assertFalse(valid_japanese_reading("ねこ1"))

    def test_keeps_only_common_japanese_forms_and_attested_pairs(self) -> None:
        pairs = parse_jmdict_common_pairs(self.source)
        pair_set = {(reading, surface) for reading, surface, _ in pairs}
        self.assertIn(("ねこ", "猫"), pair_set)
        self.assertIn(("いぬ", "犬"), pair_set)
        self.assertIn(("おはよう", "おはよう"), pair_set)
        self.assertIn(("しーでぃーぷれーやー", "シーディープレーヤー"), pair_set)
        self.assertNotIn(("ねこ", "貓"), pair_set)
        self.assertNotIn(("しーでぃーぷれーやー", "ＣＤプレーヤー"), pair_set)
        self.assertTrue(valid_japanese_word("日本語"))
        self.assertTrue(valid_japanese_word("カタカナ"))
        self.assertFalse(valid_japanese_word("CDプレーヤー"))
        self.assertFalse(valid_japanese_word("日本語!"))
        self.assertTrue(contains_kanji("日本語"))
        self.assertTrue(contains_kanji("食べる"))
        self.assertFalse(contains_kanji("おはよう"))
        self.assertFalse(contains_kanji("カタカナ"))

    def test_wildcard_applies_kana_readings_to_common_kanji_forms(self) -> None:
        source = json.dumps({"words": [{
            "kanji": [{"common": True, "text": "日本", "tags": []}],
            "kana": [
                {"common": True, "text": "にほん", "appliesToKanji": ["*"]},
                {"common": True, "text": "にっぽん", "appliesToKanji": ["*"]},
            ],
        }]}, ensure_ascii=False).encode("utf-8")

        pair_set = {(reading, surface) for reading, surface, _ in parse_jmdict_common_pairs(source)}

        self.assertIn(("にほん", "日本"), pair_set)
        self.assertIn(("にっぽん", "日本"), pair_set)
        self.assertNotIn(("にほん", "にほん"), pair_set)

    def test_wordfreq_uses_earlier_bucket_as_more_common(self) -> None:
        ranks = wordfreq_ranks(self.frequency)
        self.assertLess(ranks["犬"], ranks["猫"])
        self.assertEqual(0, ranks["犬"])

    def test_payload_is_ranked_and_exclusions_never_enter_output(self) -> None:
        payloads = build_payloads(
            self.source,
            self.attribution,
            self.source_license,
            self.frequency,
            blocked_words={"猫"},
            verify_source=False,
            minimum_pairs=0,
        )
        words = payloads[WORD_FILE].decode("utf-8").splitlines()
        readings = payloads[READINGS_FILE].decode("utf-8").splitlines()
        self.assertEqual(["犬"], words)
        self.assertEqual(["いぬ\t犬"], readings)
        self.assertNotIn("猫", payloads[WORD_FILE].decode("utf-8"))
        self.assertNotIn("ねこ", payloads[READINGS_FILE].decode("utf-8"))
        self.assertNotIn("おはよう", payloads[WORD_FILE].decode("utf-8"))
        self.assertNotIn("シーディープレーヤー", payloads[WORD_FILE].decode("utf-8"))
        self.assertNotIn(b"must not be copied", b"".join(payloads.values()))
        manifest = json.loads(payloads["manifest.json"])
        self.assertEqual(len(words), manifest["files"][WORD_FILE]["entries"])
        self.assertEqual(len(readings), manifest["files"][READINGS_FILE]["entries"])
        self.assertEqual("contains-at-least-one-kanji", manifest["base_surface_script_policy"])
        self.assertEqual(2, manifest["selection"]["excluded_candidate_surfaces_without_kanji"])
        self.assertNotIn("猫", payloads["manifest.json"].decode("utf-8"))

    def test_kana_only_surfaces_can_be_included_only_when_explicitly_requested(self) -> None:
        payloads = build_payloads(
            self.source,
            self.attribution,
            self.source_license,
            self.frequency,
            blocked_words=set(),
            verify_source=False,
            minimum_pairs=0,
            kanji_only=False,
        )
        words = payloads[WORD_FILE].decode("utf-8").splitlines()
        self.assertIn("おはよう", words)
        self.assertEqual("all-valid-Japanese-surfaces", json.loads(payloads["manifest.json"])["base_surface_script_policy"])

    def test_build_is_deterministic(self) -> None:
        args = (self.source, self.attribution, self.source_license, self.frequency)
        first = build_payloads(*args, blocked_words=set(), verify_source=False, minimum_pairs=0)
        second = build_payloads(*args, blocked_words=set(), verify_source=False, minimum_pairs=0)
        self.assertEqual(first, second)


if __name__ == "__main__":
    unittest.main()
