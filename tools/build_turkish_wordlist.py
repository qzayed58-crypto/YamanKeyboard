#!/usr/bin/env python3
"""Build Turkish keyboard vocabulary from pinned wordfreq data and Zeyrek.

The selected 10,000 entries are lemmas ranked by their most frequent attested
surface form. The suggestion output includes those lemmas and every distinct,
standard-orthography surface form in the source that Zeyrek maps to a selected
lemma. Turkish morphology is productive, so this does not claim to enumerate
every theoretically possible suffix combination.
"""
from __future__ import annotations

import argparse
import gzip
import hashlib
import os
import sys
import tempfile
import urllib.request
from contextlib import contextmanager
from pathlib import Path
from typing import Iterable

import msgpack
import zeyrek.morphology as zeyrek_morphology
from zeyrek import tr

SOURCE_COMMIT = "912caf64b657478d1dff1138efdc078947d54bb1"
SOURCE_URL = (
    "https://raw.githubusercontent.com/rspeer/wordfreq/"
    f"{SOURCE_COMMIT}/wordfreq/data/small_tr.msgpack.gz"
)
SOURCE_SHA256 = "10980704ee3ac5b52f226579251905412a04ead57092a12182dd0b8be6a765df"
TURKISH_ALPHABET = frozenset("abcçdefgğhıijklmnoöprsştuüvyzâîû")
LEMMA_COUNT = 10_000


@contextmanager
def silence_analyzer_output():
    """Suppress Zeyrek diagnostics at the file-descriptor level, including log handlers."""
    sys.stdout.flush()
    sys.stderr.flush()
    saved_stdout = os.dup(1)
    saved_stderr = os.dup(2)
    null_fd = os.open(os.devnull, os.O_WRONLY)
    try:
        os.dup2(null_fd, 1)
        os.dup2(null_fd, 2)
        yield
    finally:
        os.dup2(saved_stdout, 1)
        os.dup2(saved_stderr, 2)
        os.close(saved_stdout)
        os.close(saved_stderr)
        os.close(null_fd)


def valid_turkish_word(word: str) -> bool:
    normalized = tr.lower(word)
    return (
        normalized == word
        and 0 < len(word) <= 40
        and all(char in TURKISH_ALPHABET for char in word)
    )


def download_source(destination: Path) -> None:
    destination.parent.mkdir(parents=True, exist_ok=True)
    request = urllib.request.Request(
        SOURCE_URL,
        headers={"User-Agent": "YamanKeyboard Turkish lexicon builder"},
    )
    with urllib.request.urlopen(request, timeout=90) as response, destination.open("wb") as output:
        output.write(response.read())


def verify_source(path: Path) -> None:
    digest = hashlib.sha256(path.read_bytes()).hexdigest()
    if digest != SOURCE_SHA256:
        raise ValueError("The pinned wordfreq source checksum does not match.")


def source_tokens(path: Path) -> Iterable[tuple[int, str]]:
    with gzip.open(path, "rb") as compressed:
        buckets = msgpack.unpackb(compressed.read(), raw=False)
    if not isinstance(buckets, list) or len(buckets) < 2:
        raise ValueError("Unexpected wordfreq frequency-list format.")
    # The first element is metadata; lower bin indexes are more frequent.
    for bucket_index, bucket in enumerate(buckets[1:], start=1):
        if not isinstance(bucket, list):
            continue
        for token in bucket:
            if isinstance(token, str) and valid_turkish_word(token):
                yield bucket_index, token


def write_lines(path: Path, values: list[str]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(
        "w", encoding="utf-8", newline="\n", dir=path.parent, delete=False
    ) as temporary:
        temporary.write("\n".join(values))
        temporary.write("\n")
        temp_path = Path(temporary.name)
    temp_path.replace(path)


def build(source_path: Path, suggestions_path: Path, lemmas_path: Path) -> tuple[int, int]:
    verify_source(source_path)
    # The builder analyzes one token at a time; no optional NLTK Punkt data is needed.
    zeyrek_morphology._tokenize_text = lambda text: [text]
    forms_by_lemma: dict[str, set[str]] = {}
    best_bin_by_lemma: dict[str, int] = {}
    source_bin_by_form: dict[str, int] = {}

    with silence_analyzer_output():
        analyzer = zeyrek_morphology.MorphAnalyzer()
        for bucket_index, surface in source_tokens(source_path):
            source_bin_by_form[surface] = min(
                source_bin_by_form.get(surface, bucket_index), bucket_index
            )
            analyses = analyzer._parse(surface)
            analyses = analyzer.filter_proper_nouns(surface, analyses)
            lemmas = {
                tr.lower(analysis.dict_item.lemma)
                for analysis in analyses
                if analysis is not None and analysis.dict_item is not None
            }
            for lemma in lemmas:
                if not valid_turkish_word(lemma):
                    continue
                forms_by_lemma.setdefault(lemma, set()).add(surface)
                best_bin_by_lemma[lemma] = min(
                    best_bin_by_lemma.get(lemma, bucket_index), bucket_index
                )

    ranked_lemmas = sorted(
        best_bin_by_lemma,
        key=lambda lemma: (best_bin_by_lemma[lemma], lemma),
    )
    if len(ranked_lemmas) < LEMMA_COUNT:
        raise ValueError(f"Only {len(ranked_lemmas)} Turkish lemmas passed validation.")
    selected_lemmas = ranked_lemmas[:LEMMA_COUNT]

    selected_forms: dict[str, int] = {}
    for lemma in selected_lemmas:
        for surface in forms_by_lemma.get(lemma, ()):
            selected_forms[surface] = source_bin_by_form[surface]
        selected_forms[lemma] = min(
            selected_forms.get(lemma, best_bin_by_lemma[lemma]),
            best_bin_by_lemma[lemma],
        )

    sorted_forms = sorted(selected_forms, key=lambda word: (selected_forms[word], word))
    write_lines(lemmas_path, selected_lemmas)
    write_lines(suggestions_path, sorted_forms)
    return len(selected_lemmas), len(sorted_forms)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, help="Use a local copy of the pinned .msgpack.gz source.")
    parser.add_argument(
        "--suggestions-output",
        type=Path,
        default=Path("tools/data/turkish_suggestions_10000.txt"),
    )
    parser.add_argument(
        "--lemmas-output",
        type=Path,
        default=Path("tools/data/turkish_lemmas_10000.txt"),
    )
    args = parser.parse_args()
    if args.source:
        lemma_count, form_count = build(args.source, args.suggestions_output, args.lemmas_output)
    else:
        with tempfile.TemporaryDirectory(prefix="yaman-turkish-words-") as temporary:
            source_path = Path(temporary) / "small_tr.msgpack.gz"
            download_source(source_path)
            lemma_count, form_count = build(source_path, args.suggestions_output, args.lemmas_output)
    print(f"Built {lemma_count} distinct lemmas and {form_count} attested suggestion forms.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
