"""Whole-word filtering for private Arabic exclusions during lexicon generation.

The actual exclusion terms are read only from the project's local asset. They are
never returned in diagnostics or serialized to generator logs. Matching ignores
combining diacritics only and never applies substring or fragment rules.
"""
from __future__ import annotations

import unicodedata
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BLOCKLIST_PATH = ROOT / "app/src/main/assets/arabic_word_exclusion.txt"


def _normalize(value: str) -> str:
    normalized = unicodedata.normalize("NFC", value)
    return "".join(
        char for char in normalized
        if unicodedata.category(char) not in {"Mn", "Mc", "Me"}
    )


def load_blocked_word_keys(path: Path = BLOCKLIST_PATH) -> set[str]:
    """Read complete-word exclusions and only authorized final ة→ه variants."""
    blocked: set[str] = set()
    for line in path.read_text(encoding="utf-8").splitlines():
        word = _normalize(line.strip())
        if not word:
            continue
        blocked.add(word)
        if word.endswith("ة"):
            blocked.add(word[:-1] + "ه")
    return blocked


def is_blocklisted_word(word: str, blocked: set[str] | None = None) -> bool:
    """Match one complete token, ignoring combining diacritics only."""
    keys = load_blocked_word_keys() if blocked is None else blocked
    return _normalize(word) in keys


def is_excluded_word(word: str, blocked_words: set[str] | None = None) -> bool:
    """Compatibility alias for exact whole-word filtering; no fragment matching."""
    return is_blocklisted_word(word, blocked_words)
