#!/usr/bin/env python3
"""Build a deterministic, simplified-Hanzi-only Pinyin candidate pack."""
from __future__ import annotations

import argparse
import gzip
import hashlib
import io
import json
import re
import unicodedata
import urllib.request
from pathlib import Path
from zipfile import BadZipFile, ZIP_DEFLATED, ZipFile, ZipInfo

try:
    import msgpack
except ImportError:  # pragma: no cover
    msgpack = None

try:
    from .blocklist_utils import is_blocklisted_word, load_blocked_word_keys
except ImportError:
    from blocklist_utils import is_blocklisted_word, load_blocked_word_keys

ROOT = Path(__file__).resolve().parents[1]
DATA_DIR = ROOT / "tools" / "data"
CEDICT_URL = "https://github.com/scillidan/share_cc-cedict/releases/download/20261031/_CC-CEDICT-20261031-formatted.txt"
CEDICT_SHA256 = "50b5babd14bc0ba2a01eee60a06e5bc2fdd28c71da1a2aff8e8c3367e0b4cac4"
CEDICT_BYTES = 17756698
WORDFREQ_URL = "https://raw.githubusercontent.com/rspeer/wordfreq/912caf64b657478d1dff1138efdc078947d54bb1/wordfreq/data/large_zh.msgpack.gz"
WORDFREQ_SHA256 = "e079d7aaff1cfb92874850cb3ffbc7b611af939d9d671c1cbda932d968467cdd"
WORDFREQ_BYTES = 1773909
WORDFREQ_COMMIT = "912caf64b657478d1dff1138efdc078947d54bb1"
UNIHAN_URL = "https://www.unicode.org/Public/18.0.0/ucd/Unihan.zip"
UNIHAN_SHA256 = "4c93ea9c1f636451729a840978f1667a53886af37ba854fdcce109721c63d43e"
UNIHAN_BYTES = 8340649
NOTICE_FILE = ROOT / "tools" / "chinese_language_pack_notice.txt"
CC_LICENSE_FILE = DATA_DIR / "CC-BY-SA-4.0.txt"
UNICODE_LICENSE_FILE = DATA_DIR / "UNICODE-LICENSE-V3.txt"
PINYIN_MARKS = {"\u0304": 1, "\u0301": 2, "\u030c": 3, "\u0300": 4}
HAN_RANGES = (
    (0x3400, 0x4DBF), (0x4E00, 0x9FFF), (0xF900, 0xFAFF),
    (0x20000, 0x2A6DF), (0x2A700, 0x2B73F), (0x2B740, 0x2B81F),
    (0x2B820, 0x2CEAF), (0x2CEB0, 0x2EBEF), (0x2EBF0, 0x2EE5F),
    (0x30000, 0x3134F), (0x31350, 0x323AF), (0x2F800, 0x2FA1F),
)
UNIHAN_READING_FIELDS = ("kTGHZ2013", "kMandarin", "kHanyuPinyin", "kXHC1983", "kHanyuPinlu")
UNIHAN_FILES = {"Unihan_Readings.txt", "Unihan_Variants.txt"}


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def normalize_pinyin(value: str) -> str:
    """Return a tone-insensitive Pinyin key for compatibility and diagnostics."""
    value = unicodedata.normalize("NFKD", value).casefold().replace("u:", "u").replace("ü", "u").replace("v", "u")
    value = "".join(c for c in value if not unicodedata.combining(c))
    return re.sub(r"[^a-z]", "", value)


def normalize_pinyin_syllable(value: str) -> str | None:
    """Convert one attested Pinyin syllable to ASCII letters plus tone 1–5."""
    raw = value.strip().casefold()
    if not raw:
        return None
    explicit_tone = None
    if raw[-1:] in "12345":
        explicit_tone = int(raw[-1])
        raw = raw[:-1]
    normalized = unicodedata.normalize("NFD", raw)
    base: list[str] = []
    marked_tone = None
    for char in normalized:
        if char in PINYIN_MARKS:
            tone = PINYIN_MARKS[char]
            if marked_tone is not None and marked_tone != tone:
                return None
            marked_tone = tone
        elif char == "\u0308":
            if not base or base[-1] != "u":
                return None
            base[-1] = "v"
        elif char == ":":
            if not base or base[-1] != "u":
                return None
            base[-1] = "v"
        elif "a" <= char <= "z":
            base.append(char)
        else:
            return None
    if explicit_tone is not None and marked_tone is not None and explicit_tone != marked_tone:
        return None
    tone = explicit_tone or marked_tone or 5
    syllable = "".join(base)
    if not syllable or not re.fullmatch(r"[a-z]+", syllable):
        return None
    return f"{syllable}{tone}"


def _is_han_character(character: str) -> bool:
    if len(character) != 1:
        return False
    codepoint = ord(character)
    return codepoint == 0x3007 or any(start <= codepoint <= end for start, end in HAN_RANGES)


def _is_han(text: str) -> bool:
    return bool(text) and all(_is_han_character(character) for character in text)


def parse_cedict(data: bytes) -> list[tuple[str, str, str]]:
    """Parse both formatted headword|traditional|Pinyin and headword|Pinyin rows."""
    rows = []
    for raw in data.decode("utf-8-sig").splitlines():
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        parts = [part.strip() for part in line.split("|")]
        if len(parts) < 2 or not _is_han(parts[0]):
            continue
        if len(parts) >= 3 and _is_han(parts[1]):
            simplified, traditional, pinyin = parts[:3]
        else:
            simplified = traditional = parts[0]
            pinyin = parts[1]
        pinyin = pinyin.split("\t", 1)[0].strip()
        tokens = _tone_tokens(pinyin)
        if not _is_han(traditional) or len(simplified) != len(tokens):
            continue
        if tokens and all(normalize_pinyin_syllable(token) for token in tokens):
            rows.append((simplified, traditional, pinyin))
    return rows


def wordfreq_ranks(data: bytes) -> dict[str, int]:
    """Decode Wordfreq cBpack: earlier buckets are more common."""
    if msgpack is None:
        raise RuntimeError("msgpack is required to decode Wordfreq data")
    with gzip.GzipFile(fileobj=io.BytesIO(data)) as stream:
        packed = msgpack.unpackb(stream.read(), raw=False)
    if not packed or packed[0].get("format") != "cB":
        raise ValueError("unexpected Wordfreq cBpack header")
    ranks: dict[str, int] = {}
    for bucket, words in enumerate(packed[1:]):
        for word in words:
            if isinstance(word, str) and word not in ranks:
                ranks[word] = bucket
    return ranks


def wordfreq_character_frequencies(word_buckets: dict[str, int]) -> dict[str, float]:
    """Approximate character frequency by summing pinned Wordfreq unigram weights."""
    frequencies: dict[str, float] = {}
    bucket_weights: dict[int, float] = {}
    for word, bucket in word_buckets.items():
        weight = bucket_weights.setdefault(bucket, 10 ** (-bucket / 100))
        for character in word:
            if _is_han_character(character):
                frequencies[character] = frequencies.get(character, 0.0) + weight
    return frequencies


def parse_unihan(data: bytes) -> dict[str, dict[str, str]]:
    """Read only the official Unicode reading and variant properties used by this pack."""
    relevant = set(UNIHAN_READING_FIELDS) | {"kSimplifiedVariant", "kTraditionalVariant"}
    result: dict[str, dict[str, str]] = {}
    try:
        with ZipFile(io.BytesIO(data)) as archive:
            members = {Path(name).name: name for name in archive.namelist()}
            if not UNIHAN_FILES.issubset(members):
                raise ValueError("Unihan archive is missing its readings or variants file")
            for filename in sorted(UNIHAN_FILES):
                with archive.open(members[filename]) as stream:
                    for raw in stream:
                        line = raw.decode("utf-8").rstrip("\r\n")
                        if not line or line.startswith("#"):
                            continue
                        fields = line.split("\t")
                        if len(fields) != 3 or fields[1] not in relevant:
                            continue
                        match = re.fullmatch(r"U\+([0-9A-Fa-f]{4,6})", fields[0])
                        if not match:
                            continue
                        character = chr(int(match.group(1), 16))
                        if _is_han_character(character):
                            result.setdefault(character, {})[fields[1]] = fields[2]
    except (BadZipFile, OSError, ValueError) as exc:
        if isinstance(exc, ValueError) and str(exc).startswith("Unihan archive"):
            raise
        raise ValueError("invalid Unicode Unihan archive") from exc
    return result


def _unihan_codepoints(value: str) -> set[str]:
    return {
        chr(int(match, 16))
        for match in re.findall(r"U\+([0-9A-Fa-f]{4,6})", value)
        if _is_han_character(chr(int(match, 16)))
    }


def _unihan_reading_tokens(field: str, value: str):
    """Yield Pinyin spellings from a Unicode Unihan reading property."""
    for item in value.split():
        if field == "kHanyuPinlu":
            match = re.fullmatch(r"(.+?)\((\d+)\)", item)
            if match:
                yield match.group(1)
            continue
        if field == "kMandarin":
            yield item
            continue
        if ":" not in item:
            continue
        _, readings = item.split(":", 1)
        yield from (reading for reading in readings.split(",") if reading)


def _pinlu_frequency(value: str) -> int:
    return sum(int(match) for match in re.findall(r"\((\d+)\)", value))


def _checked(data: bytes, expected: str, label: str, expected_bytes: int | None = None) -> bytes:
    if sha256(data) != expected or (expected_bytes is not None and len(data) != expected_bytes):
        raise ValueError(f"{label}: pinned source checksum/size mismatch")
    return data


def download_sources() -> tuple[bytes, bytes, bytes]:
    cedict = urllib.request.urlopen(CEDICT_URL, timeout=180).read()
    wordfreq = urllib.request.urlopen(WORDFREQ_URL, timeout=180).read()
    unihan = urllib.request.urlopen(UNIHAN_URL, timeout=180).read()
    return (
        _checked(cedict, CEDICT_SHA256, "CC-CEDICT", CEDICT_BYTES),
        _checked(wordfreq, WORDFREQ_SHA256, "Wordfreq", WORDFREQ_BYTES),
        _checked(unihan, UNIHAN_SHA256, "Unicode Unihan", UNIHAN_BYTES),
    )


def _tone_tokens(pinyin: str) -> list[str]:
    return [token for token in re.split(r"[\s'’\-]+", pinyin.strip()) if token]


def build_payloads(
    cedict_data: bytes,
    wordfreq_data: bytes,
    unihan_data: bytes,
    *,
    blocked_words=None,
) -> dict[str, bytes]:
    """Create unique single-character files with one row per attested reading."""
    blocked_words = load_blocked_word_keys() if blocked_words is None else blocked_words
    cedict_rows = parse_cedict(cedict_data)
    unihan = parse_unihan(unihan_data)
    word_ranks = wordfreq_ranks(wordfreq_data)

    mapped_to_simplified = {
        character
        for character, properties in unihan.items()
        if any(target != character for target in _unihan_codepoints(properties.get("kSimplifiedVariant", "")))
    }
    explicit_simplified_chars = {
        character
        for simplified, traditional, _ in cedict_rows
        if simplified != traditional
        for character in simplified
    }
    one_form_chars = {
        character
        for simplified, traditional, _ in cedict_rows
        if simplified == traditional
        for character in simplified
    }
    for character in one_form_chars:
        properties = unihan.get(character, {})
        simplified_targets = _unihan_codepoints(properties.get("kSimplifiedVariant", ""))
        traditional_targets = _unihan_codepoints(properties.get("kTraditionalVariant", ""))
        # A one-form headword is ambiguous when Unihan maps it to another SC form.
        # Retain it only when the property also explicitly includes itself as an SC form.
        if not any(target != character for target in simplified_targets) or character in traditional_targets:
            explicit_simplified_chars.add(character)
    traditional_chars = {character for _, traditional, _ in cedict_rows for character in traditional}
    traditional_only = traditional_chars - explicit_simplified_chars
    excluded_traditional = (traditional_only | mapped_to_simplified) - explicit_simplified_chars
    valid_pinyin_syllables = {
        normalized[:-1]
        for properties in unihan.values()
        for field in UNIHAN_READING_FIELDS
        for token in _unihan_reading_tokens(field, properties.get(field, ""))
        if (normalized := normalize_pinyin_syllable(token)) is not None
    }
    standard_chars = {character for character, properties in unihan.items() if "kTGHZ2013" in properties}
    corpus_words = {
        word: rank
        for word, rank in word_ranks.items()
        if _is_han(word) and not is_blocklisted_word(word, blocked_words)
    }
    corpus_chars = {character for word in corpus_words for character in word}
    allowed_chars = explicit_simplified_chars | ((standard_chars | corpus_chars) - excluded_traditional)
    allowed_chars = {
        character for character in allowed_chars
        if not is_blocklisted_word(character, blocked_words)
    }

    reading_order: dict[tuple[str, str], tuple[int, int, int]] = {}

    def add_reading(character: str, raw: str, priority: int, source_order: int, token_order: int) -> None:
        if character not in allowed_chars:
            return
        syllable = normalize_pinyin_syllable(raw)
        if syllable is None:
            return
        if priority == 0 and syllable[:-1] not in valid_pinyin_syllables:
            return
        key = (character, syllable)
        reading_order.setdefault(key, (priority, source_order, token_order))

    cedict_character_order: dict[str, int] = {}
    for entry_order, (simplified, _traditional, pinyin) in enumerate(cedict_rows):
        tokens = _tone_tokens(pinyin)
        if len(simplified) != len(tokens):
            raise ValueError("CC-CEDICT simplified form and Pinyin syllables do not align")
        for token_order, (character, token) in enumerate(zip(simplified, tokens)):
            cedict_character_order.setdefault(character, entry_order)
            add_reading(character, token, 0, entry_order, token_order)

    for unihan_order, character in enumerate(sorted(allowed_chars, key=ord)):
        properties = unihan.get(character, {})
        for field_order, field in enumerate(UNIHAN_READING_FIELDS, start=1):
            value = properties.get(field, "")
            for token_order, token in enumerate(_unihan_reading_tokens(field, value)):
                add_reading(character, token, field_order, unihan_order, token_order)

    readings_by_character: dict[str, list[str]] = {}
    for character, reading in reading_order:
        readings_by_character.setdefault(character, []).append(reading)
    selected_chars = set(readings_by_character)

    char_frequencies = wordfreq_character_frequencies({
        word: rank for word, rank in corpus_words.items()
    })
    pinlu_scores = {
        character: _pinlu_frequency(properties.get("kHanyuPinlu", ""))
        for character, properties in unihan.items()
        if character in selected_chars and properties.get("kHanyuPinlu")
    }

    def character_rank(character: str):
        source_order = cedict_character_order.get(character, 10**9)
        if char_frequencies.get(character, 0.0):
            return (0, -char_frequencies[character], -pinlu_scores.get(character, 0), source_order, ord(character))
        if pinlu_scores.get(character, 0):
            return (1, -pinlu_scores[character], source_order, ord(character))
        return (2, source_order, ord(character))

    ordered_chars = sorted(selected_chars, key=character_rank)
    character_bytes = ("\n".join(ordered_chars) + "\n").encode("utf-8")
    char_order = {character: index for index, character in enumerate(ordered_chars)}
    ordered_readings = sorted(
        reading_order,
        key=lambda item: (char_order[item[0]], reading_order[item], item[1]),
    )
    tsv = ("\n".join(f"{character}\t{reading}" for character, reading in ordered_readings) + "\n").encode("utf-8")

    payloads = {
        "chinese_words.txt": character_bytes,
        "chinese_pinyin.tsv": tsv,
        "NOTICE.txt": NOTICE_FILE.read_bytes(),
        "LICENSE-CC-BY-SA-4.0.txt": CC_LICENSE_FILE.read_bytes(),
        "LICENSE-UNICODE-3.0.txt": UNICODE_LICENSE_FILE.read_bytes(),
    }
    manifest = {
        "language": "Chinese (Simplified)",
        "generator": "tools/build_chinese_language_pack.py",
        "data_model": "One Hanzi per candidate; each Pinyin reading and tone is a separate record.",
        "sources": [
            {
                "name": "CC-CEDICT formatted release",
                "url": CEDICT_URL,
                "snapshot": "2026-10-31",
                "sha256": CEDICT_SHA256,
                "bytes": CEDICT_BYTES,
                "license": "CC BY-SA 4.0",
            },
            {
                "name": "Wordfreq large_zh",
                "url": WORDFREQ_URL,
                "commit": WORDFREQ_COMMIT,
                "sha256": WORDFREQ_SHA256,
                "bytes": WORDFREQ_BYTES,
                "license": "CC BY-SA 4.0 (data)",
            },
            {
                "name": "Unicode Unihan 18.0.0",
                "url": UNIHAN_URL,
                "sha256": UNIHAN_SHA256,
                "bytes": UNIHAN_BYTES,
                "license": "Unicode-3.0",
                "properties": ["kMandarin", "kHanyuPinyin", "kXHC1983", "kTGHZ2013", "kHanyuPinlu", "kSimplifiedVariant", "kTraditionalVariant"],
            },
        ],
        "notes": [
            "Each candidate is exactly one Hanzi character; multi-character words and predictive completions are not included.",
            "Each TSV row contains one Hanzi and one tone-numbered Pinyin syllable. Distinct attested readings of the same Hanzi are separate rows; exact duplicate pairs are removed.",
            "Traditional-only code points are omitted when a simplified counterpart is attested; CC-CEDICT simplified forms are retained when a character is also polysemous or used in more than one script context.",
            "chinese_words.txt is the unique Hanzi list ordered by aggregate Wordfreq Chinese unigram frequency, with Unicode Hanyu Pinlu as a fallback ranking source.",
            "Glosses, definitions, the HSK checklist, and source passages are not redistributed.",
        ],
        "files": {
            name: {
                "bytes": len(data),
                "sha256": sha256(data),
                "entries": len(data.decode("utf-8").splitlines()) if name.endswith((".txt", ".tsv")) else None,
            }
            for name, data in payloads.items()
            if name not in ("NOTICE.txt", "LICENSE-CC-BY-SA-4.0.txt", "LICENSE-UNICODE-3.0.txt")
        },
        "licenses": {
            name: {"bytes": len(data), "sha256": sha256(data)}
            for name, data in payloads.items()
            if name in ("NOTICE.txt", "LICENSE-CC-BY-SA-4.0.txt", "LICENSE-UNICODE-3.0.txt")
        },
    }
    payloads["manifest.json"] = (json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n").encode("utf-8")
    return payloads


def _resolve_sources(cedict_data: bytes | None, wordfreq_data: bytes | None, unihan_data: bytes | None):
    supplied = (cedict_data, wordfreq_data, unihan_data)
    if all(item is None for item in supplied):
        return download_sources()
    if any(item is None for item in supplied):
        raise ValueError("provide all three pinned source files or let the builder download them")
    return (
        _checked(cedict_data, CEDICT_SHA256, "CC-CEDICT", CEDICT_BYTES),
        _checked(wordfreq_data, WORDFREQ_SHA256, "Wordfreq", WORDFREQ_BYTES),
        _checked(unihan_data, UNIHAN_SHA256, "Unicode Unihan", UNIHAN_BYTES),
    )


def build_archive(
    output: Path,
    *,
    cedict_data: bytes | None = None,
    wordfreq_data: bytes | None = None,
    unihan_data: bytes | None = None,
) -> str:
    cedict_data, wordfreq_data, unihan_data = _resolve_sources(cedict_data, wordfreq_data, unihan_data)
    payloads = build_payloads(cedict_data, wordfreq_data, unihan_data)
    output.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(output, "w", compression=ZIP_DEFLATED, compresslevel=9) as archive:
        for name, data in sorted(payloads.items()):
            info = ZipInfo(name, date_time=(2020, 1, 1, 0, 0, 0))
            info.compress_type = ZIP_DEFLATED
            info.external_attr = 0o100644 << 16
            archive.writestr(info, data, compress_type=ZIP_DEFLATED, compresslevel=9)
    return sha256(output.read_bytes())


def build_asset_files(
    output_dir: Path,
    *,
    cedict_data: bytes | None = None,
    wordfreq_data: bytes | None = None,
    unihan_data: bytes | None = None,
) -> dict[str, str]:
    cedict_data, wordfreq_data, unihan_data = _resolve_sources(cedict_data, wordfreq_data, unihan_data)
    payloads = build_payloads(cedict_data, wordfreq_data, unihan_data)
    output_dir.mkdir(parents=True, exist_ok=True)
    for name, data in payloads.items():
        (output_dir / name).write_bytes(data)
    return {name: sha256(data) for name, data in payloads.items()}


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    output = parser.add_mutually_exclusive_group(required=True)
    output.add_argument("--output", type=Path, help="write a deterministic ZIP archive")
    output.add_argument("--asset-dir", type=Path, help="write text assets and notices to a directory")
    parser.add_argument("--cedict-source", type=Path)
    parser.add_argument("--wordfreq-source", type=Path)
    parser.add_argument("--unihan-source", type=Path)
    args = parser.parse_args()
    provided = (args.cedict_source, args.wordfreq_source, args.unihan_source)
    if any(item is not None for item in provided) and not all(item is not None for item in provided):
        parser.error("--cedict-source, --wordfreq-source, and --unihan-source must be supplied together")
    sources = tuple(item.read_bytes() for item in provided) if all(item is not None for item in provided) else (None, None, None)
    if args.asset_dir:
        files = build_asset_files(args.asset_dir, cedict_data=sources[0], wordfreq_data=sources[1], unihan_data=sources[2])
        print(f"asset_dir={args.asset_dir}\nfiles={len(files)}")
        for name, digest in sorted(files.items()):
            print(f"{name} sha256={digest}")
        return
    digest = build_archive(
        args.output,
        cedict_data=sources[0],
        wordfreq_data=sources[1],
        unihan_data=sources[2],
    )
    print(f"archive={args.output}\nsha256={digest}\nbytes={args.output.stat().st_size}")


if __name__ == "__main__":
    main()
