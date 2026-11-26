import os
import shutil
import tempfile
import unittest
from pathlib import Path

from tools.build_turkish_wordlist import (
    LEXICON_FILES,
    add_nominal_queries,
    add_ranked_word,
    load_trmorph_lexicon,
    make_verb_queries,
    parse_flookup_groups,
    parse_lexicon_line,
    turkish_lower,
    valid_turkish_word,
)


class TurkishWordlistBuilderTest(unittest.TestCase):
    def test_turkish_case_mapping_and_word_shape(self):
        self.assertEqual("istanbul", turkish_lower("İstanbul"))
        self.assertEqual("ışık", turkish_lower("IŞIK"))
        self.assertTrue(valid_turkish_word("ışık"))
        self.assertFalse(valid_turkish_word("ışık'ta"))
        self.assertTrue(valid_turkish_word("ışık'ta", allow_apostrophe=True))
        self.assertFalse(valid_turkish_word("word1"))
        self.assertFalse(valid_turkish_word("ışık’ta", allow_apostrophe=True))

    def test_lexicon_entry_parser_uses_last_field_as_class(self):
        self.assertEqual(
            ("sev", "V_AorAr", "aorist exception"),
            parse_lexicon_line("sev          V_AorAr; ! aorist exception"),
        )
        self.assertEqual(("sahip", "Adj", ""), parse_lexicon_line("sahi^p Adj;"))
        self.assertIsNone(parse_lexicon_line("o% zaman AdvTime;"))
        self.assertIsNone(parse_lexicon_line("yanlış Adj; ! non-standard spelling"))

    def test_v_star_exception_classes_are_extracted_and_blocklist_filtered(self):
        with tempfile.TemporaryDirectory() as temporary:
            lexicon = Path(temporary) / "lexicon"
            lexicon.mkdir()
            for filename in LEXICON_FILES:
                (lexicon / filename).write_text("", encoding="utf-8")
            (lexicon / "noun").write_text("kitap N;\n", encoding="utf-8")
            (lexicon / "verb").write_text(
                "sev V_AorAr;\nkal V;\nengel V_CausDir;\n", encoding="utf-8"
            )
            roots, classes, exceptions = load_trmorph_lexicon(lexicon, {"engel"})
            self.assertIn("kitap", roots)
            self.assertEqual({"V_AorAr"}, classes["sev"])
            self.assertEqual({"sev": {"V_AorAr"}}, exceptions)
            self.assertNotIn("engel", roots)

    def test_flookup_result_groups_are_parsed_without_losing_unknowns(self):
        self.assertEqual(
            [["kitap<N><pl>", "kitap<N><p3s>"], ["+?"]],
            parse_flookup_groups("kitap<N><pl>\nkitap<N><p3s>\n\n+?\n\n", 2),
        )
        with self.assertRaises(RuntimeError):
            parse_flookup_groups("only one group\n", 2)

    def test_noun_adjective_and_verb_templates_include_requested_forms(self):
        queries = {}
        add_nominal_queries(queries, ["kitap"], {"kitap": 1}, "N", set())
        add_nominal_queries(queries, ["güzel"], {"güzel": 1}, "Adj", set())
        make_verb_queries(queries, ["oku"], {"oku": 1}, set())
        values = {query for query, _rank, _proper in queries.values()}
        for expected in (
            "kitap<N><pl>",
            "kitap<N><p1s><dat>",
            "kitap<N><pl><p1s><loc>",
            "kitap<N><loc><ki><Adj>",
            "kitap<N><siz><Adj>",
            "kitap<N><lik><N>",
            "güzel<Adj><0><N><pl>",
            "oku<V><past><1s>",
            "oku<V><neg><past><1s>",
            "oku<V><abil><past><1s>",
            "oku<V><abil><neg><past><1s>",
            "oku<V><cond><1s>",
            "oku<V><cond><cpl:past><1p>",
            "oku<V><vn:inf><N>",
        ):
            self.assertIn(expected, values)

    def test_blocked_words_are_removed_before_serialization(self):
        ranks = {}
        self.assertFalse(add_ranked_word(ranks, "ışık", 1, {"ışık"}))
        self.assertTrue(add_ranked_word(ranks, "şehir", 1, set()))
        self.assertEqual({"şehir": 1}, ranks)

    @unittest.skipUnless(
        shutil.which("flookup") and Path(os.environ.get("YAMAN_TRMORPH_DIR", "/tmp/yaman-trmorph"), "trmorph.fst").is_file(),
        "Pinned Foma/TRmorph tools are not installed",
    )
    def test_pinned_foma_generates_valid_sample_forms(self):
        from tools.build_turkish_wordlist import run_flookup

        fst = Path(os.environ.get("YAMAN_TRMORPH_DIR", "/tmp/yaman-trmorph")) / "trmorph.fst"
        outputs = list(run_flookup(
            "flookup",
            fst,
            [
                "oku<V><abil><past><1s>",
                "oku<V><cond><cpl:past><1p>",
                "ev<N><pl><p1s><loc>",
                "ev<N><loc><ki><Adj>",
            ],
            generate=True,
        ))
        flattened = [word.lower() for group in outputs for word in group]
        self.assertIn("okuyabildim", flattened)
        self.assertIn("okusaydık", flattened)
        self.assertIn("evlerimde", flattened)
        self.assertIn("evdeki", flattened)


if __name__ == "__main__":
    unittest.main()
