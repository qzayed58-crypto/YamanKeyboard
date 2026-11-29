#!/usr/bin/env python3
"""Build a deterministic optional Korean Hangul suggestion pack."""
from __future__ import annotations

import argparse
import csv
import gzip
import hashlib
import io
import json
import re
import unicodedata
import urllib.request
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

try:
    from .blocklist_utils import is_excluded_word, load_blocked_fragment_keys, load_blocked_word_keys
except ImportError:  # direct execution as python tools/build_korean_language_pack.py
    from blocklist_utils import is_excluded_word, load_blocked_fragment_keys, load_blocked_word_keys

ROOT = Path(__file__).resolve().parents[1]
DATA_DIR = ROOT / "tools" / "data"
SOURCE_URL = "https://shiberu.app/data/frequency/ko-frequency-2026.tsv.gz"
SOURCE_PAGE = "https://shiberu.app/korean-frequency-list"
SOURCE_README_URL = "https://shiberu.app/data/frequency/ko-frequency-2026-README.txt"
SOURCE_LICENSE_URL = "https://shiberu.app/data/frequency/LICENSE.txt"
SOURCE_SHA256 = "6d219d79a027b8a4ca066b3e11fba84c49f9f93dfe7cad0e27d88fd9a8af4a3e"
SOURCE_BYTES = 678_093
README_SHA256 = "a2dfc9482d75b745d074bb4acbe23e533b1ca2b5c5adeca6ec331b117d86a30c"
README_BYTES = 4_096
LICENSE_SHA256 = "9ba9550ad48438d0836ddab3da480b3b69ffa0aac7b7878b5a0039e7ab429411"
LICENSE_BYTES = 18_657
SOURCE_ROWS = 80_000
EXPECTED_WORD_COUNT = 79_358
WORD_FILE = "korean_suggestions.txt"
SOURCE_README_FILE = DATA_DIR / "korean_frequency_2026_README.txt"
LICENSE_FILE = DATA_DIR / "CC-BY-4.0.txt"
NOTICE_FILE = ROOT / "tools" / "korean_language_pack_notice.txt"
HANGUL_WORD_RE = re.compile(r"[\uac00-\ud7a3]+\Z")


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def _download_checked(url: str, expected_sha: str, expected_bytes: int) -> bytes:
    request = urllib.request.Request(
        url,
        headers={
            "User-Agent": "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/132 Safari/537.36",
            "Accept": "*/*",
            "Referer": SOURCE_PAGE,
        },
    )
    with urllib.request.urlopen(request, timeout=180) as response:
        data = response.read()
    if len(data) != expected_bytes or sha256(data) != expected_sha:
        raise ValueError(f"Pinned Korean vocabulary source failed integrity verification: {url}")
    return data


def download_sources() -> tuple[bytes, bytes, bytes]:
    """Download the pinned source, its redistribution README, and CC BY 4.0 text."""
    source = _download_checked(SOURCE_URL, SOURCE_SHA256, SOURCE_BYTES)
    readme = _download_checked(SOURCE_README_URL, README_SHA256, README_BYTES)
    license_text = _download_checked(SOURCE_LICENSE_URL, LICENSE_SHA256, LICENSE_BYTES)
    return source, readme, license_text


def parse_frequency_list(source_gzip: bytes) -> list[tuple[int, str]]:
    """Return valid NFC Hangul dictionary forms in source frequency order."""
    text = gzip.decompress(source_gzip).decode("utf-8-sig")
    reader = csv.DictReader(io.StringIO(text), delimiter="\t")
    if reader.fieldnames != ["rank", "lemma", "per_million"]:
        raise ValueError("Unexpected Korean frequency-list columns")
    rows: list[tuple[int, str]] = []
    seen_ranks: set[int] = set()
    seen_words: set[str] = set()
    for row in reader:
        rank = int(row["rank"])
        word = unicodedata.normalize("NFC", row["lemma"].strip())
        if rank in seen_ranks or not word:
            raise ValueError("Korean frequency list contains a duplicate rank or blank lemma")
        seen_ranks.add(rank)
        if not HANGUL_WORD_RE.fullmatch(word):
            continue
        if word in seen_words:
            continue
        seen_words.add(word)
        rows.append((rank, word))
    if len(seen_ranks) != SOURCE_ROWS or seen_ranks != set(range(1, SOURCE_ROWS + 1)):
        raise ValueError("Korean frequency list does not contain the pinned 80,000 ranks")
    return rows


def valid_korean_word(word: str) -> bool:
    return bool(HANGUL_WORD_RE.fullmatch(unicodedata.normalize("NFC", word))) and 1 <= len(word) <= 40


def suggestion_bytes(
    rows: list[tuple[int, str]],
    *,
    blocked_words: set[str] | None = None,
    blocked_fragments: set[str] | None = None,
) -> bytes:
    blocked_words = load_blocked_word_keys() if blocked_words is None else blocked_words
    blocked_fragments = load_blocked_fragment_keys() if blocked_fragments is None else blocked_fragments
    words: list[str] = []
    seen: set[str] = set()
    for _rank, word in rows:
        if not valid_korean_word(word) or word in seen or is_excluded_word(word, blocked_words, blocked_fragments):
            continue
        seen.add(word)
        words.append(word)
    if not words:
        raise ValueError("Korean suggestion vocabulary is empty")
    return ("\n".join(words) + "\n").encode("utf-8")


def build_payloads(
    source_gzip: bytes,
    source_readme: bytes,
    license_text: bytes,
    *,
    blocked_words: set[str] | None = None,
    blocked_fragments: set[str] | None = None,
    expected_count: int | None = EXPECTED_WORD_COUNT,
    verify_source: bool = True,
) -> dict[str, bytes]:
    if verify_source:
        if len(source_gzip) != SOURCE_BYTES or sha256(source_gzip) != SOURCE_SHA256:
            raise ValueError("Pinned Korean vocabulary source failed integrity verification")
        if len(source_readme) != README_BYTES or sha256(source_readme) != README_SHA256:
            raise ValueError("Pinned Korean source README failed integrity verification")
        if len(license_text) != LICENSE_BYTES or sha256(license_text) != LICENSE_SHA256:
            raise ValueError("Pinned CC BY 4.0 license text failed integrity verification")
    rows = parse_frequency_list(source_gzip)
    words = suggestion_bytes(rows, blocked_words=blocked_words, blocked_fragments=blocked_fragments)
    word_list = words.decode("utf-8").splitlines()
    if expected_count is not None and len(word_list) != expected_count:
        raise ValueError(f"Expected {expected_count} Korean entries, got {len(word_list)}")
    if len(word_list) != len(set(word_list)) or not words.endswith(b"\n"):
        raise ValueError("Korean suggestion vocabulary is not uniquely line-terminated")

    notice = NOTICE_FILE.read_bytes()
    payloads = {
        WORD_FILE: words,
        "NOTICE.txt": notice,
        "SOURCE-README.txt": source_readme,
        "LICENSE-CC-BY-4.0.txt": license_text,
    }
    manifest = {
        "language": "Korean (한국어, Hangul)",
        "generator": "tools/build_korean_language_pack.py",
        "sources": [
            {
                "name": "Shiberu Korean Word Frequency List 2026",
                "url": SOURCE_PAGE,
                "file": "ko-frequency-2026.tsv.gz",
                "sha256": SOURCE_SHA256,
                "source_rows": SOURCE_ROWS,
                "license": "CC BY 4.0",
                "license_url": "https://creativecommons.org/licenses/by/4.0/",
                "attribution": "Shiberu Korean Word Frequency List 2026 by Shiberu (https://shiberu.app/korean-frequency-list), licensed under CC BY 4.0.",
            }
        ],
        "notes": [
            "Only Hangul dictionary-form lemmas are retained; entries are ranked by the source frequency rank.",
            "No source sentences, glosses, or definitions are redistributed.",
            "Local complete-word and in-word sequence exclusions are applied before serialization.",
            "The pack is an offline suggestion vocabulary, not a Korean morphological analyzer.",
        ],
        "files": {
            WORD_FILE: {"entries": len(word_list), "bytes": len(words), "sha256": sha256(words)},
        },
        "licenses": {
            "NOTICE.txt": {"bytes": len(notice), "sha256": sha256(notice)},
            "SOURCE-README.txt": {"bytes": len(source_readme), "sha256": sha256(source_readme)},
            "LICENSE-CC-BY-4.0.txt": {"bytes": len(license_text), "sha256": sha256(license_text)},
        },
    }
    payloads["manifest.json"] = (json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n").encode("utf-8")
    return payloads


def build_archive(
    output: Path,
    *,
    source_gzip: bytes | None = None,
    source_readme: bytes | None = None,
    license_text: bytes | None = None,
    verify_source: bool = True,
    expected_count: int | None = EXPECTED_WORD_COUNT,
) -> str:
    if source_gzip is None or source_readme is None or license_text is None:
        downloaded = download_sources()
        source_gzip = source_gzip or downloaded[0]
        source_readme = source_readme or downloaded[1]
        license_text = license_text or downloaded[2]
    payloads = build_payloads(
        source_gzip,
        source_readme,
        license_text,
        verify_source=verify_source,
        expected_count=expected_count,
    )
    output.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(output, "w", compression=ZIP_DEFLATED, compresslevel=9) as archive:
        for name, data in sorted(payloads.items()):
            info = ZipInfo(name, date_time=(2020, 1, 1, 0, 0, 0))
            info.compress_type = ZIP_DEFLATED
            info.external_attr = 0o100644 << 16
            archive.writestr(info, data, compress_type=ZIP_DEFLATED, compresslevel=9)
    return sha256(output.read_bytes())


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True, help="Destination ZIP path")
    parser.add_argument("--words-output", type=Path, help="Also write the reviewed, frequency-ordered plain-text vocabulary")
    args = parser.parse_args()
    source, readme, license_text = download_sources()
    payloads = build_payloads(source, readme, license_text)
    if args.words_output:
        args.words_output.parent.mkdir(parents=True, exist_ok=True)
        args.words_output.write_bytes(payloads[WORD_FILE])
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(args.output, "w", compression=ZIP_DEFLATED, compresslevel=9) as archive:
        for name, data in sorted(payloads.items()):
            info = ZipInfo(name, date_time=(2020, 1, 1, 0, 0, 0))
            info.compress_type = ZIP_DEFLATED
            info.external_attr = 0o100644 << 16
            archive.writestr(info, data, compress_type=ZIP_DEFLATED, compresslevel=9)
    print(f"archive={args.output}")
    print(f"archive_sha256={sha256(args.output.read_bytes())}")
    print(f"archive_bytes={args.output.stat().st_size}")
    print(f"suggestion_entries={len(payloads[WORD_FILE].decode('utf-8').splitlines())}")
    if args.words_output:
        print(f"words={args.words_output}")
        print(f"words_sha256={sha256(payloads[WORD_FILE])}")


if __name__ == "__main__":
    main()
