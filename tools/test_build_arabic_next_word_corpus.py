#!/usr/bin/env python3
import importlib.util
import tempfile
import unittest
from pathlib import Path

MODULE_PATH = Path(__file__).with_name("build_arabic_next_word_corpus.py")
SPEC = importlib.util.spec_from_file_location("arabic_corpus_builder", MODULE_PATH)
BUILDER = importlib.util.module_from_spec(SPEC)
assert SPEC.loader is not None
SPEC.loader.exec_module(BUILDER)


class ArabicCorpusBuilderTest(unittest.TestCase):
    def build_from(self, text: str):
        with tempfile.TemporaryDirectory() as directory:
            source = Path(directory) / "sentences.txt"
            source.write_text(text, encoding="utf-8")
            return BUILDER.build_words(source), BUILDER.build(source)

    def test_indexes_every_word_including_sentence_initial_and_singleton(self):
        words, _ = self.build_from("1. إزيك يا صديقي\n2. بقالنا\n3. (وسم) صباح الخير")
        self.assertEqual(set(words), {"إزيك", "يا", "صديقي", "بقالنا", "صباح", "الخير"})
        self.assertIn("بقالنا", words)
        self.assertEqual(len(words), len(set(words)))

    def test_indexes_every_adjacent_transition_without_crossing_barriers(self):
        words, index = self.build_from("أنا أريد الماء ثم أشرب\nأنا hello الكتاب\nأنا 123 باب\nهذا (نص مخفي) بيت")
        self.assertEqual(index["أنا"], ["أريد"])
        self.assertEqual(index["أريد"], ["الماء"])
        self.assertEqual(index["أنا أريد"], ["الماء"])
        self.assertEqual(index["أريد الماء"], ["ثم"])
        self.assertEqual(index["الماء ثم"], ["أشرب"])
        self.assertNotIn("أنا", index.get("الكتاب", []))
        self.assertNotIn("نص", words)
        self.assertNotIn("123", words)

    def test_all_transitions_in_each_run_are_present(self):
        with tempfile.TemporaryDirectory() as directory:
            source = Path(directory) / "sentences.txt"
            source.write_text("كلمة أولى ثانية ثالثة\nبداية نهاية\nواحد hello اثنان", encoding="utf-8")
            index = BUILDER.build(source)
            for run in BUILDER.iter_arabic_runs(source):
                for position in range(1, len(run)):
                    self.assertIn(run[position], index[run[position - 1]])


if __name__ == "__main__":
    unittest.main()
