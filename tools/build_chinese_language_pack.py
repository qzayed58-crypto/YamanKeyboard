#!/usr/bin/env python3
"""Build a deterministic Chinese Han-word and Pinyin candidate pack."""
from __future__ import annotations
import argparse, gzip, hashlib, json, re, unicodedata, urllib.request
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo
try:
    import msgpack
except ImportError:  # pragma: no cover
    msgpack = None
try:
    from .blocklist_utils import is_excluded_word, load_blocked_fragment_keys, load_blocked_word_keys
except ImportError:
    from blocklist_utils import is_excluded_word, load_blocked_fragment_keys, load_blocked_word_keys

ROOT = Path(__file__).resolve().parents[1]
DATA_DIR = ROOT / "tools" / "data"
CEDICT_URL = "https://github.com/scillidan/share_cc-cedict/releases/download/20261031/_CC-CEDICT-20261031-formatted.txt"
CEDICT_SHA256 = "50b5babd14bc0ba2a01eee60a06e5bc2fdd28c71da1a2aff8e8c3367e0b4cac4"
CEDICT_BYTES = 17756698
WORDFREQ_URL = "https://raw.githubusercontent.com/rspeer/wordfreq/912caf64b657478d1dff1138efdc078947d54bb1/wordfreq/data/large_zh.msgpack.gz"
WORDFREQ_SHA256 = "e079d7aaff1cfb92874850cb3ffbc7b611af939d9d671c1cbda932d968467cdd"
WORDFREQ_COMMIT = "912caf64b657478d1dff1138efdc078947d54bb1"
NOTICE_FILE = ROOT / "tools" / "chinese_language_pack_notice.txt"
LICENSE_FILE = DATA_DIR / "CC-BY-SA-4.0.txt"
HAN_RE = re.compile(r"^[\u3400-\u4dbf\u4e00-\u9fff\uf900-\ufaff]+$")

def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()

def normalize_pinyin(value: str) -> str:
    """Return the exact case-folded, untoned key used by runtime prefix matching."""
    value = unicodedata.normalize("NFKD", value).casefold().replace("u:", "u").replace("ü", "u").replace("v", "u")
    value = "".join(c for c in value if not unicodedata.combining(c))
    return re.sub(r"[^a-z]", "", value)

def _is_han(word: str) -> bool:
    return bool(word and all(HAN_RE.fullmatch(c) or 0x20000 <= ord(c) <= 0x2FA1F for c in word))

def parse_cedict(data: bytes) -> list[tuple[str, str, str]]:
    """Parse release pipe rows (simplified|traditional|numeric pinyin|gloss)."""
    rows = []
    for raw in data.decode("utf-8-sig").splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or line.startswith("##") or line.startswith("##name"):
            continue
        parts = line.split("|", 3)
        if len(parts) < 3:
            continue
        simplified, traditional, pinyin = (p.strip() for p in parts[:3])
        # This formatted mirror separates Pinyin from its tab-delimited gloss in field 3.
        pinyin = pinyin.split("\t", 1)[0].strip()
        if _is_han(simplified) and _is_han(traditional) and normalize_pinyin(pinyin):
            rows.append((simplified, traditional, pinyin))
    return rows

def wordfreq_ranks(data: bytes) -> dict[str, int]:
    """Decode Wordfreq cBpack: earlier buckets are more common."""
    if msgpack is None:
        raise RuntimeError("msgpack is required to decode Wordfreq data")
    with gzip.GzipFile(fileobj=__import__("io").BytesIO(data)) as stream:
        packed = msgpack.unpackb(stream.read(), raw=False)
    if not packed or packed[0].get("format") != "cB":
        raise ValueError("unexpected Wordfreq cBpack header")
    ranks = {}
    for bucket, words in enumerate(packed[1:]):
        for word in words:
            if isinstance(word, str) and word not in ranks:
                ranks[word] = bucket
    return ranks

def _checked(data: bytes, expected: str, label: str, expected_bytes: int | None = None) -> bytes:
    if sha256(data) != expected or (expected_bytes is not None and len(data) != expected_bytes):
        raise ValueError(f"{label}: pinned source checksum/size mismatch")
    return data

def download_sources() -> tuple[bytes, bytes]:
    cedict = urllib.request.urlopen(CEDICT_URL, timeout=180).read()
    wf = urllib.request.urlopen(WORDFREQ_URL, timeout=180).read()
    return _checked(cedict, CEDICT_SHA256, "CC-CEDICT", CEDICT_BYTES), _checked(wf, WORDFREQ_SHA256, "Wordfreq")

def build_payloads(cedict_data: bytes, wordfreq_data: bytes, *, blocked_words=None, blocked_fragments=None) -> dict[str, bytes]:
    blocked_words = load_blocked_word_keys() if blocked_words is None else blocked_words
    blocked_fragments = load_blocked_fragment_keys() if blocked_fragments is None else blocked_fragments
    ranks = wordfreq_ranks(wordfreq_data)
    forms: dict[str, tuple[int, int, str]] = {}
    candidates: dict[tuple[str, str], tuple[int, int]] = {}
    order = 0
    for simplified, traditional, pinyin in parse_cedict(cedict_data):
        key = normalize_pinyin(pinyin)
        for form in (simplified, traditional):
            if not _is_han(form) or is_excluded_word(form, blocked_words, blocked_fragments):
                continue
            rank = ranks.get(form, ranks.get(simplified, 10**9))
            forms.setdefault(form, (rank, order, key))
            # Keep the attested numeric tones for the runtime filter; it strips tones only
            # for lookup, so an explicitly typed tone can narrow the candidate list.
            candidates.setdefault((form, pinyin), (rank, order))
        order += 1
    ordered_forms = sorted(forms, key=lambda w: (forms[w][0], forms[w][1], w))
    ordered_candidates = sorted(candidates, key=lambda item: (candidates[item][0], candidates[item][1], item[0], item[1]))
    words = ("\n".join(ordered_forms) + "\n").encode("utf-8") if ordered_forms else b""
    tsv = ("\n".join(f"{form}\t{pinyin}" for form, pinyin in ordered_candidates) + "\n").encode("utf-8") if ordered_candidates else b""
    payloads = {"chinese_words.txt": words, "chinese_pinyin.tsv": tsv, "NOTICE.txt": NOTICE_FILE.read_bytes(), "LICENSE-CC-BY-SA-4.0.txt": LICENSE_FILE.read_bytes()}
    manifest = {
        "language": "Chinese (Simplified and Traditional)", "generator": "tools/build_chinese_language_pack.py",
        "sources": [{"name": "CC-CEDICT formatted release", "url": CEDICT_URL, "snapshot": "2026-10-31", "sha256": CEDICT_SHA256, "bytes": CEDICT_BYTES, "license": "CC BY-SA 4.0"},
                    {"name": "Wordfreq large_zh", "url": WORDFREQ_URL, "commit": WORDFREQ_COMMIT, "sha256": WORDFREQ_SHA256, "license": "CC BY-SA 4.0 (data)"}],
        "notes": ["Only attested Han lexical forms are included; glosses and definitions are never redistributed.", "The TSV preserves tone-numbered source Pinyin for tone filtering; runtime lookup strips tones, joins syllables, and maps ü/u:/v consistently.", "Candidates are ordered by Wordfreq rank, then deterministic CEDICT order; local blocklist filters apply."],
        "files": {name: {"bytes": len(data), "sha256": sha256(data), "entries": len(data.decode("utf-8").splitlines()) if name.endswith((".txt", ".tsv")) else None} for name, data in payloads.items() if name not in ("NOTICE.txt", "LICENSE-CC-BY-SA-4.0.txt")},
        "licenses": {"NOTICE.txt": {"bytes": len(payloads["NOTICE.txt"]), "sha256": sha256(payloads["NOTICE.txt"])}, "LICENSE-CC-BY-SA-4.0.txt": {"bytes": len(payloads["LICENSE-CC-BY-SA-4.0.txt"]), "sha256": sha256(payloads["LICENSE-CC-BY-SA-4.0.txt"])}},
    }
    payloads["manifest.json"] = (json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n").encode()
    return payloads

def build_archive(output: Path, *, cedict_data: bytes | None = None, wordfreq_data: bytes | None = None) -> str:
    if cedict_data is None or wordfreq_data is None:
        cedict_data, wordfreq_data = download_sources()
    payloads = build_payloads(cedict_data, wordfreq_data)
    output.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(output, "w", compression=ZIP_DEFLATED, compresslevel=9) as archive:
        for name, data in sorted(payloads.items()):
            info = ZipInfo(name, date_time=(2020, 1, 1, 0, 0, 0)); info.compress_type = ZIP_DEFLATED; info.external_attr = 0o100644 << 16
            archive.writestr(info, data, compress_type=ZIP_DEFLATED, compresslevel=9)
    return sha256(output.read_bytes())

def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__); parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args(); digest = build_archive(args.output)
    print(f"archive={args.output}\nsha256={digest}\nbytes={args.output.stat().st_size}")
if __name__ == "__main__": main()
