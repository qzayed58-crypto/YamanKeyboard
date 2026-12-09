#!/usr/bin/env python3
"""Build a deterministic, offline Japanese reading-to-word suggestion pack."""
from __future__ import annotations

import argparse
import csv
import gzip
import hashlib
import io
import json
import re
import unicodedata
import urllib.request
from collections import defaultdict
from dataclasses import dataclass, field
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

try:
    from .blocklist_utils import is_blocklisted_word, load_blocked_word_keys
    from .japanese_jmdict import JmdictPair, katakana_to_hiragana, parse_jmdict_pairs, valid_japanese_reading, valid_japanese_word
except ImportError:  # direct execution as python tools/build_japanese_language_pack.py
    from blocklist_utils import is_blocklisted_word, load_blocked_word_keys
    from japanese_jmdict import JmdictPair, katakana_to_hiragana, parse_jmdict_pairs, valid_japanese_reading, valid_japanese_word

try:
    import msgpack
except ImportError:  # pragma: no cover - dependency is installed in CI
    msgpack = None

ROOT = Path(__file__).resolve().parents[1]
DATA_DIR = ROOT / "tools" / "data"
JM_DICT_URL = "https://www.edrdg.org/pub/Nihongo/JMdict_e.gz"
JM_DICT_SHA256 = "ac05e84acc04950a0ec45a737f7a0bc0312b35f3fb565beaa9279f0b62cf4c3a"
JM_DICT_BYTES = 10_640_002
WORDFREQ_COMMIT = "912caf64b657478d1dff1138efdc078947d54bb1"
WORDFREQ_URL = f"https://raw.githubusercontent.com/rspeer/wordfreq/{WORDFREQ_COMMIT}/wordfreq/data/large_ja.msgpack.gz"
WORDFREQ_SHA256 = "e6ab743b939c1802fc03791f1d58dee2861e822ceecdcdee3f0e05b863ef26d8"
WORDFREQ_BYTES = 1_217_884
SOURCE_URL = JM_DICT_URL
SOURCE_SHA256 = JM_DICT_SHA256
SOURCE_BYTES = JM_DICT_BYTES
NINJAL_SPECS: dict[str, dict[str, object]] = {
    "rokusyutaisyo.csv": {
        "url": "https://mmsrv.ninjal.ac.jp/brfvep/rokusyutaisyo.csv",
        "sha256": "80f190abebfe5fdfc52aec06a6c9c842eb4b1ff25b6687f135547a81902607af",
        "bytes": 494_006, "encoding": "cp932", "source_priority": 0,
    },
    "kyoikukihongoi_2009A.csv": {
        "url": "https://mmsrv.ninjal.ac.jp/brfvep/kyoikukihongoi_2009A.csv",
        "sha256": "ee003f2d98acbb4642e70f032cc04b5501361aabfabc1d603439935b878f3829",
        "bytes": 1_703_649, "encoding": "utf-8-sig", "source_priority": 1,
    },
    "kyoikukihongoi_2009B.csv": {
        "url": "https://mmsrv.ninjal.ac.jp/brfvep/kyoikukihongoi_2009B.csv",
        "sha256": "e6936dd184ce3d0bc0b714a94d40a6863ce9bcb827ffd5288ed12457c58a98bd",
        "bytes": 1_638_985, "encoding": "cp932", "source_priority": 2,
    },
}
WORD_FILE = "japanese_words.txt"
READINGS_FILE = "japanese_readings.tsv"
NOTICE_FILE = ROOT / "tools" / "japanese_language_pack_notice.txt"
ATTRIBUTION_FILE = DATA_DIR / "japanese_source_attribution.md"
JMDICT_LICENSE_INFO_FILE = DATA_DIR / "LICENSE-JMDICT.txt"
CC_BY_SA_LICENSE_FILE = DATA_DIR / "CC-BY-SA-4.0.txt"
CC_BY_LICENSE_FILE = DATA_DIR / "CC-BY-4.0.txt"
WORDFREQ_NOTICE_FILE = DATA_DIR / "NOTICE-WORDFREQ.md"
WORDFREQ_LICENSE_FILE = DATA_DIR / "LICENSE-WORDFREQ-APACHE-2.0.txt"
DEFAULT_TARGET_WORDS = 50_000
MAX_COLLOQUIAL_WORDS = 1_000
MINIMUM_PAIRS = 20_000

# Category flags are intentionally broad and overlapping. JMdict fields/POS and
# its English glosses are only used in the build-time coverage report; glosses
# are never redistributed in the app.
CATEGORY_TARGETS = {
    "verbs_adjectives_adverbs": 8_000,
    "education": 7_000,
    "science": 5_000,
    "travel_transport_places": 4_000,
    "work_technology_modern_life": 4_000,
    "emotions_relationships_society": 3_000,
    "general_written": 3_000,
}
TOPICAL_FALLBACK_CATEGORIES = {
    "science",
    "travel_transport_places",
    "work_technology_modern_life",
}

SCIENCE_FIELDS = {"math", "mathematics", "biology", "biol", "chemistry", "chem", "physics", "geol", "geography", "astron", "agric", "bot", "zool", "med", "anat", "physiol", "pharm", "biochem", "genet", "geom", "met", "electr", "elec", "mech", "engr", "civeng", "stat", "cryst", "archeol", "ornith", "embryo", "ecol", "vet", "pathol", "surg", "dent"}
TRAVEL_FIELDS = {"transport", "traffic", "trv", "aviation", "aviat", "railway", "rail", "shipping", "vehicle", "automotive", "motor", "marine", "naval"}
WORK_FIELDS = {"comp", "computing", "internet", "telecommunications", "telecom", "telec", "business", "bus", "commerce", "economics", "econ", "finc", "stockm", "finance", "office", "industry", "tradem", "print", "electr", "elec", "mech", "engr", "civeng", "mining", "law"}
SOCIAL_FIELDS = {"soc", "social", "psy", "psych", "psychology", "family", "religion", "sports", "politics", "ling", "phil", "gramm"}
SCIENCE_WORDS = ("science", "scientific", "physics", "chemistry", "biology", "geology", "astronomy", "mathematics", "mathematical", "calculus", "experiment", "laboratory", "atom", "molecule", "cell", "chemical", "electricity", "electrical", "temperature", "matter", "gravity", "energy", "force", "pressure", "reaction", "element", "magnet", "planet", "bacteria", "organism", "measurement", "geography", "weather", "climate", "species", "formula", "mineral", "ecology", "genetic", "anatomy", "botany", "zoology", "physiology", "medicine", "microscope", "oxygen", "hydrogen", "carbon", "liquid", "solid", "orbit", "ecosystem")
TRAVEL_WORDS = ("travel", "transport", "transportation", "vehicle", "airport", "airplane", "aircraft", "flight", "train", "railway", "station", "bus", "car", "road", "taxi", "ship", "boat", "ticket", "traffic", "commute", "tourism", "tourist", "hotel", "luggage", "ferry", "subway", "bicycle", "motorcycle", "journey", "trip", "passenger", "route", "destination", "departure", "arrival", "timetable", "parking", "highway", "tunnel", "bridge", "pilot", "terminal")
WORK_WORDS = ("work", "business", "employment", "job", "occupation", "worker", "employee", "employer", "office", "company", "computer", "computing", "software", "hardware", "internet", "technology", "smartphone", "mobile phone", "telephone", "network", "email", "data", "digital", "programming", "industry", "management", "finance", "banking", "accounting", "commerce", "factory", "machine", "trade", "career", "profession", "workplace", "salary", "wages", "investment", "server", "website", "device", "telecommunication")
SOCIAL_WORDS = ("emotion", "feeling", "love", "hate", "friend", "friendship", "family", "society", "relationship", "community", "marriage", "child", "parent", "neighbor", "neighbour", "human", "social", "person", "affection", "anger", "sadness", "happiness", "friendship", "marital", "relative", "citizen", "society", "community")
EDUCATION_WORDS = ("education", "school", "classroom", "teacher", "student", "pupil", "lesson", "study", "homework", "textbook", "exam", "examination", "university", "college", "class", "teaching", "learning", "schoolwork", "lecture")
FUNCTIONAL_POS = {"prt", "aux", "aux-adj", "aux-v", "conj", "pref", "suf", "ctr", "int", "pn", "adv", "adv-to"}


@dataclass
class SurfaceCandidate:
    word: str
    pairs: list[JmdictPair] = field(default_factory=list)
    rank: int = 10**9
    direct_rank: bool = False
    priority_rank: int = 30
    source_order: int = 10**9
    ninjal_rank: int = 10**9
    categories: set[str] = field(default_factory=set)
    colloquial_only: bool = False
    eligible_without_topic_fallback: bool = False
    topic_fallback: bool = False


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def contains_kanji(text: str) -> bool:
    return any(
        unicodedata.name(char, "").startswith(("CJK UNIFIED IDEOGRAPH-", "CJK COMPATIBILITY IDEOGRAPH-"))
        or char == "〇"
        for char in text
    )


def _download_checked(url: str, expected_sha: str, expected_bytes: int) -> bytes:
    request = urllib.request.Request(url, headers={"User-Agent": "YamanKeyboard-language-pack-builder/2.0", "Accept": "*/*"})
    with urllib.request.urlopen(request, timeout=240) as response:
        data = response.read()
    if len(data) != expected_bytes or sha256(data) != expected_sha:
        raise ValueError(f"Pinned Japanese source failed integrity verification: {url}")
    return data


def download_sources() -> tuple[bytes, bytes, dict[str, bytes]]:
    """Download the pinned JMdict_e, Wordfreq and NINJAL input data."""
    jmdict = _download_checked(JM_DICT_URL, JM_DICT_SHA256, JM_DICT_BYTES)
    wordfreq = _download_checked(WORDFREQ_URL, WORDFREQ_SHA256, WORDFREQ_BYTES)
    ninjal = {
        name: _download_checked(str(spec["url"]), str(spec["sha256"]), int(spec["bytes"]))
        for name, spec in NINJAL_SPECS.items()
    }
    return jmdict, wordfreq, ninjal


def wordfreq_ranks(data: bytes) -> dict[str, int]:
    """Decode Wordfreq cBpack; smaller bucket indices indicate more frequent words."""
    if msgpack is None:
        raise RuntimeError("msgpack is required to decode Wordfreq data")
    packed = msgpack.unpackb(gzip.decompress(data), raw=False, strict_map_key=False)
    if not packed or not isinstance(packed[0], dict) or packed[0].get("format") != "cB":
        raise ValueError("Unexpected Wordfreq cBpack header")
    ranks: dict[str, int] = {}
    for bucket, words in enumerate(packed[1:]):
        for word in words:
            if isinstance(word, str):
                ranks.setdefault(unicodedata.normalize("NFC", word), bucket)
    return ranks


def common_forms(raw_forms: object) -> list[dict[str, object]]:
    """Legacy JSON helper retained for compatibility with existing callers/tests."""
    if not isinstance(raw_forms, list):
        return []
    return [form for form in raw_forms if isinstance(form, dict) and form.get("common") is True and isinstance(form.get("text"), str)]


def parse_jmdict_common_pairs(source_json: bytes) -> list[tuple[str, str, int]]:
    """Legacy JSON reader; retained to support the older checked test fixtures."""
    root = json.loads(source_json.decode("utf-8"))
    entries = root.get("words") if isinstance(root, dict) else None
    if not isinstance(entries, list):
        raise ValueError("Japanese source has no words list")
    pairs: dict[tuple[str, str], int] = {}
    order = 0
    for entry in entries:
        if not isinstance(entry, dict):
            continue
        kanji_forms = common_forms(entry.get("kanji"))
        common_kanji = [unicodedata.normalize("NFC", str(form["text"]).strip()) for form in kanji_forms]
        common_kanji = [word for word in common_kanji if valid_japanese_word(word)]
        for kana in common_forms(entry.get("kana")):
            raw_reading = unicodedata.normalize("NFC", str(kana["text"]).strip())
            reading = katakana_to_hiragana(raw_reading)
            if not valid_japanese_reading(reading):
                continue
            applies = kana.get("appliesToKanji")
            applies_to = {unicodedata.normalize("NFC", value) for value in applies if isinstance(value, str)} if isinstance(applies, list) else set()
            matching_kanji = [word for word in common_kanji if not applies_to or "*" in applies_to or word in applies_to]
            surfaces = matching_kanji if matching_kanji else [raw_reading]
            for surface in surfaces:
                surface = unicodedata.normalize("NFC", surface)
                if valid_japanese_word(surface):
                    pairs.setdefault((reading, surface), order)
            order += 1
    if not pairs:
        raise ValueError("No valid common Japanese reading/word pairs were found")
    return [(reading, surface, source_order) for (reading, surface), source_order in pairs.items()]


def _ninjal_membership(sources: dict[str, bytes] | None, *, verify_source: bool) -> tuple[set[str], dict[str, int], set[tuple[str, str]], dict[str, object]]:
    surfaces: set[str] = set()
    pairs: set[tuple[str, str]] = set()
    rank_by_surface: dict[str, int] = {}
    stats: dict[str, object] = {"files": {}, "surface_forms": 0, "reading_surface_pairs": 0}
    for name, data in sorted((sources or {}).items(), key=lambda item: (int(NINJAL_SPECS.get(item[0], {}).get("source_priority", 99)), item[0])):
        spec = NINJAL_SPECS.get(name)
        if spec is None:
            raise ValueError(f"Unexpected NINJAL source file: {name}")
        if verify_source and (len(data) != spec["bytes"] or sha256(data) != spec["sha256"]):
            raise ValueError(f"Pinned NINJAL source failed integrity verification: {name}")
        encoding = str(spec["encoding"])
        reader = csv.DictReader(io.StringIO(data.decode(encoding)))
        if not reader.fieldnames or "見出し" not in reader.fieldnames:
            raise ValueError(f"NINJAL CSV has no 見出し column: {name}")
        row_count = 0
        priority = int(spec["source_priority"]) * 1_000_000
        for row_index, row in enumerate(reader):
            row_count += 1
            head = unicodedata.normalize("NFC", (row.get("見出し") or "").strip())
            spelling = unicodedata.normalize("NFC", (row.get("表記") or "").strip())
            surface = spelling or head
            reading = katakana_to_hiragana(head)
            if not valid_japanese_word(surface) or not valid_japanese_reading(reading):
                continue
            surfaces.add(surface)
            pairs.add((reading, surface))
            rank_by_surface[surface] = min(rank_by_surface.get(surface, 10**9), priority + row_index)
        stats["files"][name] = {"rows": row_count, "bytes": len(data), "sha256": sha256(data)}
    stats["surface_forms"] = len(surfaces)
    stats["reading_surface_pairs"] = len(pairs)
    return surfaces, rank_by_surface, pairs, stats


def _contains_any(text: str, keywords: tuple[str, ...]) -> bool:
    if not text:
        return False
    lowered = text.casefold()
    return any(re.search(r"(?<![a-z])" + re.escape(keyword) + r"(?![a-z])", lowered) for keyword in keywords)


def _category_flags(pairs: list[JmdictPair], in_ninjal: bool) -> set[str]:
    tags = set().union(*(pair.pos_tags for pair in pairs)) if pairs else set()
    fields = {value.casefold() for pair in pairs for value in pair.fields}
    glosses = " ".join(gloss for pair in pairs for gloss in pair.glosses)
    categories: set[str] = set()
    if any(tag.startswith("v") or tag.startswith("adj-") or tag in {"adv", "adv-to"} for tag in tags):
        categories.add("verbs_adjectives_adverbs")
    if in_ninjal or fields & {"education", "educ", "school"} or _contains_any(glosses, EDUCATION_WORDS):
        categories.add("education")
    if fields & SCIENCE_FIELDS or _contains_any(glosses, SCIENCE_WORDS):
        categories.add("science")
    if fields & TRAVEL_FIELDS or _contains_any(glosses, TRAVEL_WORDS):
        categories.add("travel_transport_places")
    if fields & WORK_FIELDS or _contains_any(glosses, WORK_WORDS):
        categories.add("work_technology_modern_life")
    if fields & SOCIAL_FIELDS or _contains_any(glosses, SOCIAL_WORDS):
        categories.add("emotions_relationships_society")
    if tags & FUNCTIONAL_POS or not categories:
        categories.add("general_written")
    return categories


def _candidate_sort_key(candidate: SurfaceCandidate) -> tuple[int, int, int, int, str]:
    return (candidate.rank, candidate.priority_rank, candidate.ninjal_rank, candidate.source_order, candidate.word)


def _from_legacy_json(source_json: bytes) -> list[JmdictPair]:
    return [
        JmdictPair(
            reading=reading,
            word=word,
            source_order=order,
            priority_rank=20,
            pos_tags=frozenset(),
            fields=frozenset(),
            misc_tags=frozenset(),
            common_reading=True,
            common_surface=True,
        )
        for reading, word, order in parse_jmdict_common_pairs(source_json)
    ]


def build_payloads(
    source_json: bytes,
    source_attribution: bytes,
    source_license: bytes,
    wordfreq_data: bytes,
    *,
    ninjal_sources: dict[str, bytes] | None = None,
    blocked_words: set[str] | None = None,
    verify_source: bool = True,
    minimum_pairs: int | None = MINIMUM_PAIRS,
    target_words: int | None = None,
    max_colloquial_words: int = MAX_COLLOQUIAL_WORDS,
    kanji_only: bool = True,
) -> dict[str, bytes]:
    blocked_words = load_blocked_word_keys() if blocked_words is None else blocked_words
    legacy_json = source_json.lstrip().startswith(b"{")
    if verify_source and not legacy_json:
        pinned = (
            (source_json, JM_DICT_SHA256, JM_DICT_BYTES, "JMdict_e"),
            (wordfreq_data, WORDFREQ_SHA256, WORDFREQ_BYTES, "Japanese Wordfreq source"),
        )
        for data, expected_sha, expected_bytes, name in pinned:
            if len(data) != expected_bytes or sha256(data) != expected_sha:
                raise ValueError(f"{name} failed pinned-source integrity verification")

    ninjal_surfaces, ninjal_ranks, ninjal_pairs, ninjal_stats = _ninjal_membership(ninjal_sources, verify_source=verify_source)
    ranks = wordfreq_ranks(wordfreq_data)
    source_pairs = _from_legacy_json(source_json) if legacy_json else parse_jmdict_pairs(source_json, include_noncommon=True)
    candidates: dict[str, SurfaceCandidate] = {}
    retained_pairs: dict[tuple[str, str], JmdictPair] = {}
    excluded = 0
    excluded_non_kanji_surfaces: set[str] = set()
    direct_ranked_pairs = 0
    reading_ranked_pairs = 0

    for pair in source_pairs:
        reading = unicodedata.normalize("NFC", pair.reading)
        surface = unicodedata.normalize("NFC", pair.word)
        if not valid_japanese_word(surface) or not valid_japanese_reading(reading):
            continue
        if kanji_only and not contains_kanji(surface):
            excluded_non_kanji_surfaces.add(surface)
            continue
        if is_blocklisted_word(surface, blocked_words) or is_blocklisted_word(reading, blocked_words):
            excluded += 1
            continue
        direct = ranks.get(surface)
        reading_rank = ranks.get(reading) if surface == reading else None
        ninjal_member = surface in ninjal_surfaces or (reading, surface) in ninjal_pairs
        is_eligible = direct is not None or reading_rank is not None or pair.common_surface or ninjal_member
        topical_fallback = not is_eligible and bool(_category_flags([pair], ninjal_member) & TOPICAL_FALLBACK_CATEGORIES)
        if not is_eligible and not topical_fallback:
            continue
        rank = direct if direct is not None else (reading_rank if reading_rank is not None else 10**9)
        candidate = candidates.get(surface)
        if candidate is None:
            candidate = SurfaceCandidate(surface)
            candidates[surface] = candidate
        candidate.pairs.append(pair)
        candidate.eligible_without_topic_fallback |= is_eligible
        candidate.topic_fallback |= topical_fallback
        candidate.rank = min(candidate.rank, rank)
        candidate.direct_rank |= direct is not None
        candidate.priority_rank = min(candidate.priority_rank, pair.priority_rank)
        candidate.source_order = min(candidate.source_order, pair.source_order)
        if surface in ninjal_ranks:
            candidate.ninjal_rank = min(candidate.ninjal_rank, ninjal_ranks[surface])
        if direct is not None:
            direct_ranked_pairs += 1
        elif reading_rank is not None:
            reading_ranked_pairs += 1
        retained_pairs[(reading, surface)] = pair

    if not candidates:
        raise ValueError("Japanese vocabulary is empty after source, frequency, and local privacy filters")

    for candidate in candidates.values():
        candidate.pairs.sort(key=lambda pair: (pair.priority_rank, pair.source_order, pair.reading))
        candidate.categories = _category_flags(candidate.pairs, candidate.word in ninjal_surfaces)
        candidate.colloquial_only = bool(candidate.pairs) and all(pair.colloquial_only for pair in candidate.pairs)

    ordered_all = sorted(candidates.values(), key=_candidate_sort_key)
    category_members: dict[str, list[SurfaceCandidate]] = {
        category: [candidate for candidate in ordered_all if category in candidate.categories]
        for category in CATEGORY_TARGETS
    }
    selected: dict[str, SurfaceCandidate] = {}
    colloquial_selected = 0

    def add_candidate(candidate: SurfaceCandidate) -> bool:
        nonlocal colloquial_selected
        if candidate.word in selected:
            return False
        if target_words is not None and len(selected) >= target_words:
            return False
        if candidate.colloquial_only and colloquial_selected >= max_colloquial_words:
            return False
        selected[candidate.word] = candidate
        if candidate.colloquial_only:
            colloquial_selected += 1
        return True

    # Reserve the user-requested coverage targets where the source evidence permits.
    for category, target in CATEGORY_TARGETS.items():
        target_count = min(target, target_words) if target_words is not None else target
        present = sum(category in candidate.categories for candidate in selected.values())
        for candidate in category_members[category]:
            if present >= target_count or (target_words is not None and len(selected) >= target_words):
                break
            if add_candidate(candidate) and category in candidate.categories:
                present += 1

    # Fill any remainder by frequency, then JMdict/NINJAL priority and stable source order.
    if target_words is None:
        for candidate in ordered_all:
            add_candidate(candidate)
    else:
        for candidate in ordered_all:
            if len(selected) >= target_words:
                break
            add_candidate(candidate)
        if len(selected) < target_words:
            raise ValueError(f"Only {len(selected)} distinct Japanese surface forms remain; target is {target_words}")

    selected_candidates = sorted(selected.values(), key=_candidate_sort_key)
    selected_words = {candidate.word for candidate in selected_candidates}
    selected_pairs = [pair for pair in retained_pairs.values() if pair.word in selected_words]
    selected_pairs.sort(key=lambda pair: (
        ranks.get(pair.word, ranks.get(pair.reading, 10**9)),
        pair.priority_rank,
        pair.source_order,
        pair.reading,
        pair.word,
    ))
    if minimum_pairs is not None and len(selected_pairs) < minimum_pairs:
        raise ValueError(f"Japanese vocabulary produced too few clean reading/word pairs: {len(selected_pairs)}")
    if not selected_pairs:
        raise ValueError("Japanese vocabulary has no reading/word pairs after filtering")

    words = ("\n".join(candidate.word for candidate in selected_candidates) + "\n").encode("utf-8")
    readings = ("\n".join(f"{pair.reading}\t{pair.word}" for pair in selected_pairs) + "\n").encode("utf-8")
    notice = NOTICE_FILE.read_bytes()
    cc_by_sa = CC_BY_SA_LICENSE_FILE.read_bytes()
    cc_by = CC_BY_LICENSE_FILE.read_bytes()
    wordfreq_notice = WORDFREQ_NOTICE_FILE.read_bytes()
    wordfreq_license = WORDFREQ_LICENSE_FILE.read_bytes()
    payloads = {
        WORD_FILE: words,
        READINGS_FILE: readings,
        "NOTICE.txt": notice,
        "SOURCE-ATTRIBUTION.md": source_attribution,
        "LICENSE-JMDICT.txt": source_license,
        "LICENSE-CC-BY-SA-4.0.txt": cc_by_sa,
        "LICENSE-CC-BY-4.0.txt": cc_by,
        "NOTICE-WORDFREQ.md": wordfreq_notice,
        "LICENSE-WORDFREQ-APACHE-2.0.txt": wordfreq_license,
    }

    coverage = {}
    for category, target in CATEGORY_TARGETS.items():
        coverage[category] = {
            "target": target,
            "available_candidates": len(category_members[category]),
            "selected": sum(category in candidate.categories for candidate in selected_candidates),
            "method": {
                "education": "membership in NINJAL educational/basic-Japanese-language-education lists or an English JMdict gloss keyword; overlapping, not a curriculum-only count",
                "general_written": "functional POS tags or residual vocabulary without a detected topical class; broad and overlapping",
            }.get(category, "JMdict POS/field metadata and/or build-time English gloss keyword; broad and overlapping"),
        }
    manifest = {
        "language": "Japanese (日本語, Hiragana input; whole-word orthography suggestions)",
        "generator": "tools/build_japanese_language_pack.py",
        "base_word_target": target_words,
        "base_surface_script_policy": "contains-at-least-one-kanji" if kanji_only else "all-valid-Japanese-surfaces",
        "selection": {
            "candidate_surface_forms": len(candidates),
            "selected_base_surface_forms": len(selected_candidates),
            "excluded_candidate_surfaces_without_kanji": len(excluded_non_kanji_surfaces),
            "selected_reading_surface_pairs": len(selected_pairs),
            "selected_wordfreq_direct_surface_forms": sum(candidate.direct_rank for candidate in selected_candidates),
            "selected_wordfreq_reading_fallback_only_surface_forms": sum(not candidate.direct_rank and candidate.rank < 10**9 for candidate in selected_candidates),
            "selected_unranked_source_fallback_surface_forms": sum(candidate.rank >= 10**9 for candidate in selected_candidates),
            "selected_topical_fallback_only_surface_forms": sum(not candidate.eligible_without_topic_fallback for candidate in selected_candidates),
            "selected_topical_fallback_surface_forms": sum(candidate.topic_fallback for candidate in selected_candidates),
            "topical_fallback_candidates": sum(candidate.topic_fallback and not candidate.eligible_without_topic_fallback for candidate in candidates.values()),
            "topical_fallback_candidate_counts": {
                category: sum(
                    candidate.topic_fallback and not candidate.eligible_without_topic_fallback and category in candidate.categories
                    for candidate in candidates.values()
                )
                for category in sorted(TOPICAL_FALLBACK_CATEGORIES)
            },
            "wordfreq_direct_surface_forms_in_candidates": sum(candidate.direct_rank for candidate in candidates.values()),
            "ninjal_matched_surface_forms_in_candidates": sum(candidate.word in ninjal_surfaces for candidate in candidates.values()),
            "colloquial_only_selected_surface_forms": colloquial_selected,
            "maximum_colloquial_only_surface_forms": max_colloquial_words,
            "blocked_pair_count": excluded,
            "wordfreq_direct_pair_matches": direct_ranked_pairs,
            "wordfreq_reading_fallback_pair_matches": reading_ranked_pairs,
            "coverage": coverage,
        },
        "sources": [
            {
                "name": "JMdict_e",
                "url": JM_DICT_URL,
                "sha256": sha256(source_json),
                "bytes": len(source_json),
                "license": "CC BY-SA 4.0; EDRDG retains copyright; see the bundled JMdict notice and license",
                "license_url": "https://www.edrdg.org/edrdg/licence.html",
            },
            {
                "name": "Wordfreq large_ja",
                "url": WORDFREQ_URL,
                "commit": WORDFREQ_COMMIT,
                "sha256": sha256(wordfreq_data),
                "bytes": len(wordfreq_data),
                "license": "CC BY-SA 4.0 (data); source software Apache 2.0; see bundled upstream notice",
                "notice_url": f"https://github.com/rspeer/wordfreq/blob/{WORDFREQ_COMMIT}/NOTICE.md",
            },
            *[
                {
                    "name": f"NINJAL {name}",
                    "url": str(spec["url"]),
                    "sha256": sha256((ninjal_sources or {}).get(name, b"")),
                    "bytes": len((ninjal_sources or {}).get(name, b"")),
                    "license": "CC BY 4.0",
                }
                for name, spec in sorted(NINJAL_SPECS.items()) if name in (ninjal_sources or {})
            ],
        ],
        "ninjal": ninjal_stats,
        "notes": [
            "The base list contains complete source-attested Japanese surface forms with their source-attested readings. Readings are normalized to Hiragana; homophones remain separate candidates.",
            "Only complete surface forms containing at least one CJK kanji ideograph are included in the application pack; kana-only and Latin-script surfaces are excluded." if kanji_only else "Kana-only surfaces are allowed by the build configuration.",
        "Selection is ordered primarily by Wordfreq frequency of the written surface (reading frequency is used only when the surface itself is kana), then JMdict priority, NINJAL educational-list order and stable source order. Commonness of a reading alone does not promote a non-common kanji spelling. To fill science, travel and work topic targets only, source-attested non-common/non-ranked forms may be added after ranked candidates; their number is reported separately.",
            "JMdict English glosses are used only for broad build-time topic counts and are not included in the app data.",
            "NINJAL lists are broad educational/basic-vocabulary resources, not a curated school-subject thesaurus. Category counts overlap and are not disjoint.",
            "Phrase-only idioms/proverbs are excluded where explicitly marked; this is not a universal Japanese word segmentation system.",
            "Common productive verb and adjective forms are generated separately from JMdict POS tags; this is not exhaustive morphology.",
            "Local blocklist exclusions are applied before output; excluded text is not copied into the pack or manifest.",
        ],
        "files": {
            WORD_FILE: {"entries": len(selected_candidates), "bytes": len(words), "sha256": sha256(words)},
            READINGS_FILE: {"entries": len(selected_pairs), "bytes": len(readings), "sha256": sha256(readings)},
        },
        "licenses": {
            "NOTICE.txt": {"bytes": len(notice), "sha256": sha256(notice)},
            "SOURCE-ATTRIBUTION.md": {"bytes": len(source_attribution), "sha256": sha256(source_attribution)},
            "LICENSE-JMDICT.txt": {"bytes": len(source_license), "sha256": sha256(source_license)},
            "LICENSE-CC-BY-SA-4.0.txt": {"bytes": len(cc_by_sa), "sha256": sha256(cc_by_sa)},
            "LICENSE-CC-BY-4.0.txt": {"bytes": len(cc_by), "sha256": sha256(cc_by)},
            "NOTICE-WORDFREQ.md": {"bytes": len(wordfreq_notice), "sha256": sha256(wordfreq_notice)},
            "LICENSE-WORDFREQ-APACHE-2.0.txt": {"bytes": len(wordfreq_license), "sha256": sha256(wordfreq_license)},
        },
    }
    payloads["manifest.json"] = (json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n").encode("utf-8")
    return payloads


def build_archive(
    output: Path,
    *,
    source_json: bytes | None = None,
    source_attribution: bytes | None = None,
    source_license: bytes | None = None,
    wordfreq_data: bytes | None = None,
    ninjal_sources: dict[str, bytes] | None = None,
    verify_source: bool = True,
    target_words: int = DEFAULT_TARGET_WORDS,
    kanji_only: bool = True,
) -> str:
    if any(value is None for value in (source_json, wordfreq_data, ninjal_sources)):
        downloaded = download_sources()
        source_json = source_json or downloaded[0]
        wordfreq_data = wordfreq_data or downloaded[1]
        ninjal_sources = ninjal_sources or downloaded[2]
    source_attribution = source_attribution or ATTRIBUTION_FILE.read_bytes()
    source_license = source_license or JMDICT_LICENSE_INFO_FILE.read_bytes()
    payloads = build_payloads(
        source_json or b"", source_attribution, source_license, wordfreq_data or b"",
        ninjal_sources=ninjal_sources, verify_source=verify_source, target_words=target_words, kanji_only=kanji_only,
    )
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
    parser.add_argument("--words-output", type=Path, help="Also write selected base surface forms as plain text")
    parser.add_argument("--readings-output", type=Path, help="Also write selected reading-to-surface pairs as TSV")
    parser.add_argument("--source-xml", "--source-json", dest="source", type=Path, help="Use a local pinned JMdict_e.gz or legacy derived JSON")
    parser.add_argument("--source-attribution", type=Path, default=ATTRIBUTION_FILE)
    parser.add_argument("--source-license", type=Path, default=JMDICT_LICENSE_INFO_FILE)
    parser.add_argument("--wordfreq", type=Path, help="Use a local pinned Wordfreq file")
    parser.add_argument("--ninjal-dir", type=Path, help="Directory containing the three pinned NINJAL CSVs")
    parser.add_argument("--target-words", type=int, default=DEFAULT_TARGET_WORDS)
    parser.add_argument("--minimum-pairs", type=int, default=MINIMUM_PAIRS)
    parser.add_argument("--allow-kana-only", action="store_true", help="Allow valid Japanese surfaces without kanji (not used for the bundled app pack)")
    args = parser.parse_args()

    local_inputs = args.source is not None or args.wordfreq is not None or args.ninjal_dir is not None
    if local_inputs:
        if args.source is None or args.wordfreq is None or args.ninjal_dir is None:
            parser.error("--source-xml, --wordfreq, and --ninjal-dir must be supplied together")
        source = args.source.read_bytes()
        freq = args.wordfreq.read_bytes()
        ninjal = {name: (args.ninjal_dir / name).read_bytes() for name in NINJAL_SPECS}
    else:
        source, freq, ninjal = download_sources()
    payloads = build_payloads(
        source,
        args.source_attribution.read_bytes(),
        args.source_license.read_bytes(),
        freq,
        ninjal_sources=ninjal,
        verify_source=True,
        minimum_pairs=args.minimum_pairs,
        target_words=args.target_words,
        kanji_only=not args.allow_kana_only,
    )
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(args.output, "w", compression=ZIP_DEFLATED, compresslevel=9) as archive:
        for name, data in sorted(payloads.items()):
            info = ZipInfo(name, date_time=(2020, 1, 1, 0, 0, 0))
            info.compress_type = ZIP_DEFLATED
            info.external_attr = 0o100644 << 16
            archive.writestr(info, data, compress_type=ZIP_DEFLATED, compresslevel=9)
    if args.words_output:
        args.words_output.parent.mkdir(parents=True, exist_ok=True)
        args.words_output.write_bytes(payloads[WORD_FILE])
    if args.readings_output:
        args.readings_output.parent.mkdir(parents=True, exist_ok=True)
        args.readings_output.write_bytes(payloads[READINGS_FILE])
    manifest = json.loads(payloads["manifest.json"])
    selection = manifest["selection"]
    print(f"archive={args.output}")
    print(f"archive_sha256={sha256(args.output.read_bytes())}")
    print(f"archive_bytes={args.output.stat().st_size}")
    print(f"surface_entries={selection['selected_base_surface_forms']}")
    print(f"reading_word_pairs={selection['selected_reading_surface_pairs']}")
    print("category_coverage=" + json.dumps(selection["coverage"], ensure_ascii=False, sort_keys=True))
    print(f"colloquial_only_surface_forms={selection['colloquial_only_selected_surface_forms']}")


if __name__ == "__main__":
    main()
