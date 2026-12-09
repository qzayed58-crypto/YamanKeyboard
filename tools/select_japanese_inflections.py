#!/usr/bin/env python3
"""Select useful, non-base Japanese inflections using observed frequency and base-word order."""
from __future__ import annotations

import argparse
import gzip
import hashlib
import json
from collections import defaultdict
from pathlib import Path

try:
    from .blocklist_utils import is_blocklisted_word, load_blocked_word_keys
    from .build_japanese_language_pack import contains_kanji, valid_japanese_reading, valid_japanese_word, wordfreq_ranks
except ImportError:  # pragma: no cover - direct script execution
    from blocklist_utils import is_blocklisted_word, load_blocked_word_keys
    from build_japanese_language_pack import contains_kanji, valid_japanese_reading, valid_japanese_word, wordfreq_ranks


def _decompress_if_gzip(path: Path) -> bytes:
    data = path.read_bytes()
    return gzip.decompress(data) if path.suffix == ".gz" else data


def _common_form_priority(word: str, ordinal: int) -> int:
    """Prefer everyday polite, negative, and progressive forms before rarer variants."""
    if ordinal in {5, 6} and word.endswith("ます"):
        return 0
    if ordinal in {0, 2} and word.endswith("ない"):
        return 1
    if 13 <= ordinal <= 18 and word.endswith("ています"):
        return 2
    if ordinal in {6, 7} and word.endswith("ました"):
        return 3
    if ordinal in {3, 4} and word.endswith(("た", "て")):
        return 4
    if ordinal in {1, 2} and word.endswith(("なかった", "ないで")):
        return 5
    return 10 + ordinal


PREFERRED_MULTI_FORM_BASE_COUNT = 1_500
PREFERRED_EXTRA_FORMS_PER_BASE = 3


def select_inflections(
    origins_tsv: bytes,
    base_words: list[str],
    ranks: dict[str, int],
    *,
    target_forms: int = 20_000,
    blocked_words: set[str] | None = None,
    kanji_only: bool = True,
) -> tuple[bytes, dict[str, object]]:
    if target_forms < 1:
        raise ValueError("target_forms must be positive")
    blocked_words = load_blocked_word_keys() if blocked_words is None else blocked_words
    base_set = set(base_words)
    base_order = {word: index for index, word in enumerate(base_words)}
    if len(base_set) != len(base_words) or not base_words:
        raise ValueError("base_words must be non-empty and unique")

    forms_by_base: dict[str, dict[str, int]] = defaultdict(dict)
    pairs_by_form: dict[str, set[tuple[str, str]]] = defaultdict(set)
    excluded_base_forms: set[str] = set()
    candidate_rows = 0
    excluded_invalid = 0
    excluded_non_kanji_forms: set[str] = set()
    for line in origins_tsv.decode("utf-8").splitlines():
        fields = line.split("\t")
        if len(fields) != 5:
            raise ValueError("Malformed inflection-origin row")
        base_reading, base_word, reading, word, raw_ordinal = fields
        try:
            ordinal = int(raw_ordinal)
        except ValueError as error:
            raise ValueError("Invalid inflection-origin ordinal") from error
        if base_word not in base_set:
            raise ValueError("Inflection origin is not in the selected base vocabulary")
        if word in base_set:
            excluded_base_forms.add(word)
            continue
        if kanji_only and not contains_kanji(word):
            excluded_non_kanji_forms.add(word)
            continue
        if (not valid_japanese_reading(reading) or not valid_japanese_word(word) or
                is_blocklisted_word(reading, blocked_words) or is_blocklisted_word(word, blocked_words)):
            excluded_invalid += 1
            continue
        candidate_rows += 1
        prior = forms_by_base[base_word].get(word)
        if prior is None or ordinal < prior:
            forms_by_base[base_word][word] = ordinal
        pairs_by_form[word].add((reading, word))

    candidate_forms = set(pairs_by_form)
    direct_forms = sorted(
        (word for word in candidate_forms if word in ranks),
        key=lambda word: (ranks[word], word),
    )
    selected_order = list(direct_forms)
    selected = set(selected_order)

    groups = sorted(forms_by_base, key=lambda word: (base_order[word], word))
    cursors = {word: 0 for word in groups}
    ordered_forms = {
        base: sorted(
            forms_by_base[base],
            key=lambda word: (
                0 if word in ranks else 1,
                ranks.get(word, 10**9),
                _common_form_priority(word, forms_by_base[base][word]),
                forms_by_base[base][word],
                word,
            ),
        )
        for base in groups
    }
    for base in groups[:PREFERRED_MULTI_FORM_BASE_COUNT]:
        added_for_base = 0
        for word in ordered_forms[base]:
            if word in selected:
                continue
            selected.add(word)
            selected_order.append(word)
            added_for_base += 1
            if len(selected) >= target_forms:
                break
            if added_for_base >= PREFERRED_EXTRA_FORMS_PER_BASE:
                break
        if len(selected) >= target_forms:
            break

    while len(selected) < target_forms:
        progressed = False
        for base in groups:
            options = ordered_forms[base]
            cursor = cursors[base]
            while cursor < len(options) and options[cursor] in selected:
                cursor += 1
            cursors[base] = cursor
            if cursor >= len(options):
                continue
            word = options[cursor]
            cursors[base] = cursor + 1
            if word not in selected:
                selected.add(word)
                selected_order.append(word)
                progressed = True
                if len(selected) >= target_forms:
                    break
        if not progressed:
            break

    if len(selected) < target_forms:
        raise ValueError(f"Only {len(selected)} useful inflection forms are available; target is {target_forms}")

    output_pairs: list[tuple[str, str]] = []
    seen_pairs: set[tuple[str, str]] = set()
    for word in selected_order:
        for pair in sorted(pairs_by_form[word]):
            if pair not in seen_pairs:
                seen_pairs.add(pair)
                output_pairs.append(pair)
    tsv = ("\n".join(f"{reading}\t{word}" for reading, word in output_pairs) + "\n").encode("utf-8")
    stats: dict[str, object] = {
        "candidate_origin_rows": candidate_rows,
        "candidate_unique_surface_forms": len(candidate_forms),
        "excluded_forms_already_in_base": len(excluded_base_forms),
        "excluded_candidate_surfaces_without_kanji": len(excluded_non_kanji_forms),
        "excluded_invalid_or_blocked_origin_rows": excluded_invalid,
        "wordfreq_observed_candidate_surface_forms": len(direct_forms),
        "selected_inflection_surface_forms": len(selected_order),
        "selected_wordfreq_observed_surface_forms": sum(word in ranks for word in selected_order),
        "selected_inflection_reading_word_pairs": len(output_pairs),
        "base_surface_forms": len(base_words),
        "target_minimum_forms": target_forms,
        "surface_script_policy": "contains-at-least-one-kanji" if kanji_only else "all-valid-Japanese-surfaces",
        "selection_policy": (
            "Only non-base forms containing kanji are eligible; include eligible forms observed in pinned Wordfreq, "
            "then prioritize up to three common additional forms for each of the 1,500 highest-ranked inflection bases "
            "before round-robin expansion across remaining bases; form order favors polite, negative, and progressive "
            "variants, and all source-attested reading pairs are retained."
        ),
        "preferred_multi_form_base_count": min(PREFERRED_MULTI_FORM_BASE_COUNT, len(groups)),
        "preferred_extra_forms_per_base": PREFERRED_EXTRA_FORMS_PER_BASE,
        "sha256": hashlib.sha256(tsv).hexdigest(),
        "bytes": len(tsv),
    }
    return tsv, stats


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--origins", type=Path, required=True, help="Five-column output from build_japanese_inflections.py --origins-output")
    parser.add_argument("--base-words", type=Path, required=True, help="Selected base-word list in ranking order")
    parser.add_argument("--wordfreq", type=Path, required=True, help="Pinned Wordfreq large_ja.msgpack.gz")
    parser.add_argument("--output", type=Path, required=True, help="Selected reading-to-form TSV; .gz enables deterministic gzip")
    parser.add_argument("--summary", type=Path, help="Optional JSON summary destination")
    parser.add_argument("--target-forms", type=int, default=20_000, help="Minimum number of unique inflected surface forms")
    parser.add_argument("--allow-kana-only", action="store_true", help="Allow generated surfaces without kanji (not used for the bundled app pack)")
    args = parser.parse_args()
    selected, stats = select_inflections(
        _decompress_if_gzip(args.origins),
        args.base_words.read_text(encoding="utf-8").splitlines(),
        wordfreq_ranks(args.wordfreq.read_bytes()),
        target_forms=args.target_forms,
        kanji_only=not args.allow_kana_only,
    )
    artifact = gzip.compress(selected, compresslevel=9, mtime=0) if args.output.suffix == ".gz" else selected
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_bytes(artifact)
    stats["output"] = str(args.output)
    stats["artifact_bytes"] = len(artifact)
    stats["artifact_sha256"] = hashlib.sha256(artifact).hexdigest()
    summary = json.dumps(stats, ensure_ascii=False, sort_keys=True, indent=2) + "\n"
    if args.summary:
        args.summary.parent.mkdir(parents=True, exist_ok=True)
        args.summary.write_text(summary, encoding="utf-8")
    print(summary, end="")


if __name__ == "__main__":
    main()
