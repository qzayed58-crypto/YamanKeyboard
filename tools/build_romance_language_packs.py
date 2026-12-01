#!/usr/bin/env python3
"""Build deterministic French and Spanish Hunspell language-pack archives.

All inputs are obtained from tools/data/romance-language-source-lock.json, checked
by byte length and SHA-256. Hunspell expansion is performed by unmunch; the
record is always truncated before its first slash because unmunch may append
flags. The pinned Wordfreq cB file supplies the ordering, while the project's
blocklist_utils is used unchanged for exclusions.
"""
from __future__ import annotations

import argparse
import gzip
import hashlib
import json
import re
import sys
import subprocess
import struct
import tempfile
import unicodedata
import urllib.request
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))
DATA = ROOT / "tools" / "data"
LOCK = DATA / "romance-language-source-lock.json"
WORD_RE = re.compile(r"^[^\W\d_]+(?:['’‐‑-][^\W\d_]+)*$", re.UNICODE)

def is_compatible_suggestion_word(word: str) -> bool:
    """Match the app's Latin-script and code-point limits for Romance candidates."""
    if not WORD_RE.fullmatch(word) or len(word) > 40:
        return False
    return all(
        not unicodedata.category(char).startswith("L")
        or unicodedata.name(char, "").startswith("LATIN ")
        for char in word
    )

BASE_LEMMA_TARGET = 7_500
MAX_TOTAL_ENTRIES = 100_000

LANGS = {
    "french": {"code": "fr", "freq": "large_fr.msgpack.gz", "pairs": [("fr", "fr")]},
    "spanish": {
        "code": "es",
        "freq": "large_es.msgpack.gz",
        "pairs": [(f"es_{x}", f"es_{x}") for x in
                  "AR BO CL CO CR CU DO EC ES GQ GT HN MX NI PA PE PH PR PY SV US UY VE".split()],
    },
}

def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()

def load_lock() -> dict:
    return json.loads(LOCK.read_text(encoding="utf-8"))

def fetch_locked(entry: dict, cache: Path) -> Path:
    cache.mkdir(parents=True, exist_ok=True)
    name = entry.get("file") or hashlib.sha256(entry["url"].encode()).hexdigest()
    target = cache / name
    if not target.exists():
        target.parent.mkdir(parents=True, exist_ok=True)
        request = urllib.request.Request(entry["url"], headers={"User-Agent": "YamanKeyboard-romance-builder/1"})
        with urllib.request.urlopen(request) as source, target.open("wb") as out:
            while chunk := source.read(1024 * 1024):
                out.write(chunk)
    data = target.read_bytes()
    if "bytes" in entry and len(data) != entry["bytes"]:
        raise ValueError(f"{entry['name']}: expected {entry['bytes']} bytes, got {len(data)}")
    if "sha256" in entry and sha256(data) != entry["sha256"]:
        raise ValueError(f"{entry['name']}: SHA-256 mismatch")
    return target

def locked_files(lock: dict, cache: Path, language: str) -> dict[str, Path]:
    spec = LANGS[language]
    readme = "README_dict_fr.txt" if language == "french" else "README_hunspell_es.txt"
    wanted = {spec["freq"], readme, "MPL-1.1.txt", "MPL-2.0.txt", "wordfreq-NOTICE.md", "CC-BY-SA-4.0.txt"}
    wanted.update(
        f"{pair[0]}.{extension}"
        for pair in spec["pairs"]
        for extension in ("aff", "dic")
    )
    result: dict[str, Path] = {}
    for entry in lock["sources"]:
        name = entry.get("file")
        if name not in wanted:
            continue
        if not all(field in entry for field in ("bytes", "sha256", "url")):
            raise ValueError(f"{entry.get('name', name)} is not fully pinned in the source lock")
        result[name] = fetch_locked(entry, cache)
    missing = wanted - result.keys()
    if missing:
        raise ValueError(f"Source lock is missing pinned inputs for {language}: {', '.join(sorted(missing))}")
    return result

def wordfreq_scores(path: Path) -> dict[str, float]:
    """Decode the pinned Wordfreq cB buckets into a token->score map."""
    import msgpack
    from wordfreq import cB_to_freq
    with gzip.open(path, "rb") as stream:
        unpacker = msgpack.Unpacker(stream, raw=False, strict_map_key=False)
        pack = next(unpacker)
    if not isinstance(pack, list) or not pack or not isinstance(pack[0], dict):
        raise ValueError("Unexpected Wordfreq MsgPack structure: expected metadata followed by frequency bins")
    scores: dict[str, float] = {}
    for index, bucket in enumerate(pack[1:]):
        score = cB_to_freq(-index)
        for word in bucket:
            scores[unicodedata.normalize("NFC", word).casefold()] = score
    return scores

def dictionary_records(path: Path) -> list[tuple[str, str]]:
    """Return normalized lemma keys paired with their original Hunspell flag records."""
    lines = path.read_text(encoding="utf-8").splitlines()
    if lines and lines[0].strip().isdigit():
        lines = lines[1:]
    records = []
    for line in lines:
        if not line or line.lstrip().startswith("#"):
            continue
        lemma = unicodedata.normalize("NFC", line.split("/", 1)[0].strip()).casefold()
        if is_compatible_suggestion_word(lemma):
            records.append((lemma, line))
    return records

def select_base_lemmas(candidates: set[str], scores: dict[str, float], count: int) -> list[str]:
    if len(candidates) < count:
        raise ValueError(f"Need {count} eligible base lemmas, found {len(candidates)}")
    return sorted(candidates, key=lambda word: (-scores.get(word, 0.0), word))[:count]

def expand_selected(
    pair: tuple[str, str],
    records: list[tuple[str, str]],
    files: dict[str, Path],
    temporary: Path,
    selected: set[str],
) -> set[str]:
    """Expand only selected lemmas while retaining every source flag record for each lemma."""
    stem, _ = pair
    entries = list(dict.fromkeys(line for lemma, line in records if lemma in selected))
    if not entries:
        return set()
    temporary.mkdir(parents=True, exist_ok=True)
    selected_dic = temporary / f"{stem}.selected.dic"
    selected_dic.write_text(f"{len(entries)}\n" + "\n".join(entries) + "\n", encoding="utf-8")
    result = subprocess.run(
        ["unmunch", str(selected_dic), str(files[f"{stem}.aff"])], check=True, text=True,
        encoding="utf-8", stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
    )
    words: set[str] = set()
    for line in result.stdout.splitlines():
        candidate = unicodedata.normalize("NFC", line.split("/", 1)[0].strip()).casefold()
        if candidate and is_compatible_suggestion_word(candidate):
            words.add(candidate)
    return words

def normalize_suggestion(text: str) -> str:
    # Spanish treats ñ as a distinct letter, so protect it from generic accent removal.
    folded = unicodedata.normalize("NFC", text).casefold().replace("ñ", "\ue000")
    decomposed = unicodedata.normalize("NFD", folded)
    return "".join(c for c in decomposed if unicodedata.category(c) not in {"Mn", "Mc", "Me"})

def make_index(words: list[str], text: bytes) -> tuple[bytes, bytes, int]:
    """Return suggestion_index.bin, prefix_heads.bin, and the number of head keys.

    Binary format (little-endian): magic ``YKSPX1\\0`` (7 bytes), uint32
    version=1, uint32 word_count, then word_count+1 uint64 UTF-8 offsets
    (the final offset is len(text)).  A uint32 bucket_count follows; each
    bucket is a three-character normalized UTF-8 key, uint32 count, and count uint32 IDs.
    Bucket IDs and prefix-head IDs are always in suggestion-word frequency
    order. IDs refer to zero-based line/offset order and never duplicate text.
    """
    offsets = []
    cursor = 0
    for word in words:
        offsets.append(cursor)
        cursor += len(word.encode("utf-8")) + 1
    offsets.append(cursor)
    buckets: dict[str, list[int]] = {}
    heads: dict[str, list[int]] = {}
    for ident, word in enumerate(words):
        normalized = normalize_suggestion(word)
        for length in range(1, min(2, len(normalized)) + 1):
            heads.setdefault(normalized[:length], []).append(ident)
        key = normalized[:3]
        if len(key) == 3:
            buckets.setdefault(key, []).append(ident)
    binary = bytearray(b"YKSPX1\0")
    binary += struct.pack("<III", 1, len(words), len(offsets))
    binary += struct.pack("<" + "Q" * len(offsets), *offsets)
    binary += struct.pack("<I", len(buckets))
    for key in sorted(buckets):
        encoded = key.encode("utf-8")
        if len(encoded) > 255:
            raise ValueError("normalized three-character bucket exceeds UTF-8 key limit")
        binary += struct.pack("<B", len(encoded)) + encoded
        binary += struct.pack("<I", len(buckets[key]))
        binary += struct.pack("<" + "I" * len(buckets[key]), *buckets[key])
    prefix_binary = bytearray(b"YKPH1\0")
    prefix_binary += struct.pack("<I", len(heads))
    for key in sorted(heads):
        encoded = key.encode("utf-8")
        prefix_binary += struct.pack("<B", len(encoded)) + encoded
        prefix_binary += struct.pack("<I", len(heads[key]))
        prefix_binary += struct.pack("<" + "I" * len(heads[key]), *heads[key])
    return bytes(binary), bytes(prefix_binary), len(heads)

def index_format_for(language: str) -> str:
    base = "YKSPX1; offsets then 3-character normalized buckets of uint32 IDs"
    if language == "spanish":
        return f"{base}; Spanish ñ uses a distinct sentinel"
    return base

def build(language: str, output: Path, cache: Path, base_lemmas_output: Path | None = None) -> dict:
    lock = load_lock()
    spec = LANGS[language]
    files = locked_files(lock, cache, language)
    freq = wordfreq_scores(files[spec["freq"]])
    from tools.blocklist_utils import (contains_blocked_fragment, is_blocklisted_word,
                                       load_blocked_fragment_keys, load_blocked_word_keys)
    blocked = load_blocked_word_keys()
    fragments = load_blocked_fragment_keys()
    records_by_pair: dict[tuple[str, str], list[tuple[str, str]]] = {}
    candidates: set[str] = set()
    for pair in spec["pairs"]:
        stem, _ = pair
        records = dictionary_records(files[f"{stem}.dic"])
        records_by_pair[pair] = records
        candidates.update(lemma for lemma, _ in records)
    eligible_lemmas = {
        word for word in candidates
        if not is_blocklisted_word(word, blocked) and not contains_blocked_fragment(word, fragments)
    }
    base_lemmas = select_base_lemmas(eligible_lemmas, freq, BASE_LEMMA_TARGET)
    selected_base_set = set(base_lemmas)
    forms: set[str] = set(base_lemmas)
    with tempfile.TemporaryDirectory(prefix="yaman-romance-selected-") as temporary:
        for pair in spec["pairs"]:
            forms.update(expand_selected(pair, records_by_pair[pair], files, Path(temporary), selected_base_set))
    words = {w for w in forms if is_compatible_suggestion_word(w)
             and not is_blocklisted_word(w, blocked)
             and not contains_blocked_fragment(w, fragments)}
    words.update(base_lemmas)
    additional_forms = sorted(
        words - selected_base_set,
        key=lambda word: (-freq.get(word, 0.0), word),
    )[:MAX_TOTAL_ENTRIES - len(base_lemmas)]
    included_words = selected_base_set.union(additional_forms)
    if len(included_words) > MAX_TOTAL_ENTRIES:
        raise AssertionError("Romance suggestion entry cap was exceeded")
    ordered = sorted(included_words, key=lambda word: (-freq.get(word, 0.0), word))
    txt_name = "suggestion_words.txt"
    text = ("\n".join(ordered) + "\n").encode("utf-8")
    index_data, heads_data, prefix_count = make_index(ordered, text)
    source_entries = []
    selected_files = {f for pair in spec["pairs"] for f in (f"{pair[0]}.aff", f"{pair[0]}.dic")}
    for entry in lock["sources"]:
        if entry.get("file") in selected_files:
            source_entries.append({"name": entry["name"], "url": entry["url"],
                                   "bytes": entry.get("bytes"), "sha256": entry.get("sha256")})
    manifest = {
        "schema": 1, "language": language, "generator": "tools/build_romance_language_packs.py",
        "source_lock": "tools/data/romance-language-source-lock.json",
        "morphology": "Hunspell unmunch expansion from 7,500 frequency-ranked compatible dictionary lemmas",
        "word_order": "all selected lemmas retained; additional forms ranked by pinned Wordfreq cB scores descending",
        "blocklist": "tools/blocklist_utils.py (whole-word and fragment filters)",
        "base_lemma_target": BASE_LEMMA_TARGET, "base_lemma_count": len(base_lemmas),
        "additional_form_count": len(ordered) - len(base_lemmas),
        "maximum_suggestion_entries": MAX_TOTAL_ENTRIES,
        "entries": len(ordered), "text_bytes": len(text), "sources": source_entries,
        "index_format": index_format_for(language),
        "prefix_heads_format": "YKPH1; sorted one/two-character normalized prefixes to IDs; no empty key",
        "licenses": ["MPL-2.0.txt", "MPL-1.1.txt", "wordfreq-NOTICE.md", "CC-BY-SA-4.0.txt"],
        "word_file": txt_name,
    }
    payloads = {txt_name: text, "suggestion_index.bin": index_data, "prefix_heads.bin": heads_data,
                "manifest.json": (json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n").encode(),
                "NOTICE.txt": ("French/Spanish Hunspell forms expanded from LibreOffice dictionaries.\n"
                                "Word ordering uses Wordfreq data. See manifest and included licenses.\n").encode()}
    for name in manifest["licenses"]:
        if name in files:
            payloads[name] = files[name].read_bytes()
    readme = "README_dict_fr.txt" if language == "french" else "README_hunspell_es.txt"
    payloads[readme] = files[readme].read_bytes()
    manifest["files"] = {}
    for name, data in sorted(payloads.items()):
        if name == "manifest.json":
            continue  # a manifest cannot contain its own final hash
        record = {"bytes": len(data), "sha256": sha256(data)}
        if name.endswith(".txt") or name.endswith(".md"):
            record["entries"] = len(data.decode("utf-8").splitlines())
        elif name == "suggestion_index.bin":
            record["entries"] = len(ordered)
        elif name == "prefix_heads.bin":
            record["entries"] = prefix_count
        manifest["files"][name] = record
    payloads["manifest.json"] = (json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n").encode()
    output.parent.mkdir(parents=True, exist_ok=True)
    standalone = DATA / f"{spec['code']}_suggestion_words.txt"
    standalone.write_bytes(text)
    base_standalone = base_lemmas_output or DATA / f"{spec['code']}_base_lemmas.txt"
    base_standalone.parent.mkdir(parents=True, exist_ok=True)
    base_standalone.write_text("\n".join(base_lemmas) + "\n", encoding="utf-8")
    with ZipFile(output, "w", compression=ZIP_DEFLATED, compresslevel=9) as archive:
        for name, data in sorted(payloads.items()):
            info = ZipInfo(name, date_time=(2020, 1, 1, 0, 0, 0)); info.compress_type = ZIP_DEFLATED
            info.external_attr = 0o100644 << 16
            archive.writestr(info, data, compress_type=ZIP_DEFLATED, compresslevel=9)
    return {"language": language, "base_lemmas": len(base_lemmas), "entries": len(ordered),
            "additional_forms": len(ordered) - len(base_lemmas), "text_bytes": len(text),
            "zip_bytes": output.stat().st_size, "zip_sha256": sha256(output.read_bytes()),
            "base_lemma_file": str(base_standalone), "text": str(standalone), "zip": str(output)}

def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("language", choices=sorted(LANGS)); parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--cache", type=Path, default=Path("/tmp/yaman-romance-source-cache"))
    parser.add_argument("--base-lemmas-output", type=Path)
    args = parser.parse_args()
    print(json.dumps(build(args.language, args.output, args.cache, args.base_lemmas_output), ensure_ascii=False, sort_keys=True))

if __name__ == "__main__":
    main()
