from pathlib import Path
import tempfile
import unittest

from tools.blocklist_utils import is_blocklisted_word, load_blocked_word_keys


class BlocklistUtilsTest(unittest.TestCase):
    def test_arabic_marks_are_ignored_but_other_letters_are_preserved(self):
        blocked = {"كلمة", "كلمه"}
        self.assertTrue(is_blocklisted_word("كَلِمَة", blocked))
        self.assertFalse(is_blocklisted_word("كـلـمـه", blocked))

    def test_only_ta_marbuta_gets_the_requested_heh_spelling(self):
        with tempfile.TemporaryDirectory() as directory:
            source = Path(directory) / "entries.txt"
            source.write_text("كَلِمَة\n", encoding="utf-8")
            blocked = load_blocked_word_keys(source)

        self.assertIn("كلمة", blocked)
        self.assertIn("كلمه", blocked)
        self.assertFalse(is_blocklisted_word("كلمات", blocked))
        self.assertFalse(is_blocklisted_word("قبل كلمة", blocked))


if __name__ == "__main__":
    unittest.main()
