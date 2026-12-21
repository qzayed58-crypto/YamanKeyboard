package com.yaman.keyboard.ime

import android.content.Context
import android.graphics.Typeface

/**
 * خطوط لوحة المفاتيح: قائمتان فقط، عربية ولاتينية.
 *
 * الخط العربي يطبق على العربية: حروف المفاتيح والاقتراحات وزر المسافة
 * واللغة المكتوبة فيه والأرقام والرموز في التخطيط العربي.
 * والخط اللاتيني يطبق على التركية وكل لغة لاتينية بالطريقة نفسها،
 * ومنها الأرقام والرموز في التخطيطات اللاتينية.
 *
 * كلها خطوط معروفة بأسمائها ومضمّنة في التطبيق بوزنها العريض Bold فقط:
 * العربية نسخ وكوفي وأميري ورقعة ونوتو عربي، واللاتينية نوتو سانس
 * ونوتو سيريف ولاتو. لا خطوط نظام عامة ولا أوزان رفيعة.
 */
object KeyboardFonts {
    const val ARABIC_PREFERENCE_KEY = "arabic_font"
    const val LATIN_PREFERENCE_KEY = "latin_font"
    const val DEFAULT_ID = "naskh"
    const val ARABIC_DEFAULT_ID = "naskh"
    const val LATIN_DEFAULT_ID = "noto-sans"

    data class FontOption(
        val id: String,
        val nameAr: String,
        val nameEn: String,
        /** عائلة خط نظام أندرويد، أو null للافتراضي الحالي / المضمّن. */
        val family: String? = null,
        /** مسار خط مضمّن في أصول التطبيق إن وجد. */
        val assetPath: String? = null,
    )

    val arabicOptions: List<FontOption> = listOf(
        FontOption("naskh", "نسخ", "Naskh", assetPath = "fonts/noto_naskh_arabic_bold.ttf"),
        FontOption("kufi", "كوفي", "Kufi", assetPath = "fonts/noto_kufi_arabic_bold.ttf"),
        FontOption("amiri", "أميري", "Amiri", assetPath = "fonts/amiri_bold.ttf"),
        FontOption("ruqaa", "رقعة", "Ruqaa", assetPath = "fonts/aref_ruqaa_bold.ttf"),
        FontOption("noto-arabic", "نوتو عربي", "Noto Sans Arabic", assetPath = "fonts/noto_sans_arabic_bold.ttf"),
    )

    val latinOptions: List<FontOption> = listOf(
        FontOption("noto-sans", "نوتو سانس", "Noto Sans", assetPath = "fonts/noto_sans_bold.ttf"),
        FontOption("noto-serif", "نوتو سيريف", "Noto Serif", assetPath = "fonts/noto_serif_bold.ttf"),
        FontOption("lato", "لاتو", "Lato", assetPath = "fonts/lato_bold.ttf"),
    )

    fun normalizeArabic(id: String?): String =
        arabicOptions.firstOrNull { it.id == id }?.id ?: ARABIC_DEFAULT_ID

    fun normalizeLatin(id: String?): String =
        latinOptions.firstOrNull { it.id == id }?.id ?: LATIN_DEFAULT_ID

    fun arabicOption(id: String?): FontOption =
        arabicOptions.firstOrNull { it.id == normalizeArabic(id) } ?: arabicOptions.first()

    fun latinOption(id: String?): FontOption =
        latinOptions.firstOrNull { it.id == normalizeLatin(id) } ?: latinOptions.first()

    /** التخطيطات اللاتينية: التركية وكل لغة لاتينية. */
    fun isLatinLayout(layoutId: String): Boolean =
        layoutId.substringBefore('-') in setOf("en", "tr", "es", "fr", "id", "de", "it", "pt", "nl")

    fun isArabicLayout(layoutId: String): Boolean =
        layoutId == "ar" || layoutId == "harakat" || layoutId.startsWith("ar-")

    private fun hasArabicLetters(text: String): Boolean = text.any { it in '\u0600'..'\u06FF' }

    private fun hasLatinLetters(text: String): Boolean = text.any {
        it in 'A'..'Z' || it in 'a'..'z' || it in '\u00C0'..'\u024F'
    }

    /**
     * خط نص معيّن: العربية للعربي واللاتيني للاتيني، والأرقام والرموز
     * وحدها تأخذ خط تخطيطها الحالي، فيشملها الخط المختار أيضاً.
     * وزر المسافة واللغة المكتوبة فيه يمران من هنا كنص المفاتيح.
     */
    fun typefaceForText(
        context: Context,
        text: String,
        layoutId: String,
        preferences: KeyboardPreferences,
    ): Typeface = when {
        hasArabicLetters(text) -> arabicTypeface(context, preferences)
        hasLatinLetters(text) -> latinTypeface(context, preferences)
        isArabicLayout(layoutId) -> arabicTypeface(context, preferences)
        isLatinLayout(layoutId) -> latinTypeface(context, preferences)
        else -> defaultTypeface(preferences.fontWeight)
    }

    fun arabicTypeface(context: Context, preferences: KeyboardPreferences): Typeface =
        typeface(context, arabicOption(preferences.arabicFont), preferences.fontWeight)

    fun latinTypeface(context: Context, preferences: KeyboardPreferences): Typeface =
        typeface(context, latinOption(preferences.latinFont), preferences.fontWeight)

    fun previewTypeface(context: Context, option: FontOption, fontWeight: Int): Typeface =
        typeface(context, option, fontWeight)

    private val cachedAssetTypefaces = mutableMapOf<String, Typeface?>()

    /** كل الخطوط عريضة Bold دائماً، بلا أوزان رفيعة أو عادية. */
    private fun typeface(context: Context, option: FontOption, fontWeight: Int): Typeface {
        option.assetPath?.let { path ->
            val base = synchronized(this) {
                if (path in cachedAssetTypefaces) cachedAssetTypefaces[path]
                else runCatching { Typeface.createFromAsset(context.assets, path) }.getOrNull().also {
                    cachedAssetTypefaces[path] = it
                }
            }
            if (base != null) return Typeface.create(base, Typeface.BOLD)
            return defaultTypeface(fontWeight)
        }
        val family = option.family ?: return defaultTypeface(fontWeight)
        return Typeface.create(family, Typeface.BOLD)
    }

    private fun defaultTypeface(fontWeight: Int): Typeface =
        Typeface.create("sans-serif", Typeface.BOLD)
}
