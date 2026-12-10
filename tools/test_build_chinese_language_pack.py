import gzip
import io
import json
import unittest
import zipfile
from pathlib import Path

import msgpack

from tools import build_chinese_language_pack as builder


def fixture_sources():
    cedict = """的|的|de5
了|了|le5
们|們|men5
个|個|ge4
本|本|ben3
你|你|ni3
好|好|hao3
你好|你好|ni3 hao3
学生|學生|xue2 sheng1
我们|我們|wo3 men5
我们的|我們的|wo3 men5 de5
他们的|他們的|ta1 men5 de5
一本书|一本書|yi1 ben3 shu1
一个人|一個人|yi1 ge4 ren2
一杯水|一杯水|yi1 bei1 shui3
低频词|低頻詞|di1 pin2 ci2
""".encode("utf-8")
    readings = {
        "的": "de5", "了": "le5", "们": "men5", "個": "ge4", "个": "ge4",
        "本": "ben3", "你": "ni3", "好": "hao3", "学": "xue2", "生": "sheng1",
        "我": "wo3", "他": "ta1", "們": "men5", "书": "shu1", "人": "ren2",
        "一": "yi1", "杯": "bei1", "水": "shui3", "低": "di1", "频": "pin2", "词": "ci2",
    }
    reading_lines = []
    for character, pinyin in readings.items():
        reading_lines.append(f"U+{ord(character):04X}\tkMandarin\t{pinyin}\n")
        reading_lines.append(f"U+{ord(character):04X}\tkTGHZ2013\t1\n")
    unihan_stream = io.BytesIO()
    with zipfile.ZipFile(unihan_stream, "w") as archive:
        archive.writestr("Unihan_Readings.txt", "".join(reading_lines))
        archive.writestr("Unihan_Variants.txt", "")

    buckets = [[] for _ in range(602)]
    for rank, word in enumerate(("你好", "学生", "你", "的", "了", "们", "个", "本", "我们", "我们的", "一本书", "一个人", "一杯水")):
        buckets[rank].append(word)
    buckets[601].append("低频词")
    packed = [{"format": "cB", "version": 1}, *buckets]
    wordfreq_stream = io.BytesIO()
    with gzip.GzipFile(fileobj=wordfreq_stream, mode="wb", mtime=0) as zipped:
        zipped.write(msgpack.packb(packed, use_bin_type=True))
    return cedict, wordfreq_stream.getvalue(), unihan_stream.getvalue()


class ChinesePackTest(unittest.TestCase):
    def build(self, minimum_multi_word_words=2):
        return builder.build_payloads(
            *fixture_sources(),
            minimum_multi_word_words=minimum_multi_word_words,
            blocked_words=set(),
        )

    def test_pinyin_normalization_keeps_tones_and_umlaut_forms(self):
        self.assertEqual("nv3", builder.normalize_pinyin_syllable("nǚ"))
        self.assertEqual("nv3", builder.normalize_pinyin_syllable("nu:3"))
        self.assertEqual("ma5", builder.normalize_pinyin_syllable("ma"))
        self.assertIsNone(builder.normalize_pinyin_syllable("mǎ4"))

    def test_parse_cedict_reads_word_level_hanzi_and_pinyin_alignments(self):
        data = """##nameCC-CEDICT
乐|樂|le4|happy
行|xing2|to go
你好|你好|ni3 hao3|hello
""".encode()
        self.assertEqual(
            [("乐", "樂", "le4"), ("行", "行", "xing2"), ("你好", "你好", "ni3 hao3")],
            builder.parse_cedict(data),
        )

    def test_independent_particles_and_classifiers_remain_but_grammatical_phrases_are_excluded(self):
        payload = self.build()
        words = payload["chinese_words.txt"].decode().splitlines()
        rows = [tuple(line.split("\t")) for line in payload["chinese_pinyin.tsv"].decode().splitlines()]
        self.assertTrue({"的", "了", "们", "个", "本"}.issubset(words))
        self.assertTrue({"你好", "学生", "我们"}.issubset(words))
        self.assertFalse({"我们的", "他们的", "一本书", "一个人", "一杯水", "低频词"}.intersection(words))
        self.assertIn(("你好", "ni3 hao3"), rows)
        self.assertIn(("的", "de5"), rows)
        self.assertIn(("个", "ge4"), rows)
        self.assertEqual(len(words), len(set(words)))
        self.assertEqual(len(rows), len(set(rows)))
        self.assertTrue(all(builder._is_han(word) for word in words))

    def test_frequency_order_is_deterministic_and_manifest_documents_coverage_sources_and_licenses(self):
        payload = self.build()
        words = payload["chinese_words.txt"].decode().splitlines()
        manifest = json.loads(payload["manifest.json"])
        self.assertLess(words.index("你好"), words.index("学生"))
        self.assertEqual(words, self.build()["chinese_words.txt"].decode().splitlines())
        self.assertEqual("Chinese (Simplified)", manifest["language"])
        self.assertEqual(3, len(manifest["sources"]))
        self.assertEqual("2026-10-31", manifest["sources"][0]["snapshot"])
        self.assertEqual(2, manifest["selection"]["target_multi_character_words"])
        self.assertEqual("Unicode-3.0", manifest["sources"][2]["license"])
        self.assertIn("NOTICE-WORDFREQ.md", payload)
        self.assertIn("NOTICE-WORDFREQ.md", manifest["licenses"])
        self.assertNotIn("NOTICE-WORDFREQ.md", manifest["files"])
        notice = payload["NOTICE-WORDFREQ.md"].decode()
        self.assertIn("Robyn Speer", notice)
        self.assertIn("SUBTLEX", notice)
        self.assertEqual(builder.sha256(payload["chinese_words.txt"]), manifest["files"]["chinese_words.txt"]["sha256"])
        self.assertEqual(len(words), manifest["files"]["chinese_words.txt"]["entries"])

    def test_production_build_fails_closed_when_frequency_join_cannot_reach_coverage_target(self):
        with self.assertRaisesRegex(ValueError, "at least 20000 are required"):
            builder.build_payloads(*fixture_sources(), blocked_words=set())

    def test_wordfreq_bucket_weighting_remains_stable_for_character_fallback_order(self):
        frequencies = builder.wordfreq_character_frequencies({"妈": 0, "妈好": 100})
        self.assertAlmostEqual(1.1, frequencies["妈"])
        self.assertAlmostEqual(0.1, frequencies["好"])

    def test_invalid_unihan_archives_and_source_checksums_are_rejected(self):
        with self.assertRaises(ValueError):
            builder.parse_unihan(b"not a zip")
        with self.assertRaises(ValueError):
            builder._checked(b"wrong", builder.CEDICT_SHA256, "test", 1)


if __name__ == "__main__":
    unittest.main()
