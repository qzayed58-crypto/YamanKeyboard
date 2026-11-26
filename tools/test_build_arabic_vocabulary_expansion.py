#!/usr/bin/env python3
import gzip
import importlib.util
import json
import sys
import tempfile
import unittest
from collections import Counter
from pathlib import Path
from unittest.mock import Mock, patch

sys.path.insert(0, str(Path(__file__).parent))

MODULE_PATH = Path(__file__).with_name("build_arabic_vocabulary_expansion.py")
SPEC = importlib.util.spec_from_file_location("arabic_vocabulary_builder", MODULE_PATH)
BUILDER = importlib.util.module_from_spec(SPEC)
assert SPEC.loader is not None
sys.modules[SPEC.name] = BUILDER
SPEC.loader.exec_module(BUILDER)


class ArabicVocabularyExpansionTest(unittest.TestCase):
    def test_normalizes_diacritics_and_tatweel(self):
        self.assertEqual(BUILDER.normalize_arabic_word("مُـكَيِّف"), "مكيف")
        self.assertEqual(BUILDER.normalize_arabic_word("مكيف-هواء"), "")
        self.assertEqual(BUILDER.normalize_arabic_word("window"), "")

    def test_tokenizer_keeps_single_arabic_words_and_drops_other_text(self):
        self.assertEqual(
            list(BUILDER.iter_arabic_tokens("نافذة window 2026 وأرض، مُـكَيِّف")),
            ["نافذة", "وأرض", "مكيف"],
        )

    def test_article_extractor_keeps_body_and_drops_site_chrome(self):
        html = """
        <html><body>
          <header><h1>عنوان الموقع والملاحة</h1></header>
          <nav>قائمة روابط وأقسام لا تدخل في النص</nav>
          <main><article>
            <h1>عنوان المقال عن النافذة والبيت</h1>
            <p>تساعد النافذة على دخول الهواء والضوء إلى الغرفة. يفتح الناس الشباك عند اعتدال الجو، ويغلقونه عند اشتداد البرد أو الغبار.</p>
            <p>في المنزل أبواب وجدران وأرضيات وأثاث، وتختلف المواد المستخدمة في البناء من حجر ورخام وخشب وحديد. يحتاج كل بيت إلى صيانة دورية.</p>
            <aside class="related-content">مقالات مقترحة خارج موضوع النص لا تدخل</aside>
          </article></main>
          <footer>روابط الموقع وحقوق النشر</footer>
          <script>const hiddenText = 'نص مخفي لا يدخل المقال';</script>
        </body></html>
        """
        text = BUILDER.extract_article_text(html)
        self.assertIn("النافذة", text)
        self.assertIn("الغرفة", text)
        self.assertNotIn("مقالات مقترحة", text)
        self.assertNotIn("قائمة روابط", text)
        self.assertNotIn("hiddenText", text)

    def test_article_extractor_decodes_utf8_bytes_without_predecoding(self):
        html = """<html><body><main><article>
        <h1>النافذة في المنزل</h1>
        <p>تدخل النافذة الضوء والهواء إلى الغرفة، ويغلق الناس الشباك عند البرد.</p>
        <p>توجد في المنزل أبواب وجدران وأرضيات، وتحتاج إلى صيانة دورية.</p>
        </article></main></body></html>""".encode("utf-8")
        text = BUILDER.extract_article_text(html)
        self.assertIn("النافذة", text)
        self.assertIn("الغرفة", text)
        self.assertGreaterEqual(BUILDER._arabic_char_count(text), 80)

    def test_http_fetch_keeps_original_bytes_despite_wrong_server_encoding(self):
        page = "<html><meta charset='utf-8'><body>النافذة والبيت</body></html>".encode("utf-8")
        response = Mock(status_code=200, is_redirect=False, is_permanent_redirect=False)
        response.encoding = "ISO-8859-1"
        response.headers = {"Content-Type": "text/html"}
        response.iter_content.return_value = [page]
        robots = Mock()
        robots.can_fetch.return_value = True
        throttle = Mock()
        with patch.object(BUILDER.requests, "get", return_value=response):
            result, _, status = BUILDER.fetch_html_page("https://example.org/a", robots, throttle)
        self.assertEqual(status, "fetched")
        self.assertEqual(result, page)
        self.assertIn("النافذة", str(BUILDER.BeautifulSoup(result, "html.parser")))

    def test_discovered_pages_require_an_article_heading_and_prose(self):
        index = "<h1>آخر المقالات</h1><ul><li>موضوع عن البيت والنوافذ والأبواب</li></ul>"
        prose = (
            "<h1>البيت والضوء</h1><article>"
            "<p>تدخل أشعة الشمس من النافذة إلى الغرفة فتمنح المكان الدفء والضوء وتساعد على تجديد الهواء داخل المنزل.</p>"
            "<p>يعتني أفراد الأسرة بفتح النوافذ وتنظيفها بشكل منتظم، ويغلقونها عندما يشتد البرد أو تكثر الأتربة في الخارج.</p>"
            "</article>"
        )
        self.assertFalse(BUILDER.has_article_structure(index))
        self.assertTrue(BUILDER.has_article_structure(prose.encode("utf-8")))

    def test_requested_preferences_are_single_words_and_cities_are_not_phrases(self):
        required = {
            "المدينة", "مكة", "القرآن", "عمان", "غزة", "القدس", "الشام",
            "مكيف", "حمامات", "نافذة", "بطانية", "وسادة", "رخام", "أسفلت",
            "الحجر", "السماء", "جهنم", "السعودية", "الإمارات", "القاهرة",
            "موريتانيا", "موروني", "نواكشوط",
            "الرياض", "صنعاء", "عدن", "مطرقة", "سباك", "كهربائي", "مدرسة",
        }
        self.assertTrue(required.issubset(set(BUILDER.PRIORITY_SEEDS)))
        self.assertEqual(BUILDER.PRIORITY_SEEDS.count("عمان"), 1)
        self.assertNotIn("المدينة المنورة", BUILDER.PRIORITY_SEEDS)
        self.assertNotIn("القرآن الكريم", BUILDER.PRIORITY_SEEDS)
        self.assertTrue(all(" " not in item for item in BUILDER.PRIORITY_SEEDS))
        self.assertEqual(len(BUILDER.ARAB_COUNTRY_SEEDS), 23)
        self.assertTrue({
            "ميزانية", "ادخار", "زراعة", "تربة", "فيضانات", "فضاء", "كوكب",
            "إسعاف", "خصوصية", "أسرة", "تربية", "رعاية",
        }.issubset(set(BUILDER.PRIORITY_SEEDS)))

    def test_selects_only_attested_forms_and_applies_existing_and_block_filters(self):
        counts = Counter({
            "نافذة": 50,
            "بيت": 40,
            "مكيف": 30,
            "كلمةمحظورة": 20,
            "مقطعمنعكلمة": 10,
        })
        result, stats = BUILDER.select_vocabulary(
            counts,
            {"مكيف"},
            {"كلمةمحظورة"},
            {"مقطعمنع"},
            target_words=10,
            priority_seeds=("نافذة", "مفقودة", "مكيف", "بيت"),
        )
        self.assertEqual(result, ["نافذة", "بيت"])
        self.assertEqual(stats["output_forms"], 2)
        self.assertEqual(stats["requested_target_forms"], 10)
        self.assertNotIn("مفقودة", result)
        self.assertNotIn("مكيف", result)
        self.assertNotIn("كلمةمحظورة", result)
        self.assertNotIn("مقطعمنعكلمة", result)
        self.assertTrue(all(" " not in word for word in result))

    def test_priority_forms_are_not_added_when_absent_from_source_counts(self):
        result, _ = BUILDER.select_vocabulary(
            Counter({"نافذة": 1}), set(), set(), set(), target_words=5,
            priority_seeds=("مدينة", "مكة", "نافذة"),
        )
        self.assertEqual(result, ["نافذة"])

    def test_document_threshold_keeps_attested_priority_but_drops_other_singletons(self):
        result, stats = BUILDER.select_vocabulary(
            Counter({"نافذة": 1, "ميزانية": 9, "عمارة": 8, "كتابة": 3}),
            set(), set(), set(), target_words=10,
            priority_seeds=(word for word in ("نافذة", "ميزانية")),
            document_counts=Counter({"نافذة": 1, "ميزانية": 1, "عمارة": 1, "كتابة": 2}),
            min_documents=2,
        )
        self.assertEqual(result, ["كتابة", "نافذة"])
        self.assertNotIn("ميزانية", result)
        self.assertEqual(stats["below_page_frequency_threshold"], 2)

    def test_deduplicates_using_keyboard_suggestion_identity(self):
        result, _ = BUILDER.select_vocabulary(
            Counter({"أمان": 5, "امان": 4, "هدى": 3, "هدي": 2}),
            {"امان"}, set(), set(), target_words=10, priority_seeds=(),
        )
        self.assertEqual(result, ["هدى"])
        self.assertEqual(BUILDER.suggestion_identity("أمان"), BUILDER.suggestion_identity("امان"))

    def test_raises_for_nonpositive_target(self):
        with self.assertRaises(ValueError):
            BUILDER.select_vocabulary(Counter({"نافذة": 1}), set(), set(), set(), target_words=0)

    def test_existing_suggestions_match_actual_single_word_candidates(self):
        with tempfile.TemporaryDirectory() as directory:
            assets = Path(directory)
            (assets / "suggestion_words_ar.txt").write_text("مكيف\nنافذة\n", encoding="utf-8")
            (assets / "suggestion_words_ar_corpus.txt").write_text("بيت\n", encoding="utf-8")
            (assets / "next_words_ar.json").write_text('{"سياق مركب":["باب","غرفة"]}', encoding="utf-8")
            (assets / "next_words_ar_corpus.json").write_text('{"مكة":["عمان"]}', encoding="utf-8")
            existing = BUILDER.load_existing_suggestions(
                assets, blocked_words=set(), blocked_fragments=set()
            )
        self.assertTrue({"مكيف", "نافذة", "بيت", "باب", "غرفة", "عمان"}.issubset(existing))
        self.assertNotIn("سياق", existing)
        self.assertNotIn("مكة", existing)

    def test_dialect_phrase_tokens_are_single_word_contextual_candidates(self):
        with tempfile.TemporaryDirectory() as directory:
            assets = Path(directory)
            (assets / "arabic_dialect_phrases.txt").write_text(
                "1. اللهجة الأردنية (عامية)\nحي الله بالضيوف الكرام نورتوا عمان\n",
                encoding="utf-8",
            )
            existing = BUILDER.load_existing_suggestions(
                assets, blocked_words=set(), blocked_fragments=set()
            )
        self.assertTrue({"حي", "الله", "بالضيوف", "الكرام", "نورتوا", "عمان"}.issubset(existing))

    def test_non_article_product_and_course_pages_are_excluded(self):
        self.assertTrue(BUILDER.is_eligible_article_page({
            "page_type": "مقال تثقيفي", "url": "https://example.org/ar/article/house"
        }))
        for page in (
            {"page_type": "discovered_article_candidate", "url": "https://example.org/ar/cat/taps"},
            {"page_type": "discovered_article_candidate", "url": "https://example.org/ar/products/book"},
            {"page_type": "lesson", "url": "https://example.org/course/algebra"},
            {"page_type": "صفحة وصف مقررات تعليمية", "title": "وصف المقررات الدراسية للبرنامج", "url": "https://example.org/ar/CE_Courses"},
        ):
            self.assertFalse(BUILDER.is_eligible_article_page(page))

    def test_source_manifest_deduplicates_urls_and_rejects_non_http_values(self):
        with tempfile.TemporaryDirectory() as directory:
            manifest = Path(directory) / "sources.json"
            manifest.write_text(json.dumps({"pages": [
                {"url": "https://example.org/article", "title": "مقال"},
                {"url": "https://example.org/article", "title": "تكرار"},
                {"url": "file:///tmp/not-a-page", "title": "ملف"},
            ]}), encoding="utf-8")
            pages = BUILDER.load_source_pages(manifest)
        self.assertEqual(len(pages), 1)
        self.assertEqual(pages[0]["url"], "https://example.org/article")

    def test_deterministic_gzip_matches_plain_file(self):
        with tempfile.TemporaryDirectory() as directory:
            plain = Path(directory) / "words.txt"
            packed = Path(directory) / "words.txt.gz"
            BUILDER.write_lines(plain, ["نافذة", "مكيف"])
            BUILDER.write_deterministic_gzip(plain, packed)
            expected = packed.read_bytes()
            BUILDER.write_deterministic_gzip(plain, packed)
            self.assertEqual(packed.read_bytes(), expected)
            with gzip.open(packed, "rt", encoding="utf-8") as source:
                self.assertEqual(source.read(), "نافذة\nمكيف\n")


if __name__ == "__main__":
    unittest.main()
