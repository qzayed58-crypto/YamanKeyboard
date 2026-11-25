#!/usr/bin/env python3
"""Build compressed, prefix-addressable Arabic word suggestions from the novel.

Only exact, single-word forms not already present in the app's bundled Arabic
word/context/dialect assets are emitted. The novel's page contexts, sentences,
and source text are never written. Full two-letter-prefix shards stay gzip
compressed; the keyboard opens only the slice needed for the active prefix.
"""
from __future__ import annotations

import argparse
import collections
import gzip
import io
import json
import re
import subprocess
import unicodedata
from pathlib import Path
from typing import Iterable, Mapping

ARABIC_TOKEN_RE = re.compile(r"[\w\u0640\u064b-\u065f\u0670\u06d6-\u06ed]+", re.UNICODE)
BIDI_CONTROLS = dict.fromkeys(map(ord, "\u200e\u200f\u202a\u202b\u202c\u202d\u202e\u2066\u2067\u2068\u2069\ufeff"), None)
PARENTHETICAL_AFTER_TOKEN_RE = re.compile(
    r"(?P<word>[\w\u0640\u064b-\u065f\u0670\u06d6-\u06ed]+)\s*\((?P<inside>[^()]*)\)", re.UNICODE
)
PARENTHETICAL_RE = re.compile(r"\((?P<inside>[^()]*)\)")
ARABIC_DIACRITIC_CATEGORIES = {"Mn", "Mc", "Me"}


def is_arabic_word(token: str) -> bool:
    letters = [char for char in token if unicodedata.category(char).startswith("L")]
    if not letters or not all(unicodedata.name(char, "").startswith("ARABIC") for char in letters):
        return False
    return all(unicodedata.category(char).startswith(("L", "M")) or char == "ـ" for char in token)


def is_single_arabic_word(token: str) -> bool:
    """A standalone, word-shaped Arabic form; do not normalize its spelling."""
    return (
        bool(token)
        and not any(char.isspace() for char in token)
        and unicodedata.category(token[0]).startswith("L")
        and len(token) <= 40
        and is_arabic_word(token)
    )


def normalize_prefix(text: str) -> str:
    """Match the app's prefix normalization without changing stored word text."""
    out: list[str] = []
    for char in text.lower():
        if char == "ـ" or unicodedata.category(char) in ARABIC_DIACRITIC_CATEGORIES:
            continue
        if char in "أإآٱ":
            out.append("ا")
        elif char == "ى":
            out.append("ي")
        else:
            out.append(char)
    return "".join(out)


def clean_page(page: str) -> str:
    return page.translate(BIDI_CONTROLS).replace("\r", "")


def apply_parenthetical_rule(text: str) -> str:
    """Keep Arabic parenthetical words; omit an Arabic token that labels them."""
    def replace_after_word(match: re.Match[str]) -> str:
        if is_arabic_word(match.group("word")):
            return f" {match.group('inside')} "
        return match.group(0)

    text = PARENTHETICAL_AFTER_TOKEN_RE.sub(replace_after_word, text)
    return PARENTHETICAL_RE.sub(lambda match: f" {match.group('inside')} ", text)


def arabic_words_from_text(text: str) -> Iterable[str]:
    for match in ARABIC_TOKEN_RE.finditer(text):
        word = match.group()
        if is_single_arabic_word(word):
            yield word


def build_vocabulary_from_pages(pages: list[str]) -> collections.Counter[str]:
    """Return exact word-form occurrence counts, with no context or sentence data."""
    counts: collections.Counter[str] = collections.Counter()
    for raw_page in pages:
        page = clean_page(raw_page)
        # Join layout wraps inside paragraphs, but do not join separate paragraphs.
        for paragraph in re.split(r"\n\s*\n+", page):
            joined = re.sub(r"(?<!\n)\n(?!\n)", " ", paragraph)
            counts.update(arabic_words_from_text(apply_parenthetical_rule(joined)))
    return counts


def extract_pages(pdf_path: Path) -> list[str]:
    result = subprocess.run(
        ["pdftotext", "-layout", "-enc", "UTF-8", str(pdf_path), "-"],
        check=True, capture_output=True, text=True, encoding="utf-8",
    )
    pages = result.stdout.split("\f")
    if pages and not pages[-1].strip():
        pages.pop()
    return pages


def existing_arabic_suggestion_words(assets_dir: Path) -> set[str]:
    """Read exact existing word forms without modifying any baseline asset."""
    words: set[str] = set()
    for name in ("suggestion_words_ar.txt", "suggestion_words_ar_corpus.txt", "arabic_dialect_phrases.txt"):
        path = assets_dir / name
        if path.is_file():
            words.update(arabic_words_from_text(path.read_text(encoding="utf-8")))

    # Context candidates are also already available to the keyboard. Only their
    # single-word values count here; keys and phrases are never extracted.
    for path in sorted(assets_dir.glob("next_words_ar*.json")):
        try:
            value = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError):
            continue
        if not isinstance(value, dict):
            continue
        for candidates in value.values():
            if isinstance(candidates, str):
                candidates = [candidates]
            if isinstance(candidates, list):
                words.update(word for word in candidates if isinstance(word, str) and is_single_arabic_word(word))
    return words


def codepoint_key(chars: tuple[str, ...]) -> str:
    return "_".join(f"{ord(char):04x}" for char in chars)


def write_gzip_lines(path: Path, words: Iterable[str]) -> tuple[int, int]:
    """Write deterministic gzip UTF-8 word lines; return (raw bytes, gzip bytes)."""
    ordered = list(words)
    payload = ("\n".join(ordered) + ("\n" if ordered else "")).encode("utf-8")
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("wb") as raw_file:
        with gzip.GzipFile(filename="", mode="wb", fileobj=raw_file, compresslevel=9, mtime=0) as zipped:
            zipped.write(payload)
    return len(payload), path.stat().st_size


def write_word_shards(
    word_counts: Mapping[str, int],
    existing_words: set[str],
    output_dir: Path,
    preview_limit: int = 8,
) -> dict[str, int]:
    """Write a tiny one-letter preview plus exact two-letter gzip slices.

    A one-character prefix needs only a small top-word preview. For two or more
    characters, the matching two-codepoint shard is sufficient for lookup. Word
    lines keep source order (frequency first), and exact diacritics are intact.
    """
    ordered_new = [
        word for word, _count in sorted(word_counts.items(), key=lambda item: (-item[1], item[0]))
        if is_single_arabic_word(word) and word not in existing_words
    ]
    one_letter: dict[str, list[str]] = collections.defaultdict(list)
    two_letters: dict[tuple[str, str], list[str]] = collections.defaultdict(list)
    for word in ordered_new:
        normalized = normalize_prefix(word)
        if not normalized:
            continue
        chars = tuple(normalized)
        one_letter[chars[0]].append(word)
        if len(chars) >= 2:
            two_letters[(chars[0], chars[1])].append(word)

    for subdir in ("one", "two"):
        directory = output_dir / subdir
        if directory.exists():
            for old_file in directory.glob("*.txt.gz"):
                old_file.unlink()

    raw_bytes = gzip_bytes = shard_count = 0
    preview_count = 0
    for first, words in sorted(one_letter.items()):
        preview = words[:max(0, preview_limit)]
        # One-codepoint words have no two-letter shard, so retain every exact
        # vocalized form even if that makes this tiny preview exceed its limit.
        preview_set = set(preview)
        for word in words:
            if len(normalize_prefix(word)) == 1 and word not in preview_set:
                preview.append(word)
                preview_set.add(word)
        raw, zipped = write_gzip_lines(output_dir / "one" / f"{codepoint_key((first,))}.txt.gz", preview)
        raw_bytes += raw
        gzip_bytes += zipped
        shard_count += 1
        preview_count += len(preview)
    for prefix, words in sorted(two_letters.items()):
        raw, zipped = write_gzip_lines(output_dir / "two" / f"{codepoint_key(prefix)}.txt.gz", words)
        raw_bytes += raw
        gzip_bytes += zipped
        shard_count += 1

    max_two_gzip = max(
        (path.stat().st_size for path in (output_dir / "two").glob("*.txt.gz")),
        default=0,
    )
    max_two_raw = max(
        (len(gzip.decompress(path.read_bytes())) for path in (output_dir / "two").glob("*.txt.gz")),
        default=0,
    )
    return {
        "new_words": len(ordered_new),
        "one_letter_previews": len(one_letter),
        "preview_candidates": preview_count,
        "two_letter_shards": len(two_letters),
        "shards_total": shard_count,
        "raw_bytes_including_preview": raw_bytes,
        "gzip_bytes_including_preview": gzip_bytes,
        "max_two_letter_shard_gzip_bytes": max_two_gzip,
        "max_two_letter_shard_raw_bytes": max_two_raw,
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("private_pdf", type=Path, help="local novel PDF; it is not copied")
    parser.add_argument("--assets-dir", type=Path, default=Path("app/src/main/assets"))
    parser.add_argument("--output-dir", type=Path, default=None)
    parser.add_argument("--preview-limit", type=int, default=8)
    args = parser.parse_args()

    if args.preview_limit < 1:
        parser.error("--preview-limit must be at least 1")
    output_dir = args.output_dir or args.assets_dir / "novel_words_ar"
    pages = extract_pages(args.private_pdf)
    counts = build_vocabulary_from_pages(pages)
    existing = existing_arabic_suggestion_words(args.assets_dir)
    stats = write_word_shards(counts, existing, output_dir, args.preview_limit)
    print(
        f"pages={len(pages)} unique_exact_book_forms={len(counts)} "
        f"existing_exact_forms={len(existing)} {json.dumps(stats, ensure_ascii=False, sort_keys=True)}"
    )


if __name__ == "__main__":
    main()
