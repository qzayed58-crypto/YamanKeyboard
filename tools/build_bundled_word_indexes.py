#!/usr/bin/env python3
"""Build compact, source-ordered binary prefix indexes for bundled word packs."""
from __future__ import annotations

import argparse
import hashlib
import json
import struct
import unicodedata
from pathlib import Path

MAGIC = b"YKWPX1\0\0"
VERSION = 1
PREFIX_LENGTH = 3

KOREAN_COMPATIBILITY = str.maketrans({
    "ㄱ": "ᄀ", "ㄲ": "ᄁ", "ㄴ": "ᄂ", "ㄷ": "ᄃ", "ㄸ": "ᄄ", "ㄹ": "ᄅ",
    "ㅁ": "ᄆ", "ㅂ": "ᄇ", "ㅃ": "ᄈ", "ㅅ": "ᄉ", "ㅆ": "ᄊ", "ㅇ": "ᄋ",
    "ㅈ": "ᄌ", "ㅉ": "ᄍ", "ㅊ": "ᄎ", "ㅋ": "ᄏ", "ㅌ": "ᄐ", "ㅍ": "ᄑ", "ㅎ": "ᄒ",
    "ㅏ": "ᅡ", "ㅐ": "ᅢ", "ㅑ": "ᅣ", "ㅒ": "ᅤ", "ㅓ": "ᅥ", "ㅔ": "ᅦ",
    "ㅕ": "ᅧ", "ㅖ": "ᅨ", "ㅗ": "ᅩ", "ㅘ": "ᅪ", "ㅙ": "ᅫ", "ㅚ": "ᅬ",
    "ㅛ": "ᅭ", "ㅜ": "ᅮ", "ㅝ": "ᅯ", "ㅞ": "ᅰ", "ㅟ": "ᅱ", "ㅠ": "ᅲ",
    "ㅡ": "ᅳ", "ㅢ": "ᅴ", "ㅣ": "ᅵ",
})


def normalize_word(word: str, language: str) -> str:
    if language == "tr":
        return word.replace("I", "ı").replace("İ", "i").lower()
    if language == "id":
        decomposed = unicodedata.normalize("NFD", word.lower())
        return "".join(char for char in decomposed if unicodedata.category(char) not in {"Mn", "Mc", "Me"})
    if language == "ko":
        return unicodedata.normalize("NFD", word).translate(KOREAN_COMPATIBILITY)
    raise ValueError(f"Unsupported simple word-index language: {language}")


def encode_varint(value: int) -> bytes:
    if value < 0:
        raise ValueError("varint cannot be negative")
    out = bytearray()
    while value >= 0x80:
        out.append((value & 0x7F) | 0x80)
        value >>= 7
    out.append(value)
    return bytes(out)


def build_index(words: list[str], language: str) -> bytes:
    if not words or any(not word or word != word.strip() or "\n" in word or "\r" in word for word in words):
        raise ValueError("word list must contain non-empty, trimmed, single-line words")
    if len(set(words)) != len(words):
        raise ValueError("word list contains duplicates")

    word_offsets = [0]
    word_payload = bytearray()
    buckets: dict[str, list[int]] = {}
    for word_id, word in enumerate(words):
        encoded = word.encode("utf-8")
        word_payload.extend(encoded)
        word_payload.append(0x0A)
        word_offsets.append(len(word_payload))
        normalized = normalize_word(word, language)
        for length in range(1, min(PREFIX_LENGTH, len(normalized)) + 1):
            buckets.setdefault(normalized[:length], []).append(word_id)

    index = bytearray(struct.pack(
        "<8sIIIII", MAGIC, VERSION, len(words), len(word_payload), len(word_offsets), len(buckets),
    ))
    index.extend(struct.pack("<" + "I" * len(word_offsets), *word_offsets))
    index.extend(word_payload)
    for key in sorted(buckets):
        key_bytes = key.encode("utf-8")
        if not 1 <= len(key_bytes) <= 12:
            raise ValueError("prefix key exceeds supported UTF-8 byte length")
        ids = buckets[key]
        encoded_ids = bytearray()
        previous = 0
        for position, word_id in enumerate(ids):
            encoded_ids.extend(encode_varint(word_id if position == 0 else word_id - previous))
            previous = word_id
        index.extend(struct.pack("<B", len(key_bytes)))
        index.extend(key_bytes)
        index.extend(struct.pack("<II", len(ids), len(encoded_ids)))
        index.extend(encoded_ids)
    return bytes(index)


def build_from_file(source: Path, output: Path, language: str) -> dict[str, int | str]:
    words = source.read_text(encoding="utf-8").splitlines()
    binary = build_index(words, language)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_bytes(binary)
    manifest_path = output.parent / "manifest.json"
    manifest = json.loads(manifest_path.read_text(encoding="utf-8")) if manifest_path.is_file() else {
        "language": {"tr": "Turkish", "id": "Indonesian", "ko": "Korean"}[language],
        "generator": "tools/build_bundled_word_indexes.py",
        "files": {},
        "sources": [],
        "notes": [],
    }
    manifest.setdefault("files", {})[output.name] = {
        "entries": len(words),
        "bytes": len(binary),
        "sha256": hashlib.sha256(binary).hexdigest(),
    }
    manifest.setdefault("source_assets", {})[source.name] = {
        "entries": len(words),
        "bytes": source.stat().st_size,
        "sha256": hashlib.sha256(source.read_bytes()).hexdigest(),
    }
    note = "Bundled YKWPX1 prefix index preserves source order and is memory mapped at runtime."
    if note not in manifest["notes"]:
        manifest["notes"].append(note)
    manifest_path.write_text(
        json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    return {"language": language, "words": len(words), "bytes": len(binary), "output": str(output), "manifest": str(manifest_path)}


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("language", choices=("tr", "id", "ko"))
    parser.add_argument("source", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    print(build_from_file(args.source, args.output, args.language))


if __name__ == "__main__":
    main()
