package com.yaman.keyboard.ime

/**
 * هل أُرسل النص؟ الحقل كان يحوي المسودة كاملة والمؤشر في آخرها بلا تحديد،
 * ثم خلا دفعة واحدة دون أن يحذفه المستخدم.
 */
internal object SentDraftPolicy {
    fun wasSent(draft: String, oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int): Boolean =
        newSelStart == 0 && newSelEnd == 0 && oldSelStart == oldSelEnd && oldSelStart > 1 &&
            (draft.length >= 120 || draft.length == oldSelStart)
}
