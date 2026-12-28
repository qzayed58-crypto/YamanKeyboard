package com.yaman.keyboard.ime

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import com.yaman.keyboard.sync.YamanSync

/** Preferences and personal suggestion learning stay on-device. */
data class KeyboardPreferences(
    val keyHeight: Int = 54,
    val keyGap: Int = 4, // تباعد المفاتيح متوسط افتراضياً
    val fontSize: Int = 22, // حجم الأحرف كبير افتراضياً
    val fontWeight: Int = 700,
    /** خط العربية المختار من قسم الخط (KeyboardFonts.arabicOptions). */
    val arabicFont: String = KeyboardFonts.ARABIC_DEFAULT_ID,
    /** خط اللاتينية المختار من قسم الخط، للتركية وكل لغة لاتينية. */
    val latinFont: String = KeyboardFonts.LATIN_DEFAULT_ID,
    val theme: String = DEFAULT_THEME, // ليل الذهب افتراضياً
    val keySound: String = "",
    val quranDisplayStyle: String = QuranDisplayStyles.PURPLE, // بنفسجي ملكي افتراضياً للقرآن
    val quranTextStyle: String = QuranTextStyles.SIMPLE, // الرسم الإملائي الحديث افتراضياً
    val defaultLanguage: String = "en",
    val enabledKeyboardLanguages: List<String> = listOf(Lang.EN.id, Lang.AR.id),
    val availableKeyboardLanguages: List<String> = Lang.builtInLanguageIds,
    val appLanguage: String = "system",
    val learnWords: Boolean = true,
    val communitySharing: Boolean = false,
    val communityNoticeShown: Boolean = false,
    val sevenSuggestions: Boolean = true,
    val arabicPrefixRule: Boolean = false,
    /** اللهجات المفعّلة لاقتراحات الأفعال (المعرّفات في VerbSuggestions.allDialects). */
    val arabicDialects: Set<String> = emptySet(), // مغلقة افتراضياً؛ العربية العامة تلقائية دائماً خارج هذا الزر
    val alefSwap: Boolean = true,
    /** صف الأرقام بالعربية ٠١٢٣٤؛ يُبدَّل بالنقر المطوّل على الصفر ويُحفظ. */
    val arabicDigitRow: Boolean = false,
    val toolbarOrder: List<String> = DEFAULT_TOOLBAR,
    /** المساعد الذكي في زر الأدوات: "gemini" أو "chatgpt". */
    val smartAssistant: String = SmartAssistant.GEMINI.id,
    val spaceLongPressAction: KeyLongPressAction = KeyLongPressAction.OPEN_LANGUAGE_POPUP, // اختيار لغة اللوحة افتراضياً
    val enterLongPressAction: KeyLongPressAction = KeyLongPressSettings.defaultAction(LongPressKeyTarget.ENTER),
    val backspaceLongPressAction: KeyLongPressAction = KeyLongPressSettings.defaultAction(LongPressKeyTarget.BACKSPACE),
    val spaceUndoDeletedTextOnLongPress: Boolean = false,
    val enterUndoDeletedTextOnLongPress: Boolean = false,
    val spaceLongPressSpeed: Int = 10,
    val enterLongPressSpeed: Int = 10,
    val backspaceLongPressSpeed: Int = 100, // حذف تدريجي 100 حرف في الثانية افتراضياً
    val enterBlankLineCount: Int = KeyLongPressSettings.DEFAULT_BLANK_LINE_COUNT,
    val clipboardHistoryLimit: Int = ClipboardHistoryCapacity.DEFAULT_LIMIT,
    val systemVoiceButtonMode: SystemVoiceButtonMode = SystemVoiceButtonMode.CONTINUOUS,
    val clipboardAutoReturn: Boolean = ClipboardPastePanelPolicy.DEFAULT_AUTO_RETURN,
    val keyboardBackgroundImagePath: String = "",
    val keyboardBackgroundColor: Int? = null,
    val keyboardBackgroundImageAllSurfaces: Boolean = false,
    val suggestionTextColor: Int? = null,
    val suggestionBackgroundColor: Int? = null,
    val toolGlyphColor: Int? = null,
    val toolbarBackgroundColor: Int? = null,
    val numberKeyBackgroundColor: Int? = null,
    val numberKeyGlyphColor: Int? = null,
    val letterSymbolGlyphColor: Int? = null,
    val letterSymbolKeyBackgroundColor: Int? = null,
    val bottomButtonBackgroundColor: Int? = null,
    val bottomButtonGlyphColor: Int? = null,
) {
    companion object {
        const val FILE = "yaman_prefs"
        const val DEFAULT_THEME = "clean_05"
        private const val PREFIX_RULE_OFF_APPLIED = "prefix_rule_off_v1"
        private const val BALOO_DEFAULT_APPLIED = "baloo_default_v1"
        private const val SLAB_DEFAULT_APPLIED = "roboto_slab_default_v1"
        const val KEYBOARD_BACKGROUND_IMAGE_PATH = "keyboard_background_image_path"
        val DEFAULT_TOOLBAR = listOf("set", "quran", "clip", "emo", "assistant", "google", "tr", "mic")

        fun read(context: Context): KeyboardPreferences {
            val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            if (p.getBoolean("community_sharing", false)) {
                p.edit().putBoolean("community_sharing", false).apply()
            }
            if (p.contains("google_search_url")) p.edit().remove("google_search_url").apply()
            // مرة واحدة: امسح الخط الذي اختارته الخلفيات سابقاً ليصير «بالو».
            if (!p.getBoolean(BALOO_DEFAULT_APPLIED, false)) {
                p.edit().remove(KeyboardFonts.ARABIC_PREFERENCE_KEY).putBoolean(BALOO_DEFAULT_APPLIED, true).apply()
            }
            // مرة واحدة: الخط اللاتيني المحفوظ سابقاً يصير Roboto Slab.
            if (!p.getBoolean(SLAB_DEFAULT_APPLIED, false)) {
                p.edit().remove(KeyboardFonts.LATIN_PREFERENCE_KEY).putBoolean(SLAB_DEFAULT_APPLIED, true).apply()
            }
            // مرة واحدة: أوقف قاعدة الربع المحفوظة، وتبقى متاحة في الإعدادات.
            if (!p.getBoolean(PREFIX_RULE_OFF_APPLIED, false)) {
                p.edit().remove("arabic_prefix_rule").putBoolean(PREFIX_RULE_OFF_APPLIED, true).apply()
            }
            val order = p.getString("toolbar_order", null)?.split(',')
            // اللغة الافتراضية عربية إن كانت لغة النظام عربية، وإنجليزية لغيرها.
            val systemDefaultLanguage = if (java.util.Locale.getDefault().language == "ar") "ar" else "en"
            val storedDefaultLanguage = p.getString("default_language", systemDefaultLanguage) ?: systemDefaultLanguage
            val availableKeyboardLanguages = KeyboardLanguageAvailability.availableLanguageIds()
            val enabledKeyboardLanguages = KeyboardLanguagePolicy.normalizeEnabled(
                p.getString("enabled_keyboard_languages", null)?.split(','), storedDefaultLanguage,
                availableKeyboardLanguages,
            )
            fun color(key: String) = KeyboardAppearancePreferences.parseColor(p.getString(key, null))
            return KeyboardPreferences(
                keyHeight = p.getInt("key_height", 54).coerceIn(34, 66),
                keyGap = p.getInt("key_gap", 4).coerceIn(2, 8),
                fontSize = p.getInt("font_size", 22).coerceIn(16, 25),
                fontWeight = p.getInt("font_weight", 300).coerceIn(300, 700),
                arabicFont = KeyboardFonts.normalizeArabic(
                    p.getString(KeyboardFonts.ARABIC_PREFERENCE_KEY, null),
                ),
                latinFont = KeyboardFonts.normalizeLatin(p.getString(KeyboardFonts.LATIN_PREFERENCE_KEY, null)),
                theme = p.getString("theme", DEFAULT_THEME) ?: DEFAULT_THEME,
                keySound = KeySounds.normalize(p.getString(KeySounds.PREFERENCE_KEY, null)),
                quranDisplayStyle = QuranDisplayStyles.normalize(
                    p.getString(QuranDisplayStyles.PREFERENCE_KEY, QuranDisplayStyles.PURPLE),
                ),
                quranTextStyle = QuranTextStyles.normalize(
                    p.getString(QuranTextStyles.PREFERENCE_KEY, QuranTextStyles.SIMPLE),
                ),
                defaultLanguage = KeyboardLanguagePolicy.normalizeDefault(
                    storedDefaultLanguage, enabledKeyboardLanguages, availableKeyboardLanguages,
                ),
                enabledKeyboardLanguages = enabledKeyboardLanguages,
                availableKeyboardLanguages = availableKeyboardLanguages,
                appLanguage = p.getString("app_language", "system") ?: "system",
                learnWords = p.getBoolean("learn_words", true),
                communitySharing = false,
                communityNoticeShown = p.getBoolean("community_notice_shown", false),
                sevenSuggestions = p.getBoolean("seven_suggestions", true),
                arabicPrefixRule = p.getBoolean("arabic_prefix_rule", false),
                arabicDialects = VerbSuggestions.allDialects.filterTo(linkedSetOf()) { p.getBoolean("dialect_$it", false) },
                alefSwap = p.getBoolean("alef_swap", true),
                arabicDigitRow = p.getBoolean("arabic_digit_row", false),
                toolbarOrder = normalizeToolbarOrder(order),
                smartAssistant = SmartAssistant.fromStored(p.getString(SmartAssistant.PREFERENCE_KEY, null)).id,
                spaceLongPressAction = KeyLongPressSettings.normalizeAction(
                    LongPressKeyTarget.SPACE,
                    p.getString(
                        LongPressKeyTarget.SPACE.actionPreferenceKey,
                        KeyLongPressAction.OPEN_LANGUAGE_POPUP.storedValue,
                    ),
                ),
                enterLongPressAction = KeyLongPressSettings.normalizeAction(
                    LongPressKeyTarget.ENTER, p.getString(LongPressKeyTarget.ENTER.actionPreferenceKey, null),
                ),
                backspaceLongPressAction = KeyLongPressSettings.normalizeAction(
                    LongPressKeyTarget.BACKSPACE, p.getString(LongPressKeyTarget.BACKSPACE.actionPreferenceKey, null),
                ),
                spaceUndoDeletedTextOnLongPress = p.getBoolean(
                    checkNotNull(LongPressKeyTarget.SPACE.undoPreferenceKey), false,
                ),
                enterUndoDeletedTextOnLongPress = p.getBoolean(
                    checkNotNull(LongPressKeyTarget.ENTER.undoPreferenceKey), false,
                ),
                spaceLongPressSpeed = KeyLongPressSettings.normalizeSpeed(p.getInt(LongPressKeyTarget.SPACE.speedPreferenceKey, 10)),
                enterLongPressSpeed = KeyLongPressSettings.normalizeSpeed(p.getInt(LongPressKeyTarget.ENTER.speedPreferenceKey, 10)),
                backspaceLongPressSpeed = KeyLongPressSettings.normalizeSpeed(p.getInt(LongPressKeyTarget.BACKSPACE.speedPreferenceKey, 100)),
                enterBlankLineCount = KeyLongPressSettings.normalizeBlankLineCount(
                    p.getInt(KeyLongPressSettings.BLANK_LINE_INCREMENT_PREFERENCE_KEY, KeyLongPressSettings.DEFAULT_BLANK_LINE_COUNT),
                ),
                clipboardHistoryLimit = ClipboardHistoryCapacity.normalize(
                    p.getInt(ClipboardHistoryCapacity.PREFERENCE_KEY, ClipboardHistoryCapacity.DEFAULT_LIMIT),
                ),
                systemVoiceButtonMode = SystemVoiceButtonMode.fromStored(
                    p.getString(SystemVoiceButtonMode.PREFERENCE_KEY, null),
                ),
                clipboardAutoReturn = p.getBoolean(
                    ClipboardPastePanelPolicy.PREFERENCE_KEY,
                    ClipboardPastePanelPolicy.DEFAULT_AUTO_RETURN,
                ),
                keyboardBackgroundImagePath = p.getString(KEYBOARD_BACKGROUND_IMAGE_PATH, "") ?: "",
                keyboardBackgroundColor = color(KeyboardAppearancePreferences.KEYBOARD_BACKGROUND_COLOR),
                keyboardBackgroundImageAllSurfaces = p.getBoolean(
                    KeyboardAppearancePreferences.BACKGROUND_IMAGE_ALL_SURFACES, false,
                ),
                suggestionTextColor = color(KeyboardAppearancePreferences.SUGGESTION_TEXT),
                suggestionBackgroundColor = color(KeyboardAppearancePreferences.SUGGESTION_BACKGROUND),
                toolGlyphColor = color(KeyboardAppearancePreferences.TOOL_GLYPH),
                toolbarBackgroundColor = color(KeyboardAppearancePreferences.TOOLBAR_BACKGROUND),
                numberKeyBackgroundColor = color(KeyboardAppearancePreferences.NUMBER_KEY_BACKGROUND),
                numberKeyGlyphColor = color(KeyboardAppearancePreferences.NUMBER_KEY_GLYPH),
                letterSymbolGlyphColor = color(KeyboardAppearancePreferences.LETTER_SYMBOL_GLYPH),
                letterSymbolKeyBackgroundColor = color(KeyboardAppearancePreferences.LETTER_SYMBOL_KEY_BACKGROUND),
                bottomButtonBackgroundColor = color(KeyboardAppearancePreferences.BOTTOM_BUTTON_BACKGROUND),
                bottomButtonGlyphColor = color(KeyboardAppearancePreferences.BOTTOM_BUTTON_GLYPH),
            )
        }

        fun longPressAction(target: LongPressKeyTarget, preferences: KeyboardPreferences): KeyLongPressAction = when (target) {
            LongPressKeyTarget.SPACE -> preferences.spaceLongPressAction
            LongPressKeyTarget.ENTER -> preferences.enterLongPressAction
            LongPressKeyTarget.BACKSPACE -> preferences.backspaceLongPressAction
        }

        fun longPressSpeed(target: LongPressKeyTarget, preferences: KeyboardPreferences): Int = when (target) {
            LongPressKeyTarget.SPACE -> preferences.spaceLongPressSpeed
            LongPressKeyTarget.ENTER -> preferences.enterLongPressSpeed
            LongPressKeyTarget.BACKSPACE -> preferences.backspaceLongPressSpeed
        }

        fun undoDeletedTextOnLongPress(target: LongPressKeyTarget, preferences: KeyboardPreferences): Boolean = when (target) {
            LongPressKeyTarget.SPACE -> preferences.spaceUndoDeletedTextOnLongPress ||
                preferences.spaceLongPressAction == KeyLongPressAction.UNDO_DELETED_TEXT
            LongPressKeyTarget.ENTER -> preferences.enterUndoDeletedTextOnLongPress ||
                preferences.enterLongPressAction == KeyLongPressAction.UNDO_DELETED_TEXT
            LongPressKeyTarget.BACKSPACE -> false
        }

        fun set(context: Context, key: String, value: String) {
            val write = { setUnlocked(context, key, value) }
            if (key in SYNCABLE_KEYS) synchronized(YamanSync.identityLock) { write() } else write()
        }

        private val SYNCABLE_KEYS = setOf("key_height", "key_gap", "font_size", "font_weight", "theme",
            QuranDisplayStyles.PREFERENCE_KEY, "default_language",
            "enabled_keyboard_languages", "app_language", "learn_words", "seven_suggestions", "toolbar_order",
            LongPressKeyTarget.SPACE.actionPreferenceKey, LongPressKeyTarget.ENTER.actionPreferenceKey,
            LongPressKeyTarget.BACKSPACE.actionPreferenceKey, LongPressKeyTarget.SPACE.speedPreferenceKey,
            LongPressKeyTarget.ENTER.speedPreferenceKey, LongPressKeyTarget.BACKSPACE.speedPreferenceKey,
            checkNotNull(LongPressKeyTarget.SPACE.undoPreferenceKey),
            checkNotNull(LongPressKeyTarget.ENTER.undoPreferenceKey),
            KeyLongPressSettings.BLANK_LINE_INCREMENT_PREFERENCE_KEY)

        private fun setUnlocked(context: Context, key: String, value: String) {
            val preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            val e = preferences.edit()
            // كل خلفية جديدة تبدأ بخط «بالو»، ويبقى تغييره متاحاً بعدها.
            if (key == "theme" && preferences.getString("theme", null) != value) {
                e.putString(KeyboardFonts.ARABIC_PREFERENCE_KEY, KeyboardFonts.ARABIC_DEFAULT_ID)
                e.putBoolean(BALOO_DEFAULT_APPLIED, true)
                e.putString(KeyboardFonts.LATIN_PREFERENCE_KEY, KeyboardFonts.LATIN_DEFAULT_ID)
                e.putBoolean(SLAB_DEFAULT_APPLIED, true)
            }
            if (key == KeyboardFonts.LATIN_PREFERENCE_KEY) e.putBoolean(SLAB_DEFAULT_APPLIED, true)
            if (key == KeyboardFonts.ARABIC_PREFERENCE_KEY) e.putBoolean(BALOO_DEFAULT_APPLIED, true)
            when (key) {
                "key_height" -> e.putInt(key, value.toIntOrNull()?.coerceIn(34, 66) ?: 54)
                "key_gap" -> e.putInt(key, value.toIntOrNull()?.coerceIn(2, 8) ?: 4)
                "font_size" -> e.putInt(key, value.toIntOrNull()?.coerceIn(16, 25) ?: 22)
                "font_weight" -> e.putInt(key, value.toIntOrNull()?.coerceIn(300, 700) ?: 300)
                KeyboardFonts.ARABIC_PREFERENCE_KEY -> e.putString(key, KeyboardFonts.normalizeArabic(value))
                KeyboardFonts.LATIN_PREFERENCE_KEY -> e.putString(key, KeyboardFonts.normalizeLatin(value))
                "learn_words" -> e.putBoolean(key, value == "true")
                "arabic_prefix_rule" -> {
                    e.putBoolean(key, value == "true")
                    e.putBoolean(PREFIX_RULE_OFF_APPLIED, true)
                }
                "dialect_yemen", "dialect_maghreb", "dialect_egypt", "dialect_gulf",
                "dialect_iraq", "dialect_levant", "dialect_fusha" -> e.putBoolean(key, value == "true")
                "alef_swap" -> e.putBoolean(key, value == "true")
                "arabic_digit_row" -> e.putBoolean(key, value == "true")
                "community_sharing" -> e.putBoolean(key, false)
                "community_notice_shown" -> e.putBoolean(key, value == "true")
                "seven_suggestions" -> e.putBoolean(key, value == "true")
                checkNotNull(LongPressKeyTarget.SPACE.undoPreferenceKey),
                checkNotNull(LongPressKeyTarget.ENTER.undoPreferenceKey) -> e.putBoolean(key, value == "true")
                LongPressKeyTarget.SPACE.actionPreferenceKey -> {
                    val action = KeyLongPressSettings.normalizeAction(LongPressKeyTarget.SPACE, value)
                    e.putString(key, action.storedValue)
                    e.putBoolean(checkNotNull(LongPressKeyTarget.SPACE.undoPreferenceKey), action == KeyLongPressAction.UNDO_DELETED_TEXT)
                }
                LongPressKeyTarget.ENTER.actionPreferenceKey -> {
                    val action = KeyLongPressSettings.normalizeAction(LongPressKeyTarget.ENTER, value)
                    e.putString(key, action.storedValue)
                    e.putBoolean(checkNotNull(LongPressKeyTarget.ENTER.undoPreferenceKey), action == KeyLongPressAction.UNDO_DELETED_TEXT)
                }
                LongPressKeyTarget.BACKSPACE.actionPreferenceKey -> e.putString(
                    key,
                    KeyLongPressSettings.normalizeAction(LongPressKeyTarget.BACKSPACE, value).storedValue,
                )
                LongPressKeyTarget.SPACE.speedPreferenceKey,
                LongPressKeyTarget.ENTER.speedPreferenceKey,
                LongPressKeyTarget.BACKSPACE.speedPreferenceKey -> e.putInt(key,
                    KeyLongPressSettings.normalizeSpeed(value.toIntOrNull() ?: 10))
                KeyLongPressSettings.BLANK_LINE_INCREMENT_PREFERENCE_KEY -> e.putInt(
                    key,
                    KeyLongPressSettings.normalizeBlankLineCount(
                        value.toIntOrNull() ?: KeyLongPressSettings.DEFAULT_BLANK_LINE_COUNT,
                    ),
                )
                ClipboardHistoryCapacity.PREFERENCE_KEY -> e.putInt(
                    key,
                    ClipboardHistoryCapacity.normalize(value.toIntOrNull() ?: ClipboardHistoryCapacity.DEFAULT_LIMIT),
                )
                SystemVoiceButtonMode.PREFERENCE_KEY -> e.putString(
                    key,
                    SystemVoiceButtonMode.fromStored(value).storedValue,
                )
                ClipboardPastePanelPolicy.PREFERENCE_KEY -> e.putBoolean(key, value == "true")
                "default_language" -> {
                    val available = KeyboardLanguageAvailability.availableLanguageIds()
                    val enabled = KeyboardLanguagePolicy.normalizeEnabled(
                        preferences.getString("enabled_keyboard_languages", null)?.split(','), value, available,
                    )
                    e.putString(key, KeyboardLanguagePolicy.normalizeDefault(value, enabled, available))
                    e.putString("enabled_keyboard_languages", enabled.joinToString(","))
                }
                "enabled_keyboard_languages" -> {
                    val available = KeyboardLanguageAvailability.availableLanguageIds()
                    val requestedDefault = preferences.getString("default_language", "en") ?: "en"
                    val enabled = KeyboardLanguagePolicy.normalizeEnabled(value.split(','), requestedDefault, available)
                    val normalizedDefault = KeyboardLanguagePolicy.normalizeDefault(requestedDefault, enabled, available)
                    e.putString(key, enabled.joinToString(","))
                    e.putString("default_language", normalizedDefault)
                }
                QuranDisplayStyles.PREFERENCE_KEY -> e.putString(key, QuranDisplayStyles.normalize(value))
                QuranTextStyles.PREFERENCE_KEY -> e.putString(key, QuranTextStyles.normalize(value))
                "theme", "app_language" -> e.putString(key, value)
                KeySounds.PREFERENCE_KEY -> e.putString(key, KeySounds.normalize(value))
                SmartAssistant.PREFERENCE_KEY -> e.putString(key, SmartAssistant.fromStored(value).id)
                KEYBOARD_BACKGROUND_IMAGE_PATH -> {
                    e.putString(key, value)
                    e.remove(KeyboardAppearancePreferences.KEYBOARD_BACKGROUND_COLOR)
                }
                KeyboardAppearancePreferences.KEYBOARD_BACKGROUND_COLOR -> {
                    val parsed = KeyboardAppearancePreferences.parseColor(value)
                    if (value.isBlank() || parsed == null) {
                        e.remove(key)
                        e.remove(KEYBOARD_BACKGROUND_IMAGE_PATH)
                    } else {
                        e.putString(key, KeyboardAppearancePreferences.encodeColor(parsed))
                        e.remove(KEYBOARD_BACKGROUND_IMAGE_PATH)
                    }
                }
                KeyboardAppearancePreferences.BACKGROUND_IMAGE_ALL_SURFACES -> e.putBoolean(key, value == "true")
                in KeyboardAppearancePreferences.colorKeys -> {
                    val parsed = KeyboardAppearancePreferences.parseColor(value)
                    if (value.isBlank() || parsed == null) e.remove(key)
                    else e.putString(key, KeyboardAppearancePreferences.encodeColor(parsed))
                }
                "toolbar_order" -> {
                    val order = normalizeToolbarOrder(value.split(','))
                    if (order.size == DEFAULT_TOOLBAR.size) e.putString(key, order.joinToString(","))
                }
            }
            e.apply()
        }
    }
}

/** Adds newly introduced toolbar tools without discarding a saved order from an older version. */
internal fun normalizeToolbarOrder(order: List<String>?): List<String> {
    val defaults = KeyboardPreferences.DEFAULT_TOOLBAR
    val valid = defaults.toSet()
    // المساعد الذكي أخذ مكان الحاسبة في الأدوات، فيبقى في الموضع الذي رتّبه المستخدم.
    val result = order?.map { if (it == "calculator") "assistant" else it }
        ?.filter { it in valid }?.distinct()?.toMutableList() ?: return defaults
    if (result.isEmpty()) return defaults
    defaults.filterNot { it in result }.forEach { missing ->
        when (missing) {
            "quran" -> {
                val settingsPosition = result.indexOf("set")
                if (settingsPosition >= 0) result.add(settingsPosition + 1, missing) else result.add(missing)
            }
            "assistant" -> {
                val translationPosition = result.indexOf("tr")
                if (translationPosition >= 0) result.add(translationPosition, missing) else result.add(missing)
            }
            "google" -> {
                val assistantPosition = result.indexOf("assistant")
                if (assistantPosition >= 0) result.add(assistantPosition + 1, missing)
                else {
                    val translationPosition = result.indexOf("tr")
                    if (translationPosition >= 0) result.add(translationPosition, missing) else result.add(missing)
                }
            }
            else -> result.add(missing)
        }
    }
    return result
}

data class KeyboardColors(
    val background: Int,
    val key: Int,
    val special: Int,
    val text: Int,
    val accent: Int,
    /** Optional second stop: when set, the keyboard background is a calm
     *  diagonal gradient from [background] to this color instead of a flat fill. */
    val backgroundEnd: Int? = null,
)

object KeyboardThemes {
    private fun c(hex: String) = Color.parseColor(hex)
    private val palettes = mapOf(
        "ocean" to KeyboardColors(c("#CFE4F7"), c("#FFFFFF"), c("#A9CDEE"), c("#0B2A4A"), c("#1E6FD9")),
        "midnight" to KeyboardColors(c("#101C3A"), c("#22345F"), c("#172647"), c("#EAF1FF"), c("#3F7DF0")),
        "ruby" to KeyboardColors(c("#2A1014"), c("#4A2128"), c("#351419"), c("#FFF1F2"), c("#D62A43")),
        "rose" to KeyboardColors(c("#F8D3DF"), c("#FFFFFF"), c("#EFB2C6"), c("#4A1226"), c("#D6336C")),
        "emerald" to KeyboardColors(c("#0D2A1B"), c("#1D4A31"), c("#123423"), c("#E8FFF2"), c("#16A060")),
        "mint" to KeyboardColors(c("#CDEEDD"), c("#FFFFFF"), c("#A4DCC2"), c("#0B3A28"), c("#0F9D68")),
        "violet" to KeyboardColors(c("#1F1438"), c("#3A2863"), c("#2A1C4A"), c("#F3EDFF"), c("#8B5CF6")),
        "sunset" to KeyboardColors(c("#FBD9B8"), c("#FFFFFF"), c("#F4BB88"), c("#4A2108"), c("#E0650A")),
        "gold" to KeyboardColors(c("#241D0E"), c("#433818"), c("#302710"), c("#FFF7E0"), c("#B98500")),
        "graphite" to KeyboardColors(c("#1A1F26"), c("#323A45"), c("#232A33"), c("#EEF2F7"), c("#0D9488")),
    )

    // The default decorated Yemeni background the user chose: a quiet
    // diagonal gradient in sandy, earthen tones with a faint Yemeni
    // geometric ornament drawn behind the keys (see KeyboardView).
    // Light mode drifts from warm ivory sand to pale clay; dark mode from
    // deep earthen brown-charcoal to near-black brown, with a sandy-gold
    // accent. Keys stay near-solid and high contrast so letters and
    // suggestions are never disturbed by the ornament.
    private val yamaniLight = KeyboardColors(
        c("#F4EDDE"), c("#FFFEFA"), c("#E6DCC6"), c("#2B2118"), c("#A9742C"),
        backgroundEnd = c("#E8DCC4"),
    )
    private val yamaniDark = KeyboardColors(
        c("#211910"), c("#382B1E"), c("#2A2015"), c("#F5EFE2"), c("#D2A24C"),
        backgroundEnd = c("#140E08"),
    )

    fun resolve(context: Context, theme: String): KeyboardColors {
        KeyboardDesignThemes.byId(theme)?.let { return it.colors }
        palettes[theme]?.let { return it }
        val night = (context.resources.configuration.uiMode and 0x30) == 0x20
        return when (theme) {
            // Default (unset) and the explicit Yamani option both follow the
            // system light/dark mode with the designed background.
            "", "yaman" -> if (night) yamaniDark else yamaniLight
            "dark" -> KeyboardColors(c("#1B1B1F"), c("#3A3B42"), c("#2A2B31"), c("#FFFFFF"), c("#7C93F0"))
            else -> KeyboardColors(c("#E3E6EE"), c("#FFFFFF"), c("#C9CEDB"), c("#111111"), c("#7C93F0"))
        }
    }
}

/**
 * خلفية شبكة الإيموجي الممرّرة لأعلى وأسفل: مختلفة بوضوح عن خلفية اللوحة
 * التي تبقى للأدوات وصف الأقسام، ومشتقة من لون تمييز المظهر نفسه حتى
 * تنسجم مع كل المظاهر ولا يكسرها لون ثابت. مزج 22% من لون التمييز في
 * خلفية اللوحة؛ وفي الافتراضي برتقالي غروب: الخلفية #FBD9B8 والشبكة #F5BF92.
 */
object EmojiGridBackground {
    fun color(colors: KeyboardColors): Int {
        fun channel(from: Int, to: Int, shift: Int): Int {
            val start = (from shr shift) and 0xFF
            val end = (to shr shift) and 0xFF
            return start + ((end - start) * 22 + if (end >= start) 50 else -50) / 100
        }
        val bg = colors.background
        val accent = colors.accent
        return (0xFF shl 24) or
            (channel(bg, accent, 16) shl 16) or
            (channel(bg, accent, 8) shl 8) or
            channel(bg, accent, 0)
    }
}
