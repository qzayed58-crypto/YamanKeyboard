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
 * كلها خطوط معروفة بأسمائها ومضمّنة في التطبيق بوزنها العريض Bold فقط،
 * مفتوحة الترخيص (OFL، وروبوتو سلاب Apache 2.0): العربية أربع عشرة
 * (نسخ، كوفي، أميري، رقعة، نوتو عربي، القاهرة، تجوّال، المراعي،
 * تشانغا، المسيري، آي بي إم بلكس عربي، بالو، مرحى، لاله زار)، واللاتينية اثنتا عشرة (نوتو
 * سانس، نوتو سيريف، لاتو، روبوتو، أوبن سانس، إنتر، مونتسيرات،
 * بوبنز، روبوتو سلاب، ميريوذر، بلايفير، أوزوالد). لا خطوط نظام
 * عامة ولا أوزان رفيعة. ملفات TTF في assets/fonts وتُرفع من واجهة
 * الويب لأن دفع الثنائيات عبر الموصّل النصي لا يعمل.
 */
object KeyboardFonts {
    const val ARABIC_PREFERENCE_KEY = "arabic_font"
    const val LATIN_PREFERENCE_KEY = "latin_font"
    const val DEFAULT_ID = "amiri" // الخط الافتراضي للعربية أميري عريض
    const val ARABIC_DEFAULT_ID = "amiri"
    const val LATIN_DEFAULT_ID = "noto-sans"

    data class FontOption(
        val id: String,
        val nameAr: String,
        val nameEn: String,
        /** عائلة خط نظام أندرويد، أو null للافتراضي الحالي / المضمّن. */
        val family: String? = null,
        /** مسار خط مضمّن في أصول التطبيق إن وجد. */
        val assetPath: String? = null,
        /** false للخط العريض أصلاً بلا ملف Bold، فلا يُضخَّم اصطناعياً. */
        val syntheticBold: Boolean = true,
    )

    val arabicOptions: List<FontOption> = listOf(
        FontOption("naskh", "نسخ", "Naskh", assetPath = "fonts/noto_naskh_arabic_bold.ttf"),
        FontOption("kufi", "كوفي", "Kufi", assetPath = "fonts/noto_kufi_arabic_bold.ttf"),
        FontOption("amiri", "أميري", "Amiri", assetPath = "fonts/amiri_bold.ttf"),
        FontOption("ruqaa", "رقعة", "Ruqaa", assetPath = "fonts/aref_ruqaa_bold.ttf"),
        FontOption("noto-arabic", "نوتو عربي", "Noto Sans Arabic", assetPath = "fonts/noto_sans_arabic_bold.ttf"),
        FontOption("cairo", "القاهرة", "Cairo", assetPath = "fonts/cairo_bold.ttf"),
        FontOption("tajawal", "تجوّال", "Tajawal", assetPath = "fonts/tajawal_bold.ttf"),
        FontOption("almarai", "المراعي", "Almarai", assetPath = "fonts/almarai_bold.ttf"),
        FontOption("changa", "تشانغا", "Changa", assetPath = "fonts/changa_bold.ttf"),
        FontOption("el-messiri", "المسيري", "El Messiri", assetPath = "fonts/el_messiri_bold.ttf"),
        FontOption("ibm-plex-arabic", "آي بي إم بلكس عربي", "IBM Plex Sans Arabic", assetPath = "fonts/ibm_plex_sans_arabic_bold.ttf"),
        FontOption("baloo", "بالو", "Baloo Bhaijaan 2", assetPath = "fonts/baloo_bhaijaan_bold.ttf"),
        FontOption("marhey", "مرحى", "Marhey", assetPath = "fonts/marhey_bold.ttf"),
        FontOption("lalezar", "لاله زار", "Lalezar", assetPath = "fonts/lalezar_regular.ttf", syntheticBold = false),
    )

    val latinOptions: List<FontOption> = listOf(
        FontOption("noto-sans", "نوتو سانس", "Noto Sans", assetPath = "fonts/noto_sans_bold.ttf"),
        FontOption("noto-serif", "نوتو سيريف", "Noto Serif", assetPath = "fonts/noto_serif_bold.ttf"),
        FontOption("lato", "لاتو", "Lato", assetPath = "fonts/lato_bold.ttf"),
        FontOption("roboto", "روبوتو", "Roboto", assetPath = "fonts/roboto_bold.ttf"),
        FontOption("open-sans", "أوبن سانس", "Open Sans", assetPath = "fonts/open_sans_bold.ttf"),
        FontOption("inter", "إنتر", "Inter", assetPath = "fonts/inter_bold.ttf"),
        FontOption("montserrat", "مونتسيرات", "Montserrat", assetPath = "fonts/montserrat_bold.ttf"),
        FontOption("poppins", "بوبنز", "Poppins", assetPath = "fonts/poppins_bold.ttf"),
        FontOption("roboto-slab", "روبوتو سلاب", "Roboto Slab", assetPath = "fonts/roboto_slab_bold.ttf"),
        FontOption("merriweather", "ميريوذر", "Merriweather", assetPath = "fonts/merriweather_bold.ttf"),
        FontOption("playfair", "بلايفير", "Playfair Display", assetPath = "fonts/playfair_display_bold.ttf"),
        FontOption("oswald", "أوزوالد", "Oswald", assetPath = "fonts/oswald_bold.ttf"),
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

    /**
     * خطوط قائمة الرقم 9 بحسب لغة اللوحة الحالية: العربية 14 في
     * العربية، واللاتينية 12 في الإنجليزية وكل لغة لاتينية.
     */
    fun optionsForLanguage(languageId: String): List<FontOption> =
        if (isArabicLayout(languageId)) arabicOptions else latinOptions

    /** مفتاح حفظ الخط المختار من الرقم 9 بحسب اللغة الحالية. */
    fun preferenceKeyForLanguage(languageId: String): String =
        if (isArabicLayout(languageId)) ARABIC_PREFERENCE_KEY else LATIN_PREFERENCE_KEY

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
    // الخط العريض الجاهز مخزّن بمساره أو عائلته: كان يُنشأ من جديد
    // لكل مفتاح عند كل رسم، نحو أربعين إنشاء في الإطار الواحد.
    private val cachedBoldTypefaces = mutableMapOf<String, Typeface>()

    /** كل الخطوط عريضة Bold دائماً، بلا أوزان رفيعة أو عادية. */
    private fun typeface(context: Context, option: FontOption, fontWeight: Int): Typeface {
        option.assetPath?.let { path ->
            synchronized(this) { cachedBoldTypefaces[path]?.let { return it } }
            val base = synchronized(this) {
                if (path in cachedAssetTypefaces) cachedAssetTypefaces[path]
                else runCatching { Typeface.createFromAsset(context.assets, path) }.getOrNull().also {
                    cachedAssetTypefaces[path] = it
                }
            }
            if (base != null) {
                val bold = if (option.syntheticBold) Typeface.create(base, Typeface.BOLD) else base
                synchronized(this) { cachedBoldTypefaces[path] = bold }
                return bold
            }
            return defaultTypeface(fontWeight)
        }
        val family = option.family ?: return defaultTypeface(fontWeight)
        return synchronized(this) {
            cachedBoldTypefaces.getOrPut("family:$family") { Typeface.create(family, Typeface.BOLD) }
        }
    }

    private val cachedDefaultTypeface: Typeface by lazy { Typeface.create("sans-serif", Typeface.BOLD) }

    private fun defaultTypeface(fontWeight: Int): Typeface = cachedDefaultTypeface
}
