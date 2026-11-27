#!/usr/bin/env python3
"""Build the next Arabic suggestion batch from original Modern Standard Arabic articles.

Article text is read from a local working directory and processed in memory.
Every selected form must occur literally at least once in a source article; no
clitic or definite-article variants are generated mechanically.
Only selected single-word forms, aggregate counts, and source metadata are output.
"""
from __future__ import annotations

import argparse
from collections import Counter, defaultdict
from datetime import datetime, timezone
import gzip
import hashlib
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_ARTICLE_DIR = ROOT / ".tmp_authored_arabic_articles_batch_03"
DEFAULT_ASSET = ROOT / "app/src/main/assets/suggestion_words_ar.txt"
DEFAULT_BATCH_GZIP = ROOT / "tools/data/arabic_authored_vocabulary_expansion_batch_03.txt.gz"
DEFAULT_MANIFEST = ROOT / "tools/data/arabic_authored_vocabulary_sources_batch_03_2026-11.json"
DEFAULT_REVIEW_TEXT = ROOT.parent / "YamanKeyboard-Arabic-vocabulary-batch-03-10000.txt"
EXPECTED_START_ENTRIES: int | None = None
ARABIC_RE = re.compile(r"[\u0621-\u063a\u0641-\u064a\u066e-\u06d3\u06fa-\u06fc\u0750-\u077f\u08a0-\u08ff]+")
HEADING_RE = re.compile(r"(?m)^#{1,6}\s+(.+?)\s*$")


def load_helpers():
    sys.path.insert(0, str(ROOT / "tools"))
    from build_arabic_article_vocabulary import clean_surface, is_arabic_word, normalize_suggestion
    import blocklist_utils
    return clean_surface, is_arabic_word, normalize_suggestion, blocklist_utils


def read_lines(path: Path) -> list[str]:
    return [line.strip() for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]


def article_sections(path: Path, text: str) -> list[tuple[str, str]]:
    """Return article-level documents, using Markdown headings where present."""
    matches = list(HEADING_RE.finditer(text))
    if not matches:
        return [(path.stem, text)]
    sections: list[tuple[str, str]] = []
    for index, match in enumerate(matches):
        end = matches[index + 1].start() if index + 1 < len(matches) else len(text)
        body = text[match.end():end]
        if body.strip():
            sections.append((f"{path.stem}:{index + 1}", match.group(1) + "\n" + body))
    return sections or [(path.stem, text)]


def tokens_in(text: str, clean_surface, is_arabic_word, normalize_suggestion) -> list[tuple[str, str]]:
    pairs: list[tuple[str, str]] = []
    for raw in ARABIC_RE.findall(text):
        surface = clean_surface(raw)
        if is_arabic_word(surface):
            identity = normalize_suggestion(surface)
            if identity:
                pairs.append((identity, surface))
    return pairs


def choose_attested_surface_forms(forms, existing_identities, normalize_suggestion,
                                  is_arabic_word, blocklist_utils,
                                  blocked_words, blocked_fragments) -> dict[str, str]:
    """Choose one attested spelling per identity; never synthesize a clitic or article."""
    chosen: dict[str, str] = {}
    for identity, surface_counts in forms.items():
        if identity in existing_identities or not surface_counts:
            continue
        surface = min(surface_counts, key=lambda item: (-surface_counts[item], item))
        if normalize_suggestion(surface) != identity or not is_arabic_word(surface):
            continue
        if blocklist_utils.is_excluded_word(surface, blocked_words, blocked_fragments):
            continue
        chosen[identity] = surface
    return chosen


def write_gzip_lines(path: Path, words: list[str]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("wb") as raw:
        with gzip.GzipFile(filename="", mode="wb", fileobj=raw, compresslevel=9, mtime=0) as compressed:
            compressed.write(("\n".join(words) + "\n").encode("utf-8"))


def rank_attested_forms(attested_forms, documents, topics, frequencies):
    """Rank all validated, source-attested forms; one literal occurrence suffices."""
    ranked: list[tuple[int, int, int, str, str]] = []
    for identity, surface in attested_forms.items():
        document_count = len(documents[identity])
        topic_count = len(topics[identity])
        frequency = frequencies[identity]
        ranked.append((topic_count, document_count, frequency, surface, identity))
    ranked.sort(key=lambda row: (-row[0], -row[1], -row[2], row[3]))
    return ranked


def build(article_dir: Path, asset_path: Path, batch_gzip: Path, manifest_path: Path,
          review_path: Path, limit_new: int) -> dict:
    clean_surface, is_arabic_word, normalize_suggestion, blocklist_utils = load_helpers()
    current_asset = read_lines(asset_path)
    if EXPECTED_START_ENTRIES is not None and len(current_asset) != EXPECTED_START_ENTRIES:
        raise ValueError(f"Expected the preserved {EXPECTED_START_ENTRIES}-form base; found {len(current_asset)}.")
    if len(current_asset) != len(set(current_asset)):
        raise ValueError("The current asset has exact duplicates; refusing to rewrite it.")
    existing_identities = [normalize_suggestion(word) for word in current_asset]
    if len(existing_identities) != len(set(existing_identities)):
        raise ValueError("The current asset has normalized duplicates; refusing to rewrite it.")
    existing = set(existing_identities)
    blocked_words = blocklist_utils.load_blocked_word_keys()
    blocked_fragments = blocklist_utils.load_blocked_fragment_keys()

    files = sorted(path for path in article_dir.glob("*.md") if path.is_file())
    if not files:
        raise ValueError(f"No original Arabic article files found in {article_dir}.")

    forms: dict[str, Counter[str]] = defaultdict(Counter)
    frequencies: Counter[str] = Counter()
    documents: dict[str, set[str]] = defaultdict(set)
    topics: dict[str, set[str]] = defaultdict(set)
    article_count = 0
    article_word_count = 0
    corpus_hash = hashlib.sha256()
    file_records: list[dict[str, object]] = []

    for path in files:
        text = path.read_text(encoding="utf-8")
        corpus_hash.update(path.name.encode("utf-8"))
        corpus_hash.update(b"\0")
        corpus_hash.update(text.encode("utf-8"))
        topic = path.stem
        sections = article_sections(path, text)
        file_word_count = 0
        for doc_id, body in sections:
            article_count += 1
            seen_in_doc: set[str] = set()
            for identity, surface in tokens_in(body, clean_surface, is_arabic_word, normalize_suggestion):
                # Apply private complete-word and embedded-fragment filters before
                # the surface enters any candidate collection or diagnostic output.
                if blocklist_utils.is_excluded_word(surface, blocked_words, blocked_fragments):
                    continue
                frequencies[identity] += 1
                forms[identity][surface] += 1
                seen_in_doc.add(identity)
                file_word_count += 1
            for identity in seen_in_doc:
                documents[identity].add(doc_id)
                topics[identity].add(topic)
        article_word_count += file_word_count
        file_records.append({"source_file": path.name, "topic_id": topic,
                             "article_sections": len(sections), "arabic_word_tokens": file_word_count})

    attested_forms = choose_attested_surface_forms(
        forms, existing, normalize_suggestion, is_arabic_word, blocklist_utils,
        blocked_words, blocked_fragments,
    )
    ranked_forms = rank_attested_forms(attested_forms, documents, topics, frequencies)

    selected: list[str] = []
    selected_ids = set(existing)
    for _topic_count, _document_count, _frequency, surface, identity in ranked_forms:
        if len(selected) >= limit_new:
            break
        if identity in selected_ids:
            continue
        selected_ids.add(identity)
        selected.append(surface)

    if len(selected) != limit_new:
        raise ValueError(f"Only {len(selected)} new Arabic forms passed validation; required exactly {limit_new}.")

    final_words = current_asset + selected
    final_ids = [normalize_suggestion(word) for word in final_words]
    if len(final_ids) != len(set(final_ids)):
        raise ValueError("A normalized collision survived candidate selection; no files were written.")
    if any(blocklist_utils.is_excluded_word(word, blocked_words, blocked_fragments) for word in selected):
        raise ValueError("A new form failed the final exclusion check; no files were written.")

    write_gzip_lines(batch_gzip, selected)
    review_path.parent.mkdir(parents=True, exist_ok=True)
    review_path.write_text("\n".join(selected) + "\n", encoding="utf-8")
    asset_path.write_text("\n".join(final_words) + "\n", encoding="utf-8")
    try:
        batch_gzip_display = str(batch_gzip.resolve().relative_to(ROOT))
    except ValueError:
        batch_gzip_display = str(batch_gzip.resolve())
    manifest = {
        "collection_time_utc": datetime.now(timezone.utc).isoformat(timespec="seconds"),
        "source_type": "originally authored Modern Standard Arabic articles; no external article text used",
        "source_directory": str(article_dir),
        "source_files": file_records,
        "source_file_count": len(files),
        "article_section_count": article_count,
        "filtered_arabic_word_tokens": article_word_count,
        "source_corpus_sha256": corpus_hash.hexdigest(),
        "before_core_entries": len(current_asset),
        "new_entries": len(selected),
        "after_core_entries": len(final_words),
        "normalized_unique_new_entries": len({normalize_suggestion(word) for word in selected}),
        "source_attested_surface_forms_only": True,
        "minimum_literal_source_occurrences": 1,
        "minimum_distinct_source_sections": 1,
        "generated_prefix_or_article_variants": 0,
        "source_attested_forms_with_initial_al": sum(word.startswith("ال") for word in selected),
        "source_attested_forms_with_initial_waw": sum(word.startswith("و") for word in selected),
        "whole_word_and_fragment_filter_applied": True,
        "article_text_in_manifest": False,
        "batch_gzip_path": batch_gzip_display,
        "plain_text_review_path": str(review_path),
        "runtime_asset_bytes": asset_path.stat().st_size,
    }
    manifest_path.parent.mkdir(parents=True, exist_ok=True)
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(
        f"Authored articles: {article_count}; Arabic tokens checked: {article_word_count}; "
        f"new forms: {len(selected)}; core asset: {len(current_asset)} -> {len(final_words)}; "
        f"source-attested forms only; generated variants: {manifest['generated_prefix_or_article_variants']}"
    )
    return manifest


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--article-dir", type=Path, default=DEFAULT_ARTICLE_DIR)
    parser.add_argument("--asset-output", type=Path, default=DEFAULT_ASSET)
    parser.add_argument("--batch-gzip-output", type=Path, default=DEFAULT_BATCH_GZIP)
    parser.add_argument("--manifest-output", type=Path, default=DEFAULT_MANIFEST)
    parser.add_argument("--review-output", type=Path, default=DEFAULT_REVIEW_TEXT)
    parser.add_argument("--limit-new", type=int, default=10_000)
    args = parser.parse_args()
    build(args.article_dir, args.asset_output, args.batch_gzip_output, args.manifest_output,
          args.review_output, args.limit_new)


if __name__ == "__main__":
    main()
