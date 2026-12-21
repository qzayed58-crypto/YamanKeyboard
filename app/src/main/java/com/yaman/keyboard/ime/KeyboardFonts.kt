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
 * كلها خطوط نظام أندرويد الحرة أو الخط النسخي المضمّن أصلاً في التطبيق،
 * فلا ترخيص مدفوعاً ولا تحميل من الشبكة. والافتراضي الحالي أول كل قائمة.
 */
object KeyboardFonts {
    const val ARABIC_PREFERENCE_KEY = "arabic_font"
    const val LATIN_PREFERENCE_KEY = "latin_font"
    const val DEFAULT_ID = "default"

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
        FontOption(DEFAULT_ID, "الافتراضي الحالي", "Current default"),
        FontOption("naskh", "نسخ", "Naskh", assetPath = "fonts/noto_naskh_arabic_bold.ttf"),
        FontOption("serif", "كلاسيكي", "Classic serif", family = "serif"),
        FontOption("condensed", "مكثّف", "Condensed", family = "sans-serif-condensed"),
        FontOption("light", "خفيف", "Light", family = "sans-serif-light"),
        FontOption("medium", "متوسط", "Medium", family = "sans-serif-medium"),
        FontOption("black", "عريض جداً", "Extra bold", family = "sans-serif-black"),
    )

    val latinOptions: List<FontOption> = listOf(
        FontOption(DEFAULT_ID, "الافتراضي الحالي", "Current default"),
        FontOption("serif", "كلاسيكي", "Classic serif", family = "serif"),
        FontOption("condensed", "مكثّف", "Condensed", family = "sans-serif-condensed"),
        FontOption("light", "خفيف", "Light", family = "sans-serif-light"),
        FontOption("medium", "متوسط", "Medium", family = "sans-serif-medium"),
        FontOption("black", "عريض جداً", "Extra bold", family = "sans-serif-black"),
        FontOption("monospace", "أحادي العرض", "Monospace", family = "monospace"),
        FontOption("cursive", "يدوي", "Cursive", family = "cursive"),
    )

    fun normalizeArabic(id: String?): String =
        arabicOptions.firstOrNull { it.id == id }?.id ?: DEFAULT_ID

    fun normalizeLatin(id: String?): String =
        latinOptions.firstOrNull { it.id == id }?.id ?: DEFAULT_ID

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

    private var cachedAssetPath: String? = null
    private var cachedAssetTypeface: Typeface? = null

    private fun typeface(context: Context, option: FontOption, fontWeight: Int): Typeface {
        val style = if (fontWeight >= 650) Typeface.BOLD else Typeface.NORMAL
        option.assetPath?.let { path ->
            val base = synchronized(this) {
                if (cachedAssetPath == path) cachedAssetTypeface
                else runCatching { Typeface.createFromAsset(context.assets, path) }.getOrNull().also {
                    cachedAssetPath = path
                    cachedAssetTypeface = it
                }
            }
            if (base != null) return Typeface.create(base, style)
            return defaultTypeface(fontWeight)
        }
        val family = option.family ?: return defaultTypeface(fontWeight)
        return Typeface.create(family, style)
    }

    /** الافتراضي الحالي كما كان قبل قسم الخط تماماً. */
    private fun defaultTypeface(fontWeight: Int): Typeface = when {
        fontWeight >= 650 -> Typeface.create("sans-serif", Typeface.BOLD)
        fontWeight <= 325 -> Typeface.create("sans-serif-light", Typeface.NORMAL)
        else -> Typeface.create("sans-serif", Typeface.NORMAL)
    }
}
