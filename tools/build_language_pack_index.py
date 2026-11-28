#!/usr/bin/env python3
"""Create the public current-language-pack index from verified ZIP archives."""
from __future__ import annotations

import argparse
import hashlib
import json
import zipfile
from pathlib import Path

EXPECTED_LANGUAGES = {
    "turkish": "Turkish (standard Türkiye Turkish)",
    "indonesian": "Indonesian (Bahasa Indonesia)",
    "chinese": "Chinese (Simplified and Traditional)",
}


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def pack_record(path: Path, expected_language: str) -> dict[str, str | int]:
    archive = path.read_bytes()
    with zipfile.ZipFile(path) as zipped:
        manifest_bytes = zipped.read("manifest.json")
    manifest = json.loads(manifest_bytes)
    if manifest.get("language") != expected_language:
        raise ValueError(f"{path}: unexpected language name")
    files = manifest.get("files")
    if not isinstance(files, dict) or not files:
        raise ValueError(f"{path}: manifest has no word files")
    return {
        "archive_sha256": sha256(archive),
        "archive_bytes": len(archive),
        "manifest_sha256": sha256(manifest_bytes),
    }


def create_index(turkish: Path, indonesian: Path, chinese: Path) -> dict[str, object]:
    return {
        "schema": 1,
        "packs": {
            "turkish": pack_record(turkish, EXPECTED_LANGUAGES["turkish"]),
            "indonesian": pack_record(indonesian, EXPECTED_LANGUAGES["indonesian"]),
            "chinese": pack_record(chinese, EXPECTED_LANGUAGES["chinese"]),
        },
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--turkish", type=Path, required=True)
    parser.add_argument("--indonesian", type=Path, required=True)
    parser.add_argument("--chinese", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    index = create_index(args.turkish, args.indonesian, args.chinese)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(index, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    print(f"index={args.output}")
    print(f"turkish_sha256={index['packs']['turkish']['archive_sha256']}")
    print(f"indonesian_sha256={index['packs']['indonesian']['archive_sha256']}")
    print(f"chinese_sha256={index['packs']['chinese']['archive_sha256']}")


if __name__ == "__main__":
    main()
