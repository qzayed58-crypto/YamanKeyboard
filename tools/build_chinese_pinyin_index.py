#!/usr/bin/env python3
"""Build the deterministic mmap-friendly Chinese Pinyin v3 index."""
from __future__ import annotations

import argparse
import hashlib
import json
import struct
from collections import defaultdict
from pathlib import Path

MAGIC = b"YCPX"
VERSION = 3
HEADER = struct.Struct(">4s7I")
RECORD = struct.Struct(">HH")
U32 = struct.Struct(">I")
ROOT = Path(__file__).resolve().parents[1]
ASSET = ROOT / "app/src/main/assets/language_packs/chinese"


def _record(character: bytes, reading: bytes) -> bytes:
    if len(character) > 65535 or len(reading) > 65535:
        raise ValueError("Chinese Pinyin source row exceeds format limits")
    return RECORD.pack(len(character), len(reading)) + character + reading


def _pinyin(reading: str) -> list[tuple[str, int]] | None:
    """Parse canonical ASCII Pinyin syllables with one tone per Hanzi."""
    result = []
    for token in reading.lower().replace("ü", "v").split(" "):
        if not token or not token[-1:].isdigit() or token[-1] not in "12345":
            return None
        base = token[:-1]
        if not base or not base.isascii() or any(char not in "abcdefghijklmnopqrstuvwxyzv" for char in base):
            return None
        result.append((base, int(token[-1])))
    return result or None


def _ids(values: list[int]) -> bytes:
    return U32.pack(len(values)) + b"".join(U32.pack(value) for value in values)


def _key_bytes(text: str) -> bytes:
    value = text.encode("utf-8")
    if len(value) > 65535:
        raise ValueError("index key exceeds format limits")
    return struct.pack(">H", len(value)) + value


def _is_han_character(character: str) -> bool:
    if len(character) != 1:
        return False
    codepoint = ord(character)
    return codepoint == 0x3007 or any(
        start <= codepoint <= end
        for start, end in (
            (0x3400, 0x4DBF), (0x4E00, 0x9FFF), (0xF900, 0xFAFF),
            (0x20000, 0x2A6DF), (0x2A700, 0x2B73F), (0x2B740, 0x2B81F),
            (0x2B820, 0x2CEAF), (0x2CEB0, 0x2EBEF), (0x2EBF0, 0x2EE5F),
            (0x30000, 0x3134F), (0x31350, 0x323AF), (0x2F800, 0x2FA1F),
        )
    )


def _is_han(word: str) -> bool:
    return bool(word) and all(_is_han_character(character) for character in word)


def build(source: bytes) -> bytes:
    if not source.endswith(b"\n"):
        raise ValueError("Chinese Pinyin source must end with LF")
    rows = source.decode("utf-8").splitlines()
    records: list[bytes] = []
    letters: list[list[int]] = [[] for _ in range(26)]
    bigrams: list[list[int]] = [[] for _ in range(676)]
    first: dict[str, list[int]] = defaultdict(list)
    following: dict[tuple[str, str, int], list[int]] = defaultdict(list)
    seen_rows: set[tuple[str, str]] = set()

    for record_id, row in enumerate(rows):
        fields = row.split("\t")
        if len(fields) != 2 or not all(fields):
            raise ValueError("Chinese Pinyin source has an invalid row")
        character, reading = fields
        parsed = _pinyin(reading)
        if not _is_han(character) or parsed is None or len(character) != len(parsed):
            raise ValueError("Chinese Pinyin source must align every Hanzi with one tone-numbered syllable")
        if (character, reading) in seen_rows:
            raise ValueError("Chinese Pinyin source contains a duplicate character-reading pair")
        seen_rows.add((character, reading))
        records.append(_record(character.encode("utf-8"), reading.encode("ascii")))

        flattened = "".join(base for base, _tone in parsed)
        first_letter = flattened[0]
        letters[ord(first_letter) - 97].append(record_id)
        if len(flattened) >= 2:
            first_two = flattened[:2]
            a, b = first_two
            bigrams[(ord(a) - 97) * 26 + ord(b) - 97].append(record_id)
        first[character[0]].append(record_id)
        for hanzi, (base, tone) in zip(character, parsed):
            following[(hanzi, base, tone)].append(record_id)

    metadata = bytearray()
    for values in letters + bigrams:
        metadata += _ids(values)
    metadata += U32.pack(len(first))
    for key, values in sorted(first.items()):
        metadata += _key_bytes(key) + _ids(values)
    metadata += U32.pack(len(following))
    for (character, syllable, tone), values in sorted(following.items()):
        metadata += _key_bytes(character) + _key_bytes(syllable) + bytes([tone]) + _ids(values)

    offsets_pos = HEADER.size
    metadata_pos = offsets_pos + 4 * (len(records) + 1)
    records_pos = metadata_pos + len(metadata)
    offset_table = bytearray()
    cursor = records_pos
    for record in records:
        offset_table += U32.pack(cursor)
        cursor += len(record)
    offset_table += U32.pack(cursor)
    header = HEADER.pack(
        MAGIC, VERSION, len(records), offsets_pos, metadata_pos, records_pos,
        len(metadata), cursor - records_pos,
    )
    return header + offset_table + metadata + b"".join(records)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=ASSET / "chinese_pinyin.tsv")
    parser.add_argument("--output", type=Path, default=ASSET / "chinese_pinyin.bin")
    parser.add_argument("--manifest", type=Path, default=ASSET / "manifest.json")
    args = parser.parse_args()

    data = build(args.source.read_bytes())
    args.output.write_bytes(data)
    manifest = json.loads(args.manifest.read_text(encoding="utf-8"))
    manifest.setdefault("files", {})[args.output.name] = {
        "bytes": len(data),
        "entries": HEADER.unpack_from(data)[2],
        "sha256": hashlib.sha256(data).hexdigest(),
    }
    manifest["binary_index"] = {
        "file": args.output.name,
        "format": "YCPX",
        "version": VERSION,
        "byte_order": "big-endian",
        "record_order": "TSV source order",
        "record_layout": "absolute uint32 offset table; uint16 Hanzi/read lengths + UTF-8 payload",
        "postings": "precomputed first Pinyin letter, first two Pinyin letters, Hanzi character, and character+exact syllable+tone",
    }
    args.manifest.write_text(json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    print(f"binary_bytes={len(data)} records={HEADER.unpack_from(data)[2]} sha256={hashlib.sha256(data).hexdigest()}")


if __name__ == "__main__":
    main()
