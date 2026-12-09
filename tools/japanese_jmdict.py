#!/usr/bin/env python3
"""Small streaming reader for the official JMdict_e XML and its embedded DTD."""
from __future__ import annotations

import gzip
import io
import re
import unicodedata
import xml.etree.ElementTree as ET
from dataclasses import dataclass, field
from typing import BinaryIO, Iterator

XML_LANG = "{http://www.w3.org/XML/1998/namespace}lang"
_ENTITY_RE = re.compile(rb"<!ENTITY\s+([A-Za-z0-9_-]+)\s+([\"'])(.*?)\2\s*>", re.S)
_WHITESPACE_RE = re.compile(r"\s+")

# These are entity abbreviations defined by JMdict's DTD. They are retained as
# the canonical POS labels after mapping the expanded DTD text back to a code.
_POS_SIMPLE = {
    "adv", "adv-to", "aux", "aux-adj", "aux-v", "conj", "cop", "ctr",
    "exp", "int", "num", "pn", "pref", "prt", "suf", "unc",
}
_PHRASE_ONLY_MISC = {"id", "proverb", "yoji"}
_PRIORITY_ORDER = {
    "news1": 0, "ichi1": 1, "spec1": 2, "gai1": 3,
    "news2": 4, "ichi2": 5, "spec2": 6, "gai2": 7,
}


def _is_han(char: str) -> bool:
    code = ord(char)
    return 0x3400 <= code <= 0x4DBF or 0x4E00 <= code <= 0x9FFF or 0xF900 <= code <= 0xFAFF or 0x20000 <= code <= 0x323AF


def _is_hiragana(char: str) -> bool:
    code = ord(char)
    return 0x3041 <= code <= 0x3096 or code in (0x309D, 0x309E)


def _is_katakana(char: str) -> bool:
    code = ord(char)
    return 0x30A1 <= code <= 0x30FA or 0x30FD <= code <= 0x30FE or 0x31F0 <= code <= 0x31FF


def valid_japanese_word(word: str, max_codepoints: int = 40) -> bool:
    word = unicodedata.normalize("NFC", word.strip())
    if not word or len(word) > max_codepoints:
        return False
    has_letter = False
    for char in word:
        if _is_han(char) or _is_hiragana(char) or _is_katakana(char) or char == "々":
            has_letter = True
        elif char == "ー" or unicodedata.category(char) in ("Mn", "Mc"):
            continue
        else:
            return False
    return has_letter


def katakana_to_hiragana(value: str) -> str:
    value = unicodedata.normalize("NFKC", value.strip())
    out: list[str] = []
    for char in value:
        code = ord(char)
        if 0x30A1 <= code <= 0x30F6:
            out.append(chr(code - 0x60))
        elif char == "ヷ":
            out.append("わ\u3099")
        elif char == "ヸ":
            out.append("ゐ\u3099")
        elif char == "ヹ":
            out.append("ゑ\u3099")
        elif char == "ヺ":
            out.append("を\u3099")
        elif char == "ヽ":
            out.append("ゝ")
        elif char == "ヾ":
            out.append("ゞ")
        else:
            out.append(char)
    return unicodedata.normalize("NFC", "".join(out))


def valid_japanese_reading(reading: str, max_codepoints: int = 40) -> bool:
    value = katakana_to_hiragana(reading)
    if not value or len(value) > max_codepoints:
        return False
    has_kana = False
    for char in value:
        if _is_hiragana(char):
            has_kana = True
        elif char == "ー" or unicodedata.category(char) in ("Mn", "Mc"):
            continue
        else:
            return False
    return has_kana


def _open_xml(source: bytes) -> BinaryIO:
    if source.startswith(b"\x1f\x8b"):
        return gzip.GzipFile(fileobj=io.BytesIO(source), mode="rb")
    return io.BytesIO(source)


def _internal_entities(source: bytes) -> dict[str, str]:
    with _open_xml(source) as stream:
        header = bytearray()
        while True:
            line = stream.readline()
            if not line:
                raise ValueError("JMdict XML has no complete internal DTD subset")
            header.extend(line)
            if b"]>" in line:
                break
            if len(header) > 2_000_000:
                raise ValueError("JMdict internal DTD header is unexpectedly large")
    entities: dict[str, str] = {}
    for match in _ENTITY_RE.finditer(header):
        name = match.group(1).decode("ascii")
        value = match.group(3).decode("utf-8").strip()
        entities[name] = value
    if not entities:
        raise ValueError("JMdict internal DTD contains no entity declarations")
    return entities


def _normalize_description(value: str) -> str:
    return _WHITESPACE_RE.sub(" ", value.strip())


def _pos_codes(entities: dict[str, str]) -> set[str]:
    codes = set(_POS_SIMPLE)
    for code, description in entities.items():
        lower = description.lower()
        if code.startswith("v") and "verb" in lower:
            codes.add(code)
        elif code.startswith("adj-") and "adjective" in lower:
            codes.add(code)
        elif code.startswith("n") and "noun" in lower:
            codes.add(code)
    return codes


def _codes_by_description(entities: dict[str, str]) -> dict[str, str]:
    # POS descriptions are unique in the DTD. Keep the lexicographically first
    # alias in the rare case another category reuses a description.
    result: dict[str, str] = {}
    for code, description in sorted(entities.items()):
        result.setdefault(_normalize_description(description), code)
    return result


def _text(element: ET.Element | None) -> str:
    return unicodedata.normalize("NFC", "".join(element.itertext()).strip()) if element is not None else ""


def _children_text(parent: ET.Element, name: str) -> list[str]:
    return [_text(child) for child in parent.findall(name) if _text(child)]


def _sense_applies(sense: ET.Element, reading: str, word: str) -> bool:
    restricted_words = set(_children_text(sense, "stagk"))
    restricted_readings = set(_children_text(sense, "stagr"))
    return (not restricted_words or word in restricted_words) and (not restricted_readings or reading in restricted_readings)


def _priority(tags: tuple[str, ...] | list[str]) -> int:
    return min((_PRIORITY_ORDER.get(tag, 20) for tag in tags), default=30)


@dataclass(frozen=True)
class JmdictPair:
    reading: str
    word: str
    source_order: int
    priority_rank: int
    pos_tags: frozenset[str]
    fields: frozenset[str]
    misc_tags: frozenset[str]
    glosses: tuple[str, ...] = ()
    colloquial_only: bool = False
    common_reading: bool = False
    common_surface: bool = False


@dataclass
class _MutablePair:
    reading: str
    word: str
    source_order: int
    priority_rank: int
    pos_tags: set[str] = field(default_factory=set)
    fields: set[str] = field(default_factory=set)
    misc_tags: set[str] = field(default_factory=set)
    glosses: list[str] = field(default_factory=list)
    has_non_colloquial_sense: bool = False
    has_colloquial_sense: bool = False
    common_reading: bool = False
    common_surface: bool = False


def parse_jmdict_pairs(source: bytes, *, include_noncommon: bool = True) -> list[JmdictPair]:
    """Return valid source-scoped reading/surface pairs from JMdict_e.

    When include_noncommon is true, all orthographic forms allowed by each
    reading are returned with priority flags. The pack builder uses those flags,
    Wordfreq and NINJAL membership to select a deterministic common subset.
    Glosses are transient classification data and are not serialized.
    """
    if source.lstrip().startswith(b"{"):
        raise ValueError("parse_jmdict_pairs expects official JMdict XML, not derived JSON")
    entities = _internal_entities(source)
    description_to_code = _codes_by_description(entities)
    pos_codes = _pos_codes(entities)
    pairs: dict[tuple[str, str], _MutablePair] = {}
    source_order = 0

    with _open_xml(source) as stream:
        for _event, entry in ET.iterparse(stream, events=("end",)):
            if entry.tag != "entry":
                continue
            k_forms: list[tuple[str, tuple[str, ...]]] = []
            for k_ele in entry.findall("k_ele"):
                word = _text(k_ele.find("keb"))
                if word and valid_japanese_word(word):
                    k_forms.append((word, tuple(_children_text(k_ele, "ke_pri"))))
            r_forms: list[tuple[str, tuple[str, ...], tuple[str, ...], bool]] = []
            for r_ele in entry.findall("r_ele"):
                reading_raw = _text(r_ele.find("reb"))
                reading = katakana_to_hiragana(reading_raw)
                if valid_japanese_reading(reading):
                    r_forms.append((reading, tuple(_children_text(r_ele, "re_pri")), tuple(_children_text(r_ele, "re_restr")), r_ele.find("re_nokanji") is not None))

            senses = entry.findall("sense")
            for reading, reading_pri, restrictions, no_kanji in r_forms:
                if no_kanji or not k_forms:
                    surfaces = [(reading, ())]
                else:
                    allowed = [(word, pri) for word, pri in k_forms if not restrictions or word in restrictions]
                    if include_noncommon:
                        surfaces = allowed
                    else:
                        surfaces = [(word, pri) for word, pri in allowed if pri]
                        if not surfaces and reading_pri:
                            surfaces = [(reading, ())]
                if not include_noncommon and not reading_pri:
                    continue
                for word, word_pri in surfaces:
                    if not valid_japanese_word(word):
                        continue
                    scoped = [sense for sense in senses if _sense_applies(sense, reading, word)]
                    usable_senses: list[tuple[ET.Element, set[str], set[str]]] = []
                    for sense in scoped:
                        misc_codes = {
                            description_to_code.get(_normalize_description(_text(item)), _text(item))
                            for item in sense.findall("misc") if _text(item)
                        }
                        sense_pos = {
                            description_to_code.get(_normalize_description(_text(item)), _text(item))
                            for item in sense.findall("pos") if _text(item)
                        }
                        phrase_only = bool(misc_codes & _PHRASE_ONLY_MISC) or ("exp" in sense_pos and not (sense_pos - {"exp"}))
                        if not phrase_only:
                            usable_senses.append((sense, misc_codes, sense_pos))
                    if not usable_senses:
                        continue
                    key = (reading, word)
                    rank = min(_priority(reading_pri), _priority(word_pri))
                    target = pairs.get(key)
                    if target is None:
                        target = _MutablePair(reading, word, source_order, rank)
                        pairs[key] = target
                    else:
                        target.source_order = min(target.source_order, source_order)
                        target.priority_rank = min(target.priority_rank, rank)
                    target.common_reading |= bool(reading_pri)
                    target.common_surface |= bool(word_pri)
                    for sense, misc_codes, sense_pos in usable_senses:
                        target.misc_tags.update(misc_codes)
                        target.pos_tags.update(code for code in sense_pos if code in pos_codes)
                        target.fields.update(
                            description_to_code.get(_normalize_description(_text(item)), _text(item))
                            for item in sense.findall("field") if _text(item)
                        )
                        colloquial = "col" in misc_codes
                        target.has_colloquial_sense |= colloquial
                        target.has_non_colloquial_sense |= not colloquial
                        target.glosses.extend(
                            _text(gloss) for gloss in sense.findall("gloss")
                            if _text(gloss) and gloss.attrib.get(XML_LANG, "eng") == "eng"
                        )
            entry.clear()
            source_order += 1

    return [
        JmdictPair(
            reading=item.reading,
            word=item.word,
            source_order=item.source_order,
            priority_rank=item.priority_rank,
            pos_tags=frozenset(item.pos_tags),
            fields=frozenset(item.fields),
            misc_tags=frozenset(item.misc_tags),
            glosses=tuple(dict.fromkeys(item.glosses)),
            colloquial_only=item.has_colloquial_sense and not item.has_non_colloquial_sense,
            common_reading=item.common_reading,
            common_surface=item.common_surface,
        )
        for item in pairs.values()
    ]


def pos_by_pair_from_jmdict(source: bytes) -> dict[tuple[str, str], set[str]]:
    return {(pair.reading, pair.word): set(pair.pos_tags) for pair in parse_jmdict_pairs(source, include_noncommon=True)}


def nfc(value: str) -> str:
    return unicodedata.normalize("NFC", value.strip())
