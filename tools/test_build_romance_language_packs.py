from __future__ import annotations

import gzip
import json
import msgpack
import struct
import tempfile
import types
import unittest
from pathlib import Path
from unittest.mock import patch

from tools import build_romance_language_packs as builder


class RomanceLanguagePackBuildTest(unittest.TestCase):
    def test_word_pattern_accepts_inflected_romance_words_and_rejects_non_words(self) -> None:
        for word in ("suis", "mangeaient", "après-midi", "l'amour", "d’accord", "hablás", "ñandú", "deuda"):
            with self.subTest(word=word):
                self.assertIsNotNone(builder.WORD_RE.fullmatch(word))
        for word in ("", "mot123", "mot_avec_trait", "mot/flags"):
            with self.subTest(word=word):
                self.assertIsNone(builder.WORD_RE.fullmatch(word))

    def test_runtime_compatibility_filter_keeps_only_latin_words_within_length_limit(self) -> None:
        for word in ("suis", "mangeaient", "d’accord", "hablás", "ñandú"):
            with self.subTest(word=word):
                self.assertTrue(builder.is_compatible_suggestion_word(word))
        for word in ("ω", "μg", "ℓ", "mot" * 14):
            with self.subTest(word=word):
                self.assertFalse(builder.is_compatible_suggestion_word(word))

    def test_dictionary_records_keep_all_flags_and_drop_non_latin_roots(self) -> None:
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / "fr.dic"
            path.write_text("4\nparler/S\nparler/a0p+\nω/X\nmanger\n", encoding="utf-8")
            self.assertEqual(
                [("parler", "parler/S"), ("parler", "parler/a0p+"), ("manger", "manger")],
                builder.dictionary_records(path),
            )

    def test_base_lemmas_are_selected_by_frequency_then_lexical_order(self) -> None:
        selected = builder.select_base_lemmas(
            {"parler", "être", "manger", "mangeaient"},
            {"être": 0.9, "manger": 0.7, "parler": 0.7},
            3,
        )
        self.assertEqual(["être", "manger", "parler"], selected)

    def test_selected_expansion_keeps_every_flag_row_for_only_selected_lemmas(self) -> None:
        records = [("être", "être/S"), ("être", "être/a0p+"), ("parler", "parler/S")]
        with tempfile.TemporaryDirectory() as temporary:
            affix = Path(temporary) / "fr.aff"
            affix.write_text("", encoding="utf-8")
            with patch.object(
                builder.subprocess, "run", return_value=types.SimpleNamespace(stdout="être\nêtres\nêtre0\n"),
            ) as run:
                forms = builder.expand_selected(
                    ("fr", "fr"), records, {"fr.aff": affix}, Path(temporary) / "work", {"être"},
                )
            selected_dictionary = Path(run.call_args.args[0][1])
            self.assertEqual("2\nêtre/S\nêtre/a0p+\n", selected_dictionary.read_text(encoding="utf-8"))
        self.assertEqual({"être", "êtres"}, forms)

    def test_wordfreq_decoder_skips_metadata_before_scoring_frequency_bins(self) -> None:
        pack = [{"format": "cB", "version": 1}, ["bonjour", "été"], ["rare"]]
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / "frequency.msgpack.gz"
            with gzip.open(path, "wb") as compressed:
                compressed.write(msgpack.packb(pack, use_bin_type=True))
            fake_wordfreq = types.ModuleType("wordfreq")
            fake_wordfreq.cB_to_freq = lambda c_b: float(c_b)
            with patch.dict("sys.modules", {"wordfreq": fake_wordfreq}):
                scores = builder.wordfreq_scores(path)
        self.assertEqual(0.0, scores["bonjour"])
        self.assertEqual(0.0, scores["été"])
        self.assertEqual(-1.0, scores["rare"])
        self.assertNotIn("format", scores)

    def test_normalization_removes_accents_but_preserves_apostrophes_and_hyphens(self) -> None:
        self.assertEqual("hablas", builder.normalize_suggestion("Hablás"))
        self.assertEqual("l’amour", builder.normalize_suggestion("L’amour"))
        self.assertEqual("apres-midi", builder.normalize_suggestion("Après-midi"))
        self.assertEqual("\ue000andu", builder.normalize_suggestion("Ñandú"))
        self.assertNotEqual(builder.normalize_suggestion("n"), builder.normalize_suggestion("ñ"))

    def test_spanish_index_metadata_is_language_specific(self) -> None:
        base = "YKSPX1; offsets then 3-character normalized buckets of uint32 IDs"
        self.assertEqual(base, builder.index_format_for("french"))
        self.assertEqual(f"{base}; Spanish ñ uses a distinct sentinel", builder.index_format_for("spanish"))

    def test_binary_indexes_keep_frequency_order_and_exact_utf8_offsets(self) -> None:
        words = ["être", "école", "l'amour", "ñandú", "hablás", "a", "an", "nada"]
        text = ("\n".join(words) + "\n").encode("utf-8")
        index, heads, head_count = builder.make_index(words, text)

        self.assertTrue(index.startswith(b"YKSPX1\0"))
        self.assertTrue(heads.startswith(b"YKPH1\0"))
        self.assertGreater(head_count, 0)
        version, word_count, offset_count = struct.unpack_from("<III", index, 7)
        self.assertEqual((1, len(words), len(words) + 1), (version, word_count, offset_count))
        offsets = struct.unpack_from(f"<{offset_count}Q", index, 19)
        self.assertEqual(0, offsets[0])
        self.assertEqual(len(text), offsets[-1])
        self.assertEqual(words, [text[offsets[i]:offsets[i + 1] - 1].decode("utf-8") for i in range(word_count)])

        cursor = 19 + offset_count * 8
        bucket_count = struct.unpack_from("<I", index, cursor)[0]
        cursor += 4
        buckets = {}
        for _ in range(bucket_count):
            key_length = index[cursor]
            cursor += 1
            key = index[cursor:cursor + key_length].decode("utf-8")
            cursor += key_length
            count = struct.unpack_from("<I", index, cursor)[0]
            cursor += 4
            ids = list(struct.unpack_from(f"<{count}I", index, cursor))
            cursor += count * 4
            buckets[key] = ids
        self.assertEqual(len(index), cursor)
        self.assertEqual([4], buckets["hab"])

        head_key_count = struct.unpack_from("<I", heads, 6)[0]
        self.assertEqual(head_count, head_key_count)
        cursor = 10
        short_heads = {}
        for _ in range(head_key_count):
            key_length = heads[cursor]
            cursor += 1
            key = heads[cursor:cursor + key_length].decode("utf-8")
            cursor += key_length
            count = struct.unpack_from("<I", heads, cursor)[0]
            cursor += 4
            ids = list(struct.unpack_from(f"<{count}I", heads, cursor))
            cursor += count * 4
            short_heads[key] = ids
        self.assertEqual(len(heads), cursor)
        self.assertEqual([0, 1], short_heads["e"])
        self.assertEqual([0], short_heads["et"])
        self.assertEqual([5, 6], short_heads["a"])
        self.assertEqual([6], short_heads["an"])
        self.assertEqual([7], short_heads["n"])
        self.assertEqual([3], short_heads["\ue000"])
        self.assertTrue(all(ids == sorted(set(ids)) for ids in short_heads.values()))
        self.assertNotIn("", short_heads)

    def test_source_lock_contains_only_unique_size_and_hash_pinned_inputs(self) -> None:
        lock = builder.load_lock()
        sources = lock["sources"]
        names = [source["file"] for source in sources]
        self.assertEqual(len(names), len(set(names)))
        self.assertTrue(all({"file", "bytes", "sha256", "url"} <= source.keys() for source in sources))
        self.assertEqual(48, sum(name.endswith((".aff", ".dic")) for name in names))
        self.assertEqual("79195b017e6d70151337856c59e7d13d311d6630", lock["libreoffice_revision"])
        self.assertEqual("912caf64b657478d1dff1138efdc078947d54bb1", lock["wordfreq_revision"])


if __name__ == "__main__":
    unittest.main()
