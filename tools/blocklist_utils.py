"""Whole-word filtering for private Arabic exclusions during lexicon generation.

The actual exclusion terms are read only from the project's local asset. They are
never returned in diagnostics or serialized to generator logs.
"""
from __future__ import annotations

import unicodedata
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BLOCKLIST_PATH = ROOT / "app/src/main/assets/arabic_word_exclusion.txt"


def _normalize(value: str) -> str:
    return unicodedata.normalize("NFC", "".join(value.split())).casefold()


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
