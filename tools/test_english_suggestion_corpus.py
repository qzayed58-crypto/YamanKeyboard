from __future__ import annotations

import csv
import hashlib
import json
import re
import unittest
from pathlib import Path

from tools.blocklist_utils import is_excluded_word, load_blocked_fragment_keys, load_blocked_word_keys

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
SOURCE_WORDS = ROOT / "tools/data/english_wordlist_20k.txt"
EXPANSION_WORDS = ROOT / "tools/data/english_vocabulary_expansion.txt"
BASE_WORDS = ROOT / "tools/data/english_existing_wordlist.txt"
BASE_NEXT_WORDS = ROOT / "tools/data/english_existing_next_words.json"
PHRASE_TOKEN_RE = re.compile(r"[A-Za-z]+(?:['’][A-Za-z]+)*")
EXISTING_FORMS = ROOT / "tools/data/english_existing_word_forms.txt"
EXISTING_FORMS_PROVENANCE = ROOT / "tools/data/english_existing_word_forms.tsv"
PINNED_BASELINE_COUNT = 74_835
PINNED_BASELINE_SHA256 = "57400d3e1e76e2dd4d1b91f72f43d5ef469105f70c3275851336f437ad3cc38f"
PINNED_PREVIOUS_FORM_COUNT = 1_079
PINNED_PREVIOUS_FORM_PREFIX_SHA256 = "2ff61d61d60084c2043f4b93d31cc13077532c2b7d6ffa574cbbc3f3961a06c9"
WORDNET_NO_FREQUENCY = 800
EXPECTED_REVIEWED_FORM_COUNT = 2_281
PINNED_EXPANDED_FORM_PREFIX_COUNT = 2_280
PINNED_EXPANDED_FORM_PREFIX_SHA256 = "33beaa18474157c5998084ab18ca6f1af8489d2d60a993eb54f9770d24948b87"


class EnglishSuggestionCorpusTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.words = [line.strip().lower() for line in (ASSETS / "suggestion_words.txt").read_text(encoding="utf-8").splitlines() if line.strip()]
        cls.word_set = set(cls.words)
        cls.source_words = [line.strip().lower() for line in SOURCE_WORDS.read_text(encoding="utf-8").splitlines() if line.strip()]
        cls.expansion_words = [line.strip().lower() for line in EXPANSION_WORDS.read_text(encoding="utf-8").splitlines() if line.strip()]
        cls.base_words = [line.strip().lower() for line in BASE_WORDS.read_text(encoding="utf-8").splitlines() if line.strip()]
        cls.base_next_words = json.loads(BASE_NEXT_WORDS.read_text(encoding="utf-8"))
        cls.phrases = [line.strip() for line in (ASSETS / "english_context_phrases.txt").read_text(encoding="utf-8").splitlines() if line.strip()]
        cls.next_words = json.loads((ASSETS / "next_words.json").read_text(encoding="utf-8"))

    def test_vocabulary_is_unique_and_contains_every_multi_letter_source_word(self) -> None:
        self.assertEqual(len(self.words), len(self.word_set), "English suggestion vocabulary must not contain duplicate words")
        source = {word for word in self.source_words if len(word) > 1 and word.isascii() and word.isalpha()}
        self.assertEqual(19_974, len(source), "Expected all 20,000 attached entries except one-character headings")
        self.assertTrue(source.issubset(self.word_set), f"Missing provided words: {sorted(source - self.word_set)[:30]}")

    def test_original_bundled_vocabulary_and_contexts_are_preserved(self) -> None:
        self.assertTrue(set(self.base_words).issubset(self.word_set), "Generated vocabulary must preserve the original bundled list")
        for context, candidates in self.base_next_words.items():
            self.assertTrue(set(candidates).issubset(set(self.next_words.get(context, []))), f"Existing transitions were removed for {context!r}")

    def test_expansion_is_unique_useful_sized_and_included_in_the_asset(self) -> None:
        self.assertGreaterEqual(len(self.expansion_words), 30_000)
        self.assertEqual(len(self.expansion_words), len(set(self.expansion_words)))
        self.assertTrue(set(self.expansion_words).issubset(self.word_set))
        self.assertTrue(all(re.fullmatch(r"[a-z]{2,40}", word) for word in self.expansion_words))

    def test_blocklisted_whole_words_are_absent_from_english_vocabulary(self) -> None:
        blocked = load_blocked_word_keys()
        self.assertFalse(any(word.casefold() in blocked for word in self.words))
        self.assertFalse(any(word.casefold() in blocked for word in self.expansion_words))

    def test_one_character_source_entries_are_not_added_to_vocabulary(self) -> None:
        one_character_source = {word for word in self.source_words if len(word) == 1}
        # These two valid English words were already in the old bundled list;
        # do not remove existing words, but never add other single-character
        # entries from the attached list.
        self.assertLessEqual(self.word_set & one_character_source, {"a", "i"})

    def test_verb_forms_cover_base_past_participle_ing_and_third_person(self) -> None:
        expected = {
            "be", "am", "are", "is", "was", "were", "been", "being",
            "go", "goes", "went", "gone", "going",
            "run", "runs", "ran", "running",
            "study", "studies", "studied", "studying",
            "write", "writes", "wrote", "written", "writing",
        }
        self.assertTrue(expected.issubset(self.word_set), f"Missing common verb forms: {sorted(expected - self.word_set)}")

    def test_noun_plurals_include_regular_and_irregular_forms(self) -> None:
        expected = {"city", "cities", "child", "children", "person", "people", "mouse", "mice", "analysis", "analyses"}
        self.assertTrue(expected.issubset(self.word_set), f"Missing common noun plurals: {sorted(expected - self.word_set)}")

    def test_adjective_comparative_and_superlative_forms_are_available(self) -> None:
        expected = {"good", "better", "best", "happy", "happier", "happiest", "large", "larger", "largest"}
        self.assertTrue(expected.issubset(self.word_set), f"Missing adjective forms: {sorted(expected - self.word_set)}")

    def test_existing_word_forms_append_to_unchanged_baseline(self) -> None:
        baseline = self.words[:PINNED_BASELINE_COUNT]
        baseline_bytes = ("\n".join(baseline) + "\n").encode("utf-8")
        self.assertEqual(hashlib.sha256(baseline_bytes).hexdigest(), PINNED_BASELINE_SHA256)
        forms = EXISTING_FORMS.read_text(encoding="utf-8").splitlines()
        self.assertEqual(self.words[PINNED_BASELINE_COUNT:], forms)
        self.assertEqual(len(forms), EXPECTED_REVIEWED_FORM_COUNT)
        self.assertEqual(len(forms), len(set(forms)))
        previous_prefix = ("\n".join(forms[:PINNED_PREVIOUS_FORM_COUNT]) + "\n").encode("utf-8")
        self.assertEqual(hashlib.sha256(previous_prefix).hexdigest(), PINNED_PREVIOUS_FORM_PREFIX_SHA256)
        expanded_prefix = ("\n".join(forms[:PINNED_EXPANDED_FORM_PREFIX_COUNT]) + "\n").encode("utf-8")
        self.assertEqual(hashlib.sha256(expanded_prefix).hexdigest(), PINNED_EXPANDED_FORM_PREFIX_SHA256)
        self.assertTrue(set(forms).isdisjoint(baseline))
        blocked, fragments = load_blocked_word_keys(), load_blocked_fragment_keys()
        self.assertFalse(any(is_excluded_word(form, blocked, fragments) for form in forms))
        self.assertTrue(all(re.fullmatch(r"[a-z]{2,40}", form) for form in forms))
        self.assertTrue({"trueer", "weeer", "weeest", "inlayinging", "envelopping"}.isdisjoint(forms))

    def test_each_new_form_has_a_preexisting_source_and_allowed_type(self) -> None:
        baseline = set(self.words[:PINNED_BASELINE_COUNT])
        forms = EXISTING_FORMS.read_text(encoding="utf-8").splitlines()
        with EXISTING_FORMS_PROVENANCE.open(encoding="utf-8", newline="") as source:
            rows = list(csv.DictReader(source, delimiter="\t"))
        self.assertEqual([row["form"] for row in rows], forms)
        allowed = {
            "VERB": {"VB", "VBD", "VBN", "VBG", "VBZ", "VBP", "DERIVED_ADJ", "ADVERB"},
            "NOUN": {"NN", "NNS", "DERIVED_ADJ"},
            "ADJ": {"JJ", "JJR", "JJS", "ADVERB"},
        }
        derived_adjectives = {row["form"]: row for row in rows if row["tag"] == "DERIVED_ADJ"}
        for row in rows:
            self.assertIn(row["baseline_entry"], baseline)
            self.assertIn(row["tag"], allowed[row["part_of_speech"]])
            self.assertTrue(0 <= int(row["wordfreq_bucket"]) <= WORDNET_NO_FREQUENCY)
            if row["tag"] == "ADVERB":
                if row["part_of_speech"] == "ADJ":
                    self.assertEqual(row["lemma"], row["baseline_entry"])
                else:
                    adjective = derived_adjectives.get(row["lemma"])
                    self.assertIsNotNone(adjective, f"Missing derived adjective source for {row['form']}")
                    self.assertEqual(adjective["baseline_entry"], row["baseline_entry"])
            if row["tag"] == "DERIVED_ADJ":
                self.assertIn(row["part_of_speech"], {"NOUN", "VERB"})
                self.assertTrue(row["lemma"].isalpha())
        self.assertTrue({"hungrily", "prettily", "shakily", "punitorily", "whirr", "nectarine"}.issubset(forms))
        self.assertIn("nodular", forms)
        punitorily = next(row for row in rows if row["form"] == "punitorily")
        self.assertEqual(("penalise", "punitory", "VERB", "ADVERB"), (
            punitorily["baseline_entry"], punitorily["lemma"], punitorily["part_of_speech"], punitorily["tag"]
        ))
        punitory = derived_adjectives["punitory"]
        self.assertEqual(("penalise", "punish", "VERB"), (
            punitory["baseline_entry"], punitory["lemma"], punitory["part_of_speech"]
        ))

    def test_exactly_one_thousand_unique_phrases_have_full_sequential_transitions(self) -> None:
        self.assertEqual(1_000, len(self.phrases))
        self.assertEqual(1_000, len({phrase.casefold() for phrase in self.phrases}))
        self.assertIn("how", self.next_words.get("^", []))
        self.assertIn("what", self.next_words.get("^", []))
        self.assertIn("where", self.next_words.get("^", []))
        longest_context = 0
        for phrase in self.phrases:
            tokens = [token.lower() for token in PHRASE_TOKEN_RE.findall(phrase)]
            self.assertGreaterEqual(len(tokens), 2, f"Context seed is not a sequence: {phrase!r}")
            self.assertIn(tokens[0], self.next_words.get("^", []), f"Missing sentence-start word from {phrase!r}")
            for index in range(1, len(tokens)):
                full_context = " ".join(tokens[:index])
                longest_context = max(longest_context, index)
                self.assertIn(
                    tokens[index],
                    self.next_words.get(full_context, []),
                    f"Missing sequential transition {full_context!r} -> {tokens[index]!r}",
                )
        self.assertGreaterEqual(longest_context, 8, "Phrase seeds should demonstrate contexts longer than two or three words")
        self.assertIn("doing", self.next_words.get("what are you", []))
        self.assertIn("you", self.next_words.get("where are", []))
        for context, candidates in self.next_words.items():
            self.assertIsInstance(candidates, list, f"Context {context!r} must map to a list")
            self.assertTrue(all(" " not in candidate.strip() for candidate in candidates), f"Suggestions must be one word at a time: {context!r}")


if __name__ == "__main__":
    unittest.main()
