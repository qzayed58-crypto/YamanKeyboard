package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionSearchPolicyTest {

    @Test fun searchLimitIsTwentyAndDisplayLimitIsSeven() {
        // العشرون حد بحث الإضافة عند كل حرف، ولا يُقترح إلا سبعة.
        // المتعلم والسياق خارج حد العشرين ولهما الأولوية ضمن السبعة.
        assertEquals(20, SuggestionSearchPolicy.MAX_CANDIDATES_PER_KEYSTROKE)
        assertEquals(7, SuggestionSearchPolicy.MAX_SUGGESTIONS)
        assertEquals(20, MAX_SUGGESTION_CANDIDATE_WINDOW)
        assertEquals(7, TARGET_SUGGESTION_COUNT)
    }

    @Test fun rapidKeysCoalesceIntoOneDelayedRefresh() {
        val policy = SuggestionRefreshPolicy()
        // كل نقرة سريعة تؤجل التحديث القصير نفسه، فلا بحث مع كل حرف.
        assertEquals(40L, policy.onKey(0L))
        assertEquals(40L, policy.onKey(20L))
        assertEquals(40L, policy.onKey(45L))
    }

    @Test fun continuousTypingRefreshesWithinMaxWait() {
        val policy = SuggestionRefreshPolicy()
        var now = 0L
        var delay = policy.onKey(now)
        // كتابة متواصلة كل 30 مللي ثانية: التحديث لا يتجمد حتى
        // التوقف، بل يصل خلال سقف الانتظار من أول نقرة معلقة.
        while (now + delay > SuggestionRefreshPolicy.MAX_WAIT_MS) {
            now += 30L
            delay = policy.onKey(now)
        }
        assertTrue(now + delay <= SuggestionRefreshPolicy.MAX_WAIT_MS)
        assertEquals(0L, policy.onKey(SuggestionRefreshPolicy.MAX_WAIT_MS))
    }

    @Test fun refreshStartsANewCoalescingWindow() {
        val policy = SuggestionRefreshPolicy()
        policy.onKey(0L)
        policy.onRefreshed()
        // بعد التوقف والتحديث، النقرة التالية نافذة دمج جديدة.
        assertEquals(40L, policy.onKey(500L))
    }

    @Test fun verbSearchExaminesIndexedCandidatesAndStillSuggests() {
        // البحث في عشرين جذراً مرشحاً من فهرس الأحرف الأولى،
        // والصيغ المستعملة تبقى تظهر ضمن السبعة.
        assertTrue(VerbSuggestions.suggestVerbCandidates("يكتب", 7).contains("يكتب"))
        assertTrue(VerbSuggestions.suggestVerbCandidates("عصبت", 7).any { it.startsWith("عصّبت") })
        assertTrue(
            VerbSuggestions.suggestVerbCandidates("مايكت", 7, setOf("yemen"))
                .contains("مايكتبش"),
        )
        // صيغ التفضيل بعد العشرين في القائمة تبقى تظهر عند كتابة
        // بدايتها، وبضميرها عند إكمالها، داخل حد البحث نفسه.
        assertTrue(VerbSuggestions.suggestVerbCandidates("أغب", 7).contains("أغبى"))
        assertTrue(VerbSuggestions.suggestVerbCandidates("أحبك", 7).contains("أحبك"))
    }
}
