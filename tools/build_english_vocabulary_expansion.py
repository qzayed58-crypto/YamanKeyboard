#!/usr/bin/env python3
"""Create an English vocabulary extension from pinned, attributed open data.

The output is a compact newline-delimited list of lower-case, single-token words.
Wordfreq candidates are frequency-ranked and checked against Princeton WordNet;
GeoNames contributes countries, capitals, and populated-place name components.
"""
from __future__ import annotations

import argparse
import gzip
import hashlib
import re
import tempfile
import urllib.request
import zipfile
from pathlib import Path
from typing import Iterable

import msgpack

from blocklist_utils import load_blocked_word_keys

ROOT = Path(__file__).resolve().parents[1]
DATA_DIR = ROOT / "tools" / "data"
OUTPUT = DATA_DIR / "english_vocabulary_expansion.txt"
BASELINE_WORDS = DATA_DIR / "english_existing_suggestion_words_ef88b71.txt.gz"
SOURCE_REVISION = "912caf64b657478d1dff1138efdc078947d54bb1"
WORDFREQ_URL = (
    "https://raw.githubusercontent.com/rspeer/wordfreq/"
    f"{SOURCE_REVISION}/wordfreq/data/large_en.msgpack.gz"
)
WORDFREQ_SHA256 = "dffae8066b78dce0a6667cf5f58e567054f902674667090a7ac8a8a44628b05c"
GEONAMES_CITIES_URL = "https://download.geonames.org/export/dump/cities15000.zip"
GEONAMES_CITIES_SHA256 = "ef92c9b4d801f1da959372f53d2f586517b704239ea0b8756045a3d804438779"
GEONAMES_COUNTRIES_URL = "https://download.geonames.org/export/dump/countryInfo.txt"
GEONAMES_COUNTRIES_SHA256 = "79f8f59ea01cbb40438bf1856dd6c2ff201f03f8fc72d0530b2646aaf603ef04"
TOP_FREQUENT_ALPHA_TOKENS = 75_000
MIN_CITY_POPULATION = 50_000
WORD_RE = re.compile(r"^[a-z]{2,40}$")
TOKEN_RE = re.compile(r"[A-Za-z]+")


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def fetch_pinned(url: str, path: Path, expected_sha256: str) -> Path:
    path.parent.mkdir(parents=True, exist_ok=True)
    if path.is_file() and sha256(path.read_bytes()) == expected_sha256:
        return path
    request = urllib.request.Request(
        url,
        headers={"User-Agent": "YamanKeyboard open vocabulary data builder"},
    )
    with urllib.request.urlopen(request, timeout=180) as response, path.open("wb") as output:
        while True:
            block = response.read(1024 * 1024)
            if not block:
                break
            output.write(block)
    if sha256(path.read_bytes()) != expected_sha256:
        path.unlink(missing_ok=True)
        raise ValueError(f"Pinned source checksum mismatch: {path.name}")
    return path


def read_lines(path: Path) -> list[str]:
    return [line.strip().lower() for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]


def existing_english_words() -> set[str]:
    if not BASELINE_WORDS.is_file():
        raise FileNotFoundError(f"Missing pinned baseline vocabulary: {BASELINE_WORDS.name}")
    baseline = gzip.decompress(BASELINE_WORDS.read_bytes()).decode("utf-8").splitlines()
    stable_sources = (
        DATA_DIR / "english_existing_wordlist.txt",
        DATA_DIR / "english_wordlist_20k.txt",
    )
    values = baseline + [word for path in stable_sources for word in read_lines(path)]
    return {word.strip().lower() for word in values if WORD_RE.fullmatch(word.strip().lower())}


def source_frequency_words(path: Path) -> Iterable[str]:
    from nltk.corpus import wordnet as wn

    with gzip.open(path, "rb") as compressed:
        buckets = msgpack.unpackb(compressed.read(), raw=False)
    if not isinstance(buckets, list) or len(buckets) < 2:
        raise ValueError("Unexpected pinned Wordfreq frequency-list format")
    seen: set[str] = set()
    alpha_tokens_seen = 0
    for bucket in buckets[1:]:
        if not isinstance(bucket, list):
            continue
        for token in bucket:
            if not isinstance(token, str):
                continue
            word = token.strip().lower()
            if not WORD_RE.fullmatch(word) or word in seen:
                continue
            seen.add(word)
            alpha_tokens_seen += 1
            if wn.synsets(word):
                yield word
            if alpha_tokens_seen >= TOP_FREQUENT_ALPHA_TOKENS:
                return
    raise ValueError("Pinned Wordfreq source did not contain the expected token range")


def geonames_words(cities_zip: Path, countries_file: Path) -> Iterable[str]:
    for raw_line in countries_file.read_text(encoding="utf-8").splitlines():
        if not raw_line or raw_line.startswith("#"):
            continue
        fields = raw_line.split("\t")
        if len(fields) < 6:
            continue
        for value in (fields[4], fields[5]):
            for token in TOKEN_RE.findall(value):
                word = token.lower()
                if WORD_RE.fullmatch(word):
                    yield word

    with zipfile.ZipFile(cities_zip) as archive:
        text_name = next((name for name in archive.namelist() if name.endswith(".txt")), None)
        if text_name is None:
            raise ValueError("GeoNames city archive does not contain a tab-separated data file")
        with archive.open(text_name) as source:
            for raw_line in source:
                fields = raw_line.decode("utf-8").rstrip("\r\n").split("\t")
                if len(fields) <= 14:
                    continue
                try:
                    population = int(fields[14])
                except ValueError:
                    continue
                if population < MIN_CITY_POPULATION:
                    continue
                # GeoNames columns: primary name, ASCII name, ... population.
                for token in TOKEN_RE.findall(fields[2] or fields[1]):
                    word = token.lower()
                    if WORD_RE.fullmatch(word):
                        yield word


def curated_words() -> Iterable[str]:
    for name in (
        "english_geography_seed.txt",
        "english_landmark_seed.txt",
        "english_domain_seed.txt",
    ):
        path = DATA_DIR / name
        if not path.is_file():
            raise FileNotFoundError(f"Required curated vocabulary seed is missing: {path.name}")
        yield from read_lines(path)


def write_lines(path: Path, words: list[str]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(
        "w", encoding="utf-8", newline="\n", dir=path.parent, delete=False
    ) as temporary:
        temporary.write("\n".join(words))
        temporary.write("\n")
        temporary_path = Path(temporary.name)
    temporary_path.replace(path)


def build(source_dir: Path, output: Path = OUTPUT) -> dict[str, int]:
    try:
        from nltk.corpus import wordnet as wn
        wn.ensure_loaded()
    except (ImportError, LookupError) as exc:
        raise RuntimeError(
            "Install tools/requirements-english-corpus.txt and NLTK WordNet before building."
        ) from exc

    wordfreq_path = fetch_pinned(
        WORDFREQ_URL, source_dir / "large_en.msgpack.gz", WORDFREQ_SHA256
    )
    cities_path = fetch_pinned(
        GEONAMES_CITIES_URL, source_dir / "cities15000.zip", GEONAMES_CITIES_SHA256
    )
    countries_path = fetch_pinned(
        GEONAMES_COUNTRIES_URL, source_dir / "countryInfo.txt", GEONAMES_COUNTRIES_SHA256
    )

    seen = existing_english_words()
    blocked = load_blocked_word_keys()
    added_by_source = {"wordfreq": 0, "geonames": 0, "curated": 0}
    blocked_skipped = 0
    ordered: list[str] = []

    def add(word: str, source: str) -> None:
        nonlocal blocked_skipped
        normalized = word.strip().lower()
        if not WORD_RE.fullmatch(normalized) or normalized in seen:
            return
        if normalized in blocked:
            blocked_skipped += 1
            return
        seen.add(normalized)
        ordered.append(normalized)
        added_by_source[source] += 1

    for word in source_frequency_words(wordfreq_path):
        add(word, "wordfreq")
    for word in geonames_words(cities_path, countries_path):
        add(word, "geonames")
    for word in curated_words():
        add(word, "curated")

    write_lines(output, ordered)
    return {
        **added_by_source,
        "total_added": len(ordered),
        "bytes": output.stat().st_size,
        "blocked_words_skipped": blocked_skipped,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--source-dir",
        type=Path,
        default=Path(tempfile.gettempdir()) / "yaman-lexicon-sources",
        help="Cache directory for the pinned source downloads",
    )
    parser.add_argument("--output", type=Path, default=OUTPUT)
    args = parser.parse_args()
    stats = build(args.source_dir, args.output)
    print(
        "Built English vocabulary expansion: "
        f"{stats['total_added']} unique additions; "
        f"{stats['wordfreq']} frequency words, {stats['geonames']} place-name components, "
        f"{stats['curated']} curated terms; {stats['bytes']} bytes."
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
