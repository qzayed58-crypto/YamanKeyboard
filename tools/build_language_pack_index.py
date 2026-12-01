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
    "korean": "Korean (한국어, Hangul)",
    "japanese": "Japanese (日本語, Romaji/Hiragana input)",
    "french": "french",
    "spanish": "spanish",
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
        raise ValueError(f"{path}: manifest has no pack files")
    return {
        "archive_sha256": sha256(archive),
        "archive_bytes": len(archive),
        "manifest_sha256": sha256(manifest_bytes),
    }


def create_index(
    turkish: Path,
    indonesian: Path,
    chinese: Path,
    korean: Path,
    japanese: Path,
    french: Path | None = None,
    spanish: Path | None = None,
) -> dict[str, object]:
    if (french is None) != (spanish is None):
        raise ValueError("French and Spanish pack archives must be supplied together")
    archives = {
        "turkish": turkish,
        "indonesian": indonesian,
        "chinese": chinese,
        "korean": korean,
        "japanese": japanese,
    }
    if french is not None and spanish is not None:
        archives["french"] = french
        archives["spanish"] = spanish
    return {
        "schema": 1,
        "packs": {
            language: pack_record(path, EXPECTED_LANGUAGES[language])
            for language, path in archives.items()
        },
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--turkish", type=Path, required=True)
    parser.add_argument("--indonesian", type=Path, required=True)
    parser.add_argument("--chinese", type=Path, required=True)
    parser.add_argument("--korean", type=Path, required=True)
    parser.add_argument("--japanese", type=Path, required=True)
    parser.add_argument("--french", type=Path)
    parser.add_argument("--spanish", type=Path)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    index = create_index(
        args.turkish, args.indonesian, args.chinese, args.korean, args.japanese,
        args.french, args.spanish,
    )
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(index, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    print(f"index={args.output}")
    for language, record in index["packs"].items():
        print(f"{language}_sha256={record['archive_sha256']}")


if __name__ == "__main__":
    main()
