package com.yaman.keyboard.ime

import java.util.Locale

internal enum class EmojiContextMode(val id: String) { TRIGGER("trigger"), NEXT("next") }

internal data class EmojiContext(val mode: EmojiContextMode, val cue: String)

/** Contextual emoji ranking with no text storage: only a normalized short cue is returned. */
internal object EmojiContextSuggestions {
    private val wordPattern = Regex("[\\p{L}][\\p{L}\\p{M}'’]*")
    private val diacritics = Regex("[\\u064B-\\u065F\\u0670\\u06D6-\\u06ED]")

    private val defaults = mapOf(
        Lang.AR to mapOf(
            EmojiContextMode.TRIGGER to mapOf(
                "هه" to listOf("😂", "🤣"), "هههه" to listOf("😂", "🤣"),
                "مض" to listOf("😂", "🤣"), "ضحك" to listOf("😂", "🤣"), "يضحك" to listOf("😂", "🤣"),
                "حب" to listOf("❤️", "🥰"), "احب" to listOf("❤️", "🥰"),
                "حزين" to listOf("😢", "😭"), "مبروك" to listOf("🎉", "🥳"),
            ),
            EmojiContextMode.NEXT to mapOf(
                "مضحك" to listOf("😂", "🤣"), "ضحك" to listOf("😂", "🤣"), "نكتة" to listOf("😂", "🤣"),
                "شكرا" to listOf("🙏", "😊"), "شكرا لك" to listOf("🙏", "❤️"), "احب" to listOf("❤️", "🥰"),
                "حزين" to listOf("😢", "😭"), "سعيد" to listOf("😊", "🥳"), "قهوة" to listOf("☕", "😊"),
                "طعام" to listOf("🍽️", "😋"), "مبروك" to listOf("🎉", "🥳"),
            ),
        ),
        Lang.EN to mapOf(
            EmojiContextMode.TRIGGER to mapOf(
                "ha" to listOf("😂", "🤣"), "haha" to listOf("😂", "🤣"), "lol" to listOf("😂", "🤣"),
                "lmao" to listOf("😂", "🤣"), "funny" to listOf("😂", "🤣"), "laugh" to listOf("😂", "🤣"),
                "love" to listOf("❤️", "🥰"), "sad" to listOf("😢", "😭"),
            ),
            EmojiContextMode.NEXT to mapOf(
                "funny" to listOf("😂", "🤣"), "laugh" to listOf("😂", "🤣"), "joke" to listOf("😂", "🤣"),
                "haha" to listOf("😂", "🤣"), "thanks" to listOf("🙏", "😊"), "thank you" to listOf("🙏", "❤️"),
                "love" to listOf("❤️", "🥰"), "sad" to listOf("😢", "😭"), "happy" to listOf("😊", "🥳"),
                "coffee" to listOf("☕", "😊"), "food" to listOf("🍽️", "😋"), "congrats" to listOf("🎉", "🥳"),
            ),
        ),
    )

    fun normalize(value: String): String = value.lowercase(Locale.ROOT).replace(diacritics, "")

    /** Only accepts one pictographic emoji (including a joined family or flag), never plain digits or arbitrary symbols. */
    fun isEligibleEmoji(value: String): Boolean {
        if (value.isEmpty() || value.codePointCount(0, value.length) > 16 || value.any { it.isWhitespace() || it.isLetter() || it == '@' }) return false
        val points = value.codePoints().toArray()
        if (points.isEmpty()) return false
        if (points.lastOrNull() == 0x20E3) {
            val base = points.firstOrNull() ?: return false
            return points.size in 2..3 && (base in '0'.code..'9'.code || base == '#'.code || base == '*'.code) &&
                points.drop(1).all { it == 0xFE0F || it == 0x20E3 } && points.count { it == 0x20E3 } == 1
        }
        if (points.any { it == 0x20E3 || it in 0x1F3FB..0x1F3FF }) return false
        var pictographs = 0
        var joiners = 0
        var regionalIndicators = 0
        var previousWasEmoji = false
        var previousWasJoiner = false
        for (point in points) {
            when {
                point in 0x1F1E6..0x1F1FF -> { regionalIndicators++; previousWasEmoji = true; previousWasJoiner = false }
                point == 0x200D -> {
                    if (!previousWasEmoji || previousWasJoiner) return false
                    joiners++; previousWasEmoji = false; previousWasJoiner = true
                }
                point == 0xFE0F -> { if (!previousWasEmoji && !previousWasJoiner) return false; previousWasJoiner = false }
                point in 0xE0020..0xE007F -> { if (!previousWasEmoji) return false; previousWasJoiner = false }
                isPictograph(point) -> { pictographs++; previousWasEmoji = true; previousWasJoiner = false }
                else -> return false
            }
        }
        if (regionalIndicators > 0) return regionalIndicators == 2 && pictographs == 0 && joiners == 0
        if (joiners == 0) return pictographs == 1
        return pictographs >= 2 && joiners == pictographs - 1 && !previousWasJoiner
    }

    private fun isPictograph(point: Int): Boolean =
        point in 0x1F000..0x1FAFF || point in 0x2600..0x27BF || point in 0x2300..0x23FF || point in 0x2B00..0x2BFF

    /** Classify the cursor tail as an in-progress cue or a completed-word next-token cue. */
    fun context(beforeCursor: String, language: Lang): EmojiContext? {
        if (beforeCursor.isEmpty()) return null
        val isNext = beforeCursor.last().isWhitespace()
        val text = beforeCursor.trimEnd()
        val rawTokens = text.split(Regex("\\s+")).takeLast(if (isNext) 2 else 1)
        if (rawTokens.isEmpty() || rawTokens.any { !wordPattern.matches(it) }) return null
        val cue = rawTokens.joinToString(" ")
        val normalized = normalize(cue)
        val cueTokens = normalized.split(' ')
        if (cueTokens.any { !isSuggestionLanguageText(it, language) || it.codePointCount(0, it.length) > 40 }) return null
        val mode = if (isNext) EmojiContextMode.NEXT else EmojiContextMode.TRIGGER
        if (mode == EmojiContextMode.TRIGGER && normalized.codePointCount(0, normalized.length) < 2) return null
        // Reject punctuation, numeric text, or other non-word material inside the cue rather than leaking fragments.
        if (cue.trim().split(Regex("\\s+")).any { !wordPattern.matches(it) }) return null
        return EmojiContext(mode, normalized)
    }

    /** Learned associations outrank community counts; bundled examples seed useful first-run behavior. */
    fun suggest(
        context: EmojiContext?,
        language: Lang,
        learned: Map<String, Map<String, Int>>,
        community: List<String> = emptyList(),
        limit: Int = 2,
    ): List<String> {
        if (context == null) return emptyList()
        val scores = linkedMapOf<String, Double>()
        val priorities = linkedMapOf<String, Int>()
        fun add(emoji: String, score: Double, priority: Int) {
            if (!isEligibleEmoji(emoji)) return
            val oldPriority = priorities[emoji]
            when {
                oldPriority == null || priority > oldPriority -> { priorities[emoji] = priority; scores[emoji] = score }
                priority == oldPriority -> scores[emoji] = (scores[emoji] ?: 0.0) + score
            }
        }
        val mode = context.mode
        val cue = normalize(context.cue)
        val seedMap = defaults[language]?.get(mode).orEmpty()
        seedMap.forEach { (seedCue, emojis) ->
            val matches = if (mode == EmojiContextMode.TRIGGER) {
                cue.length >= 2 && (seedCue.startsWith(cue) || cue.startsWith(seedCue))
            } else seedCue == cue || cue.endsWith(" $seedCue")
            if (matches) emojis.forEachIndexed { index, emoji -> add(emoji, 20.0 - index, 1) }
        }
        learned.forEach { (key, emojis) ->
            val (keyMode, savedCue) = key.split('|', limit = 2).let { it.firstOrNull().orEmpty() to it.getOrElse(1) { "" } }
            if (keyMode != mode.id) return@forEach
            val normalizedSavedCue = normalize(savedCue)
            val matches = if (mode == EmojiContextMode.TRIGGER) {
                cue.length >= 2 && (normalizedSavedCue.startsWith(cue) || cue.startsWith(normalizedSavedCue))
            } else normalizedSavedCue == cue || cue.endsWith(" $normalizedSavedCue")
            if (matches) emojis.forEach { (emoji, count) -> add(emoji, 300.0 + count.coerceAtMost(100), 3) }
        }
        community.forEachIndexed { index, emoji -> add(emoji, 200.0 - index, 2) }
        return scores.keys.sortedWith(compareByDescending<String> { priorities[it] ?: 0 }.thenByDescending { scores[it] ?: 0.0 }).take(limit)
    }
}
