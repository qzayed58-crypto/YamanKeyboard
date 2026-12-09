#!/usr/bin/env python3
"""Build the deterministic mmap-friendly Japanese kana and romaji suggestion index."""
from __future__ import annotations
import argparse
import gzip
import hashlib
import json
import re
import struct
import unicodedata
from pathlib import Path
try:
    from .build_japanese_language_pack import contains_kanji
except ImportError:  # pragma: no cover - direct script execution
    from build_japanese_language_pack import contains_kanji

MAGIC = b"YKJPNX1\0"
VERSION = 4
ROOT = Path(__file__).resolve().parents[1]
DEFAULT_TSV = ROOT / "app/src/main/assets/language_packs/japanese/japanese_readings.tsv"
DEFAULT_INFLECTIONS = ROOT / "tools/data/japanese_inflections.tsv.gz"
DEFAULT_BIN = ROOT / "app/src/main/assets/language_packs/japanese/suggestions.bin.gz"
DEFAULT_MANIFEST = ROOT / "app/src/main/assets/language_packs/japanese/manifest.json"

SYLLABLES = {
    "あ": "a", "い": "i", "う": "u", "え": "e", "お": "o",
    "か": "ka", "き": "ki", "く": "ku", "け": "ke", "こ": "ko",
    "さ": "sa", "し": "shi", "す": "su", "せ": "se", "そ": "so",
    "た": "ta", "ち": "chi", "つ": "tsu", "て": "te", "と": "to",
    "な": "na", "に": "ni", "ぬ": "nu", "ね": "ne", "の": "no",
    "は": "ha", "ひ": "hi", "ふ": "fu", "へ": "he", "ほ": "ho",
    "ま": "ma", "み": "mi", "む": "mu", "め": "me", "も": "mo",
    "や": "ya", "ゆ": "yu", "よ": "yo",
    "ら": "ra", "り": "ri", "る": "ru", "れ": "re", "ろ": "ro",
    "わ": "wa", "ゐ": "wi", "ゑ": "we", "を": "wo",
    "が": "ga", "ぎ": "gi", "ぐ": "gu", "げ": "ge", "ご": "go",
    "ざ": "za", "じ": "ji", "ず": "zu", "ぜ": "ze", "ぞ": "zo",
    "だ": "da", "ぢ": "di", "づ": "du", "で": "de", "ど": "do",
    "ば": "ba", "び": "bi", "ぶ": "bu", "べ": "be", "ぼ": "bo",
    "ぱ": "pa", "ぴ": "pi", "ぷ": "pu", "ぺ": "pe", "ぽ": "po",
    "きゃ": "kya", "きゅ": "kyu", "きょ": "kyo",
    "しゃ": "sha", "しゅ": "shu", "しょ": "sho",
    "ちゃ": "cha", "ちゅ": "chu", "ちょ": "cho",
    "にゃ": "nya", "にゅ": "nyu", "にょ": "nyo",
    "ひゃ": "hya", "ひゅ": "hyu", "ひょ": "hyo",
    "みゃ": "mya", "みゅ": "myu", "みょ": "myo",
    "りゃ": "rya", "りゅ": "ryu", "りょ": "ryo",
    "ぎゃ": "gya", "ぎゅ": "gyu", "ぎょ": "gyo",
    "じゃ": "ja", "じゅ": "ju", "じょ": "jo",
    "びゃ": "bya", "びゅ": "byu", "びょ": "byo",
    "ぴゃ": "pya", "ぴゅ": "pyu", "ぴょ": "pyo",
    "ふぁ": "fa", "ふぃ": "fi", "ふぇ": "fe", "ふぉ": "fo",
    "ふゃ": "fya", "ふゅ": "fyu", "ふょ": "fyo",
    "いぇ": "ye", "うぃ": "wi", "うぇ": "we", "うぉ": "wo",
    "てぃ": "thi", "でぃ": "dhi", "とぅ": "twu", "どぅ": "dwu",
    "ゔ": "vu", "ゔぁ": "va", "ゔぃ": "vi", "ゔぇ": "ve", "ゔぉ": "vo",
    "ぁ": "xa", "ぃ": "xi", "ぅ": "xu", "ぇ": "xe", "ぉ": "xo",
    "ゃ": "xya", "ゅ": "xyu", "ょ": "xyo", "ゎ": "xwa",
    "ゕ": "xka", "ゖ": "xke",
}
TOKENS = sorted(SYLLABLES, key=len, reverse=True)
VOICED_INITIALS = {"k": "g", "s": "z", "t": "d", "h": "b"}
ROMAJI_QUERY = re.compile(r"[a-z']+")


def normalize_first_kana(reading: str) -> str:
    first = reading[0]
    code = ord(first)
    if 0x30A1 <= code <= 0x30F6:
        return chr(code - 0x60)
    return {"ヷ": "わ\u3099", "ヸ": "ゐ\u3099", "ヹ": "ゑ\u3099", "ヺ": "を\u3099", "ヽ": "ゝ", "ヾ": "ゞ"}.get(first, first)


def _token_at(text: str, start: int) -> tuple[str, str] | None:
    for token in TOKENS:
        if text.startswith(token, start):
            return token, SYLLABLES[token]
    return None


def romanize(reading: str) -> str:
    """Return the keyboard's canonical, incremental Hepburn-style spelling."""
    text = unicodedata.normalize("NFC", reading)
    out: list[str] = []
    last_syllable: str | None = None
    i = 0
    while i < len(text):
        char = text[i]
        if char == "ん":
            nxt = _token_at(text, i + 1)
            out.append("n'" if nxt and nxt[1][0] in "aiueoy" else "n")
            last_syllable = "n"
            i += 1
        elif char == "っ":
            nxt = _token_at(text, i + 1)
            initial = nxt[1][0] if nxt else ""
            out.append(initial if initial in "bcdfghjklmpqrstvwxyz" else "xtsu")
            last_syllable = "っ"
            i += 1
        elif char == "ー":
            vowel = next((c for part in reversed(out) for c in reversed(part) if c in "aeiou"), None)
            if vowel:
                out.append(vowel)
            i += 1
        elif char in "ゝゞ":
            if last_syllable is None:
                repeated = "x"
            elif char == "ゞ":
                repeated = VOICED_INITIALS.get(last_syllable[0], last_syllable[0]) + last_syllable[1:]
            else:
                repeated = last_syllable
            out.append(repeated)
            last_syllable = repeated
            i += 1
        else:
            token = _token_at(text, i)
            if token is None:
                out.append("x")
                last_syllable = "x"
                i += 1
            else:
                out.append(token[1])
                last_syllable = token[1]
                i += len(token[0])
    result = "".join(out)
    if not ROMAJI_QUERY.fullmatch(result):
        raise ValueError(f"Japanese reading did not produce a usable romaji spelling: {reading!r}")
    return result


def build(data: bytes, inflections: bytes = b"") -> bytes:
    records: list[tuple[str, str, str]] = []
    seen: set[tuple[str, str]] = set()
    for source in (data, inflections):
        for row in source.decode("utf-8").splitlines():
            if not row:
                continue
            fields = row.split("\t")
            if len(fields) != 2 or not fields[0] or not fields[1]:
                raise ValueError("Malformed Japanese reading TSV")
            reading, word = fields
            if not contains_kanji(word):
                raise ValueError("Japanese suggestion surfaces must contain at least one kanji")
            if (reading, word) in seen:
                continue
            seen.add((reading, word))
            records.append((reading, word, romanize(reading)))
    if not records:
        raise ValueError("Japanese reading TSV is empty")

    payload = bytearray()
    kana_postings: dict[str, list[int]] = {}
    romaji_postings: dict[str, list[int]] = {}
    for index, (reading, word, latin) in enumerate(records):
        r, w, latin_bytes = reading.encode("utf-8"), word.encode("utf-8"), latin.encode("ascii")
        if max(len(r), len(w), len(latin_bytes)) > 65535:
            raise ValueError("Japanese index record is too large")
        payload += struct.pack("<HHH", len(r), len(w), len(latin_bytes)) + r + w + latin_bytes
        kana = normalize_first_kana(reading) + reading[1:]
        for prefix_length in range(1, min(3, len(kana)) + 1):
            kana_postings.setdefault(kana[:prefix_length], []).append(index)
        for prefix_length in range(1, min(4, len(latin)) + 1):
            romaji_postings.setdefault(latin[:prefix_length], []).append(index)

    def serialize_postings(postings: dict[str, list[int]]) -> bytearray:
        result = bytearray()
        for key in sorted(postings):
            raw_key = key.encode("utf-8")
            ids = postings[key]
            result += struct.pack("<HI", len(raw_key), len(ids)) + raw_key
            previous = 0
            for record_id in ids:
                value = record_id - previous
                previous = record_id
                while value >= 0x80:
                    result.append((value & 0x7f) | 0x80)
                    value >>= 7
                result.append(value)
        return result

    index_data = serialize_postings(kana_postings) + serialize_postings(romaji_postings)
    header = struct.pack("<8sIIIII", MAGIC, VERSION, len(records), len(payload), len(kana_postings), len(romaji_postings))
    return header + payload + index_data


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tsv", type=Path, default=DEFAULT_TSV)
    parser.add_argument("--inflections", type=Path, default=DEFAULT_INFLECTIONS)
    parser.add_argument("--output", type=Path, default=DEFAULT_BIN)
    parser.add_argument("--manifest", type=Path, default=DEFAULT_MANIFEST)
    parser.add_argument("--inflection-summary", type=Path, help="Optional combined JSON summary from inflection generation and selection")
    args = parser.parse_args()
    extra_artifact = args.inflections.read_bytes() if args.inflections.is_file() else b""
    extra = gzip.decompress(extra_artifact) if args.inflections.suffix == ".gz" and extra_artifact else extra_artifact
    raw_result = build(args.tsv.read_bytes(), extra)
    compressed_output = args.output.suffix == ".gz"
    result = gzip.compress(raw_result, compresslevel=9, mtime=0) if compressed_output else raw_result
    args.output.write_bytes(result)
    manifest = json.loads(args.manifest.read_text(encoding="utf-8"))
    manifest["files"][args.output.name] = {
        "entries": struct.unpack_from("<I", raw_result, 12)[0],
        "bytes": len(result),
        "sha256": hashlib.sha256(result).hexdigest(),
    }
    if compressed_output:
        manifest["index_uncompressed"] = {
            "bytes": len(raw_result),
            "sha256": hashlib.sha256(raw_result).hexdigest(),
            "records": struct.unpack_from("<I", raw_result, 12)[0],
            "storage": "gzip asset expanded into app-private cache before mmap",
        }
        note = "The suggestion index is bundled as gzip and expanded into the app-private cache before memory mapping; this trades one-time first-use decompression for a smaller APK."
        manifest["notes"] = list(dict.fromkeys([*manifest.get("notes", []), note]))
    else:
        manifest.pop("index_uncompressed", None)
    if extra:
        manifest["derived_inflections"] = {
            "generator": "tools/build_japanese_inflections.py + tools/select_japanese_inflections.py",
            "source_file": str(args.inflections.resolve().relative_to(ROOT)) if args.inflections.resolve().is_relative_to(ROOT) else args.inflections.name,
            "entries": len([line for line in extra.decode("utf-8").splitlines() if line]),
            "artifact_bytes": len(extra_artifact),
            "artifact_sha256": hashlib.sha256(extra_artifact).hexdigest(),
            "uncompressed_bytes": len(extra),
            "uncompressed_sha256": hashlib.sha256(extra).hexdigest(),
            "source_revision": "04014e06019fc9d4af76e6dbb64ec709fe863c4d",
            "license": "CC BY-SA 4.0; see the bundled JMdict and CC BY-SA notices",
        }
        if args.inflection_summary and args.inflection_summary.is_file():
            summary = json.loads(args.inflection_summary.read_text(encoding="utf-8"))
            if isinstance(summary.get("generation"), dict) or isinstance(summary.get("selection"), dict):
                summary = {**summary.get("generation", {}), **summary.get("selection", {})}
            for key in (
                "covered_pos_pairs", "unsupported_or_unhandled_pos_pairs", "primary_reading_pairs",
                "secondary_reading_pairs_skipped_for_inflection_generation",
                "primary_readings_reordered_from_source_order", "primary_readings_selected_from_common_pairs",
                "primary_readings_selected_from_common_readings", "primary_reading_policy",
                "eligible_base_pairs", "missing_pos_pairs",
                "generated_reading_word_pairs", "generated_unique_surface_words",
                "candidate_origin_rows", "candidate_unique_surface_forms", "excluded_forms_already_in_base",
                "excluded_candidate_surfaces_without_kanji", "surface_script_policy",
                "excluded_invalid_or_blocked_origin_rows", "wordfreq_observed_candidate_surface_forms",
                "selected_inflection_surface_forms", "selected_wordfreq_observed_surface_forms",
                "selected_inflection_reading_word_pairs", "target_minimum_forms", "selection_policy",
                "preferred_multi_form_base_count", "preferred_extra_forms_per_base",
            ):
                if key in summary:
                    manifest["derived_inflections"][key] = summary[key]
            manifest["derived_inflections"]["surface_forms"] = summary.get("selected_inflection_surface_forms", 0)
            manifest["derived_inflections"]["reading_word_pairs"] = summary.get("selected_inflection_reading_word_pairs", manifest["derived_inflections"]["entries"])
        note = "A local precomputed index adds at least 16,000 selected one-word inflections from pinned JMdict-derived POS tags, preferring pairs marked common for both spelling and reading; Wordfreq-observed forms are included where available. It is not an exhaustive morphology engine."
        manifest["notes"] = list(dict.fromkeys([*manifest.get("notes", []), note]))
    else:
        manifest.pop("derived_inflections", None)
    kanji_note = "Every indexed Japanese suggestion surface contains at least one kanji; kana-only surfaces are rejected during pack construction and lookup."
    manifest["notes"] = list(dict.fromkeys([*manifest.get("notes", []), kanji_note]))
    for name in ("NOTICE.txt", "SOURCE-ATTRIBUTION.md", "LICENSE-JMDICT.txt", "LICENSE-CC-BY-SA-4.0.txt"):
        support_path = args.output.parent / name
        if support_path.is_file():
            support_data = support_path.read_bytes()
            manifest.setdefault("licenses", {})[name] = {
                "bytes": len(support_data),
                "sha256": hashlib.sha256(support_data).hexdigest(),
            }
    manifest["files"] = dict(sorted(manifest["files"].items()))
    args.manifest.write_text(json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    print(f"records={struct.unpack_from('<I', raw_result, 12)[0]} bytes={len(result)} sha256={hashlib.sha256(result).hexdigest()}")


if __name__ == "__main__":
    main()
