#!/usr/bin/env python3
"""Build a deterministic, optional Indonesian keyboard language-pack archive."""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

try:
    from .blocklist_utils import is_excluded_word, load_blocked_fragment_keys, load_blocked_word_keys
    from .build_indonesian_wordlist import valid_indonesian_word
except ImportError:  # direct execution as python tools/build_indonesian_language_pack.py
    from blocklist_utils import is_excluded_word, load_blocked_fragment_keys, load_blocked_word_keys
    from build_indonesian_wordlist import valid_indonesian_word

ROOT = Path(__file__).resolve().parents[1]
DATA_DIR = ROOT / "tools" / "data"
WORDFREQ_COMMIT = "912caf64b657478d1dff1138efdc078947d54bb1"
WORDFREQ_SHA256 = "6fd891027cd6395b5c038c0e6402fa7e107ffd8973f862053246b897beb1bcd3"
WIKTEXTRACT_SHA256 = "0c54402893e77610fa7a757cb5c56d0d1134047c0123079f84cee0f8d285dbc6"
FILES = (
    ("indonesian_lemmas_expanded.txt", DATA_DIR / "indonesian_lemmas_expanded.txt", 70_383, "ceb88191a4a32f148cfe7abb6b816548f595bf33008a251d54e11a9011fa2ee5"),
    ("indonesian_suggestions_expanded.txt", DATA_DIR / "indonesian_suggestions_expanded.txt", 81_031, "63e4ecbb81c6a39a5ccfe9ddd6468b447074696a91f78cc950423cb1422905e8"),
)
NOTICE_FILE = ROOT / "tools" / "indonesian_language_pack_notice.txt"
LICENSE_FILES = (
    ("LICENSE-CC-BY-SA-4.0.txt", DATA_DIR / "CC-BY-SA-4.0.txt"),
)


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def checked_payloads() -> dict[str, bytes]:
    payloads: dict[str, bytes] = {}
    file_manifest: dict[str, dict[str, int | str]] = {}
    blocked = load_blocked_word_keys()
    blocked_fragments = load_blocked_fragment_keys()
    for archive_name, source_path, expected_count, expected_sha in FILES:
        data = source_path.read_bytes()
        entries = data.decode("utf-8").splitlines()
        if not data.endswith(b"\n"):
            raise ValueError(f"{source_path.name}: missing final line ending")
        if len(entries) != expected_count or len(set(entries)) != expected_count:
            raise ValueError(f"{source_path.name}: expected {expected_count} unique entries")
        if sha256(data) != expected_sha:
            raise ValueError(f"{source_path.name}: checksum mismatch")
        if any(not word or word != word.strip() or not valid_indonesian_word(word) for word in entries):
            raise ValueError(f"{source_path.name}: invalid Indonesian word shape")
        if any(is_excluded_word(word, blocked, blocked_fragments) for word in entries):
            raise ValueError(f"{source_path.name}: local exclusion filter failed")
        payloads[archive_name] = data
        file_manifest[archive_name] = {
            "entries": len(entries),
            "sha256": sha256(data),
            "bytes": len(data),
        }

    payloads["NOTICE.txt"] = NOTICE_FILE.read_bytes()
    license_manifest: dict[str, dict[str, int | str]] = {}
    for archive_name, path in LICENSE_FILES:
        data = path.read_bytes()
        payloads[archive_name] = data
        license_manifest[archive_name] = {"bytes": len(data), "sha256": sha256(data)}

    manifest = {
        "language": "Indonesian (Bahasa Indonesia)",
        "generator": "tools/build_indonesian_wordlist.py",
        "morphology": "attested Indonesian words and forms precomputed offline; Indonesian verbs do not inflect for person or tense",
        "sources": [
            {
                "name": "Wordfreq Indonesian frequency list",
                "repository": "https://github.com/rspeer/wordfreq",
                "file": "small_id.msgpack.gz",
                "commit": WORDFREQ_COMMIT,
                "source_sha256": WORDFREQ_SHA256,
                "license": "CC BY-SA 4.0 (data)",
                "license_url": "https://creativecommons.org/licenses/by-sa/4.0/",
            },
            {
                "name": "Indonesian entries and attested forms extracted from English Wiktionary",
                "repository": "https://kaikki.org/dictionary/downloads/id/id-extract.jsonl.gz",
                "tool": "Wiktextract",
                "snapshot": "2026-10-30 extraction from the 2026-10-01 English Wiktionary dump",
                "source_sha256": WIKTEXTRACT_SHA256,
                "license": "CC BY-SA 4.0 (Wiktionary content; attribution to contributors retained)",
                "attribution_url": "https://en.wiktionary.org/wiki/Wiktionary:Copyrights",
                "license_url": "https://creativecommons.org/licenses/by-sa/4.0/",
            },
        ],
        "notes": [
            "Only lexical word strings and attested forms are retained; definitions, quotations, examples, and passages are not included.",
            "Source-marked nonstandard, slang, informal, dialectal, archaic, and obsolete forms are filtered.",
            "Local complete-word and independently configured letter-sequence exclusions are applied before serialization.",
        ],
        "files": file_manifest,
        "licenses": license_manifest,
    }
    payloads["manifest.json"] = (
        json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n"
    ).encode("utf-8")
    return payloads


def build_archive(output: Path) -> str:
    payloads = checked_payloads()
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
    args = parser.parse_args()
    digest = build_archive(args.output)
    print(f"archive={args.output}")
    print(f"sha256={digest}")
    print(f"bytes={args.output.stat().st_size}")


if __name__ == "__main__":
    main()
