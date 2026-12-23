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
            8 to NumberKeyFunctions.Function.REDO_DELETE,
            9 to NumberKeyFunctions.Function.FONT,
            0 to NumberKeyFunctions.Function.CONVERT_DIGITS,
        )
        expected.forEach { (digit, function) ->
            assertEquals(function, NumberKeyFunctions.functionFor(digit))
            assertTrue(function.cornerGlyph.isNotEmpty())
        }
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
    fun redoReappliesUndoneDeletionOnceOnly() {
        val undo = SingleShotDeleteUndo()
        undo.recordDeleted("سلام", "host", 0L)
        assertEquals("سلام", undo.undoOnce("host"))
        assertEquals("سلام", undo.redoOnce("host"))
        assertNull(undo.redoOnce("host"))
        // حذف جديد يلغي الإعادة.
        undo.recordDeleted("أ", "host", 1_000L)
        assertEquals("أ", undo.undoOnce("host"))
        undo.recordDeleted("ب", "host", 2_000L)
        assertNull(undo.redoOnce("host"))
    }

    @Test
    fun digitsConvertBothWays() {
        assertEquals("عام ١٤٤٧ و٣ كتب", NumberKeyFunctions.convertDigits("عام 1447 و3 كتب"))
        assertEquals("عام 1447 و3 كتب", NumberKeyFunctions.convertDigits("عام ١٤٤٧ و٣ كتب"))
        assertEquals("بلا أرقام", NumberKeyFunctions.convertDigits("بلا أرقام"))
        assertEquals("12", NumberKeyFunctions.convertDigits("۱۲"))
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
