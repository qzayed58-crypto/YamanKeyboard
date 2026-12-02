import gzip
import io
import json
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

import msgpack

from tools import build_chinese_language_pack as builder


CEDICT = """##nameCC-CEDICT
妈|媽|ma1|mother
吗|嗎|ma5|question particle
行|行|xing2|to go
行|行|hang2|profession
好|hao3|good
女|nu:3|woman
学校|學校|xue2 xiao4|school
坏|壞|huai4|bad
樂|le4|traditional-only fixture
㗎|gaa3|Cantonese-only fixture
""".encode("utf-8")


def wordfreq(words):
    buckets = []
    for word in words:
        buckets.append([word])
    raw = msgpack.packb([{"format": "cB", "version": 1}, *buckets], use_bin_type=True)
    return gzip.compress(raw, mtime=0)


def unihan_zip():
    readings = """# Unicode Unihan fixture
U+597D\tkMandarin\thǎo
U+597D\tkTGHZ2013\t1
U+5988\tkMandarin\tmā
U+5417\tkMandarin\tma
U+884C\tkMandarin\txíng háng
U+5973\tkMandarin\tnǚ
U+5B66\tkMandarin\txué
U+6821\tkMandarin\txiào
U+574F\tkMandarin\thuài
U+4E50\tkMandarin\tlè
U+4E50\tkTGHZ2013\t1
U+4E50\tkHanyuPinlu\tlè(100)
U+33CE\tkCantonese\tgaa3
""".encode("utf-8")
    variants = """# Unicode variant fixture
U+58DE\tkSimplifiedVariant\tU+574F
U+58DE\tkTraditionalVariant\tU+574F
U+6A02\tkSimplifiedVariant\tU+4E50
U+4E50\tkTraditionalVariant\tU+6A02
U+5B78\tkSimplifiedVariant\tU+5B66
U+5B66\tkTraditionalVariant\tU+5B78
""".encode("utf-8")
    buffer = io.BytesIO()
    with ZipFile(buffer, "w") as archive:
        archive.writestr("Unihan_Readings.txt", readings)
        archive.writestr("Unihan_Variants.txt", variants)
    return buffer.getvalue()


class ChinesePackTest(unittest.TestCase):
    def build(self, blocked_words=None):
        return builder.build_payloads(
            CEDICT,
            wordfreq(["学校", "好", "行", "妈", "吗", "女", "坏", "壞", "樂", "學校"]),
            unihan_zip(),
            blocked_words=set() if blocked_words is None else blocked_words,
        )

    def test_pinyin_normalization_and_numeric_tones(self):
        self.assertEqual("nue", builder.normalize_pinyin("nǚe4"))
        self.assertEqual("nuai", builder.normalize_pinyin("nü:ǎi4"))
        self.assertEqual("xuexiao", builder.normalize_pinyin("xué xiào"))
        self.assertEqual("nv3", builder.normalize_pinyin_syllable("nǚ"))
        self.assertEqual("nv3", builder.normalize_pinyin_syllable("nu:3"))
        self.assertEqual("ma5", builder.normalize_pinyin_syllable("ma"))
        self.assertIsNone(builder.normalize_pinyin_syllable("mǎ4"))

    def test_parse_cedict_accepts_both_actual_pipe_delimited_record_shapes(self):
        data = """##nameCC-CEDICT
乐|樂|Le4|happy
行|xing2|to go
你好|你好|ni3 hao3|hello
""".encode()
        self.assertEqual(
            [("乐", "樂", "Le4"), ("行", "行", "xing2"), ("你好", "你好", "ni3 hao3")],
            builder.parse_cedict(data),
        )

    def test_emits_unique_hanzi_and_separate_attested_readings_only(self):
        payload = self.build()
        words = payload["chinese_words.txt"].decode().splitlines()
        rows = payload["chinese_pinyin.tsv"].decode().splitlines()
        self.assertEqual(len(words), len(set(words)))
        self.assertEqual(len(rows), len(set(rows)))
        self.assertTrue(all(builder._is_han_character(word) for word in words))
        self.assertIn("行\txing2", rows)
        self.assertIn("行\thang2", rows)
        self.assertIn("吗\tma5", rows)
        self.assertIn("妈\tma1", rows)
        self.assertIn("女\tnv3", rows)
        self.assertNotIn("壞", words)
        self.assertNotIn("樂", words)
        self.assertNotIn("學", words)
        self.assertNotIn("㗎", words)
        self.assertNotIn("学校", words)
        self.assertFalse(any(len(line.split("\t", 1)[0]) != 1 for line in rows))
        self.assertFalse(any(len(line.split("\t", 1)[1]) < 2 for line in rows))

    def test_hanyu_pinlu_and_wordfreq_provide_deterministic_common_first_order(self):
        payload = self.build()
        words = payload["chinese_words.txt"].decode().splitlines()
        self.assertNotIn("学校", words)
        self.assertLess(words.index("好"), words.index("女"))
        self.assertEqual(words, self.build()["chinese_words.txt"].decode().splitlines())

    def test_wordfreq_centibel_buckets_are_converted_to_character_frequency_weights(self):
        frequencies = builder.wordfreq_character_frequencies({"妈": 0, "妈好": 100})

        self.assertAlmostEqual(1.1, frequencies["妈"])
        self.assertAlmostEqual(0.1, frequencies["好"])

    def test_manifest_records_one_character_model_source_provenance_and_licenses(self):
        payload = self.build()
        manifest = json.loads(payload["manifest.json"])
        self.assertEqual("Chinese (Simplified)", manifest["language"])
        self.assertEqual(3, len(manifest["sources"]))
        self.assertEqual("2026-10-31", manifest["sources"][0]["snapshot"])
        self.assertEqual("Unicode-3.0", manifest["sources"][2]["license"])
        self.assertIn("LICENSE-UNICODE-3.0.txt", payload)
        self.assertTrue(payload["LICENSE-UNICODE-3.0.txt"].startswith(b"UNICODE LICENSE V3"))
        self.assertEqual(
            builder.sha256(payload["chinese_words.txt"]),
            manifest["files"]["chinese_words.txt"]["sha256"],
        )
        self.assertEqual(len(payload["chinese_words.txt"].decode().splitlines()), manifest["files"]["chinese_words.txt"]["entries"])

    def test_invalid_unihan_archives_are_rejected(self):
        with self.assertRaises(ValueError):
            builder.parse_unihan(b"not a zip")

    def test_source_checksum_is_enforced_for_pinned_data(self):
        with self.assertRaises(ValueError):
            builder._checked(b"wrong", builder.CEDICT_SHA256, "test", 1)

    def test_asset_output_contains_unicode_license_and_is_byte_deterministic(self):
        payload = self.build()
        with tempfile.TemporaryDirectory() as directory:
            first = Path(directory) / "first.zip"
            second = Path(directory) / "second.zip"
            def archive(path):
                with ZipFile(path, "w") as output:
                    for name, data in sorted(payload.items()):
                        output.writestr(name, data)
            archive(first)
            archive(second)
            self.assertEqual(first.read_bytes(), second.read_bytes())
            with ZipFile(first) as archive_file:
                self.assertIsNone(archive_file.testzip())
                self.assertIn("LICENSE-UNICODE-3.0.txt", archive_file.namelist())
                self.assertNotIn(b"mother", archive_file.read("chinese_pinyin.tsv"))
                self.assertNotIn(b"school", archive_file.read("chinese_pinyin.tsv"))


if __name__ == "__main__":
    unittest.main()
