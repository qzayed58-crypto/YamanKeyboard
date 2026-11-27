#!/usr/bin/env python3
"""Build a compact, article-derived Arabic suggestion expansion.

The script reads public RSS feeds and, when robots.txt permits, linked article
pages. Article text is processed in memory only; outputs contain unique word
forms, source counts, and feed URLs, never article passages or titles.
"""
from __future__ import annotations

import argparse
from collections import Counter, defaultdict
from datetime import datetime, timezone
import gzip
import html
import json
import re
import sys
import time
import unicodedata
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.parse import parse_qsl, urlencode, urlparse, urlunparse
from urllib.request import Request, urlopen
import xml.etree.ElementTree as ET

from bs4 import BeautifulSoup

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
DATA = ROOT / "tools/data"
USER_AGENT = "Mozilla/5.0 (compatible; YamanKeyboardVocabularyResearch/1.0)"
ARABIC_RE = re.compile(r"[\u0621-\u063a\u0641-\u064a\u066e-\u06d3\u06fa-\u06fc\u0750-\u077f\u08a0-\u08ff]+")
MAX_RESPONSE_BYTES = 4_000_000
PAUSE_SECONDS = 0.18

# Feeds are selected for general contemporary reporting and a spread of topics
# and regions. Every feed and article URL is checked against its site's robots.txt.
SOURCES = (
    ("aljazeera-ar", "الجزيرة نت", "aljazeera.net", "www.aljazeera.net", "https://www.aljazeera.net/rss"),
    ("skynews-ar", "سكاي نيوز عربية", "skynewsarabia.com", "www.skynewsarabia.com", "https://www.skynewsarabia.com/rss.xml"),
    ("bbc-ar", "بي بي سي عربي", "bbc.com", "feeds.bbci.co.uk", "https://feeds.bbci.co.uk/arabic/rss.xml"),
    ("masry-alyoum", "المصري اليوم", "almasryalyoum.com", "www.almasryalyoum.com", "https://www.almasryalyoum.com/rss/rssfeed"),
    ("almodon", "المدن", "almodon.com", "www.almodon.com", "https://www.almodon.com/rss"),
    ("france24-ar", "فرانس 24 عربي", "france24.com", "www.france24.com", "https://www.france24.com/ar/rss"),
    ("dw-ar", "دويتشه فيله عربي", "dw.com", "rss.dw.com", "https://rss.dw.com/xml/rss-ar-all"),
    ("aswat24", "أصوات 24", "aswat24.com", "aswat24.com", "https://aswat24.com/feed/"),
    ("anadolu-ar", "الأناضول عربي", "aa.com.tr", "www.aa.com.tr", "https://www.aa.com.tr/ar/rss/default?cat=guncel"),
    ("aawsat", "الشرق الأوسط", "aawsat.com", "aawsat.com", "https://aawsat.com/feed"),
    ("alarabiya", "العربية.نت", "alarabiya.net", "www.alarabiya.net", "https://www.alarabiya.net/feed/rss2/ar.xml"),
    ("hespress", "هسبريس", "hespress.com", "www.hespress.com", "https://www.hespress.com/feed"),
    ("echorouk", "الشروق أونلاين", "echoroukonline.com", "www.echoroukonline.com", "https://www.echoroukonline.com/feed"),
    ("alyaum", "صحيفة اليوم", "alyaum.com", "www.alyaum.com", "https://www.alyaum.com/rssFeed/1005"),
    ("uae24", "24 الإماراتية", "24.ae", "24.ae", "https://24.ae/rss.aspx"),
    ("okaz", "عكاظ", "okaz.com.sa", "www.okaz.com.sa", "https://www.okaz.com.sa/rssFeed/0"),
    ("alsumaria", "السومرية نيوز", "alsumaria.tv", "www.alsumaria.tv", "https://www.alsumaria.tv/Rss/iraq-latest-news/ar"),
    ("elsharkonline", "الشرق اللبنانية", "elsharkonline.com", "www.elsharkonline.com", "https://www.elsharkonline.com/feed/"),
    ("alwatan-bh", "الوطن البحرينية", "alwatannews.net", "alwatannews.net", "https://alwatannews.net/rssFeed/0"),
)
_ROBOTS_CACHE: dict[str, tuple[object | None, bool]] = {}
PRIORITY_FORMS = ("الأيام",)


def normalize_suggestion(value: str) -> str:
    """Mirror normalizeArabicSuggestionPrefix() in SuggestionEngine.kt."""
    out: list[str] = []
    for char in value.lower():
        if char == "ـ" or unicodedata.category(char).startswith("M"):
            continue
        if char in "أإآٱ":
            out.append("ا")
        elif char == "ى":
            out.append("ي")
        else:
            out.append(char)
    return "".join(out)


def clean_surface(value: str) -> str:
    """Drop marks and tatweel while preserving the observed written spelling."""
    value = unicodedata.normalize("NFC", value.strip())
    return "".join(
        char for char in value
        if char != "ـ" and not unicodedata.category(char).startswith("M")
    )


def is_arabic_word(value: str) -> bool:
    letters = [char for char in value if unicodedata.category(char).startswith("L")]
    return (
        2 <= len(letters) <= 30
        and len(letters) == len(value)
        and all(unicodedata.name(char, "").startswith("ARABIC") for char in letters)
    )


def fetch_bytes(url: str) -> bytes:
    request = Request(url, headers={"User-Agent": USER_AGENT, "Accept": "application/rss+xml, application/atom+xml, text/html, */*"})
    with urlopen(request, timeout=20) as response:
        return response.read(MAX_RESPONSE_BYTES)


def robots_parser(source_host: str) -> tuple[object | None, bool]:
    """Return the robots parser and whether its policy was successfully checked."""
    source_host = source_host.lower()
    if source_host in _ROBOTS_CACHE:
        return _ROBOTS_CACHE[source_host]
    robots_url = f"https://{source_host}/robots.txt"
    try:
        raw = fetch_bytes(robots_url)
        parser = __import__("urllib.robotparser", fromlist=["RobotFileParser"]).RobotFileParser()
        parser.set_url(robots_url)
        parser.parse(raw.decode("utf-8", "replace").splitlines())
        result = (parser, True)
    except (HTTPError, URLError, TimeoutError, OSError, ValueError):
        result = (None, False)
    _ROBOTS_CACHE[source_host] = result
    return result


def is_allowed(parser: object | None, checked: bool, url: str) -> bool:
    return bool(checked and parser is not None and parser.can_fetch(USER_AGENT, url))


def crawl_delay_seconds(parser: object | None, checked: bool) -> float:
    if not checked or parser is None:
        return PAUSE_SECONDS
    delay = getattr(parser, "crawl_delay", lambda _agent: None)(USER_AGENT)
    return max(PAUSE_SECONDS, float(delay or 0.0))


def local_name(tag: str) -> str:
    return tag.rsplit("}", 1)[-1].split(":")[-1].lower()


def entry_link(entry: ET.Element) -> str:
    for node in entry.iter():
        if local_name(node.tag) == "link":
            href = node.attrib.get("href", "").strip()
            if href and node.attrib.get("rel", "alternate") == "alternate":
                return href
            if (node.text or "").strip():
                return (node.text or "").strip()
    return ""


def entry_text(entry: ET.Element) -> str:
    bits: list[str] = []
    allowed = {"title", "description", "encoded", "summary", "content"}
    for node in entry.iter():
        if local_name(node.tag) in allowed:
            text = " ".join(part.strip() for part in node.itertext() if part.strip())
            if text:
                bits.append(text)
    return BeautifulSoup(html.unescape(" ".join(bits)), "html.parser").get_text(" ", strip=True)


def canonical_url(url: str) -> str:
    parsed = urlparse(url)
    kept = [(key, value) for key, value in parse_qsl(parsed.query, keep_blank_values=True)
            if not key.lower().startswith(("utm_", "fbclid", "gclid"))]
    return urlunparse((parsed.scheme.lower(), parsed.netloc.lower(), parsed.path.rstrip("/"), "", urlencode(kept), ""))


def article_text(url: str) -> str:
    raw = fetch_bytes(url).decode("utf-8", "replace")
    soup = BeautifulSoup(raw, "html.parser")
    for tag in soup(("script", "style", "nav", "footer", "header", "aside", "form", "button", "svg", "noscript")):
        tag.decompose()
    selectors = (
        '[itemprop="articleBody"]', "article", "main", "[class*='article-body']",
        "[class*='article-content']", "[class*='story-body']", "[class*='story-content']",
        "[class*='content-body']", "[class*='article_text']",
    )
    candidates = []
    for selector in selectors:
        candidates.extend(soup.select(selector))
    if not candidates:
        return ""
    texts = [node.get_text(" ", strip=True) for node in candidates]
    return max(texts, key=lambda text: len(ARABIC_RE.findall(text)), default="")


def parse_feed(raw: bytes) -> list[ET.Element]:
    root = ET.fromstring(raw)
    return [node for node in root.iter() if local_name(node.tag) in {"item", "entry"}]


def identities_in(text: str) -> list[tuple[str, str]]:
    words: list[tuple[str, str]] = []
    for raw in ARABIC_RE.findall(text):
        surface = clean_surface(raw)
        if not is_arabic_word(surface):
            continue
        identity = normalize_suggestion(surface)
        if identity:
            words.append((identity, surface))
    return words


def read_word_file(path: Path) -> list[str]:
    if not path.exists():
        return []
    return [line.strip() for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]


def write_gzip_lines(path: Path, words: list[str]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("wb") as raw:
        with gzip.GzipFile(filename="", mode="wb", fileobj=raw, compresslevel=9, mtime=0) as compressed:
            compressed.write(("\n".join(words) + "\n").encode("utf-8"))


def build(max_per_source: int, max_article_pages_per_source: int, limit_new: int, expansion_path: Path, asset_path: Path, manifest_path: Path) -> dict:
    import blocklist_utils

    current_asset = read_word_file(asset_path)
    source_word_list = DATA / "arabic_suggestions_expanded.txt.gz"
    with gzip.open(source_word_list, "rt", encoding="utf-8") as stream:
        legacy_source = [line.strip() for line in stream if line.strip()]
    if len(current_asset) != len(set(current_asset)):
        raise ValueError("The existing runtime asset has exact duplicates; refusing to rewrite it.")
    legacy_start = next(
        (index for index in range(len(current_asset) - len(legacy_source) + 1)
         if current_asset[index:index + len(legacy_source)] == legacy_source),
        None,
    )
    if legacy_start is None:
        raise ValueError("The original 18,758-word source segment is missing or reordered; refusing to rewrite it.")

    base_words: list[str] = []
    base_identities: set[str] = set()
    for word in current_asset:
        identity = normalize_suggestion(word)
        if identity in base_identities:
            continue
        base_identities.add(identity)
        base_words.append(word)
    removed_base_duplicates = len(current_asset) - len(base_words)
    blocked_words = blocklist_utils.load_blocked_word_keys()
    blocked_fragments = blocklist_utils.load_blocked_fragment_keys()
    context_source = ASSETS / "suggestion_words_ar_corpus.txt"
    context_entries = read_word_file(context_source)
    migrated_context_words: list[str] = []
    used_identities = set(base_identities)
    for candidate in context_entries:
        surface = clean_surface(candidate)
        if not is_arabic_word(surface) or blocklist_utils.is_excluded_word(surface, blocked_words, blocked_fragments):
            continue
        identity = normalize_suggestion(surface)
        if identity in used_identities:
            continue
        used_identities.add(identity)
        migrated_context_words.append(surface)
    # Keep the context source installed for contextual suggestions; only copy
    # its unique, useful one-word forms into the unified prefix dictionary.
    existing_identities = used_identities

    forms: dict[str, Counter[str]] = defaultdict(Counter)
    frequencies: Counter[str] = Counter()
    documents: dict[str, set[str]] = defaultdict(set)
    source_support: dict[str, set[str]] = defaultdict(set)
    source_results: list[dict[str, object]] = []
    seen_articles: set[str] = set()

    for slug, display_name, site_host, feed_host, feed_url in SOURCES:
        parser, checked = robots_parser(feed_host)
        result: dict[str, object] = {
            "slug": slug,
            "publisher": display_name,
            "feed_url": feed_url,
            "robots_checked": checked,
            "feed_allowed": False,
            "entries_seen": 0,
            "article_pages_read": 0,
            "rss_only_entries": 0,
            "article_pages_blocked_by_robots": 0,
        }
        if not is_allowed(parser, checked, feed_url):
            source_results.append(result)
            print(f"{slug}: skipped; feed not permitted or robots policy unavailable")
            continue
        try:
            entries = parse_feed(fetch_bytes(feed_url))[:max_per_source]
        except (HTTPError, URLError, TimeoutError, OSError, ET.ParseError, ValueError):
            source_results.append(result)
            print(f"{slug}: feed unavailable")
            continue
        result["feed_allowed"] = True
        result["entries_seen"] = len(entries)
        page_read = rss_only = blocked_page = 0
        article_page_attempts = 0
        feed_delay = crawl_delay_seconds(parser, checked)
        for index, entry in enumerate(entries):
            if index == 0 or (index + 1) % 25 == 0:
                print(f"{slug}: processed {index + 1}/{len(entries)} feed entries", flush=True)
            link = entry_link(entry)
            rss_text = entry_text(entry)
            item_key = canonical_url(link) if link else f"{slug}:entry:{index}"
            if item_key in seen_articles:
                continue
            seen_articles.add(item_key)
            text = ""
            page_request_made = False
            page_delay = feed_delay
            parsed = urlparse(link)
            article_host = (parsed.hostname or "").lower()
            same_site = parsed.scheme in {"http", "https"} and (
                article_host == site_host or article_host.endswith("." + site_host)
            )
            article_parser, article_checked = robots_parser(article_host) if same_site else (None, False)
            if same_site:
                if not is_allowed(article_parser, article_checked, link):
                    blocked_page += 1
                elif article_page_attempts < max_article_pages_per_source:
                    article_page_attempts += 1
                    page_request_made = True
                    page_delay = max(feed_delay, crawl_delay_seconds(article_parser, article_checked))
                    try:
                        text = article_text(link)
                        if len(ARABIC_RE.findall(text)) >= 50:
                            page_read += 1
                        else:
                            text = ""
                    except (HTTPError, URLError, TimeoutError, OSError, ValueError):
                        text = ""
            if not text:
                text = rss_text
                rss_only += 1
            if page_request_made:
                time.sleep(page_delay)
            pairs = identities_in(text)
            if not pairs:
                continue
            doc_id = item_key
            seen_in_doc: set[str] = set()
            for identity, surface in pairs:
                # Do not write excluded terms, or feed them to logs, diagnostics,
                # model prompts, or personalization. Apply complete-word and
                # embedded-fragment filters before any candidate is retained.
                if identity in existing_identities:
                    continue
                if blocklist_utils.is_excluded_word(surface, blocked_words, blocked_fragments):
                    continue
                frequencies[identity] += 1
                forms[identity][surface] += 1
                seen_in_doc.add(identity)
            for identity in seen_in_doc:
                documents[identity].add(doc_id)
                source_support[identity].add(slug)
        result["article_pages_read"] = page_read
        result["rss_only_entries"] = rss_only
        result["article_pages_blocked_by_robots"] = blocked_page
        source_results.append(result)
        print(f"{slug}: {len(entries)} feed entries; {page_read} article pages read; {rss_only} RSS-only records")

    ranked: list[tuple[str, str]] = []
    for identity, surface_counts in forms.items():
        docs = len(documents[identity])
        sites = len(source_support[identity])
        # Cross-site/document evidence favors ordinary shared vocabulary and
        # reduces one-off names; repeated forms within one outlet can also pass.
        if not ((docs >= 2 and sites >= 2) or (docs >= 2 and sites >= 1 and frequencies[identity] >= 4)):
            continue
        surface = min(surface_counts, key=lambda item: (-surface_counts[item], item))
        ranked.append((identity, surface))
    ranked.sort(key=lambda pair: (
        0 if pair[0] in {normalize_suggestion(word) for word in PRIORITY_FORMS} else 1,
        -len(source_support[pair[0]]),
        -len(documents[pair[0]]),
        -frequencies[pair[0]],
        pair[1],
    ))
    ranked_identities = {identity for identity, _ in ranked}
    for word in PRIORITY_FORMS:
        identity = normalize_suggestion(word)
        if identity not in existing_identities and identity not in ranked_identities and not blocklist_utils.is_excluded_word(word, blocked_words, blocked_fragments):
            ranked.insert(0, (identity, clean_surface(word)))
            ranked_identities.add(identity)
    article_words = [surface for _, surface in ranked[:limit_new]]

    # Recheck final output against the live asset and local exclusion rules before
    # writing. First occurrences retain their original order; normalized later copies are dropped.
    used = set(existing_identities)
    safe_article_words: list[str] = []
    for word in article_words:
        identity = normalize_suggestion(word)
        if identity in used or blocklist_utils.is_excluded_word(word, blocked_words, blocked_fragments):
            continue
        used.add(identity)
        safe_article_words.append(word)
    if len(safe_article_words) != limit_new:
        raise ValueError(f"Requested {limit_new} new article forms but only {len(safe_article_words)} passed the filters.")
    all_new_words = migrated_context_words + safe_article_words
    write_gzip_lines(expansion_path, safe_article_words)
    asset_path.write_text("\n".join(base_words + all_new_words) + "\n", encoding="utf-8")

    article_prefixed = sum(word.startswith("ال") for word in safe_article_words)
    context_prefixed = sum(word.startswith("ال") for word in migrated_context_words)
    try:
        expansion_source_path = str(expansion_path.resolve().relative_to(ROOT.resolve()))
    except ValueError:
        expansion_source_path = str(expansion_path.resolve())
    result = {
        "collection_time_utc": datetime.now(timezone.utc).isoformat(timespec="seconds"),
        "target_total_core_entries": 100000,
        "before_core_entries": len(current_asset),
        "article_page_attempt_limit_per_source": max_article_pages_per_source,
        "context_source_file": str(context_source.relative_to(ROOT)),
        "context_source_entries": len(context_entries),
        "migrated_context_entries": len(migrated_context_words),
        "article_new_entries": len(safe_article_words),
        "new_entries": len(all_new_words),
        "normalized_base_duplicates_removed": removed_base_duplicates,
        "unique_base_entries_after_normalization": len(base_words),
        "after_core_entries": len(base_words) + len(all_new_words),
        "article_prefixed_forms": article_prefixed,
        "context_prefixed_forms": context_prefixed,
        "forms_without_initial_al": len(safe_article_words) - article_prefixed,
        "normalized_unique_new_entries": len({normalize_suggestion(word) for word in all_new_words}),
        "matched_sources": sum(bool(source["feed_allowed"]) for source in source_results),
        "priority_user_supplied_forms_count": sum(
            normalize_suggestion(word) in {normalize_suggestion(item) for item in all_new_words}
            for word in PRIORITY_FORMS
        ),
        "feed_sources": source_results,
        "source_word_file": expansion_source_path,
        "source_word_bytes_gzip": expansion_path.stat().st_size,
        "runtime_asset_bytes": asset_path.stat().st_size,
        "article_text_saved": False,
        "source_titles_saved": False,
    }
    manifest_path.parent.mkdir(parents=True, exist_ok=True)
    manifest_path.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(
        f"Migrated context forms: {len(migrated_context_words)}; new article forms: {len(safe_article_words)}; core asset: "
        f"{len(current_asset)} -> {len(base_words) + len(all_new_words)}; normalized base duplicates removed: {removed_base_duplicates}; "
        f"article-prefixed forms: {article_prefixed}; compressed source: {expansion_path.stat().st_size} bytes"
    )
    return result


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--max-per-source", type=int, default=100, help="maximum RSS entries to inspect per source")
    parser.add_argument("--max-article-pages-per-source", type=int, default=20, help="maximum permitted full-article pages to fetch per source")
    parser.add_argument("--limit-new", type=int, default=10_000, help="maximum genuinely new normalized word forms")
    parser.add_argument("--expansion-output", type=Path, default=DATA / "arabic_article_vocabulary_expansion.txt.gz")
    parser.add_argument("--asset-output", type=Path, default=ASSETS / "suggestion_words_ar.txt")
    parser.add_argument("--manifest-output", type=Path, default=DATA / "arabic_article_vocabulary_sources_2026-11.json")
    args = parser.parse_args()
    build(args.max_per_source, args.max_article_pages_per_source, args.limit_new, args.expansion_output, args.asset_output, args.manifest_output)


if __name__ == "__main__":
    main()
