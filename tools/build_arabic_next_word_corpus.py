#!/usr/bin/env python3
"""Build the bundled Arabic next-word index from a private, local sentence file.

Input: UTF-8 text, one sentence per line. The source file is never copied or
uploaded; only the compact context -> ranked completions JSON is written.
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


def build(source: Path) -> dict[str, list[str]]:
    counts: dict[str, collections.Counter[str]] = collections.defaultdict(collections.Counter)
    for line in source.read_text(encoding="utf-8-sig").splitlines():
        line = re.sub(r"^\s*\d+\s*[.)]\s*", "", line)
        # Ignore bracketed editorial material consistently with runtime context handling.
        line = re.sub(r"\[[^]]*\]|\([^)]*\)", " ", line)
        for sentence in BARRIER_RE.split(line):
            for words in arabic_runs(sentence):
                for index, next_word in enumerate(words):
                    for n in range(1, min(MAX_CONTEXT, index) + 1):
                        key = " ".join(words[index - n:index])
                        counts[key][next_word] += 1
    # Keep every distinct continuation; rank by frequency then lexical order for
    # reproducibility. Do not truncate to seven: the app applies suppression and
    # the four-slot UI limit only after filtering candidates.
    return {
        key: [word for word, _ in sorted(freq.items(), key=lambda pair: (-pair[1], pair[0]))]
        for key, freq in sorted(counts.items())
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("private_sentences", type=Path, help="local UTF-8 file, one sentence per line")
    parser.add_argument("--output", type=Path, default=Path("app/src/main/assets/next_words_ar_corpus.json"))
    args = parser.parse_args()
    index = build(args.private_sentences)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(index, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
    print(f"Wrote {len(index)} contexts; max continuations={max(map(len, index.values()), default=0)}; source kept local.")


if __name__ == "__main__":
    main()
