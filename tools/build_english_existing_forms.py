#!/usr/bin/env python3
"""Generate only attested forms of entries in the pinned existing English asset.

The input is the exact pre-change suggestion_words.txt, supplied separately so
that regenerating never treats an earlier addition as a new vocabulary seed.
Wordfreq supplies an occurrence check; it is not a source of vocabulary seeds.
Requires WordNet and the versions documented in VOCABULARY_SOURCES.md.
"""
from __future__ import annotations

import argparse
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
CONFIGS = (
    ('v', 'VERB', ('VB', 'VBD', 'VBN', 'VBG', 'VBZ', 'VBP')),
    ('n', 'NOUN', ('NN', 'NNS')),
    ('a', 'ADJ', ('JJ', 'JJR', 'JJS')),
)


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def generate(baseline_path: Path, frequency_path: Path) -> list[tuple[str, str, str, str, str, int]]:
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
    accepted: dict[str, tuple[str, str, str, str, str, int]] = {}

    def eligible(form: str) -> bool:
        return (
            WORD_RE.fullmatch(form) is not None
            and form not in baseline and form not in accepted
            and form in frequency
            and not is_excluded_word(form, blocked, fragments)
        )

    for seed in words:
        if not WORD_RE.fullmatch(seed):
            continue
        for pos, upos, tags in CONFIGS:
            lemma = wn.morphy(seed, pos)
            if not lemma or not WORD_RE.fullmatch(lemma):
                continue
            forms = getAllInflections(lemma, upos=upos)
            all_forms = {form.lower() for tag in tags for form in forms.get(tag, ())}
            # An inflected seed must itself be confirmed in this exact family;
            # this prevents unrelated WordNet lemmatization from expanding it.
            if seed != lemma and seed not in all_forms:
                continue
            for tag in tags:
                for raw_form in forms.get(tag, ()):
                    form = raw_form.lower()
                    if eligible(form) and lemma in wn._morphy(form, pos):
                        accepted[form] = (form, seed, lemma, upos, tag, frequency[form])

    # WordNet explicitly links adverb lemmas back to their source adjective.
    # Do not manufacture an '-ly' spelling or derive from a non-baseline word.
    for synset in wn.all_synsets('r'):
        for adverb in synset.lemmas():
            form = adverb.name().lower()
            if not eligible(form):
                continue
            for adjective in adverb.pertainyms():
                seed = adjective.name().lower()
                if seed in baseline:
                    accepted[form] = (form, seed, seed, 'ADJ', 'ADVERB', frequency[form])
                    break
    return sorted(accepted.values(), key=lambda row: (row[5], row[0]))


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--baseline', type=Path, required=True)
    parser.add_argument('--wordfreq', type=Path, required=True)
    parser.add_argument('--forms-output', type=Path, default=ROOT / 'tools/data/english_existing_word_forms.txt')
    parser.add_argument('--provenance-output', type=Path, default=ROOT / 'tools/data/english_existing_word_forms.tsv')
    args = parser.parse_args()
    rows = generate(args.baseline, args.wordfreq)
    args.forms_output.write_text(''.join(row[0] + '\n' for row in rows), encoding='utf-8')
    args.provenance_output.write_text(
        'form\tbaseline_entry\tlemma\tpart_of_speech\ttag\twordfreq_bucket\n'
        + ''.join('\t'.join(map(str, row)) + '\n' for row in rows), encoding='utf-8'
    )
    print(f'Generated {len(rows)} attested forms linked to the pinned existing vocabulary.')


if __name__ == '__main__':
    main()
