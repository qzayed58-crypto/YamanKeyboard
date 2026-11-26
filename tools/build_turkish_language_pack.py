#!/usr/bin/env python3
"""Build a deterministic optional Turkish keyboard language-pack archive."""
from __future__ import annotations

import argparse
import hashlib
import json
import re
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

ROOT = Path(__file__).resolve().parents[1]
DATA_DIR = ROOT / "tools" / "data"
WORD_FREQ_COMMIT = "912caf64b657478d1dff1138efdc078947d54bb1"
WORD_FREQ_SHA256 = "10980704ee3ac5b52f226579251905412a04ead57092a12182dd0b8be6a765df"
TRMORPH_COMMIT = "fbceb1133fbdc51bd63693d448b7cb75672e2256"
GEONAMES_SHA256 = "ef92c9b4d801f1da959372f53d2f586517b704239ea0b8756045a3d804438779"
TURKISH_WORD_RE = re.compile(r"[a-zçğıöşüâîû]+(?:'[a-zçğıöşüâîû]+)?\Z")

# These pinned counts and digests are refreshed only from reviewed, generated files.
FILES = (
    ("turkish_lemmas_expanded.txt", DATA_DIR / "turkish_lemmas_expanded.txt", 84_657, "f96e9c116ef6918e437b57f7a0a6ce8e0d3074e8676290304f22e39b03474493"),
    ("turkish_suggestions_expanded.txt", DATA_DIR / "turkish_suggestions_expanded.txt", 420_318, "95a547759c522ba40294b99f45d69ac47611732237563ea78c002139a0fd6616"),
)
NOTICE_FILE = ROOT / "tools" / "turkish_language_pack_notice.txt"
LICENSE_FILES = (
    ("LICENSE-CC-BY-SA-4.0.txt", DATA_DIR / "CC-BY-SA-4.0.txt"),
    ("LICENSE-TRMORPH-MIT.txt", DATA_DIR / "TRMORPH-MIT-LICENSE.txt"),
    ("LICENSE-UNICODE-V3.txt", DATA_DIR / "UNICODE-LICENSE-V3.txt"),
)


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def checked_payloads() -> dict[str, bytes]:
    payloads: dict[str, bytes] = {}
    file_manifest: dict[str, dict[str, int | str]] = {}
    for archive_name, source_path, expected_count, expected_sha in FILES:
        data = source_path.read_bytes()
        text = data.decode("utf-8")
        entries = text.splitlines()
        if not data.endswith(b"\n"):
            raise ValueError(f"{source_path.name}: missing final line ending")
        if len(entries) != expected_count or len(set(entries)) != expected_count:
            raise ValueError(f"{source_path.name}: expected {expected_count} unique entries")
        if sha256(data) != expected_sha:
            raise ValueError(f"{source_path.name}: checksum mismatch")
        if any(not word or word != word.strip() or not TURKISH_WORD_RE.fullmatch(word) for word in entries):
            raise ValueError(f"{source_path.name}: invalid Turkish word shape")
        payloads[archive_name] = data
        file_manifest[archive_name] = {
            "entries": len(entries),
            "sha256": sha256(data),
            "bytes": len(data),
        }

    payloads["NOTICE.txt"] = NOTICE_FILE.read_bytes()
    license_manifest: dict[str, dict[str, int | str]] = {}
    for archive_name, path in LICENSE_FILES:
        data = path.read_bytes()
        payloads[archive_name] = data
        license_manifest[archive_name] = {"bytes": len(data), "sha256": sha256(data)}

    manifest = {
        "language": "Turkish (standard Türkiye Turkish)",
        "generator": "tools/build_turkish_wordlist.py",
        "morphology": "offline precomputed forms using Foma and TRmorph; no runtime engine is shipped",
        "sources": [
            {
                "name": "Wordfreq Turkish frequency list",
                "repository": "https://github.com/rspeer/wordfreq",
                "commit": WORD_FREQ_COMMIT,
                "source_sha256": WORD_FREQ_SHA256,
                "license": "CC BY-SA 4.0",
                "license_url": "https://creativecommons.org/licenses/by-sa/4.0/",
            },
            {
                "name": "TRmorph Turkish lexicon and morphology",
                "repository": "https://github.com/coltekin/TRmorph",
                "commit": TRMORPH_COMMIT,
                "license": "MIT (see notice for the older manual's conflicting LGPL footnote)",
            },
            {
                "name": "GeoNames cities15000",
                "repository": "https://download.geonames.org/export/dump/cities15000.zip",
                "source_sha256": GEONAMES_SHA256,
                "license": "CC BY 4.0",
                "attribution": "GeoNames",
            },
            {
                "name": "Babel locale data based on Unicode CLDR",
                "version": "2.17.0",
                "license": "Unicode Data Files and Software License",
            },
            {
                "name": "Curated geographic, landmark, waterway, and specialist terms",
                "files": [
                    "turkish_places_seed.txt",
                    "turkish_landmarks_seed.txt",
                    "turkish_waterways_seed.txt",
                    "turkish_specialist_seed.txt",
                    "turkish_territory_seed.txt",
                ],
                "references": [
                    "https://unstats.un.org/unsd/methodology/m49/",
                    "https://unstats.un.org/unsd/ungegn/sessions/2019-new-york-ungegn-1st-session/documents/GEGN.2_2019_CRP.131_Rev.1_World_Capital_City_Names.pdf",
                    "https://www.nga.mil/resources/US_Board_on_Geographic_Names_.html",
                    "https://www.naturalearthdata.com/downloads/10m-physical-vectors/10m-physical-labels/",
                    "https://whc.unesco.org/en/list/",
                    "https://developers.google.com/machine-learning/glossary/",
                    "https://www.mfa.gov.tr/data/Terminoloji/dunya-ulkelerinin-baskentleri-listesi-(turkce-ingilizce)-2026.pdf",
                ],
                "note": "Lexical names and components only; source descriptions and passages are not redistributed.",
            },
        ],
        "files": file_manifest,
        "licenses": license_manifest,
    }
    payloads["manifest.json"] = (
        json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n"
    ).encode("utf-8")
    return payloads


def build_archive(output: Path) -> str:
    payloads = checked_payloads()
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
    args = parser.parse_args()
    digest = build_archive(args.output)
    print(f"archive={args.output}")
    print(f"sha256={digest}")
    print(f"bytes={args.output.stat().st_size}")


if __name__ == "__main__":
    main()
