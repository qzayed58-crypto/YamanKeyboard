#!/usr/bin/env python3
"""Build the deterministic mmap-friendly Japanese kana and romaji suggestion index."""
from __future__ import annotations
import argparse
import hashlib
import json
import re
import struct
import unicodedata
from pathlib import Path

MAGIC = b"YKJPNX1\0"
VERSION = 2
ROOT = Path(__file__).resolve().parents[1]
DEFAULT_TSV = ROOT / "app/src/main/assets/language_packs/japanese/japanese_readings.tsv"
DEFAULT_BIN = ROOT / "app/src/main/assets/language_packs/japanese/suggestions.bin"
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


def build(data: bytes) -> bytes:
    text = data.decode("utf-8")
    records: list[tuple[str, str, str]] = []
    for row in text.splitlines():
        if not row:
            continue
        fields = row.split("\t")
        if len(fields) != 2 or not fields[0] or not fields[1]:
            raise ValueError("Malformed Japanese reading TSV")
        reading, word = fields
        latin = romanize(reading)
        records.append((reading, word, latin))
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
        kana_postings.setdefault(normalize_first_kana(reading), []).append(index)
        romaji_postings.setdefault(latin[0], []).append(index)

    def serialize_postings(postings: dict[str, list[int]]) -> bytearray:
        result = bytearray()
        for key in sorted(postings):
            raw_key = key.encode("utf-8")
            ids = postings[key]
            result += struct.pack("<HI", len(raw_key), len(ids)) + raw_key
            result += struct.pack("<" + "I" * len(ids), *ids)
        return result

    index_data = serialize_postings(kana_postings) + serialize_postings(romaji_postings)
    header = struct.pack("<8sIIIII", MAGIC, VERSION, len(records), len(payload), len(kana_postings), len(romaji_postings))
    return header + payload + index_data


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tsv", type=Path, default=DEFAULT_TSV)
    parser.add_argument("--output", type=Path, default=DEFAULT_BIN)
    parser.add_argument("--manifest", type=Path, default=DEFAULT_MANIFEST)
    args = parser.parse_args()
    result = build(args.tsv.read_bytes())
    args.output.write_bytes(result)
    manifest = json.loads(args.manifest.read_text(encoding="utf-8"))
    manifest["files"][args.output.name] = {
        "entries": struct.unpack_from("<I", result, 12)[0],
        "bytes": len(result),
        "sha256": hashlib.sha256(result).hexdigest(),
    }
    manifest["files"] = dict(sorted(manifest["files"].items()))
    args.manifest.write_text(json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    print(f"records={struct.unpack_from('<I', result, 12)[0]} bytes={len(result)} sha256={hashlib.sha256(result).hexdigest()}")


if __name__ == "__main__":
    main()
