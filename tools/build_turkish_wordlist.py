#!/usr/bin/env python3
"""Build compact Turkish word lists and inflections offline with pinned sources.

Requires the pinned TRmorph checkout, Foma's ``flookup`` executable, and the
Python dependencies in requirements-turkish-vocabulary.txt. Morphology is
precomputed here; no morphology code or dynamic rule is added to the app.
"""
from __future__ import annotations

import argparse
import gzip
import hashlib
import json
import re
import shutil
import subprocess
import sys
import tempfile
import unicodedata
import urllib.request
import zipfile
from collections import defaultdict
from pathlib import Path
from typing import Iterable, Sequence

import msgpack

try:
    from .blocklist_utils import is_blocklisted_word, load_blocked_word_keys
except ImportError:  # direct execution as python tools/build_turkish_wordlist.py
    from blocklist_utils import is_blocklisted_word, load_blocked_word_keys

ROOT = Path(__file__).resolve().parents[1]
DATA_DIR = ROOT / "tools" / "data"
SOURCE_COMMIT = "912caf64b657478d1dff1138efdc078947d54bb1"
WORD_FREQ_URL = (
    "https://raw.githubusercontent.com/rspeer/wordfreq/"
    f"{SOURCE_COMMIT}/wordfreq/data/small_tr.msgpack.gz"
)
WORD_FREQ_SHA256 = "10980704ee3ac5b52f226579251905412a04ead57092a12182dd0b8be6a765df"
GEONAMES_CITIES_URL = "https://download.geonames.org/export/dump/cities15000.zip"
GEONAMES_CITIES_SHA256 = "ef92c9b4d801f1da959372f53d2f586517b704239ea0b8756045a3d804438779"
TRMORPH_URL = "https://github.com/coltekin/TRmorph.git"
TRMORPH_COMMIT = "fbceb1133fbdc51bd63693d448b7cb75672e2256"
DEFAULT_TRMORPH_DIR = Path("/tmp/yaman-trmorph")
TURKISH_ALPHABET = frozenset("abcçdefgğhıijklmnoöprsştuüvyzâîû")
TURKISH_TRANSLATION = str.maketrans({"I": "ı", "İ": "i"})
TOKEN_RE = re.compile(r"[^\W\d_]+", flags=re.UNICODE)
QUALITY_EXCLUSION_RE = re.compile(
    r"\b(?:non[- ]?standard|misspell(?:ing|ed)?|typo|incorrect|ungrammatical|"
    r"dialect(?:al)?|slang|colloquial|informal|vulgar|archaic|obsolete|"
    r"old[- ]fashioned)\b",
    flags=re.IGNORECASE,
)
LEXICON_FILES = (
    "noun",
    "verb",
    "adjective",
    "adverb",
    "conjunction",
    "determiner",
    "interjection",
    "postposition",
    "pronoun",
    "onomatopoeia",
)
SEED_FILES = (
    "turkish_places_seed.txt",
    "turkish_landmarks_seed.txt",
    "turkish_waterways_seed.txt",
    "turkish_specialist_seed.txt",
    "turkish_territory_seed.txt",
)
NOUN_CASE_TAGS = ("acc", "dat", "loc", "abl", "gen", "ins")
POSSESSIVE_TAGS = ("p1s", "p2s", "p3s", "p1p", "p2p", "p3p")
PERSON_TAGS = ("1s", "2s", "3s", "1p", "2p", "3p")
ABILITY_TENSE_TAGS = ("past", "aor", "fut", "cont", "cond")
CORE_ABILITY_TENSE_TAGS = ("past", "aor", "fut")
COPULA_TENSE_TAGS = ("aor", "fut", "cont", "cond")
CORE_VERB_TENSE_TAGS = ("past", "aor", "fut", "cont", "cond")
EXTRA_VERB_TENSE_TAGS = ("evid", "obl", "impf")
FULL_VERB_EXTRA_LIMIT = 300
VERB_ABILITY_LIMIT = 300
VERB_REVERSE_ABILITY_LIMIT = 100
VERB_COPULA_LIMIT = 300
NOUN_POSSESSIVE_LIMIT = 500
NOUN_POSSESSIVE_CASE_LIMIT = 250
NOUN_PLURAL_POSSESSIVE_LIMIT = 100
NOUN_DERIVATION_LIMIT = 1_000
NOUN_LIK_LIMIT = 800
ADJECTIVE_POSSESSIVE_LIMIT = 100
MAX_FLOOKUP_BATCH = 5_000


def turkish_lower(value: str) -> str:
    """Lowercase with Turkish I/İ rules and canonical Unicode composition."""
    return unicodedata.normalize("NFC", value.translate(TURKISH_TRANSLATION).lower())


def turkish_title(value: str) -> str:
    """Return a title-cased Turkish proper-name token for TRmorph input."""
    word = turkish_lower(value)
    if not word:
        return word
    first = {"i": "İ", "ı": "I"}.get(word[0], word[0].upper())
    return first + word[1:]


def valid_turkish_word(word: str, *, allow_apostrophe: bool = False) -> bool:
    if not word or len(word) > 40 or turkish_lower(word) != word:
        return False
    if not allow_apostrophe:
        return all(char in TURKISH_ALPHABET for char in word)
    if word.count("'") > 1:
        return False
    if "'" in word and (word.startswith("'") or word.endswith("'")):
        return False
    return all(char in TURKISH_ALPHABET or char == "'" for char in word)


def valid_and_unblocked(word: str, blocked: set[str], *, allow_apostrophe: bool = False) -> bool:
    return valid_turkish_word(word, allow_apostrophe=allow_apostrophe) and not is_blocklisted_word(word, blocked)


def download_file(url: str, destination: Path) -> None:
    destination.parent.mkdir(parents=True, exist_ok=True)
    request = urllib.request.Request(url, headers={"User-Agent": "YamanKeyboard vocabulary builder"})
    with urllib.request.urlopen(request, timeout=90) as response:
        destination.write_bytes(response.read())


def verify_sha256(path: Path, expected: str, description: str) -> None:
    digest = hashlib.sha256(path.read_bytes()).hexdigest()
    if digest != expected:
        raise ValueError(f"Pinned {description} checksum does not match.")


def source_tokens(path: Path) -> Iterable[tuple[int, str]]:
    with gzip.open(path, "rb") as compressed:
        buckets = msgpack.unpackb(compressed.read(), raw=False)
    if not isinstance(buckets, list) or len(buckets) < 2:
        raise ValueError("Unexpected Wordfreq frequency-list format.")
    # The first bucket is metadata; smaller indexes mean higher frequency.
    for bucket_index, bucket in enumerate(buckets[1:], start=1):
        if not isinstance(bucket, list):
            continue
        for token in bucket:
            if isinstance(token, str):
                word = turkish_lower(token)
                if valid_turkish_word(word):
                    yield bucket_index, word


def phrase_tokens(value: str) -> list[str]:
    return [turkish_lower(token) for token in TOKEN_RE.findall(value)]


def load_seed_words(blocked: set[str]) -> tuple[set[str], set[str]]:
    words: set[str] = set()
    proper_roots: set[str] = set()
    for name in SEED_FILES:
        path = DATA_DIR / name
        if not path.is_file():
            continue
        for line in path.read_text(encoding="utf-8").splitlines():
            tokens = phrase_tokens(line)
            valid_tokens = [
                token for token in tokens
                if len(token) >= 2 and valid_and_unblocked(token, blocked)
            ]
            words.update(valid_tokens)
            if name == "turkish_places_seed.txt" and valid_tokens:
                proper_roots.add(valid_tokens[-1])
    return words, proper_roots


def parse_lexicon_line(line: str) -> tuple[str, str, str] | None:
    body, _, comment = line.partition("!")
    parts = body.strip().rstrip(";").split()
    if len(parts) < 2:
        return None
    raw_root, lexical_class = parts[0], parts[-1]
    if "%" in raw_root or QUALITY_EXCLUSION_RE.search(comment):
        return None
    # TRmorph uses ^ and ˈ as stress annotations in some lexical roots.
    raw_root = raw_root.replace("^", "").replace("ˈ", "").replace("ˌ", "")
    root = turkish_lower(raw_root)
    if not valid_turkish_word(root):
        return None
    return root, lexical_class, comment.strip()


def load_trmorph_lexicon(lexicon_dir: Path, blocked: set[str]) -> tuple[set[str], dict[str, set[str]], dict[str, set[str]]]:
    roots: set[str] = set()
    root_classes: dict[str, set[str]] = defaultdict(set)
    verb_exception_classes: dict[str, set[str]] = defaultdict(set)
    for filename in LEXICON_FILES:
        path = lexicon_dir / filename
        if not path.is_file():
            raise FileNotFoundError(f"Pinned TRmorph lexicon file is missing: {filename}")
        for line in path.read_text(encoding="utf-8").splitlines():
            parsed = parse_lexicon_line(line)
            if parsed is None:
                continue
            root, lexical_class, _comment = parsed
            if is_blocklisted_word(root, blocked):
                continue
            roots.add(root)
            root_classes[root].add(lexical_class)
            if filename == "verb" and lexical_class.startswith("V_"):
                verb_exception_classes[root].add(lexical_class)
    return roots, root_classes, verb_exception_classes


def ensure_trmorph(directory: Path, flookup: str) -> Path:
    if shutil.which(flookup) is None:
        raise RuntimeError("Foma flookup was not found; install Foma before building the Turkish pack.")
    if not directory.exists():
        directory.parent.mkdir(parents=True, exist_ok=True)
        subprocess.run(["git", "clone", "--no-checkout", TRMORPH_URL, str(directory)], check=True)
    revision = subprocess.run(
        ["git", "-C", str(directory), "rev-parse", "HEAD"],
        check=True, capture_output=True, text=True,
    ).stdout.strip()
    if revision != TRMORPH_COMMIT:
        raise ValueError("TRmorph checkout is not at the pinned source revision.")
    fst = directory / "trmorph.fst"
    if not fst.is_file():
        subprocess.run(["make", "analyzer"], cwd=directory, check=True)
    if not fst.is_file():
        raise FileNotFoundError("Could not build the pinned TRmorph transducer.")
    return fst


def parse_flookup_groups(output: str, expected_groups: int) -> list[list[str]]:
    groups: list[list[str]] = []
    current: list[str] = []
    for line in output.splitlines():
        value = line.strip()
        if not value:
            if current:
                groups.append(current)
                current = []
        else:
            current.append(value)
    if current:
        groups.append(current)
    if len(groups) != expected_groups:
        raise RuntimeError("Unexpected Foma response grouping; check the pinned Foma/TRmorph tools.")
    return groups


def run_flookup(
    flookup: str,
    fst: Path,
    inputs: Sequence[str],
    *,
    generate: bool,
) -> Iterable[list[str]]:
    mode = ["-i", "-x"] if generate else ["-x"]
    total_batches = (len(inputs) + MAX_FLOOKUP_BATCH - 1) // MAX_FLOOKUP_BATCH
    phase = "generation" if generate else "analysis"
    for batch_number, start in enumerate(range(0, len(inputs), MAX_FLOOKUP_BATCH), start=1):
        if total_batches > 1 and (batch_number == 1 or batch_number == total_batches or batch_number % 10 == 0):
            print(f"flookup_{phase}_batch={batch_number}/{total_batches}", file=sys.stderr, flush=True)
        batch = inputs[start : start + MAX_FLOOKUP_BATCH]
        result = subprocess.run(
            [flookup, *mode, str(fst)],
            input="\n".join(batch) + "\n",
            text=True,
            encoding="utf-8",
            errors="replace",
            capture_output=True,
        )
        if result.returncode != 0:
            raise RuntimeError("Foma flookup failed while building the Turkish vocabulary.")
        yield from parse_flookup_groups(result.stdout, len(batch))


def add_ranked_word(ranks: dict[str, int], word: str, rank: int, blocked: set[str], *, allow_apostrophe: bool = False) -> bool:
    normalized = turkish_lower(word)
    if not valid_and_unblocked(normalized, blocked, allow_apostrophe=allow_apostrophe):
        return False
    ranks[normalized] = min(ranks.get(normalized, rank), rank)
    return True


def load_geonames_cities(
    path: Path,
    known_words: set[str],
    blocked: set[str],
) -> tuple[set[str], set[str]]:
    if not zipfile.is_zipfile(path):
        raise ValueError("The pinned GeoNames cities source is not a ZIP file.")
    words: set[str] = set()
    proper_roots: set[str] = set()
    with zipfile.ZipFile(path) as archive:
        text_names = [name for name in archive.namelist() if name.endswith(".txt")]
        if len(text_names) != 1:
            raise ValueError("Unexpected pinned GeoNames archive contents.")
        with archive.open(text_names[0]) as raw:
            for raw_line in raw:
                fields = raw_line.decode("utf-8", errors="replace").rstrip("\r\n").split("\t")
                if len(fields) < 15:
                    continue
                try:
                    population = int(fields[14] or 0)
                except ValueError:
                    continue
                if population < 50_000:
                    continue
                place_names = [fields[1], fields[2]]
                for phrase in place_names:
                    tokens = phrase_tokens(phrase)
                    for token in tokens:
                        if len(token) >= 2 and valid_and_unblocked(token, blocked):
                            words.add(token)
                    if tokens:
                        candidate = tokens[-1]
                        if len(candidate) >= 2 and valid_and_unblocked(candidate, blocked):
                            proper_roots.add(candidate)
                alternate_names = fields[3].split(",") if fields[3] else []
                for phrase in place_names + alternate_names:
                    for token in phrase_tokens(phrase):
                        if len(token) < 2 or not valid_turkish_word(token):
                            continue
                        has_turkish_letter = any(char in "çğıöşüâîû" for char in token)
                        if token not in known_words and not has_turkish_letter:
                            continue
                        if not is_blocklisted_word(token, blocked):
                            words.add(token)
    return words, proper_roots


def add_query(queries: dict[tuple[str, bool], tuple[str, int, bool]], root: str, suffix: str, rank: int, *, proper: bool = False) -> None:
    query = f"{root}{suffix}"
    key = (query, proper)
    previous = queries.get(key)
    if previous is None or rank < previous[1]:
        queries[key] = (query, rank, proper)


def add_nominal_queries(
    queries: dict[tuple[str, bool], tuple[str, int, bool]],
    roots: Sequence[str],
    ranks: dict[str, int],
    pos: str,
    blocked: set[str],
) -> None:
    ordered = sorted(roots, key=lambda word: (ranks.get(word, 1_000_000), word))
    for index, root in enumerate(ordered):
        if is_blocklisted_word(root, blocked):
            continue
        rank = ranks.get(root, 100_000)
        if pos == "N":
            add_query(queries, root, "<N><pl>", rank + 5)
            for tag in NOUN_CASE_TAGS:
                add_query(queries, root, f"<N><{tag}>", rank + 5)
            if index < NOUN_DERIVATION_LIMIT:
                add_query(queries, root, "<N><loc><ki><Adj>", rank + 12)
                for tag in ("li", "siz"):
                    add_query(queries, root, f"<N><{tag}><Adj>", rank + 12)
            if index < NOUN_LIK_LIMIT:
                add_query(queries, root, "<N><lik><N>", rank + 14)
            # The third-person possessive is common enough to retain for every noun;
            # richer possessive paradigms stay limited to smaller ranked subsets.
            add_query(queries, root, "<N><p3s>", rank + 8)
            if index < NOUN_POSSESSIVE_LIMIT:
                for poss in POSSESSIVE_TAGS:
                    add_query(queries, root, f"<N><{poss}>", rank + 8)
            if index < NOUN_POSSESSIVE_CASE_LIMIT:
                for poss in POSSESSIVE_TAGS:
                    for case in NOUN_CASE_TAGS:
                        add_query(queries, root, f"<N><{poss}><{case}>", rank + 9)
            if index < NOUN_PLURAL_POSSESSIVE_LIMIT:
                for poss in POSSESSIVE_TAGS:
                    add_query(queries, root, f"<N><pl><{poss}>", rank + 10)
                    for case in NOUN_CASE_TAGS:
                        add_query(queries, root, f"<N><pl><{poss}><{case}>", rank + 11)
        elif pos == "Adj":
            # Turkish adjectives are uninflected in attributive use. TRmorph
            # supports their nominalized forms through Adj<0><N>.
            add_query(queries, root, "<Adj><0><N><pl>", rank + 8)
            for case in NOUN_CASE_TAGS:
                add_query(queries, root, f"<Adj><0><N><{case}>", rank + 8)
            if index < ADJECTIVE_POSSESSIVE_LIMIT:
                for poss in POSSESSIVE_TAGS:
                    add_query(queries, root, f"<Adj><0><N><{poss}>", rank + 10)


def make_verb_queries(
    queries: dict[tuple[str, bool], tuple[str, int, bool]],
    verbs: Sequence[str],
    ranks: dict[str, int],
    blocked: set[str],
) -> None:
    ordered = sorted(verbs, key=lambda word: (ranks.get(word, 1_000_000), word))
    for index, root in enumerate(ordered):
        if is_blocklisted_word(root, blocked):
            continue
        rank = ranks.get(root, 100_000)
        for tense in CORE_VERB_TENSE_TAGS:
            for person in PERSON_TAGS:
                add_query(queries, root, f"<V><{tense}><{person}>", rank + 5)
                add_query(queries, root, f"<V><neg><{tense}><{person}>", rank + 8)
        if index < FULL_VERB_EXTRA_LIMIT:
            for tense in EXTRA_VERB_TENSE_TAGS:
                for person in PERSON_TAGS:
                    add_query(queries, root, f"<V><{tense}><{person}>", rank + 7)
                    add_query(queries, root, f"<V><neg><{tense}><{person}>", rank + 9)
        ability_tenses = (
            ABILITY_TENSE_TAGS if index < VERB_ABILITY_LIMIT else CORE_ABILITY_TENSE_TAGS
        )
        for tense in ability_tenses:
            for person in PERSON_TAGS:
                add_query(queries, root, f"<V><abil><{tense}><{person}>", rank + 10)
                # Turkish inability: -ama/-eme, represented by abil then neg.
                add_query(queries, root, f"<V><abil><neg><{tense}><{person}>", rank + 11)
        if index < VERB_REVERSE_ABILITY_LIMIT:
            for tense in ("past", "aor", "fut"):
                for person in PERSON_TAGS:
                    add_query(queries, root, f"<V><neg><abil><{tense}><{person}>", rank + 12)
        for person in PERSON_TAGS:
            add_query(queries, root, f"<V><opt><{person}>", rank + 12)
        for person in ("2s", "3s", "2p", "3p"):
            add_query(queries, root, f"<V><imp><{person}>", rank + 12)
        if index < VERB_COPULA_LIMIT:
            for tense in COPULA_TENSE_TAGS:
                for copula in ("past", "evid"):
                    for person in PERSON_TAGS:
                        add_query(queries, root, f"<V><{tense}><cpl:{copula}><{person}>", rank + 14)
            for person in PERSON_TAGS:
                add_query(queries, root, f"<V><cond><cpl:past><{person}>", rank + 14)
        add_query(queries, root, "<V><vn:inf><N>", rank + 8)


def write_lines(path: Path, values: Sequence[str]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile("w", encoding="utf-8", newline="\n", dir=path.parent, delete=False) as temporary:
        temporary.write("\n".join(values))
        temporary.write("\n")
        temporary_path = Path(temporary.name)
    temporary_path.replace(path)


def write_exception_classes(path: Path, classes: dict[str, set[str]], blocked: set[str]) -> int:
    rows = [
        f"{root}\t{lexical_class}"
        for root in sorted(classes)
        if not is_blocklisted_word(root, blocked)
        for lexical_class in sorted(classes[root])
    ]
    write_lines(path, rows)
    return len(rows)


def build(
    source_path: Path,
    geonames_path: Path,
    fst_path: Path,
    suggestions_path: Path,
    lemmas_path: Path,
    exception_classes_path: Path,
    *,
    flookup: str = "flookup",
    blocked: set[str] | None = None,
) -> dict[str, int]:
    verify_sha256(source_path, WORD_FREQ_SHA256, "Wordfreq Turkish source")
    verify_sha256(geonames_path, GEONAMES_CITIES_SHA256, "GeoNames cities source")
    blocked_words = load_blocked_word_keys() if blocked is None else blocked

    source_ranks: dict[str, int] = {}
    for bucket_index, token in source_tokens(source_path):
        if valid_and_unblocked(token, blocked_words):
            source_ranks[token] = min(source_ranks.get(token, bucket_index), bucket_index)
    if not source_ranks:
        raise ValueError("No Turkish Wordfreq source entries passed validation.")
    wordfreq_token_count = len(source_ranks)
    top_bucket = max(source_ranks.values())
    lexicon_roots, _lexicon_classes, exception_classes = load_trmorph_lexicon(fst_path.parent / "lexicon", blocked_words)
    seed_words, seed_proper_roots = load_seed_words(blocked_words)

    base_rank = top_bucket + 100
    for root in lexicon_roots:
        source_ranks[root] = min(source_ranks.get(root, base_rank), base_rank)
    seed_rank = top_bucket + 500
    for word in seed_words:
        source_ranks[word] = min(source_ranks.get(word, seed_rank), seed_rank)

    known_words = set(source_ranks)
    geonames_words, geonames_proper_roots = load_geonames_cities(
        geonames_path, known_words, blocked_words,
    )
    for word in geonames_words:
        source_ranks[word] = min(source_ranks.get(word, top_bucket + 1_000), top_bucket + 1_000)

    # All qualifying GeoNames tokens remain in the flat base corpus. To avoid
    # tens of thousands of low-value inflections, only curated country/capital/
    # city seed names receive proper-name case suffixes.
    proper_roots = {
        root for root in seed_proper_roots
        if valid_and_unblocked(root, blocked_words)
    }
    # Keep the names as visible base suggestions; inflect only proper place-name roots.
    candidates = sorted(source_ranks)
    categories_by_root: dict[str, set[str]] = defaultdict(set)
    root_ranks: dict[str, int] = {}
    analyses_count = 0
    for surface, group in zip(candidates, run_flookup(flookup, fst_path, candidates, generate=False)):
        rank = source_ranks[surface]
        for analysis in group:
            if analysis == "+?":
                continue
            match = re.match(r"^([^<>]+)<([^<>]+)>", analysis)
            if not match:
                continue
            root, pos = turkish_lower(match.group(1)), match.group(2)
            if pos == "N:prop" or not valid_and_unblocked(root, blocked_words):
                continue
            categories_by_root[root].add(pos)
            root_ranks[root] = min(root_ranks.get(root, rank), rank)
            analyses_count += 1

    # Include vetted source lemmas and seed/place components even if the analyzer
    # does not recognize them; they remain flat entries and add no runtime logic.
    lemma_ranks = dict(source_ranks)
    for root, rank in root_ranks.items():
        lemma_ranks[root] = min(lemma_ranks.get(root, rank), rank)

    nouns = sorted(root for root, tags in categories_by_root.items() if "N" in tags)
    adjectives = sorted(root for root, tags in categories_by_root.items() if "Adj" in tags)
    verbs = sorted(root for root, tags in categories_by_root.items() if "V" in tags)
    # Retain all accepted TRmorph roots of these parts of speech, including stems
    # whose frequent inflected form was not in the frequency snapshot.
    for root in lexicon_roots:
        classes = _lexicon_classes.get(root, set())
        if any(value.startswith("N") for value in classes) and root not in nouns:
            nouns.append(root)
        if any(value.startswith("Adj") for value in classes) and root not in adjectives:
            adjectives.append(root)
        if any(value.startswith("V") for value in classes) and root not in verbs:
            verbs.append(root)
    for root in nouns + adjectives + verbs:
        lemma_ranks.setdefault(root, source_ranks.get(root, base_rank))

    suggestions = dict(source_ranks)
    queries: dict[tuple[str, bool], tuple[str, int, bool]] = {}
    rank_by_root = dict(source_ranks)
    for root, rank in root_ranks.items():
        rank_by_root[root] = min(rank_by_root.get(root, rank), rank)
    add_nominal_queries(queries, nouns, rank_by_root, "N", blocked_words)
    add_nominal_queries(queries, adjectives, rank_by_root, "Adj", blocked_words)
    make_verb_queries(queries, verbs, rank_by_root, blocked_words)
    for root in sorted(proper_roots):
        title_root = turkish_title(root)
        rank = source_ranks.get(root, top_bucket + 1_000)
        for case in NOUN_CASE_TAGS:
            add_query(queries, title_root, f"<N:prop><{case}>", rank + 15, proper=True)

    query_rows = sorted(queries.values(), key=lambda item: (item[0], item[2]))
    generated_count = 0
    for (_query, rank, proper), outputs in zip(
        query_rows,
        run_flookup(flookup, fst_path, [row[0] for row in query_rows], generate=True),
    ):
        for output in outputs:
            if output == "+?":
                continue
            if proper:
                # TRmorph emits punctuation variants; retain the standard ASCII
                # apostrophe form for proper-name case suffixes only.
                if output.count("'") != 1 or any(mark in output for mark in "´ʼ’′"):
                    continue
                allow_apostrophe = True
            else:
                if "'" in output or any(mark in output for mark in "´ʼ’′"):
                    continue
                allow_apostrophe = False
            word = turkish_lower(output)
            if add_ranked_word(suggestions, word, rank, blocked_words, allow_apostrophe=allow_apostrophe):
                generated_count += 1

    sorted_lemmas = sorted(lemma_ranks, key=lambda word: (lemma_ranks[word], word))
    sorted_suggestions = sorted(suggestions, key=lambda word: (suggestions[word], word))
    write_lines(lemmas_path, sorted_lemmas)
    write_lines(suggestions_path, sorted_suggestions)
    exception_rows = write_exception_classes(exception_classes_path, exception_classes, blocked_words)
    return {
        "wordfreq_tokens": wordfreq_token_count,
        "lexicon_roots": len(lexicon_roots),
        "geonames_tokens": len(geonames_words),
        "proper_name_roots": len(proper_roots),
        "analyzer_analyses": analyses_count,
        "noun_roots": len(set(nouns)),
        "adjective_roots": len(set(adjectives)),
        "verb_roots": len(set(verbs)),
        "exception_class_rows": exception_rows,
        "generated_outputs_accepted": generated_count,
        "lemmas": len(sorted_lemmas),
        "suggestions": len(sorted_suggestions),
        "lemmas_bytes": lemmas_path.stat().st_size,
        "suggestions_bytes": suggestions_path.stat().st_size,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, help="Local pinned Wordfreq small_tr.msgpack.gz")
    parser.add_argument("--geonames-cities", type=Path, help="Local pinned GeoNames cities15000.zip")
    parser.add_argument("--trmorph-dir", type=Path, default=DEFAULT_TRMORPH_DIR)
    parser.add_argument("--flookup", default="flookup")
    parser.add_argument("--suggestions-output", type=Path, default=DATA_DIR / "turkish_suggestions_expanded.txt")
    parser.add_argument("--lemmas-output", type=Path, default=DATA_DIR / "turkish_lemmas_expanded.txt")
    parser.add_argument("--exception-classes-output", type=Path, default=DATA_DIR / "turkish_verb_exception_classes.tsv")
    args = parser.parse_args()

    fst_path = ensure_trmorph(args.trmorph_dir, args.flookup)
    with tempfile.TemporaryDirectory(prefix="yaman-turkish-vocabulary-") as temporary:
        temporary_dir = Path(temporary)
        source_path = args.source or (temporary_dir / "small_tr.msgpack.gz")
        geonames_path = args.geonames_cities or (temporary_dir / "cities15000.zip")
        if args.source is None:
            download_file(WORD_FREQ_URL, source_path)
        if args.geonames_cities is None:
            download_file(GEONAMES_CITIES_URL, geonames_path)
        stats = build(
            source_path,
            geonames_path,
            fst_path,
            args.suggestions_output,
            args.lemmas_output,
            args.exception_classes_output,
            flookup=args.flookup,
        )
    print(json.dumps(stats, sort_keys=True))
    return 0


if __name__ == "__main__":
    sys.exit(main())
