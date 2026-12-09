#!/usr/bin/env python3
"""Build a compact offline TSV of common Japanese inflections from pinned JMdict POS tags."""
from __future__ import annotations

import argparse
import gzip
import hashlib
import json
import unicodedata
import urllib.request
from collections import Counter
from pathlib import Path
from typing import Iterable

try:
    from .blocklist_utils import is_blocklisted_word, load_blocked_word_keys
    from .japanese_jmdict import parse_jmdict_pairs
    from .build_japanese_language_pack import (
        WORDFREQ_BYTES,
        WORDFREQ_SHA256,
        SOURCE_BYTES,
        SOURCE_SHA256,
        SOURCE_URL,
        common_forms,
        katakana_to_hiragana,
        valid_japanese_reading,
        valid_japanese_word,
        wordfreq_ranks,
    )
except ImportError:  # pragma: no cover - direct script execution
    from blocklist_utils import is_blocklisted_word, load_blocked_word_keys
    from japanese_jmdict import parse_jmdict_pairs
    from build_japanese_language_pack import (
        WORDFREQ_BYTES,
        WORDFREQ_SHA256,
        SOURCE_BYTES,
        SOURCE_SHA256,
        SOURCE_URL,
        common_forms,
        katakana_to_hiragana,
        valid_japanese_reading,
        valid_japanese_word,
        wordfreq_ranks,
    )

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_READINGS = ROOT / "app/src/main/assets/language_packs/japanese/japanese_readings.tsv"
DEFAULT_OUTPUT = ROOT / "tools/data/japanese_inflections.tsv.gz"

GODAN = {
    "v5u": ("う", "わ", "い", "え", "お", "って", "った"),
    "v5u-s": ("う", "わ", "い", "え", "お", "って", "った"),
    "v5k": ("く", "か", "き", "け", "こ", "いて", "いた"),
    "v5k-s": ("く", "か", "き", "け", "こ", "って", "った"),
    "v5g": ("ぐ", "が", "ぎ", "げ", "ご", "いで", "いだ"),
    "v5s": ("す", "さ", "し", "せ", "そ", "して", "した"),
    "v5t": ("つ", "た", "ち", "て", "と", "って", "った"),
    "v5n": ("ぬ", "な", "に", "ね", "の", "んで", "んだ"),
    "v5b": ("ぶ", "ば", "び", "べ", "ぼ", "んで", "んだ"),
    "v5m": ("む", "ま", "み", "め", "も", "んで", "んだ"),
    "v5r": ("る", "ら", "り", "れ", "ろ", "って", "った"),
    "v5r-i": ("る", "ら", "り", "れ", "ろ", "って", "った"),
    "v5aru": ("る", "ら", "り", "れ", "ろ", "って", "った"),
    "v5z": ("ず", "ざ", "じ", "ぜ", "ぞ", "じて", "じた"),
}

ICHIDAN_FORMS = (
    "ない", "なかった", "ないで", "た", "て", "たら", "ます", "ました",
    "ません", "よう", "れば", "ろ", "るな",
)
DERIVED_ICHIDAN_FORMS = ("ない", "なかった", "た", "ます", "ません")
ADJECTIVE_FORMS = (
    "くない", "くなかった", "かった", "くて", "く", "ければ", "かったら",
    "くありません", "いです", "かったです",
)


def _download_source() -> bytes:
    req = urllib.request.Request(SOURCE_URL, headers={"User-Agent": "YamanKeyboard-local-inflection-builder/1.0"})
    with urllib.request.urlopen(req, timeout=240) as response:
        raw = response.read()
    if len(raw) != SOURCE_BYTES or hashlib.sha256(raw).hexdigest() != SOURCE_SHA256:
        raise ValueError("Pinned Japanese source failed integrity verification")
    return raw


def _source_pairs_with_pos(
    source_json: bytes,
) -> tuple[dict[tuple[str, str], set[str]], set[tuple[str, str]], set[tuple[str, str]]]:
    if not source_json.lstrip().startswith(b"{"):
        parsed = parse_jmdict_pairs(source_json, include_noncommon=True)
        pairs = {(pair.reading, pair.word): set(pair.pos_tags) for pair in parsed}
        common_readings = {(pair.reading, pair.word) for pair in parsed if pair.common_reading}
        common_pairs = {
            (pair.reading, pair.word) for pair in parsed if pair.common_reading and pair.common_surface
        }
        return pairs, common_readings, common_pairs
    root = json.loads(source_json.decode("utf-8"))
    entries = root.get("words") if isinstance(root, dict) else None
    if not isinstance(entries, list):
        raise ValueError("Japanese source has no words list")
    pairs: dict[tuple[str, str], set[str]] = {}
    common_readings: set[tuple[str, str]] = set()
    common_pairs: set[tuple[str, str]] = set()
    for entry in entries:
        if not isinstance(entry, dict):
            continue
        kanji_forms = entry.get("kanji") if isinstance(entry.get("kanji"), list) else []
        common_kanji = {
            unicodedata.normalize("NFC", str(form["text"]).strip())
            for form in kanji_forms
            if isinstance(form, dict) and isinstance(form.get("text"), str) and form.get("common") is True
        }
        kanji = [
            unicodedata.normalize("NFC", str(form["text"]).strip())
            for form in kanji_forms if isinstance(form, dict) and isinstance(form.get("text"), str)
        ]
        kanji = [word for word in kanji if valid_japanese_word(word)]
        kana_forms = entry.get("kana") if isinstance(entry.get("kana"), list) else []
        for kana in kana_forms:
            if not isinstance(kana, dict) or not isinstance(kana.get("text"), str):
                continue
            raw_reading = unicodedata.normalize("NFC", str(kana["text"]).strip())
            reading = katakana_to_hiragana(raw_reading)
            if not valid_japanese_reading(reading):
                continue
            applies = kana.get("appliesToKanji")
            applies_to = {unicodedata.normalize("NFC", value) for value in applies if isinstance(value, str)} if isinstance(applies, list) else set()
            matching = [word for word in kanji if not applies_to or "*" in applies_to or word in applies_to]
            surfaces = matching or [raw_reading]
            for surface in surfaces:
                surface = unicodedata.normalize("NFC", surface)
                if not valid_japanese_word(surface):
                    continue
                tags: set[str] = set()
                for sense in entry.get("sense", []):
                    if not isinstance(sense, dict):
                        continue
                    applies_kanji = sense.get("appliesToKanji")
                    kanji_scope = {unicodedata.normalize("NFC", x) for x in applies_kanji if isinstance(x, str)} if isinstance(applies_kanji, list) else {"*"}
                    applies_kana = sense.get("appliesToKana")
                    kana_scope = {unicodedata.normalize("NFC", x) for x in applies_kana if isinstance(x, str)} if isinstance(applies_kana, list) else {"*"}
                    if kanji_scope and "*" not in kanji_scope and surface not in kanji_scope:
                        continue
                    if kana_scope and "*" not in kana_scope and raw_reading not in kana_scope:
                        continue
                    pos = sense.get("partOfSpeech")
                    if isinstance(pos, list):
                        tags.update(tag for tag in pos if isinstance(tag, str))
                pair = (reading, surface)
                pairs.setdefault(pair, set()).update(tags)
                if kana.get("common") is True:
                    common_readings.add(pair)
                    if surface in common_kanji or not kanji:
                        common_pairs.add(pair)
    return pairs, common_readings, common_pairs


def _apply_forms(
    reading_prefix: str,
    word_prefix: str,
    forms: Iterable[str],
    out: list[tuple[str, str]],
) -> None:
    for suffix in forms:
        out.append((reading_prefix + suffix, word_prefix + suffix))


def _te_progressive(te_reading: str, te_word: str, out: list[tuple[str, str]]) -> None:
    for suffix in ("いる", "いた", "いない", "います", "いません", "いました"):
        out.append((te_reading + suffix, te_word + suffix))


def _derived_ichidan(reading_base: str, word_base: str, out: list[tuple[str, str]]) -> None:
    """Inflect a derived る-verb root without generating arbitrary multi-auxiliary chains."""
    r_stem, w_stem = reading_base[:-1], word_base[:-1]
    _apply_forms(r_stem, w_stem, DERIVED_ICHIDAN_FORMS, out)


def _godan_forms(reading: str, word: str, tag: str, out: list[tuple[str, str]]) -> bool:
    rule = GODAN.get(tag)
    if not rule:
        return False
    ending, a_row, i_row, e_row, o_row, te_suffix, ta_suffix = rule
    if not reading.endswith(ending) or not word.endswith(ending):
        return False
    r_stem, w_stem = reading[:-1], word[:-1]

    # ある has suppletive negatives and an irregular ます stem.
    if tag == "v5r-i":
        if reading == "ある" and word in {"有る", "在る"}:
            w_base = word[:-1]
            out.extend((("ない", "ない"), ("なかった", "なかった"), ("ないで", "ないで"),
                        ("あった", w_base + "った"), ("あって", w_base + "って"), ("あったら", w_base + "ったら"),
                        ("あります", w_base + "ります"), ("ありました", w_base + "りました"),
                        ("ありません", w_base + "りません"), ("あれば", w_base + "れば"), ("あれ", w_base + "れ")))
        else:
            r_base, w_base = reading[:-2], word[:-2]
            _apply_forms(r_base, w_base, (
                "ない", "なかった", "ないで", "あった", "あって", "あったら", "あります", "ありました",
                "ありません", "あれば", "あれ",
            ), out)
            if reading.endswith("である"):
                out.extend(((r_base + "はない", w_base + "はない"), (r_base + "はなかった", w_base + "はなかった")))
        return True

    if tag == "v5aru":
        masu_i = "い"
    else:
        masu_i = i_row
    _apply_forms(r_stem, w_stem, (
        a_row + "ない", a_row + "なかった", a_row + "ないで", ta_suffix, te_suffix, ta_suffix + "ら",
        masu_i + "ます", masu_i + "ました", masu_i + "ません", o_row + "う", e_row + "ば", e_row,
    ), out)
    _te_progressive(r_stem + te_suffix, w_stem + te_suffix, out)
    # Common potential, passive and causative forms, including their short everyday inflections.
    potential_r, potential_w = r_stem + e_row + "る", w_stem + e_row + "る"
    passive_r, passive_w = r_stem + a_row + "れる", w_stem + a_row + "れる"
    causative_r, causative_w = r_stem + a_row + "せる", w_stem + a_row + "せる"
    out.append((potential_r, potential_w))
    _derived_ichidan(potential_r, potential_w, out)
    out.extend(((passive_r, passive_w), (causative_r, causative_w),
                (r_stem + a_row + "せられる", w_stem + a_row + "せられる")))
    _apply_forms(r_stem + i_row, w_stem + i_row,
                 ("たい", "たくない", "たかった", "たくなかった", "たくて", "たいです"), out)
    return True


def _ichidan_forms(reading: str, word: str, out: list[tuple[str, str]]) -> bool:
    if not reading.endswith("る") or not word.endswith("る"):
        return False
    r_stem, w_stem = reading[:-1], word[:-1]
    _apply_forms(r_stem, w_stem, ICHIDAN_FORMS, out)
    _te_progressive(r_stem + "て", w_stem + "て", out)
    potential_r, potential_w = r_stem + "られる", w_stem + "られる"
    out.append((potential_r, potential_w))
    _derived_ichidan(potential_r, potential_w, out)
    causative_r, causative_w = r_stem + "させる", w_stem + "させる"
    out.extend(((causative_r, causative_w), (r_stem + "させられる", w_stem + "させられる")))
    _apply_forms(r_stem, w_stem, ("たい", "たくない", "たかった", "たくなかった"), out)
    return True


def _suru_forms(reading: str, word: str, out: list[tuple[str, str]]) -> bool:
    r_prefix = reading[:-2] if reading.endswith("する") else reading
    w_prefix = word[:-2] if word.endswith("する") else word
    if not r_prefix and not word.endswith("する") and reading == "する":
        r_prefix = ""
    for suffix in (
        "した", "して", "しない", "しなかった", "しないで", "します", "しました", "しません",
        "しよう", "すれば", "しろ", "される", "させる", "させられる",
        "できる", "できない", "できた", "できます",
    ):
        out.append((r_prefix + suffix, w_prefix + suffix))
    _te_progressive(r_prefix + "して", w_prefix + "して", out)
    return True


def _kuru_forms(reading: str, word: str, out: list[tuple[str, str]]) -> bool:
    if not reading.endswith("くる") or not word.endswith("る"):
        return False
    r_prefix, w_prefix = reading[:-2], word[:-1]
    forms = (
        ("きます", "ます"), ("きました", "ました"), ("きません", "ません"), ("きませんでした", "ませんでした"),
        ("こない", "ない"), ("こなかった", "なかった"), ("こなければ", "なければ"),
        ("きた", "た"), ("きて", "て"), ("きたら", "たら"), ("くれば", "れば"), ("こい", "い"),
        ("こよう", "よう"), ("こさせる", "させる"), ("こられる", "られる"),
    )
    for r_suffix, w_suffix in forms:
        out.append((r_prefix + r_suffix, w_prefix + w_suffix))
    _te_progressive(r_prefix + "きて", w_prefix + "て", out)
    return True


def _adjective_forms(reading: str, word: str, tags: set[str], out: list[tuple[str, str]]) -> bool:
    if not reading.endswith("い") or not word.endswith("い"):
        return False
    irregular_good = "adj-ix" in tags and reading.endswith("いい") and word.endswith("いい")
    if irregular_good:
        r_stem, w_stem = reading[:-2] + "よ", word[:-2] + "よ"
    else:
        r_stem, w_stem = reading[:-1], word[:-1]
    _apply_forms(r_stem, w_stem, ADJECTIVE_FORMS, out)
    # そう is a common complete appearance adjective; no noun or partial stem is emitted.
    out.append((r_stem + "そう", w_stem + "そう"))
    return True


def _na_adjective_forms(reading: str, word: str, out: list[tuple[str, str]]) -> None:
    for suffix in ("だ", "です", "だった", "でした", "ではない", "ではなかった", "ではありません"):
        out.append((reading + suffix, word + suffix))


def _generate_for_pair(reading: str, word: str, tags: set[str]) -> tuple[list[tuple[str, str]], set[str], set[str]]:
    out: list[tuple[str, str]] = []
    covered: set[str] = set()
    unsupported: set[str] = set()

    # Classical ずる verbs have a common modern じる stem (信ずる -> 信じる).
    if "vz" in tags:
        if reading.endswith("ずる") and word.endswith("ずる"):
            r_modern, w_modern = reading[:-2] + "じる", word[:-2] + "じる"
            out.append((r_modern, w_modern))
            if _ichidan_forms(r_modern, w_modern, out):
                covered.add("vz")
        else:
            unsupported.add("vz")

    if "vk" in tags:
        if _kuru_forms(reading, word, out):
            covered.add("vk")
        else:
            unsupported.add("vk")

    suru_tags = tags & {"vs", "vs-i", "vs-s", "vs-c", "v1-s"}
    if suru_tags and (reading.endswith("する") or word.endswith("する") or "vs" in tags or "vs-i" in tags):
        if _suru_forms(reading, word, out):
            covered.update(suru_tags)
    elif "vs-c" in tags and _godan_forms(reading, word, "v5s", out):
        covered.add("vs-c")

    for tag in sorted(tags & GODAN.keys()):
        # v5r-i is the irregular ある class.  v5k-s has the exceptional 行く past/te form.
        if _godan_forms(reading, word, tag, out):
            covered.add(tag)
        else:
            unsupported.add(tag)

    if tags & {"v1", "v1-s"} and "v1-s" not in suru_tags:
        if _ichidan_forms(reading, word, out):
            covered.update(tags & {"v1", "v1-s"})
        else:
            unsupported.update(tags & {"v1", "v1-s"})

    if tags & {"adj-i", "adj-ix"}:
        if _adjective_forms(reading, word, tags, out):
            covered.update(tags & {"adj-i", "adj-ix"})
        else:
            unsupported.update(tags & {"adj-i", "adj-ix"})

    if "adj-na" in tags:
        _na_adjective_forms(reading, word, out)
        covered.add("adj-na")

    known_nonproductive = {"adj-t", "adj-no", "adj-f", "adj-pn", "adj-ku", "adj-nari", "v2a-s", "vr"}
    unsupported.update(tags & known_nonproductive)
    return out, covered, unsupported


def build_inflections(
    readings_tsv: bytes,
    source_json: bytes,
    *,
    blocked_words: set[str] | None = None,
    reading_ranks: dict[str, int] | None = None,
    verify_source: bool = True,
    origins_output: list[tuple[str, str, str, str, int]] | None = None,
) -> tuple[bytes, dict[str, object]]:
    if verify_source and (len(source_json) != SOURCE_BYTES or hashlib.sha256(source_json).hexdigest() != SOURCE_SHA256):
        raise ValueError("Pinned Japanese source failed integrity verification")
    blocked_words = load_blocked_word_keys() if blocked_words is None else blocked_words
    input_rows: list[tuple[str, str]] = []
    for line in readings_tsv.decode("utf-8").splitlines():
        if not line:
            continue
        fields = line.split("\t")
        if len(fields) != 2 or not fields[0] or not fields[1]:
            raise ValueError("Malformed Japanese reading TSV")
        input_rows.append((fields[0], fields[1]))
    if not input_rows:
        raise ValueError("Japanese reading TSV is empty")

    primary_by_word: dict[str, tuple[str, str]] = {}
    primary_key_by_word: dict[str, tuple[int, ...]] = {}
    first_index_by_word: dict[str, int] = {}
    primary_index_by_word: dict[str, int] = {}
    pos_by_pair, common_reading_pairs, common_pairs = _source_pairs_with_pos(source_json)
    for index, (reading, word) in enumerate(input_rows):
        first_index_by_word.setdefault(word, index)
        rank = reading_ranks.get(reading) if reading_ranks is not None else None
        pair = (reading, word)
        rank_key = rank if rank is not None else 10**9
        key = (
            0 if pair in common_pairs else 1 if pair in common_reading_pairs else 2,
            rank_key,
            index,
        )
        if word not in primary_key_by_word or key < primary_key_by_word[word]:
            primary_key_by_word[word] = key
            primary_by_word[word] = (reading, word)
            primary_index_by_word[word] = index
    rows = list(primary_by_word.values())
    seen = set(input_rows)
    generated: list[tuple[str, str]] = []
    classes: Counter[str] = Counter()
    unsupported_classes: Counter[str] = Counter()
    missing_pos = 0
    eligible_pairs = 0
    for reading, word in rows:
        tags = pos_by_pair.get((reading, word), set())
        if not tags:
            missing_pos += 1
            continue
        pair_forms, covered, unsupported = _generate_for_pair(reading, word, tags)
        if covered:
            eligible_pairs += 1
            classes.update(covered)
        unsupported_classes.update(unsupported)
        for ordinal, (form_reading, form_word) in enumerate(pair_forms):
            form_reading = unicodedata.normalize("NFC", form_reading)
            form_word = unicodedata.normalize("NFC", form_word)
            pair = (form_reading, form_word)
            if not valid_japanese_reading(form_reading) or not valid_japanese_word(form_word):
                continue
            if is_blocklisted_word(form_word, blocked_words) or is_blocklisted_word(form_reading, blocked_words):
                continue
            if origins_output is not None:
                origins_output.append((reading, word, form_reading, form_word, ordinal))
            if pair in seen:
                continue
            seen.add(pair)
            generated.append(pair)

    tsv = ("\n".join(f"{reading}\t{word}" for reading, word in generated) + "\n").encode("utf-8") if generated else b""
    stats: dict[str, object] = {
        "source_format": "legacy-json" if source_json.lstrip().startswith(b"{") else "JMdict_e-xml",
        "source_bytes": len(source_json),
        "source_sha256": hashlib.sha256(source_json).hexdigest(),
        "base_reading_pairs": len(input_rows),
        "primary_reading_pairs": len(rows),
        "secondary_reading_pairs_skipped_for_inflection_generation": len(input_rows) - len(rows),
        "primary_readings_reordered_from_source_order": sum(
            primary_index_by_word[word] != first_index_by_word[word] for word in primary_by_word
        ),
        "primary_readings_selected_from_common_pairs": sum((reading, word) in common_pairs for reading, word in rows),
        "primary_readings_selected_from_common_readings": sum((reading, word) in common_reading_pairs for reading, word in rows),
        "primary_reading_policy": (
            "prefer JMdict pairs marked common for both spelling and reading; otherwise prefer common readings; "
            "within each group choose the lowest pinned Wordfreq bucket then original pack order"
            if reading_ranks is not None else "prefer JMdict common spelling+reading pairs, then common readings, then pack order"
        ),
        "eligible_base_pairs": eligible_pairs,
        "generated_reading_word_pairs": len(generated),
        "generated_unique_surface_words": len({word for _, word in generated}),
        "missing_pos_pairs": missing_pos,
        "covered_pos_pairs": dict(sorted(classes.items())),
        "unsupported_or_unhandled_pos_pairs": dict(sorted(unsupported_classes.items())),
        "origin_records": len(origins_output) if origins_output is not None else 0,
        "sha256": hashlib.sha256(tsv).hexdigest(),
        "bytes": len(tsv),
    }
    return tsv, stats


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--readings", type=Path, default=DEFAULT_READINGS)
    parser.add_argument("--source-xml", "--source-json", dest="source", type=Path, help="Use local pinned JMdict_e XML (.gz) or a legacy derived JSON")
    parser.add_argument("--wordfreq", type=Path, help="Pinned Wordfreq large_ja.msgpack.gz used to choose the most frequent base reading")
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT)
    parser.add_argument("--summary", type=Path, help="Optional JSON summary destination")
    parser.add_argument("--origins-output", type=Path, help="Optional TSV mapping each generated form to its base pair and generation order")
    args = parser.parse_args()
    source_json = args.source.read_bytes() if args.source else _download_source()
    reading_ranks = None
    if args.wordfreq:
        wordfreq_data = args.wordfreq.read_bytes()
        if len(wordfreq_data) != WORDFREQ_BYTES or hashlib.sha256(wordfreq_data).hexdigest() != WORDFREQ_SHA256:
            raise ValueError("Pinned Wordfreq source failed integrity verification")
        reading_ranks = wordfreq_ranks(wordfreq_data)
    origin_rows: list[tuple[str, str, str, str, int]] | None = [] if args.origins_output else None
    tsv, stats = build_inflections(
        args.readings.read_bytes(), source_json, reading_ranks=reading_ranks, origins_output=origin_rows
    )
    args.output.parent.mkdir(parents=True, exist_ok=True)
    artifact = gzip.compress(tsv, compresslevel=9, mtime=0) if args.output.suffix == ".gz" else tsv
    args.output.write_bytes(artifact)
    stats["output"] = str(args.output)
    stats["artifact_bytes"] = len(artifact)
    stats["artifact_sha256"] = hashlib.sha256(artifact).hexdigest()
    if args.origins_output is not None and origin_rows is not None:
        origin_tsv = ("\n".join("\t".join((*row[:4], str(row[4]))) for row in origin_rows) + "\n").encode("utf-8")
        origin_artifact = gzip.compress(origin_tsv, compresslevel=9, mtime=0) if args.origins_output.suffix == ".gz" else origin_tsv
        args.origins_output.parent.mkdir(parents=True, exist_ok=True)
        args.origins_output.write_bytes(origin_artifact)
        stats["origins_output"] = str(args.origins_output)
        stats["origins_artifact_bytes"] = len(origin_artifact)
        stats["origins_artifact_sha256"] = hashlib.sha256(origin_artifact).hexdigest()
    summary = json.dumps(stats, ensure_ascii=False, sort_keys=True, indent=2) + "\n"
    if args.summary:
        args.summary.write_text(summary, encoding="utf-8")
    print(summary, end="")


if __name__ == "__main__":
    main()
