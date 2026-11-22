package com.yaman.keyboard.ime

import android.content.Context
import android.content.SharedPreferences
import com.yaman.keyboard.sync.YamanSync

/**
 * Letter shortcuts live in their own private preferences file, separate from clipboard,
 * authentication, and suggestion data. The preferences are explicitly included in YamanSync.
 */
class LetterShortcutStore internal constructor(
    private val storage: LetterShortcutStorage,
    private val onChanged: () -> Unit = {},
) {
    constructor(context: Context) : this(
        SharedPreferencesLetterShortcutStorage(
            context.getSharedPreferences(PREFERENCES_FILE, Context.MODE_PRIVATE),
        ),
        { YamanSync.onLocalDataChanged(context.applicationContext) },
    )

    fun defaultPhrase(language: String, letter: String): String? {
        val canonical = canonicalLetter(language, letter) ?: return null
        return LetterShortcutDefaults.phrase(language, canonical)
    }

    fun isDefaultVisible(language: String, letter: String): Boolean {
        val key = entryKey(language, letter) ?: return false
        return storage.getString(hiddenDefaultKey(key)) != "1"
    }

    fun customPhrases(language: String, letter: String): List<String> {
        val key = entryKey(language, letter) ?: return emptyList()
        return storage.getString(customKey(key))
            .orEmpty()
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    fun add(language: String, letter: String, rawPhrase: String): AddResult = synchronized(YamanSync.identityLock) {
        val key = entryKey(language, letter) ?: return@synchronized AddResult.INVALID_LETTER
        val phrase = rawPhrase.replace('\n', ' ').replace('\r', ' ').trim()
        if (phrase.isEmpty()) return@synchronized AddResult.EMPTY
        if (phrase.codePointCount(0, phrase.length) > MAX_PHRASE_CODE_POINTS) return@synchronized AddResult.TOO_LONG
        if (phrase == defaultPhrase(language, letter)) return@synchronized AddResult.ALREADY_EXISTS
        val existing = customPhrases(language, letter)
        if (phrase in existing) return@synchronized AddResult.ALREADY_EXISTS
        storage.putString(customKey(key), (existing + phrase).joinToString("\n"))
        onChanged()
        AddResult.ADDED
    }

    /** Removes a user phrase or hides this letter's built-in phrase after explicit confirmation. */
    fun remove(language: String, letter: String, phrase: String): Boolean = synchronized(YamanSync.identityLock) {
        val key = entryKey(language, letter) ?: return@synchronized false
        val builtIn = defaultPhrase(language, letter)
        if (phrase == builtIn && isDefaultVisible(language, letter)) {
            storage.putString(hiddenDefaultKey(key), "1")
            onChanged()
            return@synchronized true
        }
        val existing = customPhrases(language, letter)
        if (phrase !in existing) return@synchronized false
        val remaining = existing.filterNot { it == phrase }
        storage.putString(customKey(key), remaining.takeIf { it.isNotEmpty() }?.joinToString("\n"))
        onChanged()
        true
    }

    enum class AddResult { ADDED, EMPTY, TOO_LONG, ALREADY_EXISTS, INVALID_LETTER }

    private fun entryKey(language: String, letter: String): String? {
        val lang = language.lowercase()
        val canonical = canonicalLetter(lang, letter) ?: return null
        return "$lang-${canonical[0].code}"
    }

    private fun canonicalLetter(language: String, letter: String): String? {
        if (letter.length != 1) return null
        val canonical = if (language.equals("en", ignoreCase = true)) letter.lowercase() else letter
        val allowed = when (language.lowercase()) {
            "en" -> canonical.length == 1 && canonical[0] in 'a'..'z'
            "ar" -> canonical in LetterShortcutDefaults.supportedArabicLetters
            else -> false
        }
        return canonical.takeIf { allowed }
    }

    private fun customKey(key: String) = "custom:$key"
    private fun hiddenDefaultKey(key: String) = "hidden-default:$key"

    companion object {
        const val PREFERENCES_FILE = "yaman_letter_shortcuts_local_v1"
        const val MAX_PHRASE_CODE_POINTS = 300
    }
}

internal interface LetterShortcutStorage {
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
}

private class SharedPreferencesLetterShortcutStorage(
    private val preferences: SharedPreferences,
) : LetterShortcutStorage {
    override fun getString(key: String): String? = preferences.getString(key, null)

    override fun putString(key: String, value: String?) {
        preferences.edit().apply {
            if (value == null) remove(key) else putString(key, value)
        }.apply()
    }
}

/** One local, familiar phrase for every base Arabic and English letter. */
object LetterShortcutDefaults {
    val arabicLetters: Set<String> = "ابتثجحخدذرزسشصضطظعغفقكلمنهوي".map { it.toString() }.toSet()
    val supportedArabicLetters: Set<String> = arabicLetters + setOf("ء", "ؤ", "ئ", "ة", "ى")

    private val arabic = linkedMapOf(
        "ا" to "أهلاً بك",
        "ب" to "بكل سرور",
        "ت" to "تمام، شكرًا لك",
        "ث" to "ثوانٍ وأعود إليك",
        "ج" to "جزاك الله خيرًا",
        "ح" to "حياك الله",
        "خ" to "خذ وقتك",
        "د" to "دعني أتحقق",
        "ذ" to "ذكّرني لاحقًا",
        "ر" to "رائع، شكرًا لك",
        "ز" to "زي ما تحب",
        "س" to "سعيد بالتواصل معك",
        "ش" to "شكرًا لك",
        "ص" to "صباح الخير",
        "ض" to "ضحكتني!",
        "ط" to "طمني عليك",
        "ظ" to "ظننت ذلك!",
        "ع" to "على الرحب والسعة",
        "غ" to "غدًا بإذن الله",
        "ف" to "في أمان الله",
        "ق" to "قل لي المزيد",
        "ك" to "كيف حالك؟",
        "ل" to "لا مشكلة",
        "م" to "مرحبًا بك",
        "ن" to "نعم، بالتأكيد",
        "ه" to "هل يمكنك التوضيح؟",
        "و" to "وعليكم السلام",
        "ي" to "يومك سعيد",
    )
    private val arabicExtraKeys = mapOf(
        "ء" to "أهلاً بك",
        "ؤ" to "وعليكم السلام",
        "ئ" to "يومك سعيد",
        "ة" to "هل يمكنك التوضيح؟",
        "ى" to "يومك سعيد",
    )

    private val english = linkedMapOf(
        "a" to "Are you available?",
        "b" to "Be right back.",
        "c" to "Can you help me?",
        "d" to "Don't worry.",
        "e" to "Excuse me.",
        "f" to "For your information.",
        "g" to "Good morning!",
        "h" to "How are you?",
        "i" to "I agree.",
        "j" to "Just a moment.",
        "k" to "Keep me posted.",
        "l" to "Let me know.",
        "m" to "Many thanks!",
        "n" to "No problem.",
        "o" to "Of course!",
        "p" to "Please send it.",
        "q" to "Quick question?",
        "r" to "Really appreciate it.",
        "s" to "Sounds good!",
        "t" to "Thank you!",
        "u" to "Up to you.",
        "v" to "Very nice!",
        "w" to "What do you think?",
        "x" to "X marks the spot.",
        "y" to "Yes, of course.",
        "z" to "Zoom call later?",
    )

    fun phrase(language: String, letter: String): String? = when (language.lowercase()) {
        "ar" -> arabic[letter] ?: arabicExtraKeys[letter]
        "en" -> english[letter.lowercase()]
        else -> null
    }

    fun englishLetters(): Set<String> = english.keys
}
