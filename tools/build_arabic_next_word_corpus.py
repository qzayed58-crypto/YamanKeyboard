#!/usr/bin/env python3
"""Build local Arabic word-completion and next-word assets from a private sentence file.

Input: UTF-8 text, one sentence per line. The source file is never copied or
uploaded; only the compact word list and context -> ranked completions JSON are written.
"""
import argparse
import collections
import json
import re
import unicodedata
from pathlib import Path

BARRIER_RE = re.compile(r"[.!?؟۔\n]+")
MAX_CONTEXT = 24


def arabic_runs(text: str) -> list[list[str]]:
    """Non-Arabic words and digits terminate a run rather than joining languages."""
    runs: list[list[str]] = []
    words: list[str] = []
    token: list[str] = []

    def flush_token() -> None:
        if not token:
            return
        word = "".join(token).lower()
        token.clear()
        letters = [ch for ch in word if unicodedata.category(ch).startswith("L")]
        if letters and all(unicodedata.name(ch, "").startswith("ARABIC") for ch in letters):
            words.append(word)
        elif words:
            runs.append(words[:])
            words.clear()

    for ch in text:
        category = unicodedata.category(ch)
        if category.startswith(("L", "M")):
            token.append(ch)
        else:
            flush_token()
            if category.startswith("N") and words:
                runs.append(words[:])
                words.clear()
    flush_token()
    if words:
        runs.append(words)
    return runs


def iter_arabic_runs(source: Path):
    """Yield every eligible Arabic word run after removing annotations and row numbers."""
    for line in source.read_text(encoding="utf-8-sig").splitlines():
        line = re.sub(r"^\s*\d+\s*[.)]\s*", "", line)
        line = re.sub(r"\[[^]]*\]|\([^)]*\)", " ", line)
        for sentence in BARRIER_RE.split(line):
            yield from arabic_runs(sentence)


def build_words(source: Path) -> list[str]:
    """Return every distinct eligible word, most frequent first, including sentence starts."""
    frequencies: collections.Counter[str] = collections.Counter()
    for words in iter_arabic_runs(source):
        frequencies.update(words)
    return sorted(frequencies, key=lambda word: (-frequencies[word], word))


def build(source: Path) -> dict[str, list[str]]:
    counts: dict[str, collections.Counter[str]] = collections.defaultdict(collections.Counter)
    for words in iter_arabic_runs(source):
        for index, next_word in enumerate(words):
            for n in range(1, min(MAX_CONTEXT, index) + 1):
                key = " ".join(words[index - n:index])
                counts[key][next_word] += 1
    # Keep every distinct continuation; rank by frequency then lexical order for
    # reproducibility. Do not truncate to seven: the app filters and caps results.
    return {
        key: [word for word, _ in sorted(freq.items(), key=lambda pair: (-pair[1], pair[0]))]
        for key, freq in sorted(counts.items())
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("private_sentences", type=Path, help="local UTF-8 file, one sentence per line")
    parser.add_argument("--output", type=Path, default=Path("app/src/main/assets/next_words_ar_corpus.json"))
    parser.add_argument("--words-output", type=Path, default=Path("app/src/main/assets/suggestion_words_ar_corpus.txt"))
    args = parser.parse_args()

    index = build(args.private_sentences)
    words = build_words(args.private_sentences)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.words_output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(index, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
    args.words_output.write_text("\n".join(words) + "\n", encoding="utf-8")
    print(
        f"Wrote {len(words)} unique words and {len(index)} contexts "
        f"({sum(map(len, index.values()))} distinct context-word pairs); source kept local."
    )


if __name__ == "__main__":
    main()
