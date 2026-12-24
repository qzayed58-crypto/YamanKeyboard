package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyTouchSensitivityPolicyTest {

    // مفتاحان بينهما فجوة 10: الأول 0..40 والثاني 50..90.
    private val rects = listOf(
        floatArrayOf(0f, 0f, 40f, 50f),
        floatArrayOf(50f, 0f, 90f, 50f),
    )

    @Test fun accidentalTouchInGapGoesToNearestKey() {
        // لمس في منتصف الفجوة أقرب للأول، وبعده أقرب للثاني،
        // فالنقرة العرضية تكتب ولا تضيع بين المفاتيح.
        assertEquals(0, KeyTouchSensitivityPolicy.nearestRectIndex(rects, 44f, 25f, 8f))
        assertEquals(1, KeyTouchSensitivityPolicy.nearestRectIndex(rects, 47f, 25f, 8f))
        // على حافة اللوحة فوق المفتاح بقليل يذهب إليه أيضاً.
        assertEquals(0, KeyTouchSensitivityPolicy.nearestRectIndex(rects, 20f, -5f, 8f))
        // بعيد عن كل المفاتيح: لا مفتاح.
        assertEquals(-1, KeyTouchSensitivityPolicy.nearestRectIndex(rects, 20f, 90f, 8f))
    }

    @Test fun accidentalHoldWritesAndIntentionalHoldOpensShortcuts() {
        // إمساك عرضي أقصر من 450 يكتب الحرف عند الرفع،
        // والمقصود الأطول يفتح اختصارات الحرف كما كان.
        assertTrue(KeyTouchSensitivityPolicy.isAccidentalHold(120L))
        assertTrue(KeyTouchSensitivityPolicy.isAccidentalHold(449L))
        assertFalse(KeyTouchSensitivityPolicy.isAccidentalHold(450L))
        assertEquals(450L, KeyTouchSensitivityPolicy.LETTER_LONG_PRESS_MS)
        // مطوّلة الأرقام وزر اللغة تبقى ثلث ثانية كما قرر المستخدم.
        assertEquals(333L, NumberKeyFunctions.LONG_PRESS_MS)
    }
}
