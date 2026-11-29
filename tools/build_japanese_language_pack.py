#!/usr/bin/env python3
"""Build a deterministic, optional Japanese reading-to-word suggestion pack."""
from __future__ import annotations

import argparse
import gzip
import hashlib
import json
import re
import unicodedata
import urllib.request
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

try:
    from .blocklist_utils import is_excluded_word, load_blocked_fragment_keys, load_blocked_word_keys
except ImportError:  # direct execution as python tools/build_japanese_language_pack.py
    from blocklist_utils import is_excluded_word, load_blocked_fragment_keys, load_blocked_word_keys

try:
    import msgpack
except ImportError:  # pragma: no cover - dependency is installed in CI
    msgpack = None

ROOT = Path(__file__).resolve().parents[1]
DATA_DIR = ROOT / "tools" / "data"
SOURCE_REVISION = "04014e06019fc9d4af76e6dbb64ec709fe863c4d"
SOURCE_URL = f"https://raw.githubusercontent.com/jkindrix/japanese-language-data/{SOURCE_REVISION}/data/core/words.json"
ATTRIBUTION_URL = f"https://raw.githubusercontent.com/jkindrix/japanese-language-data/{SOURCE_REVISION}/ATTRIBUTION.md"
SOURCE_LICENSE_URL = f"https://raw.githubusercontent.com/jkindrix/japanese-language-data/{SOURCE_REVISION}/LICENSE"
WORDFREQ_COMMIT = "912caf64b657478d1dff1138efdc078947d54bb1"
WORDFREQ_URL = f"https://raw.githubusercontent.com/rspeer/wordfreq/{WORDFREQ_COMMIT}/wordfreq/data/large_ja.msgpack.gz"
SOURCE_SHA256 = "b051f32e42d2c2702378354d2defcfe52ad0cdeb00fa2c5d608df69ad942c09e"
SOURCE_BYTES = 47_914_839
ATTRIBUTION_SHA256 = "fb3f78488fa08fb1753e1a47fc6e765bee3d0c15472f28e76e6cab4a685781cb"
ATTRIBUTION_BYTES = 14_634
SOURCE_LICENSE_SHA256 = "486964fd7c4cb3f87ee6b1b7bf5b95cc89124bf7c449fa4c672171c610309895"
SOURCE_LICENSE_BYTES = 10_198
WORDFREQ_SHA256 = "e6ab743b939c1802fc03791f1d58dee2861e822ceecdcdee3f0e05b863ef26d8"
WORDFREQ_BYTES = 1_217_884
WORD_FILE = "japanese_words.txt"
READINGS_FILE = "japanese_readings.tsv"
NOTICE_FILE = ROOT / "tools" / "japanese_language_pack_notice.txt"
CC_LICENSE_FILE = DATA_DIR / "CC-BY-SA-4.0.txt"
MINIMUM_PAIRS = 20_000
MAX_WORD_CODEPOINTS = 40


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def _download_checked(url: str, expected_sha: str, expected_bytes: int) -> bytes:
    request = urllib.request.Request(url, headers={"User-Agent": "YamanKeyboard-language-pack-builder/1.0", "Accept": "*/*"})
    with urllib.request.urlopen(request, timeout=240) as response:
        data = response.read()
    if len(data) != expected_bytes or sha256(data) != expected_sha:
        raise ValueError(f"Pinned Japanese source failed integrity verification: {url}")
    return data


def download_sources() -> tuple[bytes, bytes, bytes, bytes]:
    """Download immutable JMdict-derived data, its attribution/license, and Wordfreq data."""
    return (
        _download_checked(SOURCE_URL, SOURCE_SHA256, SOURCE_BYTES),
        _download_checked(ATTRIBUTION_URL, ATTRIBUTION_SHA256, ATTRIBUTION_BYTES),
        _download_checked(SOURCE_LICENSE_URL, SOURCE_LICENSE_SHA256, SOURCE_LICENSE_BYTES),
        _download_checked(WORDFREQ_URL, WORDFREQ_SHA256, WORDFREQ_BYTES),
    )


def _is_han(char: str) -> bool:
    code = ord(char)
    return (
        0x3400 <= code <= 0x4DBF
        or 0x4E00 <= code <= 0x9FFF
        or 0xF900 <= code <= 0xFAFF
        or 0x20000 <= code <= 0x323AF
    )


def _is_hiragana(char: str) -> bool:
    code = ord(char)
    return 0x3041 <= code <= 0x3096 or code in (0x309D, 0x309E)


def _is_katakana(char: str) -> bool:
    code = ord(char)
    return 0x30A1 <= code <= 0x30FA or 0x30FD <= code <= 0x30FE or 0x31F0 <= code <= 0x31FF


def valid_japanese_word(word: str) -> bool:
    word = unicodedata.normalize("NFC", word.strip())
    if not word or len(word) > MAX_WORD_CODEPOINTS:
        return False
    has_letter = False
    for char in word:
        if _is_han(char) or _is_hiragana(char) or _is_katakana(char) or char == "々":
            has_letter = True
        elif char == "ー" or unicodedata.category(char) in ("Mn", "Mc"):
            continue
        else:
            return False
    return has_letter


def katakana_to_hiragana(value: str) -> str:
    """Normalize full- or half-width kana readings to Hiragana for Romaji lookup."""
    normalized = unicodedata.normalize("NFKC", value.strip())
    out: list[str] = []
    for char in normalized:
        code = ord(char)
        if 0x30A1 <= code <= 0x30F6:
            out.append(chr(code - 0x60))
        elif char == "ヷ":
            out.append("わ\u3099")
        elif char == "ヸ":
            out.append("ゐ\u3099")
        elif char == "ヹ":
            out.append("ゑ\u3099")
        elif char == "ヺ":
            out.append("を\u3099")
        elif char == "ヽ":
            out.append("ゝ")
        elif char == "ヾ":
            out.append("ゞ")
        else:
            out.append(char)
    return unicodedata.normalize("NFC", "".join(out))


def valid_japanese_reading(reading: str) -> bool:
    value = katakana_to_hiragana(reading)
    if not value or len(value) > MAX_WORD_CODEPOINTS:
        return False
    has_kana = False
    for char in value:
        if _is_hiragana(char):
            has_kana = True
        elif char == "ー" or unicodedata.category(char) in ("Mn", "Mc"):
            continue
        else:
            return False
    return has_kana


def wordfreq_ranks(data: bytes) -> dict[str, int]:
    """Decode Wordfreq cBpack; smaller bucket indices indicate more frequent words."""
    if msgpack is None:
        raise RuntimeError("msgpack is required to decode Wordfreq data")
    packed = msgpack.unpackb(gzip.decompress(data), raw=False, strict_map_key=False)
    if not packed or not isinstance(packed[0], dict) or packed[0].get("format") != "cB":
        raise ValueError("Unexpected Wordfreq cBpack header")
    ranks: dict[str, int] = {}
    for bucket, words in enumerate(packed[1:]):
        for word in words:
            if isinstance(word, str):
                ranks.setdefault(unicodedata.normalize("NFC", word), bucket)
    return ranks


def common_forms(raw_forms: object) -> list[dict[str, object]]:
    if not isinstance(raw_forms, list):
        return []
    return [
        form for form in raw_forms
        if isinstance(form, dict) and form.get("common") is True and isinstance(form.get("text"), str)
    ]


def parse_jmdict_common_pairs(source_json: bytes) -> list[tuple[str, str, int]]:
    """Return (Hiragana reading, attested surface, source order), without definitions."""
    root = json.loads(source_json.decode("utf-8"))
    entries = root.get("words") if isinstance(root, dict) else None
    if not isinstance(entries, list):
        raise ValueError("Japanese source has no words list")
    pairs: dict[tuple[str, str], int] = {}
    order = 0
    for entry in entries:
        if not isinstance(entry, dict):
            continue
        kanji_forms = common_forms(entry.get("kanji"))
        common_kanji = [unicodedata.normalize("NFC", str(form["text"]).strip()) for form in kanji_forms]
        common_kanji = [word for word in common_kanji if valid_japanese_word(word)]
        for kana in common_forms(entry.get("kana")):
            raw_reading = unicodedata.normalize("NFC", str(kana["text"]).strip())
            reading = katakana_to_hiragana(raw_reading)
            if not valid_japanese_reading(reading):
                continue
            applies = kana.get("appliesToKanji")
            applies_to = {unicodedata.normalize("NFC", value) for value in applies if isinstance(value, str)} if isinstance(applies, list) else set()
            matching_kanji = [word for word in common_kanji if not applies_to or "*" in applies_to or word in applies_to]
            surfaces = matching_kanji if matching_kanji else [raw_reading]
            for surface in surfaces:
                surface = unicodedata.normalize("NFC", surface)
                if not valid_japanese_word(surface):
                    continue
                pairs.setdefault((reading, surface), order)
            order += 1
    if not pairs:
        raise ValueError("No valid common Japanese reading/word pairs were found")
    return [(reading, surface, source_order) for (reading, surface), source_order in pairs.items()]


def build_payloads(
    source_json: bytes,
    source_attribution: bytes,
    source_license: bytes,
    wordfreq_data: bytes,
    *,
    blocked_words: set[str] | None = None,
    blocked_fragments: set[str] | None = None,
    verify_source: bool = True,
    minimum_pairs: int | None = MINIMUM_PAIRS,
) -> dict[str, bytes]:
    blocked_words = load_blocked_word_keys() if blocked_words is None else blocked_words
    blocked_fragments = load_blocked_fragment_keys() if blocked_fragments is None else blocked_fragments
    if verify_source:
        pinned = (
            (source_json, SOURCE_SHA256, SOURCE_BYTES, "Japanese vocabulary source"),
            (source_attribution, ATTRIBUTION_SHA256, ATTRIBUTION_BYTES, "Japanese source attribution"),
            (source_license, SOURCE_LICENSE_SHA256, SOURCE_LICENSE_BYTES, "Japanese source license"),
            (wordfreq_data, WORDFREQ_SHA256, WORDFREQ_BYTES, "Japanese Wordfreq source"),
        )
        for data, expected_sha, expected_bytes, name in pinned:
            if len(data) != expected_bytes or sha256(data) != expected_sha:
                raise ValueError(f"{name} failed pinned-source integrity verification")

    ranks = wordfreq_ranks(wordfreq_data)
    source_pairs = parse_jmdict_common_pairs(source_json)
    retained: dict[tuple[str, str], tuple[int, int]] = {}
    excluded = 0
    for reading, surface, source_order in source_pairs:
        if is_excluded_word(surface, blocked_words, blocked_fragments) or is_excluded_word(reading, blocked_words, blocked_fragments):
            excluded += 1
            continue
        rank = ranks.get(surface, ranks.get(reading, 10**9))
        retained.setdefault((reading, surface), (rank, source_order))
    if minimum_pairs is not None and len(retained) < minimum_pairs:
        raise ValueError(f"Japanese vocabulary produced too few clean reading/word pairs: {len(retained)}")
    if not retained:
        raise ValueError("Japanese vocabulary is empty after local exclusions")

    ordered_pairs = sorted(
        retained,
        key=lambda pair: (retained[pair][0], retained[pair][1], pair[0], pair[1]),
    )
    word_ranks: dict[str, tuple[int, int]] = {}
    for reading, surface in ordered_pairs:
        rank, source_order = retained[(reading, surface)]
        word_ranks.setdefault(surface, (rank, source_order))
    ordered_words = sorted(word_ranks, key=lambda word: (word_ranks[word][0], word_ranks[word][1], word))
    words = ("\n".join(ordered_words) + "\n").encode("utf-8")
    readings = ("\n".join(f"{reading}\t{surface}" for reading, surface in ordered_pairs) + "\n").encode("utf-8")

    notice = NOTICE_FILE.read_bytes()
    cc_license = CC_LICENSE_FILE.read_bytes()
    payloads = {
        WORD_FILE: words,
        READINGS_FILE: readings,
        "NOTICE.txt": notice,
        "SOURCE-ATTRIBUTION.md": source_attribution,
        "LICENSE-JMDICT.txt": source_license,
        "LICENSE-CC-BY-SA-4.0.txt": cc_license,
    }
    manifest = {
        "language": "Japanese (日本語, Romaji/Hiragana input)",
        "generator": "tools/build_japanese_language_pack.py",
        "sources": [
            {
                "name": "Japanese Language Data common JMdict-derived words",
                "url": "https://github.com/jkindrix/japanese-language-data",
                "revision": SOURCE_REVISION,
                "file": "data/core/words.json",
                "sha256": SOURCE_SHA256,
                "bytes": SOURCE_BYTES,
                "license": "CC BY-SA 4.0; see SOURCE-ATTRIBUTION.md and LICENSE-JMDICT.txt",
                "license_url": "https://www.edrdg.org/edrdg/licence.html",
            },
            {
                "name": "Wordfreq large_ja",
                "url": WORDFREQ_URL,
                "commit": WORDFREQ_COMMIT,
                "sha256": WORDFREQ_SHA256,
                "bytes": WORDFREQ_BYTES,
                "license": "CC BY-SA 4.0 (data)",
            },
        ],
        "notes": [
            "Only common attested Japanese surface forms and readings are retained; glosses, definitions, examples, and sentences are not redistributed.",
            "Readings are normalized to Hiragana and paired only with source-attested common surface forms.",
            "Candidates are ordered by Wordfreq frequency bucket, then deterministic source order.",
            "Local complete-word and in-word sequence exclusions are applied before serialization; excluded terms are not copied into the pack or manifest.",
            "The pack supports offline Romaji-to-Hiragana candidate lookup and does not provide a runtime morphological analyzer.",
        ],
        "excluded_pair_count": excluded,
        "files": {
            WORD_FILE: {"entries": len(ordered_words), "bytes": len(words), "sha256": sha256(words)},
            READINGS_FILE: {"entries": len(ordered_pairs), "bytes": len(readings), "sha256": sha256(readings)},
        },
        "licenses": {
            "NOTICE.txt": {"bytes": len(notice), "sha256": sha256(notice)},
            "SOURCE-ATTRIBUTION.md": {"bytes": len(source_attribution), "sha256": sha256(source_attribution)},
            "LICENSE-JMDICT.txt": {"bytes": len(source_license), "sha256": sha256(source_license)},
            "LICENSE-CC-BY-SA-4.0.txt": {"bytes": len(cc_license), "sha256": sha256(cc_license)},
        },
    }
    payloads["manifest.json"] = (json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n").encode("utf-8")
    return payloads


def build_archive(
    output: Path,
    *,
    source_json: bytes | None = None,
    source_attribution: bytes | None = None,
    source_license: bytes | None = None,
    wordfreq_data: bytes | None = None,
    verify_source: bool = True,
) -> str:
    if any(value is None for value in (source_json, source_attribution, source_license, wordfreq_data)):
        downloaded = download_sources()
        source_json = source_json or downloaded[0]
        source_attribution = source_attribution or downloaded[1]
        source_license = source_license or downloaded[2]
        wordfreq_data = wordfreq_data or downloaded[3]
    payloads = build_payloads(
        source_json or b"", source_attribution or b"", source_license or b"", wordfreq_data or b"",
        verify_source=verify_source,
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
    parser.add_argument("--words-output", type=Path, help="Also write the reviewed surface forms as plain text")
    parser.add_argument("--readings-output", type=Path, help="Also write the reading-to-surface TSV")
    parser.add_argument("--source-json", type=Path, help="Use a previously downloaded pinned JMdict-derived JSON file")
    parser.add_argument("--source-attribution", type=Path, help="Use a previously downloaded pinned attribution file")
    parser.add_argument("--source-license", type=Path, help="Use a previously downloaded pinned source license")
    parser.add_argument("--wordfreq", type=Path, help="Use a previously downloaded pinned Wordfreq file")
    args = parser.parse_args()
    local_paths = (args.source_json, args.source_attribution, args.source_license, args.wordfreq)
    if any(local_paths) and not all(local_paths):
        parser.error("--source-json, --source-attribution, --source-license, and --wordfreq must be supplied together")
    inputs = tuple(path.read_bytes() for path in local_paths) if all(local_paths) else (None, None, None, None)
    payloads = build_payloads(*(value or b"" for value in inputs), verify_source=True) if all(local_paths) else None
    if payloads is None:
        payloads = build_payloads(*download_sources())
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(args.output, "w", compression=ZIP_DEFLATED, compresslevel=9) as archive:
        for name, data in sorted(payloads.items()):
            info = ZipInfo(name, date_time=(2020, 1, 1, 0, 0, 0))
            info.compress_type = ZIP_DEFLATED
            info.external_attr = 0o100644 << 16
            archive.writestr(info, data, compress_type=ZIP_DEFLATED, compresslevel=9)
    if args.words_output:
        args.words_output.parent.mkdir(parents=True, exist_ok=True)
        args.words_output.write_bytes(payloads[WORD_FILE])
    if args.readings_output:
        args.readings_output.parent.mkdir(parents=True, exist_ok=True)
        args.readings_output.write_bytes(payloads[READINGS_FILE])
    print(f"archive={args.output}")
    print(f"archive_sha256={sha256(args.output.read_bytes())}")
    print(f"archive_bytes={args.output.stat().st_size}")
    print(f"surface_entries={len(payloads[WORD_FILE].decode('utf-8').splitlines())}")
    print(f"reading_word_pairs={len(payloads[READINGS_FILE].decode('utf-8').splitlines())}")


if __name__ == "__main__":
    main()
