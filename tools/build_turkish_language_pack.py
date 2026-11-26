#!/usr/bin/env python3
"""Build a deterministic, optional Turkish keyboard language-pack archive."""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

ROOT = Path(__file__).resolve().parents[1]
DATA_DIR = ROOT / "tools" / "data"
SOURCE_COMMIT = "912caf64b657478d1dff1138efdc078947d54bb1"
SOURCE_SHA256 = "10980704ee3ac5b52f226579251905412a04ead57092a12182dd0b8be6a765df"
FILES = (
    ("turkish_lemmas_10000.txt", DATA_DIR / "turkish_lemmas_10000.txt", 10_000,
     "cbc06a3cbdb53cf93e0a9236b601e3c202b089f0742a55153f8e4c38bd666bcc"),
    ("turkish_suggestions_10000.txt", DATA_DIR / "turkish_suggestions_10000.txt", 48_524,
     "28e4ae318befbf5dc7b253347f865e61d3db1dc5fa14130666d8b7463341d2ad"),
)
NOTICE_FILE = ROOT / "tools" / "turkish_language_pack_notice.txt"
LICENSE_FILE = DATA_DIR / "CC-BY-SA-4.0.txt"


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def checked_payloads() -> dict[str, bytes]:
    payloads: dict[str, bytes] = {}
    for archive_name, source_path, expected_count, expected_sha in FILES:
        data = source_path.read_bytes()
        entries = data.decode("utf-8").splitlines()
        if len(entries) != expected_count or len(set(entries)) != expected_count:
            raise ValueError(f"{source_path.name}: expected {expected_count} unique entries")
        if sha256(data) != expected_sha:
            raise ValueError(f"{source_path.name}: checksum mismatch")
        if any(not word or word != word.strip() for word in entries):
            raise ValueError(f"{source_path.name}: empty or padded entry")
        payloads[archive_name] = data
    payloads["NOTICE.txt"] = NOTICE_FILE.read_bytes()
    payloads["LICENSE-CC-BY-SA-4.0.txt"] = LICENSE_FILE.read_bytes()
    manifest = {
        "language": "Turkish (standard Türkiye Turkish)",
        "source": "wordfreq Turkish frequency list",
        "source_repository": "https://github.com/rspeer/wordfreq",
        "source_commit": SOURCE_COMMIT,
        "source_sha256": SOURCE_SHA256,
        "license": "CC BY-SA 4.0",
        "license_url": "https://creativecommons.org/licenses/by-sa/4.0/",
        "files": {
            name: {"entries": count, "sha256": digest}
            for name, _, count, digest in FILES
        },
    }
    payloads["manifest.json"] = (json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n").encode("utf-8")
    return payloads


def build_archive(output: Path) -> str:
    payloads = checked_payloads()
    output.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(output, "w", compression=ZIP_DEFLATED, compresslevel=9) as archive:
        for name, data in payloads.items():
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
