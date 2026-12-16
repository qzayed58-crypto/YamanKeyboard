#!/usr/bin/env python3
"""Build the single prebuilt Arabic suggestion pool asset.

The pool is the exact runtime merge SuggestionEngine used to do at every
start, done once here instead: main dictionary (rank order), then corpus
words, then dialect phrase seed words, then novel shard words, deduped
identity-normalized (hamza/alef-maksura/diacritics), earliest wins.
Classification of sources lives only in this comment; the asset is one list.

Blocked/excluded words are NOT handled here: the runtime still applies
SharedSuggestionPolicy/ArabicWordExclusionPolicy when reading the pool,
exactly as it did for each source asset, so blocked words never surface.

Run after any source asset changes:
    python3 tools/build_arabic_suggestion_pool.py
"""
import gzip
import re
import unicodedata
from pathlib import Path

ASSETS = Path(__file__).resolve().parent.parent / "app/src/main/assets"
POOL = ASSETS / "suggestion_words_ar_pool.txt"
WORD = re.compile(r"[^\W\d_][\w\u064b-\u065f\u0670]*", re.UNICODE)
HEADER = re.compile(r"^\s*\d+\.\s*اللهجة\s*(.+?)\s*\(.*$")


def identity(word: str) -> str:
    out = []
    for ch in word.lower():
        if ch == "ـ" or unicodedata.category(ch) in ("Mn", "Mc", "Me"):
            continue
        out.append("ا" if ch in "أإآٱ" else "ي" if ch == "ى" else ch)
    return "".join(out)


def is_arabic_word(word: str) -> bool:
    return bool(word) and len(word) <= 40 and all(
        "؀" <= ch <= "ۿ" for ch in word
    ) and any(ch.isalpha() for ch in word)


# Double-conjunction artifacts (user-ordered deletion, 2026-12-16): forms
# where و was prefixed to an already و-prefixed clitic form, e.g. ووتناول
# (و + وتناول). Three consecutive و never exist at a word's start (user
# rule): any ووو… form is an artifact. Legitimate maximum is two:
# و + original-و words (ووزير، ووطن، وواصل، ووجود) are kept.
# ونادي is deleted by name at the user's order (اصلها نادي).
DOUBLE_CLITIC_ARTIFACTS = {"ونادي", "ووتناول", "وومشيت", "ووخطي", "ووبسسس", "ووتوصيله"}


def is_double_clitic_artifact(word: str) -> bool:
    return word.startswith("ووو") or word in DOUBLE_CLITIC_ARTIFACTS


def read_lines(path: Path):
    return [line.strip() for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]


def dialect_seed_words():
    dialect = ""
    seeds = []
    for raw in (ASSETS / "arabic_dialect_phrases.txt").read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        header = HEADER.match(line)
        if header:
            dialect = header.group(1).strip()
            continue
        if not dialect or not line or line.startswith(("#", "=")):
            continue
        words = [w.lower() for w in WORD.findall(line)]
        if not 3 <= len(words) <= 9 or not all(is_arabic_word(w) for w in words):
            continue
        seeds.extend(words)
    return seeds


def novel_words():
    words = []
    for directory in ("one", "two"):
        for shard in sorted((ASSETS / "novel_words_ar" / directory).glob("*.txt.gz")):
            with gzip.open(shard, "rt", encoding="utf-8") as handle:
                words.extend(line.strip() for line in handle if line.strip())
    return words


# ال-function (2026-12-16): ال is an operator over nouns, not stored per
# word. A stored ال form whose bare noun exists is deleted from the pool
# (the function generates it); ال لازمة/أصلية and proper names stay, and
# ambiguous forms (no bare noun) stay stored for user review. A final ه
# after ال is ة (السلامه -> السلامة): a pronoun cannot follow ال, except
# root-ه words (الوجه، الفقه، المياه، الله).
AL_KEEP = {
    "الذي", "التي", "الذين", "اللاتي", "اللواتي", "اللذان", "الآن", "الله",
    "اللهم", "الحمدلله", "السعودية", "الرياض", "اليمن", "الشام", "العراق",
    "الحجاز", "الخليج", "المغرب", "الجزائر", "السودان", "الصومال", "الأردن",
    "الكويت", "البحرين", "الإمارات", "القاهرة", "القدس", "المدينة", "الدمام",
    "القصيم", "الأحساء", "المكلا", "الحديدة", "الطائف", "الخبر", "الشرقية",
    "الغربية", "الشمالية", "الجنوبية", "العربية", "الإسلامية", "البرتغال",
    "القطيف", "المحويت", "الضالع", "المنيا", "الإكوادور", "الدنمارك",
    "المريخ", "الأطلسي", "الأهرام", "الباحة",
}
AL_ROOT_HA = {
    "الله", "الحمدلله", "والله", "والدته", "والداه", "الوجه", "والوجه",
    "الفقه", "والفقه", "المياه", "والمياه", "الفواكه", "والفواكه",
    "التنويه", "التشبيه", "التوجيه", "والتوجيه", "التوجه", "والتوجه",
    "الكاراتيه", "الشاليه", "اليه", "التنزه", "الترفه", "المألوه", "النه",
    "الفه", "البوه", "الخوه", "اللثه",
}


def al_generated_form(word: str, bare_identities: set) -> bool:
    return (
        word.startswith("ال")
        and identity(word) not in {identity(w) for w in AL_KEEP}
        and identity(word[2:]) in bare_identities
    )


def al_ha_to_ta(word: str) -> str:
    if (word.startswith("ال") or word.startswith("وال")) and word.endswith("ه") \
            and word not in AL_ROOT_HA:
        return word[:-1] + "ة"
    return word


def main():
    sources = [
        read_lines(ASSETS / "suggestion_words_ar.txt"),
        read_lines(ASSETS / "suggestion_words_ar_corpus.txt"),
        dialect_seed_words(),
        novel_words(),
    ]
    bare_identities = {
        identity(word.strip()) for source in sources for word in source if word.strip()
    }
    seen = set()
    pool = []
    for source in sources:
        for word in source:
            word = al_ha_to_ta(word.strip())
            if not is_arabic_word(word) or is_double_clitic_artifact(word):
                continue
            if al_generated_form(word, bare_identities):
                continue
            key = identity(word)
            if key in seen:
                continue
            seen.add(key)
            pool.append(word)
    POOL.write_text("\n".join(pool) + "\n", encoding="utf-8")
    print(f"pool words: {len(pool)} -> {POOL}")


if __name__ == "__main__":
    main()
