#!/usr/bin/env python3
"""Build Yaman's bundled English vocabulary and sequential next-word seeds.

Generation requires the packages in requirements-english-corpus.txt and the
NLTK WordNet corpus. The resulting app assets have no runtime dependency on
Python or WordNet.
"""
from __future__ import annotations

import json
import argparse
import re
from collections import Counter, defaultdict
from pathlib import Path

try:
    from .blocklist_utils import is_excluded_word, load_blocked_fragment_keys, load_blocked_word_keys
except ImportError:
    from blocklist_utils import is_excluded_word, load_blocked_fragment_keys, load_blocked_word_keys

ROOT = Path(__file__).resolve().parents[1]
SOURCE_WORDS = ROOT / "tools/data/english_wordlist_20k.txt"
EXPANSION_WORDS = ROOT / "tools/data/english_vocabulary_expansion.txt"
BASE_WORDS = ROOT / "tools/data/english_existing_wordlist.txt"
EXISTING_FORMS = ROOT / "tools/data/english_existing_word_forms.txt"
PHRASES = ROOT / "app/src/main/assets/english_context_phrases.txt"
WORD_ASSET = ROOT / "app/src/main/assets/suggestion_words.txt"
BASE_NEXT_WORDS = ROOT / "tools/data/english_existing_next_words.json"
NEXT_WORDS_ASSET = ROOT / "app/src/main/assets/next_words.json"
WORD_RE = re.compile(r"^[a-z]+(?:['’][a-z]+)*$", re.IGNORECASE)
PHRASE_TOKEN_RE = re.compile(r"[A-Za-z]+(?:['’][A-Za-z]+)*")

# Useful common alternatives that morphology dictionaries do not always return
# as the preferred plural (for example, person -> people as well as persons).
IRREGULAR_NOUN_PLURALS = {
    "person": ("people",),
    "man": ("men",),
    "woman": ("women",),
    "child": ("children",),
    "mouse": ("mice",),
    "goose": ("geese",),
    "tooth": ("teeth",),
    "foot": ("feet",),
    "louse": ("lice",),
    "ox": ("oxen",),
}


def read_unique_lines(path: Path) -> list[str]:
    seen: set[str] = set()
    lines: list[str] = []
    for raw in path.read_text(encoding="utf-8").splitlines():
        value = raw.strip().lower()
        if value and value.casefold() not in seen:
            seen.add(value.casefold())
            lines.append(value)
    return lines


def _is_alpha_word(word: str) -> bool:
    return len(word) > 1 and word.isascii() and word.isalpha()


def generate_words() -> tuple[list[str], dict[str, int]]:
    try:
        from nltk.corpus import wordnet as wn
        from lemminflect import getAllInflections
    except ImportError as exc:
        raise RuntimeError(
            "Install tools/requirements-english-corpus.txt and download NLTK WordNet first."
        ) from exc

    blocked = load_blocked_word_keys()
    original = [word for word in read_unique_lines(BASE_WORDS) if word.casefold() not in blocked]
    provided = [
        word
        for source_path in (SOURCE_WORDS, EXPANSION_WORDS)
        for word in read_unique_lines(source_path)
        if _is_alpha_word(word) and word.casefold() not in blocked
    ]
    seen = {word.casefold() for word in original}
    ordered = list(original)
    added_provided = 0
    for word in provided:
        key = word.casefold()
        if key not in seen:
            ordered.append(word)
            seen.add(key)
            added_provided += 1

    # Treat both the existing local list and the attachment as vocabulary seeds.
    seeds = list(dict.fromkeys(word for word in ordered if _is_alpha_word(word)))
    verb_lemmas: set[str] = set()
    noun_lemmas: set[str] = set()
    adjective_lemmas: set[str] = set()
    for word in seeds:
        verb_lemma = wn.morphy(word, wn.VERB)
        if verb_lemma and wn.synsets(verb_lemma, pos=wn.VERB):
            verb_lemmas.add(verb_lemma.lower())
        noun_lemma = wn.morphy(word, wn.NOUN)
        if noun_lemma and wn.synsets(noun_lemma, pos=wn.NOUN):
            noun_lemmas.add(noun_lemma.lower())
        adjective_lemma = wn.morphy(word, wn.ADJ)
        if adjective_lemma and wn.synsets(adjective_lemma, pos=wn.ADJ):
            adjective_lemmas.add(adjective_lemma.lower())

    morphology: list[str] = []
    morphology_seen = set(seen)

    def add_form(form: str) -> None:
        normalized = form.strip().lower()
        if (
            _is_alpha_word(normalized)
            and normalized.casefold() not in morphology_seen
            and normalized.casefold() not in blocked
        ):
            morphology_seen.add(normalized.casefold())
            morphology.append(normalized)

    # Include the base, past, past participle, -ing, third-person singular,
    # and available present forms (am/are, etc.) for recognized verbs.
    verb_tags = ("VB", "VBD", "VBN", "VBG", "VBZ", "VBP")
    for lemma in sorted(verb_lemmas):
        forms = getAllInflections(lemma, upos="VERB")
        for tag in verb_tags:
            for form in forms.get(tag, ()):
                add_form(form)

    for lemma in sorted(noun_lemmas):
        forms = getAllInflections(lemma, upos="NOUN")
        for form in forms.get("NNS", ()):
            add_form(form)
        for form in IRREGULAR_NOUN_PLURALS.get(lemma, ()):
            add_form(form)

    for lemma in sorted(adjective_lemmas):
        forms = getAllInflections(lemma, upos="ADJ")
        for tag in ("JJR", "JJS"):
            for form in forms.get(tag, ()):
                add_form(form)

    ordered.extend(morphology)
    # Append the pre-audited forms; do not reorder existing suggestions.
    blocked_fragments = load_blocked_fragment_keys()
    for form in read_unique_lines(EXISTING_FORMS):
        if (
            _is_alpha_word(form)
            and form.casefold() not in morphology_seen
            and not is_excluded_word(form, blocked, blocked_fragments)
        ):
            morphology_seen.add(form.casefold())
            ordered.append(form)
    return ordered, {
        "provided_multi_letter_words": len(provided),
        "provided_words_added": added_provided,
        "verb_lemmas": len(verb_lemmas),
        "noun_lemmas": len(noun_lemmas),
        "adjective_lemmas": len(adjective_lemmas),
        "morphology_forms_added": len(morphology),
    }


def merge_context_transitions() -> tuple[int, int]:
    existing = json.loads(BASE_NEXT_WORDS.read_text(encoding="utf-8"))
    if not isinstance(existing, dict):
        raise ValueError("next_words.json must contain an object of context arrays")

    phrases = read_unique_lines(PHRASES)
    counts: dict[str, Counter[str]] = defaultdict(Counter)
    for phrase in phrases:
        tokens = [token.lower() for token in PHRASE_TOKEN_RE.findall(phrase)]
        if len(tokens) < 2:
            continue
        counts["^"][tokens[0]] += 1
        for index in range(1, len(tokens)):
            next_word = tokens[index]
            for width in range(1, index + 1):
                context = " ".join(tokens[index - width:index])
                counts[context][next_word] += 1

    added_transitions = 0
    for context, ranked_words in counts.items():
        values = existing.setdefault(context, [])
        if not isinstance(values, list):
            raise ValueError(f"Context {context!r} is not a word list")
        present = {str(value).strip().lower() for value in values}
        for word, _count in ranked_words.most_common():
            if word not in present:
                values.append(word)
                present.add(word)
                added_transitions += 1

    NEXT_WORDS_ASSET.write_text(
        json.dumps(existing, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    return len(phrases), added_transitions


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--vocabulary-only",
        action="store_true",
        help="Update the English vocabulary asset without touching next-word contexts.",
    )
    args = parser.parse_args()
    required_paths = [BASE_WORDS, SOURCE_WORDS, EXPANSION_WORDS, EXISTING_FORMS, WORD_ASSET]
    if not args.vocabulary_only:
        required_paths.extend((BASE_NEXT_WORDS, PHRASES, NEXT_WORDS_ASSET))
    for path in required_paths:
        if not path.is_file():
            raise FileNotFoundError(f"Required corpus input is missing: {path}")
    try:
        import nltk
        nltk.data.path.insert(0, str(Path.home() / ".nltk_data"))
    except ImportError:
        pass

    try:
        words, stats = generate_words()
    except LookupError as exc:
        raise SystemExit(
            "NLTK WordNet is missing. Run: python3 -m nltk.downloader -d ~/.nltk_data wordnet"
        ) from exc
    WORD_ASSET.write_text("\n".join(words) + "\n", encoding="utf-8")
    if args.vocabulary_only:
        print(
            f"English vocabulary updated: {len(words)} unique words; "
            f"{stats['provided_words_added']} added source words; "
            f"{stats['verb_lemmas']} verb lemmas; {stats['noun_lemmas']} noun lemmas; "
            f"{stats['adjective_lemmas']} adjective lemmas; "
            f"{stats['morphology_forms_added']} added forms; next-word contexts untouched."
        )
    else:
        phrase_count, transition_count = merge_context_transitions()
        print(
            f"English suggestion assets updated: {len(words)} unique words; "
            f"{stats['provided_words_added']} added source words; "
            f"{stats['verb_lemmas']} verb lemmas; {stats['noun_lemmas']} noun lemmas; "
            f"{stats['adjective_lemmas']} adjective lemmas; "
            f"{stats['morphology_forms_added']} added forms; {phrase_count} context phrases; "
            f"{transition_count} new sequential transitions."
        )


if __name__ == "__main__":
    main()
