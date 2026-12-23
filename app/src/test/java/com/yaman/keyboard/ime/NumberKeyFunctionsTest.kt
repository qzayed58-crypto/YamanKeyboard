package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NumberKeyFunctionsTest {
    @Test
    fun everyDigitHasItsFunctionAndCornerGlyph() {
        val expected = mapOf(
            1 to NumberKeyFunctions.Function.TRANSLATE,
            2 to NumberKeyFunctions.Function.COPY_ALL,
            3 to NumberKeyFunctions.Function.CUT,
            4 to NumberKeyFunctions.Function.SELECT_ALL,
            5 to NumberKeyFunctions.Function.BACKGROUNDS,
            6 to NumberKeyFunctions.Function.PASTE_LATEST,
            7 to NumberKeyFunctions.Function.UNDO_DELETE,
            8 to NumberKeyFunctions.Function.SEARCH,
            9 to NumberKeyFunctions.Function.FONT,
            0 to NumberKeyFunctions.Function.CONVERT_DIGITS,
        )
        expected.forEach { (digit, function) ->
            assertEquals(function, NumberKeyFunctions.functionFor(digit))
            assertTrue(function.cornerGlyph.isNotEmpty())
        }
        // علامة زاوية الصفر ٠١ تدل على تحويل الأرقام،
        // وعلامة 8 البحث 🔍.
        assertEquals("٠١", NumberKeyFunctions.functionFor(0)?.cornerGlyph)
        assertEquals("🔍", NumberKeyFunctions.functionFor(8)?.cornerGlyph)
        assertEquals(333L, NumberKeyFunctions.LONG_PRESS_MS)
        assertEquals(6, NumberKeyFunctions.digitOf("6"))
        assertEquals(6, NumberKeyFunctions.digitOf("٦"))
        assertNull(NumberKeyFunctions.digitOf("a"))
        assertNull(NumberKeyFunctions.digitOf("12"))
    }

    @Test
    fun undoRestoresLastDeletionOnceOnly() {
        val undo = SingleShotDeleteUndo()
        undo.recordDeleted("سلام", "host", 1_000L)
        assertEquals("سلام", undo.undoOnce("host"))
        // مرة واحدة: الثانية لا ترجع شيئاً.
        assertNull(undo.undoOnce("host"))
        // سياق آخر لا يأخذ حذف غيره.
        undo.recordDeleted("نص", "host", 2_000L)
        assertNull(undo.undoOnce("translate"))
        assertEquals("نص", undo.undoOnce("host"))
    }

    @Test
    fun rapidBackspacesMergeIntoOneLastDeletion() {
        val undo = SingleShotDeleteUndo()
        // حذف حرفاً حرفاً بسرعة: آخر حذف واحد يرجع كله مرة واحدة.
        undo.recordDeleted("م", "host", 0L)
        undo.recordDeleted("ا", "host", 200L)
        undo.recordDeleted("ل", "host", 400L)
        undo.recordDeleted("س", "host", 600L)
        assertEquals("سلام", undo.undoOnce("host"))
        assertNull(undo.undoOnce("host"))
        // حذف بعد فاصل طويل حذف جديد وحده.
        undo.recordDeleted("أ", "host", 10_000L)
        undo.recordDeleted("ب", "host", 20_000L)
        assertEquals("ب", undo.undoOnce("host"))
    }


    @Test
    fun convertDigitsTogglesArabicAndEnglishNumerals() {
        // إلى العربية ٠١٢٣٤٥٦٧٨٩ ثم العودة إلى الإنجليزية بالنقرة التالية.
        assertEquals("٠١٢٣٤٥٦٧٨٩", NumberKeyFunctions.convertDigits("0123456789"))
        assertEquals("0123456789", NumberKeyFunctions.convertDigits("٠١٢٣٤٥٦٧٨٩"))
        val once = NumberKeyFunctions.convertDigits("السعر 123 ريالاً")
        assertEquals("السعر ١٢٣ ريالاً", once)
        assertEquals("السعر 123 ريالاً", NumberKeyFunctions.convertDigits(once))
        // غير الأرقام يبقى كما هو.
        assertEquals("سلام", NumberKeyFunctions.convertDigits("سلام"))
    }

    @Test
    fun zeroCornerGlyphFollowsCurrentDigits() {
        // أرقام عربية: العلامة 01 تدل على ما ستتحول إليه.
        assertEquals("01", NumberKeyFunctions.digitCornerGlyph("السعر ١٢٣ ريالاً"))
        // أرقام إنجليزية: العلامة ٠١.
        assertEquals("٠١", NumberKeyFunctions.digitCornerGlyph("السعر 123 ريالاً"))
        // لا أرقام أو نص فارغ: الافتراضية ٠١.
        assertEquals("٠١", NumberKeyFunctions.digitCornerGlyph("سلام"))
        assertEquals("٠١", NumberKeyFunctions.digitCornerGlyph(""))
        // الغلبة تحسم المختلط، والتعادل يرجع إلى الافتراضية.
        assertEquals("01", NumberKeyFunctions.digitCornerGlyph("١٢3"))
        assertEquals("٠١", NumberKeyFunctions.digitCornerGlyph("12٣"))
        assertEquals("٠١", NumberKeyFunctions.digitCornerGlyph("١2"))
        // بعد التحويل تنقلب العلامة إلى الجهة الأخرى.
        val converted = NumberKeyFunctions.convertDigits("123")
        assertEquals("01", NumberKeyFunctions.digitCornerGlyph(converted))
        assertEquals(
            "٠١",
            NumberKeyFunctions.digitCornerGlyph(NumberKeyFunctions.convertDigits(converted)),
        )
    }

    @Test
    fun nineCornerGlyphFollowsKeyboardLanguage() {
        // العربية ع، والإنجليزية وكل لغة لاتينية Aa كما هي.
        assertEquals("ع", NumberKeyFunctions.fontCornerGlyph("ar"))
        assertEquals("Aa", NumberKeyFunctions.fontCornerGlyph("en"))
        assertEquals("Aa", NumberKeyFunctions.fontCornerGlyph("tr"))
        assertEquals("Aa", NumberKeyFunctions.fontCornerGlyph("fr"))
        assertEquals("Aa", NumberKeyFunctions.fontCornerGlyph("es"))
    }

    @Test
    fun numberPopupScrollStaysInsideKeyboardBounds() {
        // محتوى أطول من المتاح تحت الأرقام: مرئي بقدر المتاح ويُمرَّر الباقي.
        assertEquals(200f, NumberPopupScroll.visibleHeight(600f, 200f), 0.001f)
        assertEquals(400f, NumberPopupScroll.maxScroll(600f, 200f), 0.001f)
        assertEquals(400f, NumberPopupScroll.clampScroll(999f, 600f, 200f), 0.001f)
        assertEquals(0f, NumberPopupScroll.clampScroll(-5f, 600f, 200f), 0.001f)
        // خلفيات 14 وخطوط 11/12 تتسع فلا تمرير ولا خلايا خارج الأسفل.
        assertEquals(0f, NumberPopupScroll.maxScroll(218f, 300f), 0.001f)
        assertEquals(218f, NumberPopupScroll.visibleHeight(218f, 300f), 0.001f)
        // سحب صغير نقرة اختيار، وسحب أكبر تمرير لا اختيار.
        assertTrue(!NumberPopupScroll.isScrollGesture(100f, 105f, 8f))
        assertTrue(NumberPopupScroll.isScrollGesture(100f, 130f, 8f))
    }
}
