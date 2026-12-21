package com.yaman.keyboard.ime

/**
 * إيقاف تحميل الاقتراحات أثناء الحذف السريع.
 *
 * الضغطة الواحدة حذف واحد واقتراحات عادية. أما الضغط المطول على زر
 * الحذف أو النقر المتكرر أكثر من ثلاث نقرات في الثانية، فكل حرف
 * يُحذف يعيد الاقتراحات فتتسارع الدوال وتتداخل ويصير تعليق أحياناً.
 * لذلك تتوقف الاقتراحات أثناء الحذف التدريجي حتى يرفع المستخدم يده
 * أو يتوقف عن النقر، ثم تعود بعد نصف ثانية من آخر حذف. يطبق ذلك
 * في العربية والإنجليزية وكل اللغات.
 */
internal class BackspaceSuggestionPolicy {
    private val recentBackspaces = ArrayDeque<Long>()
    private var suppressedUntilMs = 0L

    /** يسجل حذفاً ويعيد true إن صارت الاقتراحات موقوفة الآن. */
    fun onBackspace(nowMs: Long): Boolean {
        while (recentBackspaces.isNotEmpty() &&
            nowMs - recentBackspaces.first() > WINDOW_MS
        ) {
            recentBackspaces.removeFirst()
        }
        recentBackspaces.addLast(nowMs)
        if (recentBackspaces.size > MAX_PER_WINDOW) {
            suppressedUntilMs = nowMs + RESUME_DELAY_MS
        }
        return isSuppressed(nowMs)
    }

    /** أي زر آخر ينهي الإيقاف فوراً، فالكتابة تعيد الاقتراحات. */
    fun onOtherKey() {
        recentBackspaces.clear()
        suppressedUntilMs = 0L
    }

    fun isSuppressed(nowMs: Long): Boolean = nowMs < suppressedUntilMs

    companion object {
        /** أكثر من ثلاث نقرات حذف في الثانية يوقف الاقتراحات. */
        const val MAX_PER_WINDOW = 3
        const val WINDOW_MS = 1000L

        /** تعود الاقتراحات بعد نصف ثانية من آخر حذف. */
        const val RESUME_DELAY_MS = 500L
    }
}
