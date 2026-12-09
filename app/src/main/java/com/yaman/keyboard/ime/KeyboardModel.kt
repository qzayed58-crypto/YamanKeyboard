package com.yaman.keyboard.ime

import java.util.Locale

/** Pure Kotlin (no Android deps) so layouts are unit-testable. */
sealed class KeyAction {
    data class Text(val text: String) : KeyAction()
    object Shift : KeyAction()
    object Backspace : KeyAction()
    object Enter : KeyAction()
    object Space : KeyAction()
    object SwitchSymbols : KeyAction()
    object SwitchLetters : KeyAction()
    object ToggleSymbolPage : KeyAction()
    object ToggleSymbolShift : KeyAction()
    object SwitchLanguage : KeyAction()
    object SwitchHarakat : KeyAction()
}

enum class ShiftState { OFF, ON, CAPS }

object KeyboardTiming {
    const val BACKSPACE_INITIAL_HOLD_MS = 250L
    const val BACKSPACE_REPEAT_INTERVAL_MS = 100L
}

internal fun japanesePageAfterKey(currentPage: Int, action: KeyAction): Int =
    if (action == KeyAction.ToggleSymbolPage) 1 - currentPage.coerceIn(0, 1) else currentPage

fun shouldKeepEmojiPanelVisible(activePanel: String?, action: KeyAction): Boolean =
    activePanel == "emo" && action == KeyAction.Backspace

object DictationLanguagePolicy {
    const val ARABIC = "ar-SA"
    const val ENGLISH = "en-US"
    const val TURKISH = "tr-TR"
    const val INDONESIAN = "id-ID"
    const val FRENCH = "fr-FR"
    const val SPANISH = "es-ES"
    const val CHINESE = "zh-CN"
    const val KOREAN = "ko-KR"
    const val JAPANESE = "ja-JP"
    val bilingualTags = listOf(ARABIC, ENGLISH)

    fun fallbackFor(layout: Lang): String = when (layout) {
        Lang.AR -> ARABIC
        Lang.TR -> TURKISH
        Lang.ID -> INDONESIAN
        Lang.FR -> FRENCH
        Lang.ES -> SPANISH
        Lang.ZH -> CHINESE
        Lang.KO -> KOREAN
        Lang.JA -> JAPANESE
        Lang.EN -> ENGLISH
    }
}

data class Key(
    val label: String,
    val action: KeyAction,
    val weight: Float = 1f,
    val popup: List<String> = emptyList(),
    val special: Boolean = false,
)

data class KeyboardLayout(val id: String, val rows: List<List<Key>>)

enum class Lang(val id: String, val displayName: String, val latin: Boolean, val suggestionScript: Character.UnicodeScript) {
    EN("en", "English", true, Character.UnicodeScript.LATIN),
    AR("ar", "العربية", false, Character.UnicodeScript.ARABIC),
    TR("tr", "Türkçe", true, Character.UnicodeScript.LATIN),
    ID("id", "Bahasa Indonesia", true, Character.UnicodeScript.LATIN),
    ZH("zh", "中文", true, Character.UnicodeScript.HAN),
    KO("ko", "한국어", false, Character.UnicodeScript.HANGUL),
    JA("ja", "日本語", true, Character.UnicodeScript.HIRAGANA),
    FR("fr", "Français", true, Character.UnicodeScript.LATIN),
    ES("es", "Español", true, Character.UnicodeScript.LATIN);

    val layout: KeyboardLayout get() = when (this) {
        EN -> KeyboardLayouts.english
        AR -> KeyboardLayouts.arabic
        TR -> KeyboardLayouts.turkish
        ID -> KeyboardLayouts.indonesian
        ZH -> KeyboardLayouts.chinese
        KO -> KeyboardLayouts.korean
        JA -> KeyboardLayouts.japanese
        FR -> KeyboardLayouts.french
        ES -> KeyboardLayouts.spanish
    }
    val locale: Locale by lazy(LazyThreadSafetyMode.PUBLICATION) {
        when (this) {
            TR -> Locale.forLanguageTag("tr-TR")
            ID -> Locale.forLanguageTag("id-ID")
            ZH -> Locale.forLanguageTag("zh-CN")
            KO -> Locale.forLanguageTag("ko-KR")
            JA -> Locale.forLanguageTag("ja-JP")
            FR -> Locale.forLanguageTag("fr-FR")
            ES -> Locale.forLanguageTag("es-ES")
            else -> Locale.ROOT
        }
    }
    val isRtl: Boolean get() = id in rtlLanguageIds

    fun displayNameFor(uiLanguage: String): String = if (uiLanguage == "ar") {
        when (this) {
            EN -> "الإنجليزية"
            AR -> "العربية"
            TR -> "التركية"
            ID -> "الإندونيسية"
            ZH -> "الصينية"
            KO -> "الكورية"
            JA -> "اليابانية"
            FR -> "الفرنسية"
            ES -> "الإسبانية"
        }
    } else {
        when (this) {
            EN -> "English"
            AR -> "Arabic"
            TR -> "Turkish"
            ID -> "Indonesian"
            ZH -> "Chinese"
            KO -> "Korean"
            JA -> "Japanese"
            FR -> "French"
            ES -> "Spanish"
        }
    }

    companion object {
        private val rtlLanguageIds = setOf("ar", "fa", "he", "ur", "ps", "sd", "ug", "yi")
        val builtInLanguageIds: List<String> = values().map { it.id }
        fun fromId(id: String?) = values().firstOrNull { it.id == id } ?: EN
    }
}

internal object AppLanguageResolver {
    fun resolve(selection: String?, systemLanguage: String?): String = when (selection) {
        "ar" -> "ar"
        "en" -> "en"
        else -> if (systemLanguage.orEmpty().startsWith("ar", ignoreCase = true)) "ar" else "en"
    }
}

internal fun uppercaseForLanguage(text: String, language: Lang): String =
    text.uppercase(language.locale)

object KeyboardLayouts {

    private fun ch(c: String, popup: List<String> = emptyList()) =
        Key(c, KeyAction.Text(c), popup = popup)

    private fun letters(chars: String, popups: Map<String, List<String>> = emptyMap()) =
        chars.map { ch(it.toString(), popups[it.toString()].orEmpty()) }

    private fun removeSelfPopupDuplicates(layout: KeyboardLayout): KeyboardLayout {
        val rows = layout.rows.map { row ->
            row.map { key ->
                val baseCharacter = (key.action as? KeyAction.Text)?.text ?: key.label
                key.copy(popup = key.popup.filterNot { it == baseCharacter }.distinct())
            }
        }
        return layout.copy(rows = rows)
    }

    private val latinPopups = mapOf(
        "a" to listOf("à", "á", "â", "ä", "ã", "å", "æ"),
        "e" to listOf("è", "é", "ê", "ë", "ē"),
        "i" to listOf("ì", "í", "î", "ï"),
        "o" to listOf("ò", "ó", "ô", "ö", "õ", "œ"),
        "u" to listOf("ù", "ú", "û", "ü"),
        "c" to listOf("ç"), "n" to listOf("ñ"), "s" to listOf("ß"),
        "y" to listOf("ý", "ÿ"),
    )

    private val arabicPopups = mapOf(
        "ا" to listOf("إ", "آ"),
        "ى" to listOf("ئ"),
        "و" to listOf("ؤ"),
        "ه" to listOf("ة"),
    )

    private const val ARABIC_DIGITS = "٠١٢٣٤٥٦٧٨٩"

    private fun numberRow(arabic: Boolean) = "1234567890".map {
        ch(it.toString(), if (arabic) listOf(ARABIC_DIGITS[it - '0'].toString()) else emptyList())
    }

    private fun arabicDigitRow() = ARABIC_DIGITS.map { ch(it.toString()) }

    private val back = Key("⌫", KeyAction.Backspace, 1.5f, special = true)
    private val arabicLetterRowBack = Key("⌫", KeyAction.Backspace, 2.5f, special = true)

    private fun bottomRow(
        comma: String, commaPopup: List<String>, dotPopup: List<String>, toSymbols: Boolean = true,
        harakat: Boolean = false,
    ) = listOf(
        if (toSymbols) Key("?123", KeyAction.SwitchSymbols, 1.5f, special = true)
        else Key("ABC", KeyAction.SwitchLetters, 1.5f, special = true),
        Key("🌐", KeyAction.SwitchLanguage, 1.2f, special = true),
        ch(comma, commaPopup),
        Key(" ", KeyAction.Space, 4f),
        if (harakat) Key("\u0651\u0650", KeyAction.SwitchHarakat, 1f, special = true) else ch(".", dotPopup),
        Key("⏎", KeyAction.Enter, 1.5f, special = true),
    )

    private fun latinQwertyLayout(id: String, popups: Map<String, List<String>>) =
        removeSelfPopupDuplicates(KeyboardLayout(id, listOf(
            numberRow(true),
            letters("qwertyuiop", popups),
            letters("asdfghjkl", popups),
            listOf(Key("⇧", KeyAction.Shift, 1.5f, special = true)) + letters("zxcvbnm", popups) + back,
            bottomRow(",", listOf("'", "\""), listOf("!", "?", ";", ":", "…")),
        )))

    // English keeps phrase shortcuts, but accented-letter variants are not useful there.
    val english = latinQwertyLayout("en", emptyMap())

    val turkish = removeSelfPopupDuplicates(KeyboardLayout("tr", listOf(
        numberRow(true),
        letters("qwertyuıopğü"),
        letters("asdfghjklşi"),
        listOf(Key("⇧", KeyAction.Shift, 1.5f, special = true)) + letters("zxcvbnmöç") + back,
        bottomRow(",", listOf("'", "\""), listOf("!", "?", ";", ":", "…")),
    )))

    /** French AZERTY keeps accented variants available from the corresponding vowel keys. */
    val french = removeSelfPopupDuplicates(KeyboardLayout("fr", listOf(
        numberRow(true),
        letters("azertyuiop", latinPopups),
        letters("qsdfghjklm", latinPopups),
        listOf(Key("⇧", KeyAction.Shift, 1.5f, special = true)) + letters("wxcvbn", latinPopups) + back,
        bottomRow(",", listOf("'", "\"", "«", "»"), listOf("!", "?", ";", ":", "…")),
    )))

    /** Spanish QWERTY includes ñ as a primary key and accented vowels on long press. */
    val spanish = removeSelfPopupDuplicates(KeyboardLayout("es", listOf(
        numberRow(true),
        letters("qwertyuiop", latinPopups),
        letters("asdfghjklñ", latinPopups),
        listOf(Key("⇧", KeyAction.Shift, 1.5f, special = true)) + letters("zxcvbnm", latinPopups) + back,
        bottomRow(",", listOf("'", "\"", "¡", "¿"), listOf("!", "?", ";", ":", "…")),
    )))

    // Preserve the existing long-press variants for Indonesian while English stays plain.
    val indonesian = latinQwertyLayout("id", latinPopups)

    /** Pinyin uses QWERTY; the period-position key shows four tones without typing. */
    val chinese = english.copy(
        id = "zh",
        rows = english.rows.map { row -> row.map { key ->
            if ((key.action as? KeyAction.Text)?.text == ".") {
                key.copy(label = "ˉˊˇˋ", action = KeyAction.Text("ǎ"), popup = emptyList())
            } else if ((key.action as? KeyAction.Text)?.text == ",") {
                key.copy(popup = listOf("。", "、", "，", "！", "？"))
            } else key.copy(popup = emptyList())
        } },
    )

    /** Two direct hiragana pages; the IME commits these characters as normal text input. */
    private val japaneseKanaRows = listOf(
        listOf("のにたいはをとるし", "てなかれらもうすり", "こまさきめ"),
        listOf("くあけんえよつやそ", "わちみせろおほへむ", "ねひふゆぬ"),
    )

    fun japanesePage(page: Int = 0): KeyboardLayout {
        val pageIndex = page.coerceIn(0, 1)
        val kanaRows = japaneseKanaRows[pageIndex].map { chars -> letters(chars) }
        val pageKeyLabel = japaneseKanaRows[1 - pageIndex].first().take(2) + "…"
        val pageKey = Key(pageKeyLabel, KeyAction.ToggleSymbolPage, 2.5f, special = true)
        val back = Key("⌫", KeyAction.Backspace, 2.5f, special = true)
        val bottom = listOf(
            Key("?123", KeyAction.SwitchSymbols, 1.5f, special = true),
            Key("🌐", KeyAction.SwitchLanguage, 1.2f, special = true),
            ch(","),
            Key(" ", KeyAction.Space, 4f),
            Key("ぁ", KeyAction.SwitchHarakat, 1f, special = true),
            Key("⏎", KeyAction.Enter, 1.5f, special = true),
        )
        return KeyboardLayout("ja", listOf(numberRow(true)) + kanaRows.dropLast(1) +
            listOf(listOf(pageKey) + kanaRows.last() + back, bottom))
    }

    val japanese: KeyboardLayout get() = japanesePage(0)

    /** Small kana in left-to-right order, followed by the two Japanese punctuation marks. */
    val japaneseSmallKanaRows: List<List<String>> = listOf(
        listOf("ぁ", "ぃ", "ぅ", "ぇ", "ぉ"),
        listOf("ゃ", "ゅ", "ょ", "っ", "ゎ"),
        listOf("゛", "゜"),
    )

    /** Standard Korean 2-beolsik key order; Shift selects the doubled jamo in the IME. */
    val korean = removeSelfPopupDuplicates(KeyboardLayout("ko", listOf(
        numberRow(true),
        letters("ㅂㅈㄷㄱㅅㅛㅕㅑㅐㅔ"),
        letters("ㅁㄴㅇㄹㅎㅗㅓㅏㅣ"),
        listOf(Key("⇧", KeyAction.Shift, 1.5f, special = true)) + letters("ㅋㅌㅊㅍㅠㅜㅡ") + back,
        bottomRow(",", listOf("'", "\""), listOf("!", "?", ";", ":", "…")),
    )))

    val arabic = removeSelfPopupDuplicates(KeyboardLayout("ar", listOf(
        numberRow(true),
        letters("ضصثقفغعهخحج", arabicPopups),
        letters("شسيبلاتنمكط", arabicPopups),
        letters("زرذدأىءةوظ", arabicPopups) + arabicLetterRowBack,
        bottomRow("،", listOf("؛", "\"", ".", "؟", "!", ":", "…"), emptyList(), harakat = true),
    )))

    val symbols = symbolsLayout(arabic = false, page = 0, shifted = false)
    private val arabicSymbols = symbolsLayout(arabic = true, page = 0, shifted = false)
    fun symbolsFor(language: Lang, page: Int = 0, shifted: Boolean = false): KeyboardLayout =
        if (page.coerceIn(0, 1) == 0 && !shifted) {
            if (language.isRtl) arabicSymbols else symbols
        } else {
            symbolsLayout(arabic = language.isRtl, page = page, shifted = shifted)
        }

    private fun symbolsBottomRow(arabic: Boolean) = listOf(
        Key("ABC", KeyAction.SwitchLetters, 1.5f, special = true),
        Key("🌐", KeyAction.SwitchLanguage, 1.2f, special = true),
        ch(if (arabic) "،" else ",", listOf(if (arabic) "," else "،")),
        Key(" ", KeyAction.Space, 4f),
        ch("."),
        Key("⏎", KeyAction.Enter, 1.5f, special = true),
    )

    private fun symbolsLayout(arabic: Boolean, page: Int, shifted: Boolean): KeyboardLayout {
        val symbolPage = page.coerceIn(0, 1)
        val topRows = when {
            symbolPage == 0 -> listOf(numberRow(true), arabicDigitRow())
            shifted -> listOf(
                letters("§†‡¶•‰№℗℮ℓ"),
                letters("¼½¾⅓⅔⅛⅜⅝⅞∞"),
            )
            else -> listOf(
                letters("§°©®™¢£¥€₹"),
                letters("₽₩₫₴₦₱₲₵₺₭"),
            )
        }
        val punctuation = if (symbolPage == 0) {
            listOf(
                ch(if (shifted) if (arabic) "?" else "¿" else if (arabic) "؟" else "?", listOf(if (arabic) "?" else "؟")),
                ch(if (shifted) "¡" else "!"),
                ch(if (shifted) "…" else ":"),
                ch(if (arabic) "؛" else ";"),
                ch(if (shifted) "‘" else "'"),
                ch(if (shifted) "”" else "\""),
                ch(if (shifted) if (arabic) "٬" else "٫" else "٫"),
                ch(if (shifted) if (arabic) "/" else "\\" else if (arabic) "\\" else "/"),
                ch(if (shifted) "{" else "(", listOf("[", "{", "<", "«", "【", "「", "❨", "﴾")),
                ch(if (shifted) "}" else ")", listOf("]", "}", ">", "»", "】", "」", "❩", "﴿")),
            )
        } else if (shifted) {
            listOf(ch("【"), ch("】"), ch("「"), ch("」"), ch("‹"), ch("›"), ch("↖"), ch("↗"), ch("↙"), ch("↘"))
        } else {
            listOf(ch("{"), ch("}"), ch("["), ch("]"), ch("<"), ch(">"), ch("←"), ch("↑"), ch("↓"), ch("→"))
        }
        val operators = if (symbolPage == 0) {
            if (shifted) listOf(ch("_"), ch("−"), ch("≠"), ch("±"), ch("•"), ch("‰"), ch("©"))
            else listOf(ch("+"), ch("-"), ch("="), ch("÷"), ch("×"), ch("%"), ch("@"))
        } else {
            if (shifted) listOf(ch("€"), ch("£"), ch("¥"), ch("₹"), ch("©"), ch("™"), ch("°"))
            else listOf(ch("#"), ch("$"), ch("&"), ch("*"), ch("\\"), ch("|"), ch("~"))
        }
        val arrowKey = Key("⇧", KeyAction.ToggleSymbolShift, 1.35f, special = true)
        val pageKey = Key(if (symbolPage == 0) "=\\<" else "123", KeyAction.ToggleSymbolPage, 1.35f, special = true)
        val rowId = if (symbolPage == 1) "symbols-2" else "symbols"
        return removeSelfPopupDuplicates(KeyboardLayout(if (shifted) "$rowId-shifted" else rowId, listOf(
            topRows[0],
            topRows[1],
            punctuation,
            listOf(pageKey) + operators + arrowKey + back,
            symbolsBottomRow(arabic),
        )))
    }

    /** Direct Arabic diacritics, ordered right-to-left; the shorter third row is centered. */
    val harakatRows: List<List<String>> = listOf(
        listOf("\u064E", "\u064F", "\u0650", "\u0652", "\u0651"),
        listOf("\u064B", "\u064C", "\u064D", "\u0651\u064B", "\u0651\u064C"),
        listOf("\u0651\u064E", "\u0651\u064F", "\u0651\u0650", "\u0651\u064D"),
    )
    val harakatMarks: List<String> = harakatRows.flatten()

}
