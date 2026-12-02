package com.yaman.keyboard.ime

import java.util.Locale

/** Keeps severe profanity and sexualized insults out of bundled/shared suggestions. */
internal object SharedSuggestionPolicy {
    const val REMINDER_PHRASE = "Allah watches you."
    data class CompletedWordMask(val original: String, val replacement: String)

    private val blockedWords = setOf(
        // Strong English profanity and common inflections/compounds.
        "fuck", "fucks", "fucked", "fucking", "fuckin", "fucker", "fuckers",
        "fuckface", "fuckfaces", "fuckhead", "fuckheads", "fuckwit", "fuckwits",
        "fuckup", "fuckups", "motherfucker", "motherfuckers", "motherfucking",
        "motherfuckin", "sonofabitch", "sonofabitches",
        "shit", "shits", "shitty", "shittier", "shittiest", "shitting",
        "shithead", "shitheads", "shitbag", "shitbags", "shitshow", "shitshows",
        "bullshit", "bullshitting", "bullshitter", "bullshitters", "horseshit",
        "dipshit", "dipshits",
        "bitch", "bitches", "bitchy", "bitchier", "bitchiest", "bitching",
        "bitchiness", "bitchslap", "bitchslapped",
        "cunt", "cunts", "cuntish", "cunty", "cuntface", "cuntfaces",
        "whore", "whores", "whored", "whoring", "whorish", "whoredom",
        "slut", "sluts", "slutty", "sluttier", "sluttiest", "slutting",
        "asshole", "assholes", "arsehole", "arseholes", "twat", "twats",
        "cocksucker", "cocksuckers", "cocksucking", "dickhead", "dickheads",
        "pussy", "pussies",
        // Person-labels are excluded, while the neutral concept "adultery" remains allowed.
        "adulteress", "adulteresses", "adulterer", "adulterers",
        // Unambiguous severe racial slurs.
        "nigger", "niggers", "nigga", "niggas",
        // Explicit Arabic profanity and sexualized insults, including common spelling variants.
        "كس", "كسك", "كسه", "كسها", "كسهم", "كسكم",
        "كسم", "كسمك", "كسمه", "كسمها", "كسمهم", "كسمكم",
        "شرموطة", "شرموطه", "شراميط", "شرموطات",
        "قحبة", "قحبه", "قحاب", "قحبات",
        "عاهرة", "عاهره", "عاهر", "عاهرات",
        "زاني", "زانية", "زانيه", "زانيون", "زانيات", "زناة",
        "منيوك", "منيوكة", "منيوكه", "منيوكين", "منيوكات",
        "نيك", "نايك", "نايكة", "نايكه", "نايكين", "نايكات",
        "زب", "زبي", "زبك", "زبه", "زبها", "زبهم",
        "طيز", "طيزي", "طيزك", "طيزه", "طيزها",
        "عرص", "معرص", "معرصة", "خول", "خولات",
    ).mapTo(linkedSetOf()) { normalizeToken(it) }

    private val tokenPattern = Regex("[\\p{L}\\p{M}]+(?:['’][\\p{L}\\p{M}]+)*")
    private val arabicLetterPattern = Regex("[\\u0600-\\u06FF]")

    /** True when any word in a candidate/phrase is unsuitable for shared suggestions. */
    fun containsBlockedWord(text: String): Boolean =
        tokenPattern.findAll(text).any { isBlockedToken(it.value) } ||
            ArabicWordExclusionPolicyProvider.current().containsBlockedWord(text)

    fun filterSuggestions(candidates: List<String>): List<String> =
        candidates.filterNot(::containsBlockedWord)

    /** Mask every blocked word for display, without changing the source kept in personal learning. */
    fun maskText(text: String): String = tokenPattern.replace(text) { match ->
        if (isBlockedToken(match.value)) maskWord(match.value) else match.value
    }

    /** Return a replacement only when a complete blocked word is at the end of the text. */
    fun completedWordMaskAtEnd(text: String): CompletedWordMask? {
        val match = tokenPattern.findAll(text).lastOrNull() ?: return null
        if (match.range.last != text.lastIndex || !isBlockedToken(match.value)) return null
        return CompletedWordMask(match.value, maskWord(match.value))
    }

    private fun maskWord(word: String): String {
        val letters = word.filter { char ->
            char != 'ـ' && Character.getType(char.code) !in setOf(
                Character.NON_SPACING_MARK.toInt(),
                Character.COMBINING_SPACING_MARK.toInt(),
                Character.ENCLOSING_MARK.toInt(),
            )
        }
        if (letters.isEmpty()) return ""
        return letters.first() + "*".repeat((letters.length - 1).coerceAtLeast(0))
    }

    private fun isBlockedToken(raw: String): Boolean {
        val token = normalizeToken(raw)
        if (token in blockedWords) return true
        if (ArabicWordExclusionPolicyProvider.current().isBlockedWord(raw)) return true
        if (!arabicLetterPattern.containsMatchIn(token)) return false

        // Recognize common Arabic conjunction/preposition and definite-article prefixes.
        val candidates = buildList<String> {
            add(token)
            listOf("و", "ف", "ب", "ك", "ل").forEach { prefix ->
                if (token.startsWith(prefix) && token.length > prefix.length) add(token.drop(prefix.length))
            }
            toList().forEach { value ->
                if (value.startsWith("ال") && value.length > 2) add(value.drop(2))
                if (value.startsWith("لل") && value.length > 2) add(value.drop(2))
            }
        }
        return candidates.any { it in blockedWords }
    }

    private fun normalizeToken(raw: String): String = buildString(raw.length) {
        raw.lowercase(Locale.ROOT).forEach { char ->
            when {
                char == 'ـ' -> Unit
                Character.getType(char.code) in setOf(
                    Character.NON_SPACING_MARK.toInt(),
                    Character.COMBINING_SPACING_MARK.toInt(),
                    Character.ENCLOSING_MARK.toInt(),
                ) -> Unit
                char in "أإآٱ" -> append('ا')
                char == 'ى' -> append('ي')
                char == '’' -> append('\'')
                else -> append(char)
            }
        }
    }
}
