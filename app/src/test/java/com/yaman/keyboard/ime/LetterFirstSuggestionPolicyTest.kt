package com.yaman.keyboard.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LetterFirstSuggestionPolicyTest {

    @Test fun rapidPressesComputeOnlyLatestState() {
        // الأولوية لكتابة الحرف: ضغطات سريعة متراكمة قبل الإطار
        // التالي، فلا تُحسب اقتراحات إلا لآخر حالة وحدها.
        val policy = LetterFirstSuggestionPolicy()
        val first = policy.onKey()
        val second = policy.onKey()
        val third = policy.onKey()
        assertFalse(policy.shouldRun(first))
        assertFalse(policy.shouldRun(second))
        assertTrue(policy.shouldRun(third))
        policy.markRun(third)
        assertFalse(policy.shouldRun(third))
    }

    @Test fun newPressAfterRunSchedulesAgain() {
        val policy = LetterFirstSuggestionPolicy()
        val first = policy.onKey()
        policy.markRun(first)
        val second = policy.onKey()
        assertTrue(policy.shouldRun(second))
    }

    @Test fun immediateRefreshCancelsDeferred() {
        // تحديث فوري لسبب آخر يلغي المؤجل حتى لا يعيد الحساب بعده.
        val policy = LetterFirstSuggestionPolicy()
        val gen = policy.onKey()
        policy.cancelPending()
        assertFalse(policy.shouldRun(gen))
        val next = policy.onKey()
        assertTrue(policy.shouldRun(next))
    }
}
