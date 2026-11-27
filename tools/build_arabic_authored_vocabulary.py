#!/usr/bin/env python3
"""Build the next Arabic suggestion batch from original Modern Standard Arabic articles.

Article text is read from a local working directory and processed in memory.
Only the selected single-word forms, aggregate counts, and source-file metadata
are written to the repository outputs.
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
DEFAULT_ARTICLE_DIR = ROOT / ".tmp_authored_arabic_articles_batch_02"
DEFAULT_ASSET = ROOT / "app/src/main/assets/suggestion_words_ar.txt"
DEFAULT_BATCH_GZIP = ROOT / "tools/data/arabic_authored_vocabulary_expansion_batch_02.txt.gz"
DEFAULT_MANIFEST = ROOT / "tools/data/arabic_authored_vocabulary_sources_batch_02_2026-11.json"
DEFAULT_REVIEW_TEXT = ROOT.parent / "YamanKeyboard-Arabic-vocabulary-batch-02-10000.txt"
EXPECTED_START_ENTRIES = 41_146
ARABIC_RE = re.compile(r"[\u0621-\u063a\u0641-\u064a\u066e-\u06d3\u06fa-\u06fc\u0750-\u077f\u08a0-\u08ff]+")
HEADING_RE = re.compile(r"(?m)^#{1,6}\s+(.+?)\s*$")
PRIORITY_FORMS = ("الأيام",)
ARTICLE_FIXED_WORDS = frozenset({
    "الله", "الآن", "الذي", "التي", "الذين", "اللذان", "اللذين",
    "اللتان", "اللتين", "اللاتي", "اللائي", "اللواتي", "الألى",
})
SHORT_ARTICLE_BASES = frozenset({"أب", "أم", "أخ", "أخت", "يد", "دم", "حق", "كل"})
WAW_LEXICAL_WORDS = frozenset({
    "واحد", "واحدة", "واحدا", "واحدان", "واحدين", "واحدتان", "واحدتين",
    "وحدة", "وحدات", "وزارة", "وزارات", "وزير", "وزيرة", "وزراء",
    "وطن", "وطني", "وطنية", "وطنية", "وطنهم", "وجه", "وجوه", "واجهة",
    "وقت", "أوقات", "وقتي", "وصف", "وصفية", "وعدة", "وعد", "وعود",
    "وضع", "وضعية", "أوضاع", "ورقة", "ورق", "أوراق", "وردة", "ورد",
    "وسيلة", "وسائل", "وسيط", "وساطة", "وقود", "وزن", "أوزان", "وادي",
    "وديان", "وظيفة", "وظائف", "وجبة", "وجبات", "وثيقة", "وثائق",
    "وجود", "واقع", "واقعي", "واقعية", "واجب", "واجبات", "واسع", "واسعة",
    "واضح", "واضحة", "وارد", "واردة", "وفاة", "وفيات", "وفد", "وفود",
    "وفاق", "وفرة", "وابل", "واحة", "واحات", "والد", "والدة", "والدان",
    "والدات", "ولادة", "ولد", "وليد", "ولاية", "ولايات", "ولاء", "وهم",
    "وهْن", "وراثة", "وريث", "ورثة", "ورشة", "ورش", "ورم", "أورام",
    "وريد", "وردة", "وسام", "أوسمة", "وسواس", "وسوسة", "وسخ", "وصية",
    "وصايا", "وصول", "واصل", "وصف", "وقف", "واقف", "وقائع", "وكلاء",
    "وكيل", "وكالة", "وكالات", "وكب", "وهج", "وهن", "وهم", "وراء",
})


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


def build_family(surface: str, available_identities: set[str], normalize_suggestion, is_arabic_word) -> tuple[str, dict[str, str]]:
    """Return the likely unprefixed base and its attested/appropriate variants."""
    current = surface
    has_waw = False
    waw_lexical_ids = {normalize_suggestion(word) for word in WAW_LEXICAL_WORDS}
    current_id = normalize_suggestion(current)
    if current.startswith("و") and current_id not in waw_lexical_ids:
        remainder = current[1:]
        remainder_id = normalize_suggestion(remainder)
        if is_arabic_word(remainder) and (
            remainder_id in available_identities or remainder.startswith("ال")
        ):
            has_waw = True
            current = remainder

    has_al = False
    if current.startswith("ال") and current not in ARTICLE_FIXED_WORDS:
        remainder = current[2:]
        if is_arabic_word(remainder) and (len(remainder) >= 3 or remainder in SHORT_ARTICLE_BASES):
            has_al = True
            current = remainder

    base = current
    if not is_arabic_word(base):
        return surface, {normalize_suggestion(surface): surface}

    base_id = normalize_suggestion(base)
    al_surface = "ال" + base
    waw_surface = "و" + base
    waw_al_surface = "و" + al_surface
    al_id = normalize_suggestion(al_surface)
    waw_id = normalize_suggestion(waw_surface)
    waw_al_id = normalize_suggestion(waw_al_surface)
    has_al = has_al or al_id in available_identities or waw_al_id in available_identities
    has_waw = has_waw or waw_id in available_identities or waw_al_id in available_identities

    variants = {base_id: base}
    if has_al:
        variants[al_id] = al_surface
        # Definite forms identify a noun/adjective family; retain the common
        # conjunction spelling as a separate flat-list entry, not runtime logic.
        has_waw = True
    if has_waw:
        variants[waw_id] = waw_surface
        if has_al:
            variants[waw_al_id] = waw_al_surface
    return base, variants


def write_gzip_lines(path: Path, words: list[str]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("wb") as raw:
        with gzip.GzipFile(filename="", mode="wb", fileobj=raw, compresslevel=9, mtime=0) as compressed:
            compressed.write(("\n".join(words) + "\n").encode("utf-8"))


def build(article_dir: Path, asset_path: Path, batch_gzip: Path, manifest_path: Path,
          review_path: Path, limit_new: int) -> dict:
    clean_surface, is_arabic_word, normalize_suggestion, blocklist_utils = load_helpers()
    current_asset = read_lines(asset_path)
    if len(current_asset) != EXPECTED_START_ENTRIES:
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

    available = existing | set(forms)
    families: dict[str, dict[str, str]] = {}
    family_frequency: Counter[str] = Counter()
    family_documents: dict[str, set[str]] = defaultdict(set)
    family_topics: dict[str, set[str]] = defaultdict(set)
    member_to_family: dict[str, str] = {}

    for identity, surface_counts in forms.items():
        surface = min(surface_counts, key=lambda item: (-surface_counts[item], item))
        base, variants = build_family(surface, available, normalize_suggestion, is_arabic_word)
        family_id = normalize_suggestion(base)
        family = families.setdefault(family_id, {})
        for variant_id, variant_surface in variants.items():
            family.setdefault(variant_id, variant_surface)
            member_to_family[variant_id] = family_id
        family_frequency[family_id] += frequencies[identity]
        family_documents[family_id].update(documents[identity])
        family_topics[family_id].update(topics[identity])

    # Prefer the actually attested display spelling whenever a family member
    # occurred in the authored articles; generated clitics/articles are used
    # only to complete a clearly attested noun/adjective family.
    for family_id, members in families.items():
        for member_id in list(members):
            if member_id in forms:
                counts = forms[member_id]
                members[member_id] = min(counts, key=lambda item: (-counts[item], item))

    ranked_families: list[tuple[str, dict[str, str]]] = []
    for family_id, members in families.items():
        docs = len(family_documents[family_id])
        topic_count = len(family_topics[family_id])
        if not ((docs >= 2 and topic_count >= 2) or (docs >= 2 and topic_count >= 1 and family_frequency[family_id] >= 4)):
            continue
        if not any(member_id not in existing for member_id in members):
            continue
        ranking_surface = min(members.values())
        ranked_families.append((family_id, members))
    ranked_families.sort(key=lambda row: (
        0 if normalize_suggestion(PRIORITY_FORMS[0]) in row[1] else 1,
        -len(family_topics[row[0]]),
        -len(family_documents[row[0]]),
        -family_frequency[row[0]],
        min(row[1].values()),
    ))

    selected: list[str] = []
    selected_ids = set(existing)
    selected_families = 0
    split_family_members = 0
    for family_id, members in ranked_families:
        group: list[tuple[str, str]] = []
        for member_id, surface in members.items():
            if member_id in selected_ids or not is_arabic_word(surface):
                continue
            if blocklist_utils.is_excluded_word(surface, blocked_words, blocked_fragments):
                continue
            group.append((member_id, surface))
        if not group:
            continue
        remaining = limit_new - len(selected)
        if remaining <= 0:
            break
        if len(group) > remaining:
            # Keep the exact batch size. This can trim only the final family;
            # all prior variants remain grouped and adjacent in the output.
            group = group[:remaining]
            split_family_members += len(group)
        if not group:
            continue
        selected_families += 1
        for member_id, surface in group:
            selected_ids.add(member_id)
            selected.append(surface)
        if len(selected) == limit_new:
            break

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
        "selected_variant_families": selected_families,
        "final_family_truncation_forms": split_family_members,
        "forms_with_initial_al": sum(word.startswith("ال") for word in selected),
        "forms_with_conjunction_waw": sum(word.startswith("و") for word in selected),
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
        f"al-forms: {manifest['forms_with_initial_al']}; waw forms: {manifest['forms_with_conjunction_waw']}"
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
