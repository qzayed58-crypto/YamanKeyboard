import unittest
import json

from tools.build_japanese_inflections import build_inflections
from tools.build_japanese_language_pack import valid_japanese_reading, valid_japanese_word


def katakana(text):
    return "".join(chr(ord(char) + 0x60) if "ぁ" <= char <= "ゖ" else char for char in text)


def source_for(entries):
    words = []
    rows = []
    for entry in entries:
        reading, word, pos, *flags = entry
        common_reading = flags[0] if flags else True
        common_surface = flags[1] if len(flags) > 1 else True
        rows.append(f"{reading}\t{word}")
        words.append({
            "kanji": [{"common": common_surface, "text": word}],
            "kana": [{"common": common_reading, "text": katakana(reading), "appliesToKanji": [word]}],
            "sense": [{"partOfSpeech": [pos], "appliesToKanji": ["*"], "appliesToKana": ["*"]}],
        })
    return ("\n".join(rows) + "\n").encode(), {"words": words}


class JapaneseInflectionGenerationTests(unittest.TestCase):
    def setUp(self):
        self.rows, self.source = source_for([
            ("かく", "書く", "v5k"),
            ("はなす", "話す", "v5s"),
            ("まつ", "待つ", "v5t"),
            ("よむ", "読む", "v5m"),
            ("たべる", "食べる", "v1"),
            ("する", "する", "vs"),
            ("くる", "来る", "vk"),
            ("たかい", "高い", "adj-i"),
            ("いい", "いい", "adj-ix"),
            ("しずか", "静か", "adj-na"),
            ("しんずる", "信ずる", "vz"),
            ("ある", "有る", "v5r-i"),
        ])
        self.generated, self.stats = build_inflections(self.rows, json.dumps(self.source, ensure_ascii=False).encode(),
                                                       blocked_words=set(), verify_source=False)
        self.pairs = {tuple(row.split("\t")) for row in self.generated.decode().splitlines()}

    def test_common_godan_forms_without_spoken_contractions(self):
        expected = {
            ("かかない", "書かない"), ("かいた", "書いた"), ("かいて", "書いて"),
            ("かきます", "書きます"), ("かける", "書ける"), ("かけない", "書けない"),
            ("はなして", "話して"), ("まって", "待って"),
            ("よんで", "読んで"), ("よんでいます", "読んでいます"),
        }
        self.assertTrue(expected.issubset(self.pairs))
        self.assertNotIn(("まっちゃう", "待っちゃう"), self.pairs)
        self.assertNotIn(("よんでる", "読んでる"), self.pairs)

    def test_ichidan_suru_and_kuru_forms(self):
        expected = {
            ("たべない", "食べない"), ("たべました", "食べました"), ("たべている", "食べている"),
            ("たべられる", "食べられる"), ("たべられない", "食べられない"),
            ("たべさせる", "食べさせる"), ("たべたい", "食べたい"),
            ("しない", "しない"), ("しました", "しました"), ("している", "している"),
            ("きます", "来ます"), ("こない", "来ない"), ("きた", "来た"),
            ("くれば", "来れば"), ("こい", "来い"), ("こられる", "来られる"),
            ("しんじる", "信じる"), ("しんじない", "信じない"),
        }
        self.assertTrue(expected.issubset(self.pairs))
        self.assertNotIn(("たべれる", "食べれる"), self.pairs)

    def test_adjectives_and_irregular_ある(self):
        expected = {
            ("たかくない", "高くない"), ("たかかった", "高かった"), ("たかそう", "高そう"),
            ("よくない", "よくない"), ("しずかです", "静かです"), ("しずかではない", "静かではない"),
            ("ない", "ない"), ("なかった", "なかった"), ("あった", "有った"),
        }
        self.assertTrue(expected.issubset(self.pairs))
        self.assertNotIn(("しずかじゃない", "静かじゃない"), self.pairs)

    def test_outputs_are_japanese_pair_rows_and_deterministic(self):
        again, stats = build_inflections(self.rows, json.dumps(self.source, ensure_ascii=False).encode(),
                                         blocked_words=set(), verify_source=False)
        self.assertEqual(self.generated, again)
        self.assertEqual(self.stats, stats)
        self.assertEqual(len(self.pairs), stats["generated_reading_word_pairs"])
        self.assertTrue(all(len(pair) == 2 and valid_japanese_reading(pair[0]) and valid_japanese_word(pair[1]) for pair in self.pairs))
        self.assertEqual(0, stats["missing_pos_pairs"])

    def test_optional_origins_keep_base_form_and_generation_order(self):
        origins = []
        generated, stats = build_inflections(
            self.rows,
            json.dumps(self.source, ensure_ascii=False).encode(),
            blocked_words=set(),
            verify_source=False,
            origins_output=origins,
        )

        self.assertEqual(self.generated, generated)
        self.assertIn(("かく", "書く", "かかない", "書かない", 0), origins)
        self.assertIn(("たべる", "食べる", "たべない", "食べない", 0), origins)
        self.assertEqual(len(origins), stats["origin_records"])

    def test_inflections_use_most_frequent_reading_for_each_written_word(self):
        readings, source = source_for([
            ("ねぶる", "眠る", "v5r", False, True),
            ("ねむる", "眠る", "v5r", True, True),
            ("にくい", "悪い", "adj-i", True, False),
            ("わるい", "悪い", "adj-i", True, True),
        ])
        generated, stats = build_inflections(
            readings,
            json.dumps(source, ensure_ascii=False).encode(),
            blocked_words=set(),
            reading_ranks={"ねむる": 20, "ねぶる": 10, "にくい": 1, "わるい": 20},
            verify_source=False,
        )
        pairs = {tuple(row.split("\t")) for row in generated.decode().splitlines()}

        self.assertIn(("ねむらない", "眠らない"), pairs)
        self.assertNotIn(("ねぶらない", "眠らない"), pairs)
        self.assertIn(("わるく", "悪く"), pairs)
        self.assertNotIn(("にくく", "悪く"), pairs)
        self.assertEqual(2, stats["primary_reading_pairs"])
        self.assertEqual(2, stats["secondary_reading_pairs_skipped_for_inflection_generation"])
        self.assertEqual(2, stats["primary_readings_reordered_from_source_order"])
        self.assertEqual(2, stats["primary_readings_selected_from_common_pairs"])


if __name__ == "__main__":
    unittest.main()
