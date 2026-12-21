"""English suggestions are the morphology words only.

The previous bundled English dictionary (suggestion_words.txt,
next_words.json, english_context_phrases.txt) was removed; its
important words were rescued into EnglishMorphology.kt. This test
guards that the old dictionary does not come back.
"""
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "app/src/main/assets"
MORPHOLOGY = ROOT / "app/src/main/java/com/yaman/keyboard/ime/EnglishMorphology.kt"


class EnglishMorphologyOnlyTest(unittest.TestCase):
    def test_old_english_dictionary_assets_are_gone(self):
        for name in ("suggestion_words.txt", "next_words.json",
                     "english_context_phrases.txt"):
            self.assertFalse((ASSETS / name).exists(), name)

    def test_morphology_words_are_the_english_suggestions(self):
        text = MORPHOLOGY.read_text(encoding="utf-8")
        self.assertIn("englishMorphologyCandidates", text)
        self.assertIn("englishAllSuggestionForms", text)


if __name__ == "__main__":
    unittest.main()
