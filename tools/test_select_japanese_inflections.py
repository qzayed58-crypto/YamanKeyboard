import unittest

from tools.select_japanese_inflections import select_inflections


class JapaneseInflectionSelectionTests(unittest.TestCase):
    def test_wordfreq_and_common_polite_forms_reach_minimum_in_base_order(self):
        origins = (
            "たべる\t食べる\tたべない\t食べない\t0\n"
            "たべる\t食べる\tたべた\t食べた\t3\n"
            "たべる\t食べる\tたべます\t食べます\t6\n"
            "たべる\t食べる\tたべています\t食べています\t16\n"
            "たべる\t食べる\tたべられる\tたべられる\t19\n"
            "かく\t書く\tかかない\t書かない\t0\n"
            "かく\t書く\tかきます\t書きます\t6\n"
            "かく\t書く\tかいています\t書いています\t15\n"
            "かく\t書く\tかいた\t書いた\t3\n"
            "みる\t見る\tみない\t見ない\t0\n"
            "みる\t見る\tみます\t見ます\t6\n"
            "みる\t見る\tみている\t見ている\t13\n"
            "みる\t見る\tみた\t見た\t3\n"
            "みる\t見る\tみる\t見る\t2\n"
        ).encode()

        output, stats = select_inflections(
            origins,
            ["食べる", "書く", "見る"],
            {"食べない": 0},
            target_forms=5,
            blocked_words=set(),
        )
        rows = output.decode().splitlines()
        words = {row.split("\t")[1] for row in rows}

        self.assertEqual(5, stats["selected_inflection_surface_forms"])
        self.assertEqual(1, stats["wordfreq_observed_candidate_surface_forms"])
        self.assertEqual(1, stats["excluded_candidate_surfaces_without_kanji"])
        self.assertEqual(5, len(words))
        self.assertIn("食べない", words)
        self.assertIn("書きます", words)
        self.assertIn("食べています", words)
        self.assertIn("食べます", words)
        self.assertNotIn("書いています", words)
        self.assertNotIn("見る", words)
        self.assertNotIn("たべられる", words)
        self.assertEqual("contains-at-least-one-kanji", stats["surface_script_policy"])
        self.assertEqual(len(rows), stats["selected_inflection_reading_word_pairs"])

    def test_retains_all_generated_reading_pairs_for_a_selected_surface(self):
        origins = (
            "いく\t行く\tいった\t行った\t0\n"
            "ゆく\t行く\tゆった\t行った\t0\n"
        ).encode()
        output, stats = select_inflections(
            origins,
            ["行く"],
            {"行った": 1},
            target_forms=1,
            blocked_words=set(),
        )

        self.assertEqual({"いった\t行った", "ゆった\t行った"}, set(output.decode().splitlines()))
        self.assertEqual(1, stats["selected_inflection_surface_forms"])
        self.assertEqual(2, stats["selected_inflection_reading_word_pairs"])


if __name__ == "__main__":
    unittest.main()
