from __future__ import annotations

import gzip
import json
import unittest
from unittest.mock import patch

from tools.build_korean_language_pack import (
    WORD_FILE,
    build_payloads,
    parse_frequency_list,
    valid_korean_word,
)


def source_fixture(rows: list[tuple[str, str]]) -> bytes:
    body = "rank\tlemma\tper_million\n" + "".join(
        f"{rank}\t{lemma}\t1.0\n" for rank, lemma in rows
    )
    return gzip.compress(body.encode("utf-8"), mtime=0)


class KoreanLanguagePackTests(unittest.TestCase):
    def setUp(self) -> None:
        self.source = source_fixture([
            ("1", "사랑"),
            ("2", "한국어"),
            ("3", "행복"),
            ("4", "안녕하세요"),
        ])
        self.readme = b"Synthetic Korean attribution fixture\n"
        self.license = b"Synthetic CC BY 4.0 fixture\n"

    def test_accepts_only_nfc_hangul_words(self) -> None:
        self.assertTrue(valid_korean_word("한국어"))
        self.assertFalse(valid_korean_word("hello"))
        self.assertFalse(valid_korean_word("한국어1"))
        self.assertFalse(valid_korean_word(""))

    def test_parser_preserves_frequency_order_and_filters_non_hangul(self) -> None:
        source = source_fixture([("1", "사랑"), ("2", "hello"), ("3", "한국어"), ("4", "행복")])
        with patch("tools.build_korean_language_pack.SOURCE_ROWS", 4):
            self.assertEqual([(1, "사랑"), (3, "한국어"), (4, "행복")], parse_frequency_list(source))

    def test_pack_applies_whole_word_and_in_word_exclusions_before_serializing(self) -> None:
        with patch("tools.build_korean_language_pack.SOURCE_ROWS", 4):
            payloads = build_payloads(
                self.source,
                self.readme,
                self.license,
                blocked_words={"한국어"},
                blocked_fragments={"행"},
                expected_count=2,
                verify_source=False,
            )
        words = payloads[WORD_FILE].decode("utf-8")
        self.assertEqual("사랑\n안녕하세요\n", words)
        self.assertNotIn("한국어", words)
        self.assertNotIn("행복", words)
        manifest = json.loads(payloads["manifest.json"])
        self.assertEqual(2, manifest["files"][WORD_FILE]["entries"])
        self.assertIn("LICENSE-CC-BY-4.0.txt", payloads)
        self.assertIn("SOURCE-README.txt", payloads)


if __name__ == "__main__":
    unittest.main()
