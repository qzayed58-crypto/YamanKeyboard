"""Whole-word filtering for private Arabic exclusions during lexicon generation.

The actual exclusion terms are read only from the project's local asset. They are
never returned in diagnostics or serialized to generator logs.
"""
from __future__ import annotations

import unicodedata
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BLOCKLIST_PATH = ROOT / "app/src/main/assets/arabic_word_exclusion.txt"
FRAGMENT_BLOCKLIST_PATH = ROOT / "app/src/main/assets/arabic_word_exclusion_fragments.txt"


def _normalize(value: str) -> str:
    folded = unicodedata.normalize("NFC", "".join(value.split())).casefold()
    replacements = str.maketrans({"أ": "ا", "إ": "ا", "آ": "ا", "ٱ": "ا", "ى": "ي"})
    return "".join(
        char for char in folded.translate(replacements)
        if char != "ـ" and unicodedata.category(char) not in {"Mn", "Mc", "Me"}
    )


def load_blocked_word_keys(path: Path = BLOCKLIST_PATH) -> set[str]:
    """Read full-word exclusions and the user-requested ة→ه spelling variants."""
    blocked: set[str] = set()
    for line in path.read_text(encoding="utf-8").splitlines():
        word = _normalize(line)
        if not word:
            continue
        blocked.add(word)
        if word.endswith("ة"):
            blocked.add(word[:-1] + "ه")
    return blocked


def is_blocklisted_word(word: str, blocked: set[str] | None = None) -> bool:
    """Match one complete lexicon entry, never a substring of another word."""
    keys = load_blocked_word_keys() if blocked is None else blocked
    return _normalize(word) in keys


def load_blocked_fragment_keys(path: Path = FRAGMENT_BLOCKLIST_PATH) -> set[str]:
    """Read local letter-sequence exclusions, including requested ة→ه variants."""
    fragments: set[str] = set()
    for line in path.read_text(encoding="utf-8").splitlines():
        fragment = _normalize(line)
        if not fragment:
            continue
        fragments.add(fragment)
        if fragment.endswith("ة"):
            fragments.add(fragment[:-1] + "ه")
    return fragments


def contains_blocked_fragment(word: str, fragments: set[str] | None = None) -> bool:
    """Match a configured letter sequence anywhere inside one candidate word."""
    keys = load_blocked_fragment_keys() if fragments is None else fragments
    normalized = _normalize(word)
    return any(fragment in normalized for fragment in keys)


def is_excluded_word(
    word: str,
    blocked_words: set[str] | None = None,
    blocked_fragments: set[str] | None = None,
) -> bool:
    """Apply whole-word exclusions and the separate in-word sequence filter."""
    return is_blocklisted_word(word, blocked_words) or contains_blocked_fragment(word, blocked_fragments)
