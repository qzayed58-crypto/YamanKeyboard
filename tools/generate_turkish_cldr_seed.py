#!/usr/bin/env python3
"""Generate Turkish territory-name word components from pinned Babel/CLDR data."""
from __future__ import annotations
import argparse
import re
import unicodedata
from pathlib import Path
from babel import Locale

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_OUTPUT = ROOT / "tools" / "data" / "turkish_territory_seed.txt"
TURKISH_ALPHABET = frozenset("abcçdefgğhıijklmnoöprsştuüvyzâîû")
TOKEN_PATTERN = re.compile(r"[A-Za-zÀ-ÖØ-öø-ÿĀ-žÇĞİÖŞÜçğıöşüâîû]+")

def turkish_lower(value: str) -> str:
    return unicodedata.normalize("NFC", value.replace("İ", "i").replace("I", "ı").lower())

def load_geonames_iso_codes(path: Path) -> set[str]:
    codes: set[str] = set()
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line or line.startswith("#"):
            continue
        fields = line.split("\t")
        if fields and re.fullmatch(r"[A-Z]{2}", fields[0]):
            codes.add(fields[0])
    if len(codes) < 200:
        raise ValueError("GeoNames countryInfo did not provide the expected ISO-2 territories")
    return codes

def generate(country_info: Path, output: Path) -> int:
    codes = load_geonames_iso_codes(country_info)
    territories = Locale.parse("tr").territories
    words: set[str] = set()
    for code in sorted(codes):
        name = territories.get(code)
        if not name:
            continue
        for raw in TOKEN_PATTERN.findall(name):
            word = turkish_lower(raw)
            if len(word) >= 2 and all(char in TURKISH_ALPHABET for char in word):
                words.add(word)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text("\n".join(sorted(words)) + "\n", encoding="utf-8", newline="\n")
    return len(words)

def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--country-info", type=Path, required=True, help="Pinned GeoNames countryInfo.txt")
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT)
    args = parser.parse_args()
    count = generate(args.country_info, args.output)
    print(f"territory_word_components={count}")
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
