#!/usr/bin/env python3
"""Build the deterministic mmap-friendly Japanese reading suggestion index."""
from __future__ import annotations
import argparse
import hashlib
import json
import struct
from pathlib import Path

MAGIC = b"YKJPNX1\0"
VERSION = 1
ROOT = Path(__file__).resolve().parents[1]
DEFAULT_TSV = ROOT / "app/src/main/assets/language_packs/japanese/japanese_readings.tsv"
DEFAULT_BIN = ROOT / "app/src/main/assets/language_packs/japanese/suggestions.bin"
DEFAULT_MANIFEST = ROOT / "app/src/main/assets/language_packs/japanese/manifest.json"


def normalize_first_kana(reading: str) -> str:
    first = reading[0]
    code = ord(first)
    if 0x30A1 <= code <= 0x30F6:
        return chr(code - 0x60)
    return {"ヷ": "わ\u3099", "ヸ": "ゐ\u3099", "ヹ": "ゑ\u3099", "ヺ": "を\u3099", "ヽ": "ゝ", "ヾ": "ゞ"}.get(first, first)


def build(data: bytes) -> bytes:
    text = data.decode("utf-8")
    records: list[tuple[str, str]] = []
    for row in text.splitlines():
        if not row:
            continue
        fields = row.split("\t")
        if len(fields) != 2 or not fields[0] or not fields[1]:
            raise ValueError("Malformed Japanese reading TSV")
        records.append((fields[0], fields[1]))
    if not records:
        raise ValueError("Japanese reading TSV is empty")
    payload = bytearray()
    postings: dict[str, list[int]] = {}
    for index, (reading, word) in enumerate(records):
        r, w = reading.encode("utf-8"), word.encode("utf-8")
        if len(r) > 65535 or len(w) > 65535:
            raise ValueError("Japanese index record is too large")
        payload += struct.pack("<HH", len(r), len(w)) + r + w
        postings.setdefault(normalize_first_kana(reading), []).append(index)
    index_data = bytearray()
    for key in sorted(postings):
        raw_key = key.encode("utf-8")
        ids = postings[key]
        index_data += struct.pack("<HI", len(raw_key), len(ids)) + raw_key
        index_data += struct.pack("<" + "I" * len(ids), *ids)
    header = struct.pack("<8sIIII", MAGIC, VERSION, len(records), len(payload), len(postings))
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
    manifest["files"][args.output.name] = {"entries": struct.unpack_from("<I", result, 12)[0], "bytes": len(result), "sha256": hashlib.sha256(result).hexdigest()}
    manifest["files"] = dict(sorted(manifest["files"].items()))
    args.manifest.write_text(json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    print(f"records={struct.unpack_from('<I', result, 12)[0]} bytes={len(result)} sha256={hashlib.sha256(result).hexdigest()}")

if __name__ == "__main__":
    main()
