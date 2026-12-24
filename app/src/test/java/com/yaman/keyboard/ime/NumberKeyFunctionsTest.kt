package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NumberKeyFunctionsTest {
    @Test
    fun everyDigitHasItsFunctionAndCornerGlyph() {
        val expected = mapOf(
            1 to NumberKeyFunctions.Function.FONT,
            2 to NumberKeyFunctions.Function.COPY_ALL,
            3 to NumberKeyFunctions.Function.CUT,
            4 to NumberKeyFunctions.Function.SELECT_ALL,
            5 to NumberKeyFunctions.Function.BACKGROUNDS,
            6 to NumberKeyFunctions.Function.PASTE_LATEST,
            7 to NumberKeyFunctions.Function.UNDO_DELETE,
            8 to NumberKeyFunctions.Function.SEARCH,
            9 to NumberKeyFunctions.Function.TRANSLATE,
            0 to NumberKeyFunctions.Function.TOGGLE_DIGIT_ROW,
        )
        expected.forEach { (digit, function) ->
            assertEquals(function, NumberKeyFunctions.functionFor(digit))
            assertTrue(function.cornerGlyph.isNotEmpty())
        }
        // علامة زاوية الصفر ٠١ تدل على تبديل صف الأرقام،
        // وعلامة 8 البحث 🔍، والترجمة 🌐 على 9 قرب اليد اليمنى،
        // والخط Aa على 1.
        assertEquals("٠١", NumberKeyFunctions.functionFor(0)?.cornerGlyph)
        assertEquals("🔍", NumberKeyFunctions.functionFor(8)?.cornerGlyph)
        assertEquals("🌐", NumberKeyFunctions.functionFor(9)?.cornerGlyph)
        assertEquals("Aa", NumberKeyFunctions.functionFor(1)?.cornerGlyph)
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
    fun digitRowTogglesBetweenArabicAndEnglishForms() {
        // الصف نفسه يتبدّل: عربي ٠١٢٣٤٥٦٧٨٩ وإنجليزي 0123456789،
        // والنقرة القصيرة تكتب الرقم بصيغة الصف الحالية، ومنها الصفر.
        assertEquals("٠١٢٣٤٥٦٧٨٩", (0..9).joinToString("") {
            NumberKeyFunctions.digitLabel(it, arabicRow = true)
        })
        assertEquals("0123456789", (0..9).joinToString("") {
            NumberKeyFunctions.digitLabel(it, arabicRow = false)
        })
        assertEquals("٠", NumberKeyFunctions.digitLabel(0, arabicRow = true))
        assertEquals("0", NumberKeyFunctions.digitLabel(0, arabicRow = false))
        // علامة الزاوية تدل على الصيغة الأخرى التي سيبدّل إليها الصف.
        assertEquals("01", NumberKeyFunctions.digitRowCornerGlyph(arabicRow = true))
        assertEquals("٠١", NumberKeyFunctions.digitRowCornerGlyph(arabicRow = false))
        // أرقام الرموز دائماً عكس صف الأرقام فلا صفان بصيغة واحدة.
        assertEquals(false, NumberKeyFunctions.effectiveArabicDigitRow(arabicDigitRow = true, symbolsLayout = true))
        assertEquals(true, NumberKeyFunctions.effectiveArabicDigitRow(arabicDigitRow = false, symbolsLayout = true))
        assertEquals(true, NumberKeyFunctions.effectiveArabicDigitRow(arabicDigitRow = true, symbolsLayout = false))
        assertEquals(false, NumberKeyFunctions.effectiveArabicDigitRow(arabicDigitRow = false, symbolsLayout = false))
        assertEquals("0", NumberKeyFunctions.digitLabel(0,
            NumberKeyFunctions.effectiveArabicDigitRow(arabicDigitRow = true, symbolsLayout = true)))
        assertEquals("٠", NumberKeyFunctions.digitLabel(0,
            NumberKeyFunctions.effectiveArabicDigitRow(arabicDigitRow = false, symbolsLayout = true)))
    }

    @Test
    fun oneCornerGlyphFollowsKeyboardLanguage() {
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
