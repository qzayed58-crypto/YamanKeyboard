#!/usr/bin/env python3
"""Build a compact Arabic suggestion list from direct public article pages.

Only single Arabic word forms actually present in the article body are eligible.
Article prose is processed in memory and discarded; only word counts, page audit
metadata, and the resulting one-word list are written. Existing app suggestions
are used only to remove duplicates, while the private exclusion filter remains
separate and is never serialized or logged.
"""
from __future__ import annotations

import argparse
from collections import Counter
from concurrent.futures import ThreadPoolExecutor, as_completed
import gzip
import json
import re
import shutil
import sys
import threading
import time
import unicodedata
from pathlib import Path
from typing import Iterable
from urllib.parse import urljoin, urlparse

import requests
from bs4 import BeautifulSoup

try:
    from .blocklist_utils import (
        is_excluded_word,
        load_blocked_fragment_keys,
        load_blocked_word_keys,
    )
except ImportError:  # direct execution as python tools/build_arabic_vocabulary_expansion.py
    from blocklist_utils import (
        is_excluded_word,
        load_blocked_fragment_keys,
        load_blocked_word_keys,
    )

ROOT = Path(__file__).resolve().parents[1]
DATA_DIR = ROOT / "tools" / "data"
ASSETS_DIR = ROOT / "app" / "src" / "main" / "assets"
SOURCE_MANIFEST = DATA_DIR / "arabic_vocabulary_source_pages.json"
DEFAULT_OUTPUT = ROOT.parent / "YamanKeyboard-Arabic-vocabulary.txt"
DEFAULT_GZIP_OUTPUT = DATA_DIR / "arabic_suggestions_expanded.txt.gz"
DEFAULT_AUDIT_OUTPUT = DATA_DIR / "arabic_vocabulary_page_audit.json"
TARGET_WORDS = 100_000
MAX_PAGE_BYTES = 5 * 1024 * 1024
MAX_ARTICLE_CHARS = 250_000
MIN_ARABIC_CHARS = 120
USER_AGENT = (
    "YamanKeyboard-vocabulary-builder/2.0 "
    "(+https://github.com/qzayed58-crypto/YamanKeyboard)"
)
SINGLE_LETTER_WORDS = frozenset()

# Seeds prioritize attested forms; only the explicitly named single-document
# priorities bypass the frequency threshold, and none can be emitted unattested.
EVERYDAY_SEEDS = tuple(
    """
    مكيف المكيف مكيفات المكيفات حمام الحمام حمامات الحمامات
    شباك الشباك شبابيك نافذة النافذة نوافذ كرتون كراتين
    بطانية البطانية بطانيات مخدة المخدة مخدات وسادة الوسادة وسائد
    بلاط البلاطات رخام أسفلت الاسفلت إسفلت إسمنت الاسمنت
    حجر الحجر الأحجار أحجار الصخرة صخرة صخور سماء السماء أرض الأرض
    ماء مياه هواء جبل جبال بحر بحار شجرة أشجار نبات نباتات حيوان حيوانات
    مطبخ مطابخ غرفة غرف سرير أسرة كرسي كراس طاولة طاولات باب أبواب
    شقة شقق بيت بيوت حديقة حدائق درج أدراج
    طبيب طبيبة أطباء مستشفى مستشفيات دواء أدوية علاج علاجات صحة مرض أمراض
    ذكاء اصطناعي حاسوب حاسبات كمبيوتر حواسيب إنترنت خوارزمية خوارزميات
    برنامج برامج تطبيق تطبيقات بيانات نموذج نماذج هاتف هواتف شبكة شبكات
    مدرسة مدارس جامعة جامعات كتاب كتب لغة لغات كلمة كلمات مدينة مدن دولة دول
    سيارة سيارات طريق طرق قطار قطارات طائرة طائرات طاقة كهرباء بيئة مناخ
    اقتصاد مال أموال شركة شركات عمل أعمال قانون قوانين حكومة حكومات
    رياضة لاعب لاعبة فريق فرق كرة هدف أهداف طعام أطعمة خبز أرز فاكهة فواكه
    سكين السكين سكاكين ملعقة ملاعق شوكة شوك طبق أطباق صحن صحون كوب أكواب كأس
    قدر قدور مقلاة مقالي طنجرة طناجر غلاية غلايات فرن أفران موقد مواقد
    خلاط خلاطات مصفاة مصافي مغرفة مبشرة خفاقة لوح مريلة إبريق أباريق
    مطرقة مطارق مسمار مسامير برغي براغي مفك مفكات منشار مناشير مثقاب مثاقب
    كماشة زرادية مجرفة جاروف دلو دلاء سلم سلالم ميزان موازين فرشاة فراشي
    دهان طلاء طوب آجر جدار جدران سقف أسقف خشب أخشاب حديد رمل حصى خرسانة
    نجار نجارة بناء سباك سباكة كهربائي كهربائية
    مبرمج مبرمجة مطور مهندس مهندسة فني صيانة مزارع سائق معلم ممرض
    صيدلي محاسب مصمم مترجم صحفي حرفي
    حذاء أحذية صندل صنادل شبشب شباشب جزمة جزم معطف معاطف سترة سترات جاكيت
    جورب جوارب قبعة قفاز قفازات قميص قمصان سروال بناطيل عباءة ثوب ثياب
    ثلج جليد تزلج متزلج متزلجة زلاجة زلاجات خوذة
    سلك أسلاك كابل كابلات وتر أوتار تيار مقبس قابس بطارية بطاريات
    مصباح مصابيح لمبة لمبات مروحة مراوح مولد مولدات محول شاحن شواحن قاطع
    فولت أمبير واط توصيل دائرة إنارة جرس أجراس عود أعواد موسيقى آلة كمان
    جيتار غيتار بيانو طبلة طبل عازف عازفة نغمة نغمات لحن ألحان
    طالب طلاب طالبة طالبات مدرس صف فصل فصول سبورة سبورات قلم أقلام
    رصاص حبر دفتر دفاتر كراس كراسات مسطرة مساطر ممحاة مقلمة حقيبة حقائب
    ورقة أوراق درس دروس اختبار اختبارات امتحان امتحانات واجب واجبات تعليم تعلم
    مكتبة رف رفوف صفحة صفحات عنوان مؤلف مؤلفة قراءة رواية روايات
    قصة قصص موسوعة مقال مقالات
    سباكة كهرباء أرضيات أسطح دهان خزائن أرائك ممرات تهوية ستائر إضاءة
    طفاية إسعافات صناديق مستلزمات مناشف ملاءات أغطية وسائد مرتبة أدراج
    موقد ثلاجة مخزن أطعمة علب صابون مرحاض مغسلة دش استحمام فطريات
    مروحة شفط بخار أريكة مكنسة غسالة فلاتر التوصيلات تلفاز حاسوب
    معلمة معلم طبيب طبيبة مهندس مهندسة مزارع مزارعة عمال عاملة عاملات
    جيران حي بناية طابق حافلة مدرسة تلاميذ تلميذ تلميذة تلميذات أطفال
    قراءة كتابة ابتسامة مرضى مريض مريضة علاج مستشفى مهندسون هندسي
    مشروع مشاريع جسر جسور مخططات خوذة سلامة جودة حقول حقل قنوات ري
    خضروات ثمار فاكهة شاحنة سوق شروق غروب نهار مساء صباح أسر أسرهم
    هاتف هواتف إنترنت ذكاء اصطناعي تقنية تقنيات تطبيق تطبيقات تحميل رقمي رقمية
    ترجمة ترجمات اجتماعات رسائل بيانات تقارير مهام عملاء مواعيد أشعة أدوية
    استشعار مستشعر مستشعرات فواتير فاتورة إلكترونية إلكتروني وقود تربة
    خريطة خرائط سائق سائقين كهرباء طاقة شمسية رياح مرور انبعاثات عوادم
    """.split()
)
ARAB_COUNTRY_SEEDS = tuple(
    """
    الجزائر البحرين جزر القمر جيبوتي مصر العراق الأردن الكويت لبنان ليبيا موريتانيا
    المغرب عمان فلسطين قطر السعودية الصومال السودان سوريا تونس الإمارات اليمن
    """.split()
)
ARAB_CAPITAL_SEEDS = tuple(
    """
    الجزائر المنامة موروني جيبوتي القاهرة بغداد عمان الكويت بيروت طرابلس
    نواكشوط الرباط مسقط القدس الدوحة الرياض مقديشو الخرطوم دمشق تونس أبوظبي
    صنعاء عدن
    """.split()
)
PLACE_SEEDS = tuple("غزة القدس الشام مكة المدينة".split())
ISLAMIC_SEEDS = tuple(
    """
    القرآن السنة حديث الحديث أحاديث نبي النبي رسول الرسول مسجد مساجد صلاة صلوات
    صوم صيام زكاة صدقة صدقات حج عمرة دعاء أدعية ذكر أذكار إيمان إسلام مسلم
    مسلمة فقه تفسير تجويد سورة سور آية آيات سيرة وضوء طهارة أذان مؤذن إمام
    قبلة ركعة ركعات عبادة عبادات عيد أعياد فطر أضحى تراويح محراب منبر مصحف
    المصحف أخلاق رحمة غفران جنة الجنة نار النار جهنم الله الرحمن
    """.split()
)
MODEL_TOPIC_SEEDS = tuple(
    """
    نفسية عافية مزاج استرخاء تأمل يقظة روتين إيجابي مرونة سعادة غضب عناية
    ميزانية ادخار نفقات إنفاق قرض قروض تمويل بطاقات ائتمان مدخرات قسط دين فائدة
    عمولة سداد مستهلك أقساط شكوى احتيال وديعة مصرف زراعة زراعي محصول أراض تنقيط رش غمر
    جفاف تصحر خصوبة سماد بذور شتلات غلة حصاد ذرة شعير غذاء تغذية تلوث مبيدات مأمون
    مغذ استدامة فضاء طقس فيضانات كربون احتباس احترار غاز فحم تنوع حرائق كوكب مجرة فلك
    مرصد تلسكوب مدار غلاف سحابة رطوبة ضباب إشعاع رصد اكتشاف انفجار مسبار كويكب
    مذنب عنقود إسعاف حروق جروح نزيف ضمادة اختناق سعال إنعاش نبض إخلاء صعق انزلاق فرامل
    إطارات تحذير زلزال اختراق قرصنة خصوصية هوية سيبراني تشفير مصادقة ثنائي تسريب
    ابتزاز بلاغ روابط نسخ ناري عائلة والدان أجداد أحفاد تربية رعاية احتضان حوار
    استماع مسؤولية منزل عقاب تشجيع مسن مسنون شيخوخة استقلالية
    """.split()
)
SINGLE_DOCUMENT_PRIORITY_SEEDS = tuple(
    dict.fromkeys(
        (*EVERYDAY_SEEDS, *ARAB_COUNTRY_SEEDS, *ARAB_CAPITAL_SEEDS, *PLACE_SEEDS, *ISLAMIC_SEEDS)
    )
)
PRIORITY_SEEDS = tuple(dict.fromkeys((*SINGLE_DOCUMENT_PRIORITY_SEEDS, *MODEL_TOPIC_SEEDS)))

EXISTING_TEXT_ASSETS = (
    "suggestion_words_ar.txt",
    "suggestion_words_ar_corpus.txt",
    "arabic_dialect_phrases.txt",
)
EXISTING_JSON_ASSETS = (
    "next_words_ar.json",
    "next_words_ar_corpus.json",
)
NOISE_CLASS_RE = re.compile(
    r"(?:^|[-_\s])(?:nav|menu|footer|sidebar|related|recommend(?:ation)?|breadcrumb|"
    r"social|share|comment|cookie|advert(?:isement)?|banner|newsletter|subscription|"
    r"promo|toolbar|tag-list|latest-news|popular-posts)(?:$|[-_\s])",
    re.I,
)
DIALECT_HEADER_RE = re.compile(r"^\s*\d+\.\s*اللهجة\s*(.+?)\s*\(.*$")
NON_ARTICLE_PATH_RE = re.compile(
    r"/(?:cat|category|products?|product|sessions?|courses?|course)(?:/|$)", re.I
)
NON_ARTICLE_COURSE_RE = re.compile(
    r"(?:وصف|توصيف)\s*(?:المقرر|المقررات|مقرر|مقررات)|course\s+(?:catalog|description)", re.I
)
NON_ARTICLE_PAGE_TYPES = frozenset({"lesson", "درس", "دورة تعريفية فرصة"})


def _is_arabic_letter(char: str) -> bool:
    return unicodedata.category(char).startswith("L") and "ARABIC" in unicodedata.name(char, "")


def normalize_arabic_word(value: str) -> str:
    """Normalize one Arabic word; discard marks, tatweel, spaces, and symbols."""
    value = unicodedata.normalize("NFKC", value).strip()
    result: list[str] = []
    for char in value:
        category = unicodedata.category(char)
        if char == "\u0640" or category.startswith("M"):
            continue
        if _is_arabic_letter(char):
            result.append(char)
        else:
            return ""
    word = "".join(result)
    if not word or len(word) > 32 or (len(word) == 1 and word not in SINGLE_LETTER_WORDS):
        return ""
    return word


def suggestion_identity(word: str) -> str:
    """Mirror the keyboard's Arabic suggestion identity without changing display spelling."""
    return normalize_arabic_word(word).translate(str.maketrans("أإآٱى", "ااااي"))


def iter_arabic_tokens(text: str) -> Iterable[str]:
    """Yield individual Arabic letter runs, with Arabic diacritics transparent."""
    token: list[str] = []
    for char in unicodedata.normalize("NFKC", text):
        category = unicodedata.category(char)
        if char == "\u0640" or category.startswith("M"):
            continue
        if _is_arabic_letter(char):
            token.append(char)
        elif token:
            normalized = normalize_arabic_word("".join(token))
            if normalized:
                yield normalized
            token.clear()
    if token:
        normalized = normalize_arabic_word("".join(token))
        if normalized:
            yield normalized


def _arabic_char_count(text: str) -> int:
    return sum(1 for char in text if _is_arabic_letter(char))


def _remove_page_noise(soup: BeautifulSoup) -> None:
    for node in soup.find_all(("script", "style", "noscript", "svg", "iframe", "nav", "footer", "aside", "form", "button")):
        node.decompose()
    for node in list(soup.find_all(True)):
        if node.parent is None or node.name in {"html", "body", "article", "main"}:
            continue
        identifiers = [str(node.get("id", "")), " ".join(node.get("class", []))]
        if any(NOISE_CLASS_RE.search(value) for value in identifiers):
            node.decompose()
    for header in list(soup.find_all("header")):
        if not any(parent.name == "article" for parent in header.parents):
            header.decompose()


def has_article_structure(html: str | bytes) -> bool:
    """Reject discovered indexes: require a heading and substantial prose paragraphs."""
    soup = BeautifulSoup(html, "html.parser")
    _remove_page_noise(soup)
    if soup.find("h1") is None:
        return False
    return sum(
        _arabic_char_count(paragraph.get_text(" ", strip=True)) >= 60
        for paragraph in soup.find_all("p")
    ) >= 2


def extract_article_text(html: str | bytes) -> str:
    """Extract readable text from a direct article page, not site-wide chrome."""
    soup = BeautifulSoup(html, "html.parser")
    _remove_page_noise(soup)
    candidates: list[tuple[int, int, str]] = []
    groups = (
        (4, soup.find_all(attrs={"itemprop": re.compile(r"articleBody", re.I)})),
        (3, soup.find_all("article")),
        (2, soup.find_all("main")),
        (2, soup.find_all(attrs={"role": re.compile(r"main", re.I)})),
    )
    seen_ids: set[int] = set()
    for priority, nodes in groups:
        for node in nodes:
            if id(node) in seen_ids:
                continue
            seen_ids.add(id(node))
            text = " ".join(node.stripped_strings)
            if len(text) > MAX_ARTICLE_CHARS:
                continue
            arabic_chars = _arabic_char_count(text)
            if arabic_chars < MIN_ARABIC_CHARS:
                continue
            paragraph_chars = sum(
                _arabic_char_count(paragraph.get_text(" ", strip=True))
                for paragraph in node.find_all(("p", "li", "blockquote", "h1", "h2", "h3"))
            )
            candidates.append((priority, arabic_chars + paragraph_chars // 2, text))
    if candidates:
        # Semantic article containers outrank a broad main element; within each
        # class, prefer the candidate with the most readable article paragraphs.
        best_priority = max(item[0] for item in candidates)
        return max((item for item in candidates if item[0] == best_priority), key=lambda item: item[1])[2]

    body = soup.body or soup
    text = " ".join(body.stripped_strings)
    if len(text) <= MAX_ARTICLE_CHARS and _arabic_char_count(text) >= MIN_ARABIC_CHARS:
        return text
    return ""


def load_filters() -> tuple[set[str], set[str]]:
    """Load local exclusions without exposing their values in logs or files."""
    blocked_words = {
        word for raw in load_blocked_word_keys()
        if (word := normalize_arabic_word(raw))
    }
    blocked_fragments = {
        fragment for raw in load_blocked_fragment_keys()
        if (fragment := normalize_arabic_word(raw))
    }
    return blocked_words, blocked_fragments


def is_usable_word(
    word: str,
    blocked_words: set[str],
    blocked_fragments: set[str],
) -> bool:
    normalized = normalize_arabic_word(word)
    return bool(normalized) and not is_excluded_word(normalized, blocked_words, blocked_fragments)


def _add_text_to_set(
    text: str,
    target: set[str],
    blocked_words: set[str],
    blocked_fragments: set[str],
) -> None:
    for word in iter_arabic_tokens(text):
        if is_usable_word(word, blocked_words, blocked_fragments):
            target.add(word)


def _add_single_word_candidate(
    value: str,
    target: set[str],
    blocked_words: set[str],
    blocked_fragments: set[str],
) -> None:
    word = normalize_arabic_word(value)
    if word and is_usable_word(word, blocked_words, blocked_fragments):
        target.add(word)


def load_existing_suggestions(
    assets_dir: Path = ASSETS_DIR,
    *,
    blocked_words: set[str] | None = None,
    blocked_fragments: set[str] | None = None,
) -> set[str]:
    """Collect current Arabic suggestion forms solely to remove duplicates."""
    if blocked_words is None or blocked_fragments is None:
        default_words, default_fragments = load_filters()
        blocked_words = default_words if blocked_words is None else blocked_words
        blocked_fragments = default_fragments if blocked_fragments is None else blocked_fragments

    existing: set[str] = set()
    for name in EXISTING_TEXT_ASSETS:
        path = assets_dir / name
        if path.is_file():
            text = path.read_text(encoding="utf-8", errors="ignore")
            if name != "arabic_dialect_phrases.txt":
                for line in text.splitlines():
                    _add_single_word_candidate(line, existing, blocked_words, blocked_fragments)
                continue
            dialect = ""
            for line in text.splitlines():
                stripped = line.strip()
                header = DIALECT_HEADER_RE.match(stripped)
                if header:
                    dialect = header.group(1).strip()
                    continue
                if not dialect or not stripped or stripped.startswith(("#", "=")):
                    continue
                words = list(iter_arabic_tokens(stripped))
                if len(words) not in range(3, 10) or any(not word for word in words):
                    continue
                # The app emits each phrase token as a one-word transition candidate
                # (the first at sentence start, later tokens after their preceding word).
                for word in words:
                    _add_single_word_candidate(word, existing, blocked_words, blocked_fragments)
    for name in EXISTING_JSON_ASSETS:
        path = assets_dir / name
        if not path.is_file():
            continue
        try:
            data = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, UnicodeError, json.JSONDecodeError):
            continue
        if isinstance(data, dict):
            for values in data.values():
                if isinstance(values, list):
                    for value in values:
                        if isinstance(value, str):
                            _add_single_word_candidate(value, existing, blocked_words, blocked_fragments)
    shard_root = assets_dir / "novel_words_ar"
    if shard_root.is_dir():
        for path in sorted(shard_root.rglob("*.gz")):
            try:
                with gzip.open(path, "rt", encoding="utf-8", errors="ignore") as source:
                    for line in source:
                        _add_single_word_candidate(line, existing, blocked_words, blocked_fragments)
            except OSError:
                continue
    return existing


class RobotsPolicy:
    """Cache robots.txt decisions and fail closed when a policy cannot be read."""

    def __init__(self) -> None:
        self._cache: dict[str, tuple[bool, object | None]] = {}
        self._lock = threading.Lock()
        self._origin_locks: dict[str, threading.Lock] = {}

    def can_fetch(self, url: str) -> bool:
        parsed = urlparse(url)
        origin = f"{parsed.scheme}://{parsed.netloc}"
        with self._lock:
            origin_lock = self._origin_locks.setdefault(origin, threading.Lock())
        # Serialize one robots.txt request per origin, not all origins. A slow
        # or unreachable site must not stall unrelated sites in every worker.
        with origin_lock:
            cached = self._cache.get(origin)
            if cached is None:
                robots_url = origin + "/robots.txt"
                try:
                    response = requests.get(
                        robots_url,
                        headers={"User-Agent": USER_AGENT},
                        timeout=(6, 10),
                        allow_redirects=True,
                    )
                    if response.status_code in (404, 410):
                        cached = (True, None)
                    elif 200 <= response.status_code < 300:
                        parser = __import__("urllib.robotparser", fromlist=["RobotFileParser"]).RobotFileParser()
                        parser.set_url(robots_url)
                        parser.parse(response.text.splitlines())
                        cached = (True, parser)
                    else:
                        cached = (False, None)
                except requests.RequestException:
                    cached = (False, None)
                self._cache[origin] = cached
            allowed, parser = cached
        if not allowed:
            return False
        return True if parser is None else bool(parser.can_fetch(USER_AGENT, url))


class HostThrottle:
    """Apply a small per-host delay without serializing requests across hosts."""

    def __init__(self, delay_seconds: float = 0.35) -> None:
        self.delay_seconds = delay_seconds
        self._next: dict[str, float] = {}
        self._lock = threading.Lock()

    def wait(self, url: str) -> None:
        host = urlparse(url).netloc
        with self._lock:
            now = time.monotonic()
            reserved = max(now, self._next.get(host, 0.0))
            self._next[host] = reserved + self.delay_seconds
        delay = reserved - now
        if delay:
            time.sleep(delay)


def fetch_html_page(
    url: str,
    robots: RobotsPolicy,
    throttle: HostThrottle,
) -> tuple[bytes, str, str]:
    """Fetch one permitted HTML page, following only individually permitted redirects."""
    current = url
    for _ in range(6):
        if not robots.can_fetch(current):
            return b"", current, "robots-disallowed"
        throttle.wait(current)
        try:
            response = requests.get(
                current,
                headers={"User-Agent": USER_AGENT, "Accept": "text/html,application/xhtml+xml"},
                timeout=(8, 18),
                allow_redirects=False,
                stream=True,
            )
        except requests.RequestException as exc:
            return b"", current, f"request-error:{type(exc).__name__}"
        if response.is_redirect or response.is_permanent_redirect:
            location = response.headers.get("Location")
            response.close()
            if not location:
                return b"", current, "redirect-without-location"
            current = urljoin(current, location)
            continue
        if response.status_code != 200:
            status = f"http-{response.status_code}"
            response.close()
            return b"", current, status
        content_type = response.headers.get("Content-Type", "").lower()
        if "html" not in content_type and "xhtml" not in content_type:
            response.close()
            return b"", current, "non-html"
        content_length = response.headers.get("Content-Length")
        if content_length and content_length.isdigit() and int(content_length) > MAX_PAGE_BYTES:
            response.close()
            return b"", current, "page-too-large"
        chunks: list[bytes] = []
        total = 0
        try:
            for chunk in response.iter_content(chunk_size=64 * 1024):
                if not chunk:
                    continue
                total += len(chunk)
                if total > MAX_PAGE_BYTES:
                    response.close()
                    return b"", current, "page-too-large"
                chunks.append(chunk)
            html = b"".join(chunks)
        except requests.RequestException as exc:
            response.close()
            return b"", current, f"read-error:{type(exc).__name__}"
        finally:
            response.close()
        return html, current, "fetched"
    return b"", current, "too-many-redirects"


def load_source_pages(manifest_path: Path = SOURCE_MANIFEST) -> list[dict[str, str]]:
    data = json.loads(manifest_path.read_text(encoding="utf-8"))
    pages = data.get("pages")
    if not isinstance(pages, list):
        raise ValueError("Source manifest must contain a pages array.")
    result: list[dict[str, str]] = []
    seen: set[str] = set()
    for raw in pages:
        if not isinstance(raw, dict):
            continue
        url = str(raw.get("url", "")).strip()
        parsed = urlparse(url)
        if parsed.scheme not in {"http", "https"} or not parsed.netloc or url in seen:
            continue
        seen.add(url)
        result.append({key: str(raw.get(key, "")) for key in (
            "topic", "publisher", "domain", "source_type", "page_type", "title", "date", "url"
        )})
    return result


def is_eligible_article_page(page: dict[str, str]) -> bool:
    """Reject catalog, product, and course landing pages from the article corpus."""
    page_type = page.get("page_type", "").strip().casefold()
    path = urlparse(page.get("url", "")).path
    metadata = f"{page_type} {page.get('title', '')}"
    return (
        page_type not in {value.casefold() for value in NON_ARTICLE_PAGE_TYPES}
        and not NON_ARTICLE_PATH_RE.search(path)
        and not NON_ARTICLE_COURSE_RE.search(metadata)
    )


def collect_page_counts(
    pages: list[dict[str, str]],
    *,
    workers: int = 8,
) -> tuple[Counter[str], Counter[str], dict[str, int], list[dict[str, str | int]]]:
    """Fetch direct pages and retain counts and audit metadata, never article text."""
    if workers < 1:
        raise ValueError("Worker count must be positive.")
    robots = RobotsPolicy()
    throttle = HostThrottle()
    counts: Counter[str] = Counter()
    document_counts: Counter[str] = Counter()
    seen_final_urls: set[str] = set()
    audit: list[dict[str, str | int]] = []

    def process(page: dict[str, str]) -> tuple[Counter[str], dict[str, str | int]]:
        html, final_url, status = fetch_html_page(page["url"], robots, throttle)
        local_counts: Counter[str] = Counter()
        is_candidate = page.get("page_type") == "discovered_article_candidate"
        article_verified = not is_candidate or bool(html and has_article_structure(html))
        text = extract_article_text(html) if html and article_verified else ""
        if text:
            local_counts.update(iter_arabic_tokens(text))
        if status == "fetched":
            status = "ok" if local_counts else (
                "not-confirmed-article" if not article_verified else "no-arabic-article-text"
            )
        row: dict[str, str | int] = {
            **page,
            "final_url": final_url,
            "status": status,
            "article_text_chars": len(text),
            "arabic_tokens": sum(local_counts.values()),
            "distinct_forms": len(local_counts),
        }
        return local_counts, row

    with ThreadPoolExecutor(max_workers=workers) as executor:
        futures = [executor.submit(process, page) for page in pages]
        for index, future in enumerate(as_completed(futures), start=1):
            local_counts, row = future.result()
            final_url = str(row.get("final_url", ""))
            if row["status"] == "ok" and final_url in seen_final_urls:
                row["status"] = "duplicate-final-url"
                row["arabic_tokens"] = 0
                row["distinct_forms"] = 0
                local_counts.clear()
            elif row["status"] == "ok":
                seen_final_urls.add(final_url)
            counts.update(local_counts)
            document_counts.update(local_counts.keys())
            audit.append(row)
            if index % 25 == 0:
                print(
                    f"Fetched {index:,}/{len(pages):,} direct pages; "
                    f"{len(counts):,} distinct forms so far.",
                    file=sys.stderr,
                    flush=True,
                )
    audit.sort(key=lambda row: str(row.get("url", "")))
    return counts, document_counts, {
        "source_pages_requested": len(pages),
        "source_pages_with_article_text": sum(row["status"] == "ok" for row in audit),
        "source_pages_skipped_or_failed": sum(row["status"] != "ok" for row in audit),
        "source_arabic_tokens": sum(int(row["arabic_tokens"]) for row in audit),
        "source_distinct_forms_before_filters": len(counts),
    }, audit


def select_vocabulary(
    counts: Counter[str] | dict[str, int],
    existing: set[str],
    blocked_words: set[str],
    blocked_fragments: set[str],
    *,
    target_words: int = TARGET_WORDS,
    priority_seeds: Iterable[str] = PRIORITY_SEEDS,
    document_counts: Counter[str] | dict[str, int] | None = None,
    min_documents: int = 1,
) -> tuple[list[str], dict[str, int]]:
    """Select attested forms only; return fewer than the target rather than pad."""
    if target_words <= 0:
        raise ValueError("Target word count must be positive.")
    if min_documents < 1:
        raise ValueError("Minimum document count must be positive.")
    if min_documents > 1 and document_counts is None:
        raise ValueError("Document counts are required for a multiple-page threshold.")
    priority_seeds = tuple(priority_seeds)
    priority_set = {normalize_arabic_word(raw) for raw in priority_seeds}
    single_document_priority_set = {
        normalize_arabic_word(raw) for raw in SINGLE_DOCUMENT_PRIORITY_SEEDS
    }
    existing_identities = {suggestion_identity(word) for word in existing}
    usable_counts: Counter[str] = Counter()
    excluded_or_existing = 0
    below_document_threshold = 0
    for raw, count in counts.items():
        word = normalize_arabic_word(raw)
        if not word or suggestion_identity(word) in existing_identities or not is_usable_word(word, blocked_words, blocked_fragments):
            excluded_or_existing += 1
            continue
        if (
            document_counts is not None
            and document_counts.get(raw, 0) < min_documents
            and word not in single_document_priority_set
        ):
            below_document_threshold += 1
            continue
        usable_counts[word] += int(count)

    attested_preferences: list[str] = []
    preference_seen: set[str] = set()
    for raw in priority_seeds:
        word = normalize_arabic_word(raw)
        if (
            word
            and word in usable_counts
            and word not in preference_seen
        ):
            preference_seen.add(word)
            attested_preferences.append(word)

    selected: list[str] = []
    selected_set: set[str] = set()
    selected_identities: set[str] = set()
    for word in attested_preferences:
        identity = suggestion_identity(word)
        if identity not in selected_identities and len(selected) < target_words:
            selected.append(word)
            selected_set.add(word)
            selected_identities.add(identity)
    ranked = sorted(usable_counts, key=lambda word: (-usable_counts[word], word))
    for word in ranked:
        if len(selected) >= target_words:
            break
        identity = suggestion_identity(word)
        if identity not in selected_identities:
            selected.append(word)
            selected_set.add(word)
            selected_identities.add(identity)

    result = sorted(selected, key=lambda word: (-usable_counts[word], word))
    if len(result) != len(set(result)) or len(result) != len({suggestion_identity(w) for w in result}) or len(result) > target_words:
        raise ValueError("Generated Arabic vocabulary failed its size or uniqueness check.")
    if any(word not in usable_counts or not is_usable_word(word, blocked_words, blocked_fragments) for word in result):
        raise ValueError("Generated Arabic vocabulary contains a form without eligible source evidence.")
    return result, {
        "eligible_source_forms": len(usable_counts),
        "attested_priority_forms_selected": sum(word in selected_set for word in attested_preferences),
        "existing_or_excluded_source_forms": excluded_or_existing,
        "below_page_frequency_threshold": below_document_threshold,
        "minimum_pages_for_nonpriority_forms": min_documents,
        "requested_target_forms": target_words,
        "output_forms": len(result),
    }


def write_lines(path: Path, words: list[str]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", encoding="utf-8", newline="\n") as output:
        output.write("\n".join(words))
        output.write("\n" if words else "")


def write_deterministic_gzip(source_path: Path, destination: Path) -> None:
    destination.parent.mkdir(parents=True, exist_ok=True)
    with source_path.open("rb") as source, destination.open("wb") as raw_output:
        with gzip.GzipFile(filename="", mode="wb", fileobj=raw_output, mtime=0) as compressed:
            shutil.copyfileobj(source, compressed)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", type=Path, default=SOURCE_MANIFEST)
    parser.add_argument("--target-words", type=int, default=TARGET_WORDS)
    parser.add_argument("--workers", type=int, default=8)
    parser.add_argument("--min-documents", type=int, default=2)
    parser.add_argument("--assets-dir", type=Path, default=ASSETS_DIR)
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT)
    parser.add_argument("--gzip-output", type=Path, default=DEFAULT_GZIP_OUTPUT)
    parser.add_argument("--audit-output", type=Path, default=DEFAULT_AUDIT_OUTPUT)
    args = parser.parse_args()

    manifest_pages = load_source_pages(args.manifest)
    pages = [page for page in manifest_pages if is_eligible_article_page(page)]
    excluded_pages = [page for page in manifest_pages if not is_eligible_article_page(page)]
    if not pages:
        raise SystemExit("No valid direct article URLs found in the source manifest.")
    counts, document_counts, page_stats, page_audit = collect_page_counts(pages, workers=args.workers)
    page_audit.extend(
        {
            **page,
            "final_url": page["url"],
            "status": "excluded-non-article-source",
            "article_text_chars": 0,
            "arabic_tokens": 0,
            "distinct_forms": 0,
        }
        for page in excluded_pages
    )
    page_stats["source_pages_in_manifest"] = len(manifest_pages)
    page_stats["source_pages_excluded_non_article"] = len(excluded_pages)
    page_audit.sort(key=lambda row: str(row.get("url", "")))
    blocked_words, blocked_fragments = load_filters()
    existing = load_existing_suggestions(
        args.assets_dir,
        blocked_words=blocked_words,
        blocked_fragments=blocked_fragments,
    )
    words, selection_stats = select_vocabulary(
        counts,
        existing,
        blocked_words,
        blocked_fragments,
        target_words=args.target_words,
        document_counts=document_counts,
        min_documents=args.min_documents,
    )
    if not words:
        raise SystemExit("No eligible, source-attested Arabic word forms were found.")
    write_lines(args.output, words)
    write_deterministic_gzip(args.output, args.gzip_output)
    args.audit_output.parent.mkdir(parents=True, exist_ok=True)
    args.audit_output.write_text(
        json.dumps({"research_date": "2026-11-26", "pages": page_audit}, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    summary = {
        **page_stats,
        **selection_stats,
        "existing_suggestion_forms": len(existing),
        "plain_bytes": args.output.stat().st_size,
        "gzip_bytes": args.gzip_output.stat().st_size,
        "audit_pages": len(page_audit),
    }
    print(json.dumps(summary, ensure_ascii=False, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
