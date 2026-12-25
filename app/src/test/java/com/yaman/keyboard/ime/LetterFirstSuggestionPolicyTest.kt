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

    @Test fun selectionUpdateCoalescesIntoScheduledKeyRefresh() {
        // onUpdateSelection يصل بعد كل حرف: إن كان تحديث الحرف
        // المؤجل مجدولاً اندمج فيه فلا حساب فوري ولا ثانٍ، وإن لم
        // يكن جُدول مؤجلاً مثله لا فورياً يسبق الضغطة التالية.
        val policy = LetterFirstSuggestionPolicy()
        policy.onKey()
        assertTrue(policy.tryMarkScheduled())
        assertFalse(policy.onSelection())
        assertFalse(policy.tryMarkScheduled())
        val gen = policy.latestGeneration()
        assertTrue(policy.shouldRun(gen))
        policy.markRun(gen)
        assertTrue(policy.onSelection())
        assertFalse(policy.onSelection())
        val selectionGen = policy.latestGeneration()
        assertTrue(policy.shouldRun(selectionGen))
        policy.markRun(selectionGen)
        assertFalse(policy.shouldRun(selectionGen))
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
