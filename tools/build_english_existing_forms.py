#!/usr/bin/env python3
"""Generate standard English forms only from entries in a pinned old asset.

WordNet must confirm the requested part of speech and lemma relationship.
Adverbs use explicit adjective pertainyms; additional adjectives use explicit
noun/verb derivational links. Wordfreq ranks candidates when available but is
not a vocabulary source or a hard frequency cutoff.
"""
from __future__ import annotations

import argparse
import csv
import gzip
import hashlib
import re
from pathlib import Path

import msgpack
import nltk
from lemminflect import getAllInflections
from nltk.corpus import wordnet as wn

try:
    from .blocklist_utils import is_excluded_word, load_blocked_fragment_keys, load_blocked_word_keys
except ImportError:
    from blocklist_utils import is_excluded_word, load_blocked_fragment_keys, load_blocked_word_keys

ROOT = Path(__file__).resolve().parents[1]
BASELINE_SHA256 = '57400d3e1e76e2dd4d1b91f72f43d5ef469105f70c3275851336f437ad3cc38f'
WORDFREQ_SHA256 = 'dffae8066b78dce0a6667cf5f58e567054f902674667090a7ac8a8a44628b05c'
WORD_RE = re.compile(r'^[a-z]{2,40}$')
WORDNET_NO_FREQUENCY = 800
CONFIGS = (
    ('v', 'VERB', ('VB', 'VBD', 'VBN', 'VBG', 'VBZ', 'VBP')),
    ('n', 'NOUN', ('NN', 'NNS')),
    ('a', 'ADJ', ('JJ', 'JJR', 'JJS')),
)
TSV_FIELDS = ('form', 'baseline_entry', 'lemma', 'part_of_speech', 'tag', 'wordfreq_bucket')
TAG_ORDER = {
    'VB': 0, 'VBD': 1, 'VBN': 2, 'VBG': 3, 'VBZ': 4, 'VBP': 5,
    'NN': 6, 'NNS': 7, 'JJ': 8, 'JJR': 9, 'JJS': 10,
    'DERIVED_ADJ': 11, 'ADVERB': 12,
}
Row = tuple[str, str, str, str, str, int]


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def generate(baseline_path: Path, frequency_path: Path) -> list[Row]:
    if sha256(baseline_path) != BASELINE_SHA256:
        raise ValueError('Baseline does not match the pinned existing English asset')
    if sha256(frequency_path) != WORDFREQ_SHA256:
        raise ValueError('Wordfreq input does not match the pinned snapshot')
    nltk.data.path.insert(0, str(Path.home() / '.nltk_data'))
    wn.ensure_loaded()
    words = baseline_path.read_text(encoding='utf-8').splitlines()
    baseline = set(words)
    if len(words) != len(baseline):
        raise ValueError('The pinned baseline must not contain duplicates')
    with gzip.open(frequency_path, 'rb') as source:
        buckets = msgpack.unpackb(source.read(), raw=False)
    if not isinstance(buckets, list) or len(buckets) < 2:
        raise ValueError('Unexpected Wordfreq format')
    frequency = {
        word: rank
        for rank, bucket in enumerate(buckets[1:])
        if isinstance(bucket, list)
        for word in bucket
        if isinstance(word, str) and WORD_RE.fullmatch(word)
    }
    blocked = load_blocked_word_keys()
    fragments = load_blocked_fragment_keys()
    accepted: dict[str, Row] = {}
    verb_lemmas: set[str] = set()

    def eligible(form: str) -> bool:
        return (
            WORD_RE.fullmatch(form) is not None
            and form not in baseline
            and not is_excluded_word(form, blocked, fragments)
        )

    def add(form: str, source: str, lemma: str, source_pos: str, tag: str) -> None:
        form = form.lower()
        if not eligible(form):
            return
        row: Row = (form, source.lower(), lemma.lower(), source_pos, tag, frequency.get(form, WORDNET_NO_FREQUENCY))
        previous = accepted.get(form)
        row_key = (row[5], TAG_ORDER.get(row[4], 99), row[1], row[2], row[3])
        previous_key = (
            previous[5], TAG_ORDER.get(previous[4], 99), previous[1], previous[2], previous[3]
        ) if previous else None
        if previous_key is None or row_key < previous_key:
            accepted[form] = row

    # Verbs (all standard forms), nouns (singular and plural), and adjectives
    # (positive, comparative, superlative), always tied to an old entry.
    for seed in sorted(words):
        if not WORD_RE.fullmatch(seed):
            continue
        for pos, upos, tags in CONFIGS:
            lemma = wn.morphy(seed, pos)
            if not lemma or not WORD_RE.fullmatch(lemma):
                continue
            forms = getAllInflections(lemma, upos=upos)
            allowable = {form.lower() for tag in tags for form in forms.get(tag, ())}
            if seed != lemma and seed not in allowable:
                continue
            if pos == 'v':
                verb_lemmas.add(lemma)
            for tag in tags:
                for raw_form in forms.get(tag, ()):
                    form = raw_form.lower()
                    if (
                        eligible(form)
                        and lemma in wn._morphy(form, pos)
                        and wn.synsets(form, pos=pos)
                    ):
                        add(form, seed, lemma, upos, tag)

    ranked_verbs = sorted(
        verb_lemmas,
        key=lambda item: (frequency.get(item, WORDNET_NO_FREQUENCY), item),
    )
    if len(ranked_verbs) > 2_000:
        cutoff = frequency.get(ranked_verbs[1_999], WORDNET_NO_FREQUENCY)
        priority_verbs = {
            item for item in ranked_verbs
            if frequency.get(item, WORDNET_NO_FREQUENCY) <= cutoff
        }
    else:
        priority_verbs = set(ranked_verbs)
    priority_verb_adjectives: dict[str, set[tuple[str, str]]] = {}

    # Adjectives directly derived from existing common nouns or verbs. Do not
    # generate from proper-name lemmas, compound spellings, or invented suffixes.
    for seed in sorted(words):
        if not WORD_RE.fullmatch(seed):
            continue
        for source_pos in ('n', 'v'):
            for synset in wn.synsets(seed, pos=source_pos):
                for source_lemma in synset.lemmas():
                    source_name = source_lemma.name()
                    if source_name != source_name.lower() or not WORD_RE.fullmatch(source_name):
                        continue
                    for derived in source_lemma.derivationally_related_forms():
                        if derived.synset().pos() != 'a':
                            continue
                        form = derived.name().lower()
                        if not WORD_RE.fullmatch(form) or not wn.synsets(form, pos=wn.ADJ):
                            continue
                        if source_pos == 'v' and source_name in priority_verbs:
                            priority_verb_adjectives.setdefault(form, set()).add((seed, source_name))
                        if eligible(form):
                            source_label = 'NOUN' if source_pos == 'n' else 'VERB'
                            add(form, seed, source_lemma.name(), source_label, 'DERIVED_ADJ')

    # Adverbs linked by WordNet to baseline adjectives or adjectives derived
    # from one of the highest-frequency existing verb lemmas.
    for synset in wn.all_synsets(wn.ADV):
        for adverb in synset.lemmas():
            form = adverb.name().lower()
            if not eligible(form):
                continue
            for adjective in sorted(adverb.pertainyms(), key=lambda item: item.name().lower()):
                seed = adjective.name().lower()
                if seed != adjective.name() or not wn.synsets(form, pos=wn.ADV):
                    continue
                if seed in baseline:
                    add(form, seed, seed, 'ADJ', 'ADVERB')
                    break
                sources = priority_verb_adjectives.get(seed)
                if sources:
                    source_entry, _verb_lemma = min(sources)
                    add(form, source_entry, seed, 'VERB', 'ADVERB')
                    break

    return sorted(accepted.values(), key=lambda row: (row[5], row[0]))


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--baseline', type=Path, required=True)
    parser.add_argument('--wordfreq', type=Path, required=True)
    parser.add_argument('--forms-output', type=Path, default=ROOT / 'tools/data/english_existing_word_forms.txt')
    parser.add_argument('--provenance-output', type=Path, default=ROOT / 'tools/data/english_existing_word_forms.tsv')
    args = parser.parse_args()
    candidates = generate(args.baseline, args.wordfreq)
    candidates_by_form = {row[0]: row for row in candidates}

    # Preserve every previously reviewed item and its exact ordering. New items
    # are appended by pinned Wordfreq rank, with WordNet-only items last.
    prior_forms: list[str] = []
    prior_rows: dict[str, Row] = {}
    if args.forms_output.exists() or args.provenance_output.exists():
        if not args.forms_output.is_file() or not args.provenance_output.is_file():
            raise ValueError('The forms review file and provenance must both exist or both be absent')
        prior_forms = args.forms_output.read_text(encoding='utf-8').splitlines()
        with args.provenance_output.open(encoding='utf-8', newline='') as source:
            reader = csv.DictReader(source, delimiter='\t')
            if tuple(reader.fieldnames or ()) != TSV_FIELDS:
                raise ValueError('Unexpected provenance columns')
            for row in reader:
                form = row['form']
                prior_rows[form] = (
                    form, row['baseline_entry'], row['lemma'], row['part_of_speech'],
                    row['tag'], int(row['wordfreq_bucket']),
                )
        if len(prior_forms) != len(set(prior_forms)) or prior_forms != list(prior_rows):
            raise ValueError('Existing review forms and provenance do not match in order')
        baseline = set(args.baseline.read_text(encoding='utf-8').splitlines())
        for form, row in prior_rows.items():
            if row[1] not in baseline or form in baseline or form not in candidates_by_form:
                raise ValueError(f'Existing reviewed form is not reproducible from the pinned baseline: {form}')

    new_rows = [row for row in candidates if row[0] not in prior_rows]
    rows = [prior_rows[form] for form in prior_forms] + new_rows
    args.forms_output.parent.mkdir(parents=True, exist_ok=True)
    args.provenance_output.parent.mkdir(parents=True, exist_ok=True)
    args.forms_output.write_text(''.join(row[0] + '\n' for row in rows), encoding='utf-8')
    with args.provenance_output.open('w', encoding='utf-8', newline='') as output:
        writer = csv.writer(output, delimiter='\t', lineterminator='\n')
        writer.writerow(TSV_FIELDS)
        writer.writerows(rows)
    print(
        f'Forms in review file: {len(rows)}; preserved prior entries: {len(prior_forms)}; '
        f'appended newly verified forms: {len(new_rows)}.'
    )


if __name__ == '__main__':
    main()
