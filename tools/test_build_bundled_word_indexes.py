from __future__ import annotations

import importlib.util
import hashlib
import struct
import unittest
from pathlib import Path

MODULE_PATH = Path(__file__).with_name("build_bundled_word_indexes.py")
SPEC = importlib.util.spec_from_file_location("build_bundled_word_indexes", MODULE_PATH)
assert SPEC and SPEC.loader
builder = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(builder)


def parse_index(data: bytes):
    magic, version, word_count, word_bytes, offsets_count, bucket_count = struct.unpack_from("<8sIIIII", data, 0)
    assert magic == builder.MAGIC
    assert version == builder.VERSION
    assert offsets_count == word_count + 1
    offset_base = struct.calcsize("<8sIIIII")
    offsets = list(struct.unpack_from("<" + "I" * offsets_count, data, offset_base))
    words_base = offset_base + offsets_count * 4
    words = [data[words_base + offsets[i]:words_base + offsets[i + 1] - 1].decode("utf-8") for i in range(word_count)]
    cursor = words_base + word_bytes
    buckets = {}
    for _ in range(bucket_count):
        key_length = data[cursor]
        cursor += 1
        key = data[cursor:cursor + key_length].decode("utf-8")
        cursor += key_length
        count, byte_length = struct.unpack_from("<II", data, cursor)
        cursor += 8
        ids_end = cursor + byte_length
        ids = []
        previous = 0
        for position in range(count):
            value = 0
            shift = 0
            while True:
                byte = data[cursor]
                cursor += 1
                value |= (byte & 0x7f) << shift
                if not byte & 0x80:
                    break
                shift += 7
            ident = value if position == 0 else previous + value
            ids.append(ident)
            previous = ident
        assert cursor == ids_end
        buckets[key] = ids
    assert cursor == len(data)
    return words, buckets


class BundledWordIndexBuilderTest(unittest.TestCase):
    def test_turkish_index_preserves_order_and_locale_sensitive_prefixes(self):
        words = ["Işık", "İzmir", "iş", "ıhlamur"]
        data = builder.build_index(words, "tr")
        self.assertEqual(data, builder.build_index(words, "tr"))
        decoded, buckets = parse_index(data)
        self.assertEqual(words, decoded)
        self.assertEqual([0, 3], buckets["ı"])
        self.assertEqual([1, 2], buckets["i"])
        self.assertEqual([1], buckets["izm"])

    def test_indonesian_index_removes_marks_for_lookup_but_keeps_original_words(self):
        words = ["café", "cari", "kamu", "makan"]
        decoded, buckets = parse_index(builder.build_index(words, "id"))
        self.assertEqual(words, decoded)
        self.assertEqual([0, 1], buckets["ca"])
        self.assertEqual([2], buckets["kam"])
        self.assertEqual([3], buckets["mak"])

    def test_korean_index_matches_runtime_nfd_and_compatibility_jamo(self):
        words = ["가나다", "가나", "나비", "학교"]
        decoded, buckets = parse_index(builder.build_index(words, "ko"))
        self.assertEqual(words, decoded)
        self.assertEqual([0, 1], buckets["가"])
        self.assertEqual([0, 1], buckets["가ᄂ"])
        self.assertEqual([0, 1], buckets["ㄱ".translate(builder.KOREAN_COMPATIBILITY)])

    def test_rejects_duplicates_and_newlines(self):
        with self.assertRaises(ValueError):
            builder.build_index(["same", "same"], "id")
        with self.assertRaises(ValueError):
            builder.build_index(["line\nbreak"], "id")

    def test_checked_in_assets_match_reproducible_indexes_and_first_prefixes(self):
        root = Path(__file__).resolve().parents[1]
        cases = (
            ("tr", "app/src/main/assets/suggestion_words_tr.txt", "app/src/main/assets/language_packs/turkish/suggestions.bin"),
            ("id", "app/src/main/assets/suggestion_words_id.txt", "app/src/main/assets/language_packs/indonesian/suggestions.bin"),
            ("ko", "app/src/main/assets/language_packs/korean/korean_suggestions.txt", "app/src/main/assets/language_packs/korean/suggestions.bin"),
        )
        for language, source_path, index_path in cases:
            source_words = (root / source_path).read_text(encoding="utf-8").splitlines()
            binary = (root / index_path).read_bytes()
            rebuilt = builder.build_index(source_words, language)
            self.assertEqual(hashlib.sha256(rebuilt).digest(), hashlib.sha256(binary).digest(), "binary build mismatch")
            decoded_words, buckets = parse_index(binary)
            self.assertEqual(len(source_words), len(decoded_words), "record count mismatch")
            normalized = builder.normalize_word(source_words[0], language)
            prefix = normalized[:builder.PREFIX_LENGTH]
            sample_id = source_words.index(source_words[0])
            self.assertIn(sample_id, buckets[prefix], "first source record is missing from its prefix bucket")


if __name__ == "__main__":
    unittest.main()
