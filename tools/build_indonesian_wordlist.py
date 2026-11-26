#!/usr/bin/env python3
"""Build expansive Indonesian lemmas and attested forms from pinned open data.

The app receives flat, precomputed word lists only. Indonesian does not inflect
verbs for person or tense; this builder retains attested active/passive,
imperative, reduplicated, and derived forms from the source datasets rather
than inventing speculative affix combinations.
"""
from __future__ import annotations

import argparse
import gzip
import hashlib
import json
import re
import tempfile
import unicodedata
import urllib.request
from collections import Counter
from pathlib import Path
from typing import Iterable

import msgpack

try:
    from .blocklist_utils import is_excluded_word, load_blocked_fragment_keys, load_blocked_word_keys
except ImportError:  # direct execution as python tools/build_indonesian_wordlist.py
    from blocklist_utils import is_excluded_word, load_blocked_fragment_keys, load_blocked_word_keys

ROOT = Path(__file__).resolve().parents[1]
DATA_DIR = ROOT / "tools" / "data"
WORDFREQ_COMMIT = "912caf64b657478d1dff1138efdc078947d54bb1"
WORDFREQ_URL = (
    "https://raw.githubusercontent.com/rspeer/wordfreq/"
    f"{WORDFREQ_COMMIT}/wordfreq/data/small_id.msgpack.gz"
)
WORDFREQ_SHA256 = "6fd891027cd6395b5c038c0e6402fa7e107ffd8973f862053246b897beb1bcd3"
WIKTEXTRACT_URL = "https://kaikki.org/dictionary/downloads/id/id-extract.jsonl.gz"
WIKTEXTRACT_SHA256 = "0c54402893e77610fa7a757cb5c56d0d1134047c0123079f84cee0f8d285dbc6"
WIKTEXTRACT_SNAPSHOT = "2026-10-30 extraction from the 2026-10-01 English Wiktionary dump"

# The source contains many lexical categories. Bound morphemes and non-words are
# excluded, while nouns, verbs, adjectives, function words, numerals, and names
# are kept as Indonesian keyboard vocabulary.
ALLOWED_POS = frozenset({
    "noun", "verb", "adj", "adv", "num", "particle", "pron", "prep",
    "conj", "det", "intj", "interj", "name", "abbrev", "classifier",
    "cop", "modal", "postp", "onomatopoeia",
})
EXCLUDED_QUALITY_TAGS = frozenset({
    "archaic", "dated", "obsolete", "slang", "informal", "colloquial",
    "vulgar", "impolite", "nonstandard", "dialectal", "regional",
    "proscribed", "misspelling", "misspelled", "error-unrecognized-form",
    "error-lua-exec", "nonstandard spelling",
})
WORD_RE = re.compile(r"^[^\W\d_]+(?:[-'][^\W\d_]+)*$", re.UNICODE)
HYPHEN_TRANSLATION = str.maketrans({"‐": "-", "‑": "-", "‒": "-", "–": "-", "−": "-", "’": "'"})


def normalize_indonesian_word(value: str) -> str:
    """Normalize Unicode, case, apostrophes, and Indonesian reduplication hyphens."""
    value = unicodedata.normalize("NFKC", value.translate(HYPHEN_TRANSLATION)).casefold()
    return unicodedata.normalize("NFC", value)


def valid_indonesian_word(value: str) -> bool:
    word = normalize_indonesian_word(value)
    if not 2 <= len(word) <= 40 or not WORD_RE.fullmatch(word):
        return False
    for char in word:
        if char in "-'":
            continue
        if not char.isalpha() or "LATIN" not in unicodedata.name(char, ""):
            return False
    return True


def valid_and_unblocked(word: str, blocked: set[str], blocked_fragments: set[str]) -> bool:
    return valid_indonesian_word(word) and not is_excluded_word(word, blocked, blocked_fragments)


def verify_sha256(path: Path, expected: str, description: str) -> None:
    if hashlib.sha256(path.read_bytes()).hexdigest() != expected:
        raise ValueError(f"Pinned {description} checksum does not match.")


def download_file(url: str, destination: Path) -> None:
    destination.parent.mkdir(parents=True, exist_ok=True)
    request = urllib.request.Request(url, headers={"User-Agent": "YamanKeyboard vocabulary builder/1.0"})
    with urllib.request.urlopen(request, timeout=120) as response:
        with destination.open("wb") as output:
            while True:
                chunk = response.read(1 << 20)
                if not chunk:
                    break
                output.write(chunk)


def iter_wordfreq_tokens(path: Path) -> Iterable[tuple[int, str]]:
    with gzip.open(path, "rb") as compressed:
        buckets = msgpack.unpackb(compressed.read(), raw=False)
    if not isinstance(buckets, list) or len(buckets) < 2:
        raise ValueError("Unexpected pinned Indonesian Wordfreq format.")
    # The first bucket is metadata; smaller indexes indicate higher frequency.
    for bucket_index, bucket in enumerate(buckets[1:], start=1):
        if not isinstance(bucket, list):
            continue
        for token in bucket:
            if isinstance(token, str):
                word = normalize_indonesian_word(token)
                if valid_indonesian_word(word):
                    yield bucket_index, word


def has_excluded_quality(tags: Iterable[str]) -> bool:
    return any(tag.casefold() in EXCLUDED_QUALITY_TAGS for tag in tags)


def usable_entry(record: dict) -> bool:
    if record.get("lang_code") != "id" or record.get("pos") not in ALLOWED_POS:
        return False
    if has_excluded_quality(record.get("tags", [])):
        return False
    senses = record.get("senses") or []
    if not senses:
        return True
    return any(
        not has_excluded_quality(sense.get("tags", []))
        for sense in senses if isinstance(sense, dict)
    )


def add_ranked_word(
    ranks: dict[str, int], value: str, rank: int, blocked: set[str], blocked_fragments: set[str],
) -> bool:
    word = normalize_indonesian_word(value)
    if not valid_and_unblocked(word, blocked, blocked_fragments):
        return False
    ranks[word] = min(ranks.get(word, rank), rank)
    return True


def _single_word_values(items: object) -> Iterable[tuple[str, set[str]]]:
    if not isinstance(items, list):
        return
    for item in items:
        if isinstance(item, str):
            yield item, set()
        elif isinstance(item, dict):
            value = item.get("form") or item.get("word")
            if isinstance(value, str):
                tags = item.get("tags", [])
                yield value, set(tags) if isinstance(tags, list) else set()


def collect_wiktionary(
    path: Path,
    lemma_ranks: dict[str, int],
    suggestion_ranks: dict[str, int],
    blocked: set[str],
    blocked_fragments: set[str],
    *,
    frequency_ceiling: int,
) -> dict[str, int]:
    stats: Counter[str] = Counter()
    with gzip.open(path, "rt", encoding="utf-8") as source:
        for line in source:
            record = json.loads(line)
            if record.get("lang_code") != "id":
                continue
            stats["wiktionary_records"] += 1
            if not usable_entry(record):
                stats["entries_excluded_quality_or_pos"] += 1
                continue
            raw_word = record.get("word")
            if not isinstance(raw_word, str):
                continue
            word = normalize_indonesian_word(raw_word)
            if not valid_indonesian_word(word):
                stats["entries_excluded_shape"] += 1
                continue
            if is_excluded_word(word, blocked, blocked_fragments):
                stats["entries_excluded_blocklist"] += 1
                continue

            # Wordfreq provides frequency order; all Wiktionary headwords fill
            # the long tail while preserving good suggestion rank for common forms.
            add_ranked_word(lemma_ranks, word, frequency_ceiling + 100, blocked, blocked_fragments)
            sense_tags = {
                tag.casefold()
                for sense in (record.get("senses") or []) if isinstance(sense, dict)
                for tag in (sense.get("tags") or [])
            }
            entry_rank = frequency_ceiling + (180 if "form-of" in sense_tags else 100)
            add_ranked_word(suggestion_ranks, word, entry_rank, blocked, blocked_fragments)
            stats["wiktionary_headwords"] += 1

            forms = record.get("forms", [])
            for form, tags in _single_word_values(forms):
                if has_excluded_quality(tags):
                    stats["forms_excluded_quality"] += 1
                    continue
                if add_ranked_word(suggestion_ranks, form, frequency_ceiling + 220, blocked, blocked_fragments):
                    stats["attested_forms"] += 1
                elif valid_indonesian_word(form):
                    stats["forms_excluded_blocklist"] += 1

            # These sparse fields add lexical derivatives and genuine one-word
            # synonyms without importing definitions, examples, or source prose.
            for field, offset in (("derived", 240), ("synonyms", 280), ("related", 320)):
                for related, tags in _single_word_values(record.get(field, [])):
                    if has_excluded_quality(tags):
                        continue
                    if add_ranked_word(suggestion_ranks, related, frequency_ceiling + offset, blocked, blocked_fragments):
                        stats["related_lexical_forms"] += 1

    return dict(stats)


def write_lines(path: Path, values: list[str]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile("w", encoding="utf-8", newline="\n", dir=path.parent, delete=False) as temporary:
        temporary.write("\n".join(values))
        temporary.write("\n")
        temporary_path = Path(temporary.name)
    temporary_path.replace(path)


def build(
    wordfreq_path: Path,
    wiktionary_path: Path,
    lemmas_path: Path,
    suggestions_path: Path,
    *,
    blocked: set[str] | None = None,
    blocked_fragments: set[str] | None = None,
) -> dict[str, int]:
    verify_sha256(wordfreq_path, WORDFREQ_SHA256, "Wordfreq Indonesian source")
    verify_sha256(wiktionary_path, WIKTEXTRACT_SHA256, "Wiktionary Indonesian source")
    blocked_words = load_blocked_word_keys() if blocked is None else blocked
    blocked_sequences = load_blocked_fragment_keys() if blocked_fragments is None else blocked_fragments

    lemma_ranks: dict[str, int] = {}
    suggestion_ranks: dict[str, int] = {}
    for bucket, word in iter_wordfreq_tokens(wordfreq_path):
        if add_ranked_word(lemma_ranks, word, bucket, blocked_words, blocked_sequences):
            add_ranked_word(suggestion_ranks, word, bucket, blocked_words, blocked_sequences)
    wordfreq_tokens = len(lemma_ranks)
    frequency_ceiling = 1_000
    wiktionary_stats = collect_wiktionary(
        wiktionary_path, lemma_ranks, suggestion_ranks, blocked_words, blocked_sequences,
        frequency_ceiling=frequency_ceiling,
    )

    sorted_lemmas = sorted(lemma_ranks, key=lambda word: (lemma_ranks[word], word))
    sorted_suggestions = sorted(suggestion_ranks, key=lambda word: (suggestion_ranks[word], word))
    for values in (sorted_lemmas, sorted_suggestions):
        if any(not valid_and_unblocked(word, blocked_words, blocked_sequences) for word in values):
            raise ValueError("Generated Indonesian vocabulary failed its local safety filter.")
    write_lines(lemmas_path, sorted_lemmas)
    write_lines(suggestions_path, sorted_suggestions)
    return {
        "wordfreq_tokens": wordfreq_tokens,
        **wiktionary_stats,
        "lemmas": len(sorted_lemmas),
        "suggestions": len(sorted_suggestions),
        "lemmas_bytes": lemmas_path.stat().st_size,
        "suggestions_bytes": suggestions_path.stat().st_size,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--wordfreq", type=Path, help="Local pinned small_id.msgpack.gz")
    parser.add_argument("--wiktionary", type=Path, help="Local pinned id-extract.jsonl.gz")
    parser.add_argument("--lemmas-output", type=Path, default=DATA_DIR / "indonesian_lemmas_expanded.txt")
    parser.add_argument("--suggestions-output", type=Path, default=DATA_DIR / "indonesian_suggestions_expanded.txt")
    args = parser.parse_args()

    with tempfile.TemporaryDirectory(prefix="yaman-indonesian-vocabulary-") as temporary:
        temporary_dir = Path(temporary)
        wordfreq = args.wordfreq or temporary_dir / "small_id.msgpack.gz"
        wiktionary = args.wiktionary or temporary_dir / "id-extract.jsonl.gz"
        if args.wordfreq is None:
            download_file(WORDFREQ_URL, wordfreq)
        if args.wiktionary is None:
            download_file(WIKTEXTRACT_URL, wiktionary)
        stats = build(wordfreq, wiktionary, args.lemmas_output, args.suggestions_output)
    print(json.dumps(stats, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
