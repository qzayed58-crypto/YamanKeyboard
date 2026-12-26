package com.yaman.keyboard.ime

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.min

internal enum class KeyboardKeyShape {
    ROUNDED,
    PILL,
    OVAL,
    HEXAGON,
    ARCH,
    CLOUD,
    GEM,
}

internal enum class KeyboardBgMotif {
    NONE,
    STARS,
    BUBBLES,
    PETALS,
    HONEYCOMB,
    SNOW,
    DOTS,
    SUNBURST,
    STRIPES,
}

internal data class KeyboardDesignTheme(
    val id: String,
    val labelAr: String,
    val labelEn: String,
    val colors: KeyboardColors,
    val keyShape: KeyboardKeyShape,
    val motif: KeyboardBgMotif,
    val letterPalette: IntArray,
    val letterTextColor: Int,
    val numberKeyColor: Int,
    val numberTextColor: Int,
    val keyStrokeColor: Int? = null,
    val motifColor: Int = colors.accent,
    /** حد مفاتيح الحروف إن اختلف عن حد بقية المفاتيح. */
    val letterStrokeColor: Int? = keyStrokeColor,
    /** استدارة زوايا مفاتيح الحروف، ومفاتيح الأرقام والأسفل والخاصة. */
    val letterRadiusDp: Float = 8f,
    val controlRadiusDp: Float = 8f,
) {
    fun letterKeyColor(rowIndex: Int, colIndex: Int): Int {
        if (letterPalette.isEmpty()) return colors.key
        val idx = (rowIndex * 3 + colIndex) % letterPalette.size
        return letterPalette[if (idx < 0) idx + letterPalette.size else idx]
    }
}

/**
 * The 24 visual keyboard design themes derived from the user-supplied design pack.
 * All backgrounds, motifs, and key shapes are drawn procedurally so the APK stays
 * compact and every language/layout renders razor-sharp without ghost glyphs.
 */
internal object KeyboardDesignThemes {
    private fun c(hex: String): Int = (0xFF000000L or hex.removePrefix("#").toLong(16)).toInt()

    val all: List<KeyboardDesignTheme> = listOf(
        // 01: Colorful Cream — vibrant rainbow rounded keys on warm cream
        KeyboardDesignTheme(
            id = "design_01",
            labelAr = "حديقة الزهور (01)",
            labelEn = "Flower Garden (01)",
            colors = KeyboardColors(
                background = c("#FEF5E4"),
                key = c("#DD2B67"),
                special = c("#FFF6E5"),
                text = c("#3B2518"),
                accent = c("#DD2B67"),
                backgroundEnd = c("#FFF6E5"),
            ),
            keyShape = KeyboardKeyShape.ROUNDED,
            motif = KeyboardBgMotif.DOTS,
            letterPalette = intArrayOf(c("#DD2B67"), c("#51A11A"), c("#177CDB"), c("#E67E22"), c("#7B3FD3")),
            letterTextColor = c("#FFFFFF"),
            numberKeyColor = c("#FFFBF2"),
            numberTextColor = c("#3B2518"),
            keyStrokeColor = c("#F0DEC2"),
            motifColor = c("#E8CFA5"),
        ),
        // 02: Starry Night — deep navy with indigo/violet pill keys and twinkling stars
        KeyboardDesignTheme(
            id = "design_02",
            labelAr = "ليلة النجوم (02)",
            labelEn = "Starry Night (02)",
            colors = KeyboardColors(
                background = c("#111545"),
                key = c("#535CD6"),
                special = c("#212A63"),
                text = c("#EEF2FF"),
                accent = c("#8A50DA"),
                backgroundEnd = c("#212A63"),
            ),
            keyShape = KeyboardKeyShape.PILL,
            motif = KeyboardBgMotif.STARS,
            letterPalette = intArrayOf(c("#535CD6"), c("#5959D8"), c("#8A50DA"), c("#2B88C5"), c("#D3528D")),
            letterTextColor = c("#FFFFFF"),
            numberKeyColor = c("#242B65"),
            numberTextColor = c("#EEF2FF"),
            keyStrokeColor = c("#3D4A99"),
            motifColor = c("#FFE082"),
        ),
        // 03: Sky Bubbles — airy sky gradient with floating bubbles and bright pill keys
        KeyboardDesignTheme(
            id = "design_03",
            labelAr = "أعماق البحر (03)",
            labelEn = "Deep Sea (03)",
            colors = KeyboardColors(
                background = c("#A4E1F4"),
                key = c("#1B9BBE"),
                special = c("#D9F6F9"),
                text = c("#0B3750"),
                accent = c("#1B9BBE"),
                backgroundEnd = c("#EAFCFF"),
            ),
            keyShape = KeyboardKeyShape.PILL,
            motif = KeyboardBgMotif.BUBBLES,
            letterPalette = intArrayOf(c("#1B9BBE"), c("#2B72D3"), c("#1FAB87"), c("#EB7052"), c("#656ADC")),
            letterTextColor = c("#FFFFFF"),
            numberKeyColor = c("#E8FAFD"),
            numberTextColor = c("#0B3750"),
            keyStrokeColor = c("#BBE9F5"),
            motifColor = c("#FFFFFF"),
        ),
        // 04: Sakura Blossom — soft blush pink with petals and berry/plum keys
        KeyboardDesignTheme(
            id = "design_04",
            labelAr = "بتلات الورد (04)",
            labelEn = "Rose Petals (04)",
            colors = KeyboardColors(
                background = c("#FFE8F2"),
                key = c("#DC3B6C"),
                special = c("#FFF6FA"),
                text = c("#4D1830"),
                accent = c("#DC3B6C"),
                backgroundEnd = c("#FFF7FA"),
            ),
            keyShape = KeyboardKeyShape.ROUNDED,
            motif = KeyboardBgMotif.PETALS,
            letterPalette = intArrayOf(c("#DC3B6C"), c("#994CD8"), c("#EF6783"), c("#E5774A"), c("#B6316A")),
            letterTextColor = c("#FFFFFF"),
            numberKeyColor = c("#FFF9FC"),
            numberTextColor = c("#4D1830"),
            keyStrokeColor = c("#F7C6D9"),
            motifColor = c("#F48FB1"),
        ),
        // 05: Arabian Arches — pointed Islamic arch keys on warm sand
        KeyboardDesignTheme(
            id = "design_05",
            labelAr = "غروب الصحراء (05)",
            labelEn = "Desert Sunset (05)",
            colors = KeyboardColors(
                background = c("#FCCB93"),
                key = c("#A03D2C"),
                special = c("#FEF0D5"),
                text = c("#3F2312"),
                accent = c("#A03D2C"),
                backgroundEnd = c("#FFF1D6"),
            ),
            keyShape = KeyboardKeyShape.ARCH,
            motif = KeyboardBgMotif.DOTS,
            letterPalette = intArrayOf(c("#A03D2C"), c("#BB7520"), c("#1C7369"), c("#7C3257"), c("#234565")),
            letterTextColor = c("#FFF8EE"),
            numberKeyColor = c("#FFF5E2"),
            numberTextColor = c("#3F2312"),
            keyStrokeColor = c("#E3B47F"),
            motifColor = c("#D49452"),
        ),
        // 06: Spring Leaves — pale sage with forest/olive/emerald keys
        KeyboardDesignTheme(
            id = "design_06",
            labelAr = "أوراق الغابة (06)",
            labelEn = "Forest Leaves (06)",
            colors = KeyboardColors(
                background = c("#E4F2D8"),
                key = c("#328760"),
                special = c("#F9FFF3"),
                text = c("#193B25"),
                accent = c("#328760"),
                backgroundEnd = c("#FCFFF4"),
            ),
            keyShape = KeyboardKeyShape.ROUNDED,
            motif = KeyboardBgMotif.PETALS,
            letterPalette = intArrayOf(c("#328760"), c("#659462"), c("#6A9823"), c("#1B756C"), c("#A8770E")),
            letterTextColor = c("#FFFFFF"),
            numberKeyColor = c("#F7FFF0"),
            numberTextColor = c("#193B25"),
            keyStrokeColor = c("#C2DFB0"),
            motifColor = c("#81C784"),
        ),
        // 07: Pastel Confetti — cloud/scalloped keys in cheerful pastel tones
        KeyboardDesignTheme(
            id = "design_07",
            labelAr = "غيوم الحلوى (07)",
            labelEn = "Candy Clouds (07)",
            colors = KeyboardColors(
                background = c("#FEF8FC"),
                key = c("#F6789F"),
                special = c("#F9F1F9"),
                text = c("#432544"),
                accent = c("#977DEB"),
                backgroundEnd = c("#FFFFFF"),
            ),
            keyShape = KeyboardKeyShape.CLOUD,
            motif = KeyboardBgMotif.DOTS,
            letterPalette = intArrayOf(c("#F6789F"), c("#4EBAE5"), c("#F9B949"), c("#977DEB"), c("#60C988")),
            letterTextColor = c("#FFFFFF"),
            numberKeyColor = c("#FFFFFF"),
            numberTextColor = c("#432544"),
            keyStrokeColor = c("#EAD8EE"),
            motifColor = c("#F48FB1"),
        ),
        // 08: Honeycomb Gold — hexagon keys in warm amber/honey tones
        KeyboardDesignTheme(
            id = "design_08",
            labelAr = "خلية العسل (08)",
            labelEn = "Honeycomb (08)",
            colors = KeyboardColors(
                background = c("#FFEEB4"),
                key = c("#BD7816"),
                special = c("#FFFAE8"),
                text = c("#4B2B00"),
                accent = c("#DB690A"),
                backgroundEnd = c("#FFFAEA"),
            ),
            keyShape = KeyboardKeyShape.HEXAGON,
            motif = KeyboardBgMotif.HONEYCOMB,
            letterPalette = intArrayOf(c("#BD7816"), c("#DB690A"), c("#C07B00"), c("#D96605"), c("#9E5B08")),
            letterTextColor = c("#FFFDF5"),
            numberKeyColor = c("#FFFBEF"),
            numberTextColor = c("#4B2B00"),
            keyStrokeColor = c("#F3CF7A"),
            motifColor = c("#E0A838"),
        ),
        // 09: Cosmic Neon — deep space with glowing outlined dark keys
        KeyboardDesignTheme(
            id = "design_09",
            labelAr = "أضواء النيون (09)",
            labelEn = "Neon Lights (09)",
            colors = KeyboardColors(
                background = c("#090516"),
                key = c("#4C104E"),
                special = c("#1C1735"),
                text = c("#F3F0FF"),
                accent = c("#C026D3"),
                backgroundEnd = c("#1B1634"),
            ),
            keyShape = KeyboardKeyShape.ROUNDED,
            motif = KeyboardBgMotif.STARS,
            letterPalette = intArrayOf(c("#4C104E"), c("#0A405A"), c("#10415A"), c("#2F4723"), c("#4A1E6B")),
            letterTextColor = c("#F8F5FF"),
            numberKeyColor = c("#1C1735"),
            numberTextColor = c("#E9D5FF"),
            keyStrokeColor = c("#A855F7"),
            motifColor = c("#C084FC"),
        ),
        // 10: Midnight Violet — deep purple with arch jewel-tone keys
        KeyboardDesignTheme(
            id = "design_10",
            labelAr = "الزخرفة الملكية (10)",
            labelEn = "Royal Ornament (10)",
            colors = KeyboardColors(
                background = c("#270A45"),
                key = c("#611AA5"),
                special = c("#3C1C63"),
                text = c("#F5EEFF"),
                accent = c("#C084FC"),
                backgroundEnd = c("#3B1C62"),
            ),
            keyShape = KeyboardKeyShape.ARCH,
            motif = KeyboardBgMotif.STARS,
            letterPalette = intArrayOf(c("#611AA5"), c("#0D676A"), c("#870D3A"), c("#163688"), c("#4B1D95")),
            letterTextColor = c("#FFFFFF"),
            numberKeyColor = c("#3C1C63"),
            numberTextColor = c("#F5EEFF"),
            keyStrokeColor = c("#7C3AED"),
            motifColor = c("#DDD6FE"),
        ),
        // 11: Soft Cloud — airy minimalist pastel keys with dark text
        KeyboardDesignTheme(
            id = "design_11",
            labelAr = "رخام هادئ (11)",
            labelEn = "Calm Marble (11)",
            colors = KeyboardColors(
                background = c("#FAFBFD"),
                key = c("#EEDBE4"),
                special = c("#FFFFFF"),
                text = c("#2A3342"),
                accent = c("#6488EA"),
                backgroundEnd = c("#FFFFFF"),
            ),
            keyShape = KeyboardKeyShape.ROUNDED,
            motif = KeyboardBgMotif.BUBBLES,
            letterPalette = intArrayOf(c("#EEDBE4"), c("#D2E8DB"), c("#E6ECF7"), c("#CEE6F9"), c("#FDECC1")),
            letterTextColor = c("#222B3A"),
            numberKeyColor = c("#FFFFFF"),
            numberTextColor = c("#2A3342"),
            keyStrokeColor = c("#DCE3EE"),
            motifColor = c("#DCE7F5"),
        ),
        // 12: Warm Sunset — peach gradient with vibrant sunset rounded keys
        KeyboardDesignTheme(
            id = "design_12",
            labelAr = "ألوان مائية (12)",
            labelEn = "Watercolor (12)",
            colors = KeyboardColors(
                background = c("#F7D7C3"),
                key = c("#EE6857"),
                special = c("#FEFDFD"),
                text = c("#482018"),
                accent = c("#EE6857"),
                backgroundEnd = c("#FFFFFF"),
            ),
            keyShape = KeyboardKeyShape.ROUNDED,
            motif = KeyboardBgMotif.BUBBLES,
            letterPalette = intArrayOf(c("#EE6857"), c("#E06C75"), c("#428DDA"), c("#9262D5"), c("#F39B2A")),
            letterTextColor = c("#FFFFFF"),
            numberKeyColor = c("#FFF9F5"),
            numberTextColor = c("#482018"),
            keyStrokeColor = c("#F1CDB7"),
            motifColor = c("#FFFFFF"),
        ),
        // 13: Golden Lantern — deep teal-navy with gold-trimmed gem keys
        KeyboardDesignTheme(
            id = "design_13",
            labelAr = "فوانيس رمضان (13)",
            labelEn = "Ramadan Lanterns (13)",
            colors = KeyboardColors(
                background = c("#0F263C"),
                key = c("#BA7418"),
                special = c("#173C57"),
                text = c("#FFF4D6"),
                accent = c("#E0A535"),
                backgroundEnd = c("#163B56"),
            ),
            keyShape = KeyboardKeyShape.GEM,
            motif = KeyboardBgMotif.STARS,
            letterPalette = intArrayOf(c("#BA7418"), c("#1C7267"), c("#8D2319"), c("#234E70"), c("#9A6516")),
            letterTextColor = c("#FFF8E6"),
            numberKeyColor = c("#173C57"),
            numberTextColor = c("#FFF4D6"),
            keyStrokeColor = c("#D4AF37"),
            motifColor = c("#F3CF7A"),
        ),
        // 14: Winter Frost — icy sky with vertical oval keys and snowflakes
        KeyboardDesignTheme(
            id = "design_14",
            labelAr = "ثلج الشتاء (14)",
            labelEn = "Winter Snow (14)",
            colors = KeyboardColors(
                background = c("#E0F2FE"),
                key = c("#3385CE"),
                special = c("#FCFEFD"),
                text = c("#0F2E4D"),
                accent = c("#3385CE"),
                backgroundEnd = c("#FFFFFF"),
            ),
            keyShape = KeyboardKeyShape.OVAL,
            motif = KeyboardBgMotif.SNOW,
            letterPalette = intArrayOf(c("#5B8FB9"), c("#7594D8"), c("#3385CE"), c("#7250D7"), c("#4F68DC")),
            letterTextColor = c("#FFFFFF"),
            numberKeyColor = c("#F8FCFF"),
            numberTextColor = c("#0F2E4D"),
            keyStrokeColor = c("#BDDDF5"),
            motifColor = c("#90CAF9"),
        ),
        // 15: Galaxy Planets — deep cosmic indigo with bright colorful keys
        KeyboardDesignTheme(
            id = "design_15",
            labelAr = "رحلة الفضاء (15)",
            labelEn = "Space Trip (15)",
            colors = KeyboardColors(
                background = c("#1A1038"),
                key = c("#D82561"),
                special = c("#221648"),
                text = c("#F5F3FF"),
                accent = c("#EC830E"),
                backgroundEnd = c("#2B1B54"),
            ),
            keyShape = KeyboardKeyShape.ROUNDED,
            motif = KeyboardBgMotif.STARS,
            letterPalette = intArrayOf(c("#D82561"), c("#1576D9"), c("#EC830E"), c("#1D9A6C"), c("#8B3DD8")),
            letterTextColor = c("#FFFFFF"),
            numberKeyColor = c("#221648"),
            numberTextColor = c("#F5F3FF"),
            keyStrokeColor = c("#5B4B8A"),
            motifColor = c("#7DD3FC"),
        ),
        // 16: Autumn Leaves — warm cream with earthy burgundy/rust/olive arch keys
        KeyboardDesignTheme(
            id = "design_16",
            labelAr = "أوراق الخريف (16)",
            labelEn = "Autumn Leaves (16)",
            colors = KeyboardColors(
                background = c("#FDECD0"),
                key = c("#922E36"),
                special = c("#FFFFFF"),
                text = c("#432510"),
                accent = c("#B65D0F"),
                backgroundEnd = c("#FFFFFF"),
            ),
            keyShape = KeyboardKeyShape.GEM,
            motif = KeyboardBgMotif.PETALS,
            letterPalette = intArrayOf(c("#922E36"), c("#B65D0F"), c("#6C6016"), c("#6C3B20"), c("#A64B2A")),
            letterTextColor = c("#FFF8EE"),
            numberKeyColor = c("#FFFBF2"),
            numberTextColor = c("#432510"),
            keyStrokeColor = c("#E8CAA0"),
            motifColor = c("#D48A4A"),
        ),
        // 17: Pink Hearts — cotton pink with vibrant rose/lavender keys
        KeyboardDesignTheme(
            id = "design_17",
            labelAr = "قلوب وردية (17)",
            labelEn = "Pink Hearts (17)",
            colors = KeyboardColors(
                background = c("#FFD9E4"),
                key = c("#E44279"),
                special = c("#FFFFFF"),
                text = c("#52132B"),
                accent = c("#E44279"),
                backgroundEnd = c("#FFF0F5"),
            ),
            keyShape = KeyboardKeyShape.ROUNDED,
            motif = KeyboardBgMotif.DOTS,
            letterPalette = intArrayOf(c("#E44279"), c("#EB6B8A"), c("#AD60EA"), c("#D6336C"), c("#C24AA8")),
            letterTextColor = c("#FFFFFF"),
            numberKeyColor = c("#FFF8FB"),
            numberTextColor = c("#52132B"),
            keyStrokeColor = c("#F6B6C9"),
            motifColor = c("#F06292"),
        ),
        // 18: Modern Tiles — crisp geometric palette on soft sunlit cream
        KeyboardDesignTheme(
            id = "design_18",
            labelAr = "قمم الجبال (18)",
            labelEn = "Mountain Peaks (18)",
            colors = KeyboardColors(
                background = c("#F7F1BF"),
                key = c("#162542"),
                special = c("#FFFFFF"),
                text = c("#1B283A"),
                accent = c("#BE543A"),
                backgroundEnd = c("#E8F3FA"),
            ),
            keyShape = KeyboardKeyShape.ROUNDED,
            motif = KeyboardBgMotif.STRIPES,
            letterPalette = intArrayOf(c("#162542"), c("#4A6D8C"), c("#BE543A"), c("#1C7B70"), c("#6D4C41")),
            letterTextColor = c("#FFFFFF"),
            numberKeyColor = c("#FFFFFF"),
            numberTextColor = c("#1B283A"),
            keyStrokeColor = c("#DDD9B2"),
            motifColor = c("#E2DBA2"),
        ),
        // 19: Royal Wood — warm timber stripes with forest/crimson/navy framed keys
        KeyboardDesignTheme(
            id = "design_19",
            labelAr = "خشب وأصالة (19)",
            labelEn = "Wood Heritage (19)",
            colors = KeyboardColors(
                background = c("#BA8D60"),
                key = c("#1F4D41"),
                special = c("#F6E7CE"),
                text = c("#2E190B"),
                accent = c("#731D1C"),
                backgroundEnd = c("#8F643E"),
            ),
            keyShape = KeyboardKeyShape.ROUNDED,
            motif = KeyboardBgMotif.STRIPES,
            letterPalette = intArrayOf(c("#1F4D41"), c("#731D1C"), c("#183A64"), c("#4A3520"), c("#2B5B4E")),
            letterTextColor = c("#FFF6E5"),
            numberKeyColor = c("#F6E8CE"),
            numberTextColor = c("#2E190B"),
            keyStrokeColor = c("#D8B884"),
            motifColor = c("#6B4423"),
        ),
        // 20: Sunburst Joy — bright golden rays with rainbow arch keys
        KeyboardDesignTheme(
            id = "design_20",
            labelAr = "شعاع الشمس (20)",
            labelEn = "Sun Rays (20)",
            colors = KeyboardColors(
                background = c("#FFC637"),
                key = c("#DA2765"),
                special = c("#FFFFFF"),
                text = c("#4A2C00"),
                accent = c("#DA2765"),
                backgroundEnd = c("#FFE89A"),
            ),
            keyShape = KeyboardKeyShape.ARCH,
            motif = KeyboardBgMotif.SUNBURST,
            letterPalette = intArrayOf(c("#DA2765"), c("#4D9E16"), c("#167EDB"), c("#EC860E"), c("#8338EC")),
            letterTextColor = c("#FFFFFF"),
            numberKeyColor = c("#FFFDF5"),
            numberTextColor = c("#4A2C00"),
            keyStrokeColor = c("#F2D27A"),
            motifColor = c("#FFFFFF"),
        ),
        // 21: Mint Gems — vibrant mint background with oval jewel keys
        KeyboardDesignTheme(
            id = "design_21",
            labelAr = "دوائر مرحة (21)",
            labelEn = "Happy Circles (21)",
            colors = KeyboardColors(
                background = c("#5BE0C4"),
                key = c("#17A99F"),
                special = c("#E9F9F9"),
                text = c("#093A35"),
                accent = c("#17A99F"),
                backgroundEnd = c("#C2F5EA"),
            ),
            keyShape = KeyboardKeyShape.OVAL,
            motif = KeyboardBgMotif.DOTS,
            letterPalette = intArrayOf(c("#D14B72"), c("#4D87D0"), c("#17A99F"), c("#4C9A17"), c("#EC840E")),
            letterTextColor = c("#FFFFFF"),
            numberKeyColor = c("#F0FFFC"),
            numberTextColor = c("#093A35"),
            keyStrokeColor = c("#99EBD9"),
            motifColor = c("#FFFFFF"),
        ),
        // 22: Night Emerald — deep slate night with emerald/ocean/violet keys
        KeyboardDesignTheme(
            id = "design_22",
            labelAr = "هندسة عصرية (22)",
            labelEn = "Modern Geometry (22)",
            colors = KeyboardColors(
                background = c("#121A2D"),
                key = c("#129285"),
                special = c("#28364C"),
                text = c("#EBF3FA"),
                accent = c("#129285"),
                backgroundEnd = c("#26354A"),
            ),
            keyShape = KeyboardKeyShape.ROUNDED,
            motif = KeyboardBgMotif.STARS,
            letterPalette = intArrayOf(c("#129285"), c("#0D77AD"), c("#6F3BCF"), c("#B83280"), c("#166E8C")),
            letterTextColor = c("#FFFFFF"),
            numberKeyColor = c("#28364C"),
            numberTextColor = c("#EBF3FA"),
            keyStrokeColor = c("#3B516E"),
            motifColor = c("#7DD3FC"),
        ),
        // 23: Ruby Velvet — deep wine damask with gold-trimmed ornate keys
        KeyboardDesignTheme(
            id = "design_23",
            labelAr = "مخمل أحمر (23)",
            labelEn = "Red Velvet (23)",
            colors = KeyboardColors(
                background = c("#53091C"),
                key = c("#91162E"),
                special = c("#701727"),
                text = c("#FFF1F2"),
                accent = c("#D4AF37"),
                backgroundEnd = c("#6E1626"),
            ),
            keyShape = KeyboardKeyShape.ARCH,
            motif = KeyboardBgMotif.PETALS,
            letterPalette = intArrayOf(c("#91162E"), c("#9D163A"), c("#7B1328"), c("#A61C3C"), c("#83122A")),
            letterTextColor = c("#FFF5F6"),
            numberKeyColor = c("#701727"),
            numberTextColor = c("#FFF1F2"),
            keyStrokeColor = c("#D4AF37"),
            motifColor = c("#C9A24D"),
        ),
        // 24: Festive Spice — warm ivory with scalloped crimson/orange/amber/olive keys
        KeyboardDesignTheme(
            id = "design_24",
            labelAr = "فاكهة الصيف (24)",
            labelEn = "Summer Fruit (24)",
            colors = KeyboardColors(
                background = c("#FAFBE9"),
                key = c("#DC4256"),
                special = c("#FEFDFB"),
                text = c("#3E280D"),
                accent = c("#E87E25"),
                backgroundEnd = c("#FFFFFF"),
            ),
            keyShape = KeyboardKeyShape.CLOUD,
            motif = KeyboardBgMotif.DOTS,
            letterPalette = intArrayOf(c("#DC4256"), c("#E87E25"), c("#DDA721"), c("#5C8A1F"), c("#BB430D")),
            letterTextColor = c("#FFFFFF"),
            numberKeyColor = c("#FFFDF6"),
            numberTextColor = c("#3E280D"),
            keyStrokeColor = c("#EAE4C8"),
            motifColor = c("#D8C98F"),
        ),
    )

    /** التصاميم الصافية: كل حرف مفتاح مستقل بلونه، لكل اللغات بالطريقة نفسها. */
    val clean: List<KeyboardDesignTheme> = listOf(
        clean("clean_01", "الأصلي الصافي", "Clear original", "#0a0616", "#1c1638", "#7048e0", "#a455e8", "#efeaff", "#ffffff",
            "#2f4724", "#4b1e6b", "#4a0f4e", "#0b3e5c", "#0f415b"),
        clean("clean_02", "ليل المحيط", "Ocean night", "#030f18", "#0d2233", "#1f8fb8", "#35b8d8", "#e2f6ff", "#ffffff",
            "#0f4c5c", "#123a6b", "#0b5d4e", "#24306e", "#1a5276"),
        clean("clean_03", "ليل الغابة", "Forest night", "#06120a", "#12261a", "#3f9a5c", "#5fc27a", "#e8fbe9", "#ffffff",
            "#1f5130", "#4a5a1c", "#0f4f45", "#5a3d1a", "#2c4a2a"),
        clean("clean_04", "ليل العنّاب", "Jujube night", "#14060a", "#2a111a", "#c24a6a", "#e8668a", "#ffeaf0", "#ffffff",
            "#6b1230", "#4d1650", "#7a2e16", "#571a3c", "#3d1f5e"),
        clean("clean_05", "ليل الذهب", "Gold night", "#0b0a07", "#1c1912", "#a8862c", "#d4af45", "#fbefc8", "#ffffff",
            "#4a3a0e", "#2f3336", "#5a2e12", "#343d1c", "#3b2b45"),
        clean("clean_06", "ليل الكحلي", "Navy night", "#070b1c", "#141d3d", "#4a63d8", "#6c86ff", "#eaeeff", "#ffffff",
            "#22317a", "#3b2478", "#0f4a70", "#54205e", "#1d4f5c"),
        clean("clean_07", "صباح اللافندر", "Lavender morning", "#f6f2ff", "#ffffff", "#9b7be8", "#9a6be0", "#2a1a55", "#24143f",
            "#dcedc8", "#e1cbf7", "#f7cbe8", "#c4e4f7", "#cbeef0"),
        clean("clean_08", "صباح السماء", "Sky morning", "#eef8ff", "#ffffff", "#4ba3dc", "#3b93d0", "#0b3558", "#0b2c4a",
            "#bfe3ff", "#cfd9ff", "#c2f0ea", "#ddd0fa", "#d3f0ff"),
        clean("clean_09", "صباح الخوخ", "Peach morning", "#fff5ee", "#ffffff", "#e8946a", "#e07c52", "#5a2410", "#4a1c0a",
            "#ffd3ba", "#ffe6a8", "#ffc9d0", "#f6d5f0", "#ffdfc4"),
        clean("clean_10", "صباح النعناع", "Mint morning", "#effbf4", "#ffffff", "#52b788", "#3da374", "#0f3d2a", "#0b3222",
            "#c3efd4", "#e2f2b8", "#c0ece8", "#d4e4fb", "#fff0bd"),
        clean("clean_11", "صباح مشرق", "Bright morning", "#ffffff", "#f3f4f8", "#8a90a6", "#5b6178", "#1d2130", "#ffffff",
            "#4d7c2f", "#7b3fb0", "#a8327a", "#1d6fa5", "#12807a"),
    )

    private fun clean(
        id: String, labelAr: String, labelEn: String, background: String, key: String,
        edge: String, letterEdge: String, ink: String, letter: String, vararg palette: String,
    ) = KeyboardDesignTheme(
        id = id,
        labelAr = labelAr,
        labelEn = labelEn,
        colors = KeyboardColors(c(background), c(key), c(key), c(ink), c(edge), backgroundEnd = c(background)),
        keyShape = KeyboardKeyShape.ROUNDED,
        motif = KeyboardBgMotif.NONE,
        letterPalette = IntArray(palette.size) { c(palette[it]) },
        letterTextColor = c(letter),
        numberKeyColor = c(key),
        numberTextColor = c(ink),
        keyStrokeColor = c(edge),
        letterStrokeColor = c(letterEdge),
        letterRadiusDp = 7f,
        controlRadiusDp = 13f,
    )

    private val byIdMap: Map<String, KeyboardDesignTheme> = (clean + all).associateBy { it.id }

    fun byId(id: String): KeyboardDesignTheme? = byIdMap[id]

    fun options(label: (String, String) -> String): List<Pair<String, String>> =
        (clean + all).map { it.id to label(it.labelAr, it.labelEn) }

    fun buildKeyPath(rect: RectF, shape: KeyboardKeyShape, radius: Float, out: Path) {
        out.reset()
        val w = rect.width()
        val h = rect.height()
        when (shape) {
            KeyboardKeyShape.ROUNDED -> {
                out.addRoundRect(rect, radius, radius, Path.Direction.CW)
            }
            KeyboardKeyShape.PILL -> {
                val r = min(w, h) * 0.44f
                out.addRoundRect(rect, r, r, Path.Direction.CW)
            }
            KeyboardKeyShape.OVAL -> {
                out.addOval(rect, Path.Direction.CW)
            }
            KeyboardKeyShape.HEXAGON -> {
                val cx = rect.centerX()
                val cy = rect.centerY()
                val insetX = w * 0.16f
                out.moveTo(rect.left + insetX, rect.top)
                out.lineTo(rect.right - insetX, rect.top)
                out.lineTo(rect.right, cy)
                out.lineTo(rect.right - insetX, rect.bottom)
                out.lineTo(rect.left + insetX, rect.bottom)
                out.lineTo(rect.left, cy)
                out.close()
                // Unused cx kept implicit for symmetry clarity
                if (cx < -1f) out.close()
            }
            KeyboardKeyShape.ARCH -> {
                val cx = rect.centerX()
                val peak = rect.top
                val shoulderY = rect.top + h * 0.24f
                val r = min(w, h) * 0.16f
                out.moveTo(rect.left, rect.bottom - r)
                out.lineTo(rect.left, shoulderY)
                out.quadTo(rect.left + w * 0.18f, rect.top + h * 0.08f, cx, peak)
                out.quadTo(rect.right - w * 0.18f, rect.top + h * 0.08f, rect.right, shoulderY)
                out.lineTo(rect.right, rect.bottom - r)
                out.quadTo(rect.right, rect.bottom, rect.right - r, rect.bottom)
                out.lineTo(rect.left + r, rect.bottom)
                out.quadTo(rect.left, rect.bottom, rect.left, rect.bottom - r)
                out.close()
            }
            KeyboardKeyShape.CLOUD -> {
                val r = min(w, h) * 0.34f
                out.addRoundRect(rect, r, r, Path.Direction.CW)
                val bumpR = min(w, h) * 0.13f
                out.addCircle(rect.centerX(), rect.top + bumpR * 0.45f, bumpR, Path.Direction.CW)
                out.addCircle(rect.centerX(), rect.bottom - bumpR * 0.45f, bumpR, Path.Direction.CW)
            }
            KeyboardKeyShape.GEM -> {
                val cut = min(w, h) * 0.20f
                out.moveTo(rect.left + cut, rect.top)
                out.lineTo(rect.right - cut, rect.top)
                out.lineTo(rect.right, rect.top + cut)
                out.lineTo(rect.right, rect.bottom - cut)
                out.lineTo(rect.right - cut, rect.bottom)
                out.lineTo(rect.left + cut, rect.bottom)
                out.lineTo(rect.left, rect.bottom - cut)
                out.lineTo(rect.left, rect.top + cut)
                out.close()
            }
        }
    }

    fun drawMotif(
        canvas: Canvas,
        width: Int,
        height: Int,
        clip: Rect,
        motif: KeyboardBgMotif,
        baseColor: Int,
        path: Path,
        paint: Paint,
        dp: (Float) -> Float,
    ) {
        if (motif == KeyboardBgMotif.NONE || width <= 0 || height <= 0) return
        val r = Color.red(baseColor)
        val g = Color.green(baseColor)
        val b = Color.blue(baseColor)
        when (motif) {
            KeyboardBgMotif.DOTS -> {
                paint.style = Paint.Style.FILL
                paint.color = Color.argb(46, r, g, b)
                val step = dp(28f)
                val dotR = dp(2.4f)
                var row = 0
                var y = dp(10f)
                while (y < height + step) {
                    var x = if (row % 2 == 0) dp(8f) else dp(22f)
                    while (x < width + step) {
                        if (x + dotR >= clip.left && x - dotR <= clip.right &&
                            y + dotR >= clip.top && y - dotR <= clip.bottom
                        ) {
                            canvas.drawCircle(x, y, dotR, paint)
                        }
                        x += step
                    }
                    y += step
                    row++
                }
            }
            KeyboardBgMotif.STARS -> {
                paint.style = Paint.Style.FILL
                paint.color = Color.argb(72, r, g, b)
                val step = dp(42f)
                var row = 0
                var y = dp(14f)
                while (y < height + step) {
                    var x = if (row % 2 == 0) dp(16f) else dp(37f)
                    while (x < width + step) {
                        val size = if ((row + (x / step).toInt()) % 3 == 0) dp(4.2f) else dp(2.2f)
                        if (x + size >= clip.left && x - size <= clip.right &&
                            y + size >= clip.top && y - size <= clip.bottom
                        ) {
                            path.reset()
                            path.moveTo(x, y - size)
                            path.lineTo(x + size * 0.32f, y - size * 0.32f)
                            path.lineTo(x + size, y)
                            path.lineTo(x + size * 0.32f, y + size * 0.32f)
                            path.lineTo(x, y + size)
                            path.lineTo(x - size * 0.32f, y + size * 0.32f)
                            path.lineTo(x - size, y)
                            path.lineTo(x - size * 0.32f, y - size * 0.32f)
                            path.close()
                            canvas.drawPath(path, paint)
                        }
                        x += step
                    }
                    y += step * 0.85f
                    row++
                }
            }
            KeyboardBgMotif.BUBBLES -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = dp(1.2f)
                paint.color = Color.argb(70, r, g, b)
                val step = dp(46f)
                var row = 0
                var y = dp(18f)
                while (y < height + step) {
                    var x = if (row % 2 == 0) dp(16f) else dp(38f)
                    while (x < width + step) {
                        val rad = if ((row + (x / step).toInt()) % 2 == 0) dp(9f) else dp(5.5f)
                        if (x + rad >= clip.left && x - rad <= clip.right &&
                            y + rad >= clip.top && y - rad <= clip.bottom
                        ) {
                            canvas.drawCircle(x, y, rad, paint)
                        }
                        x += step
                    }
                    y += step * 0.8f
                    row++
                }
                paint.style = Paint.Style.FILL
            }
            KeyboardBgMotif.PETALS -> {
                paint.style = Paint.Style.FILL
                paint.color = Color.argb(46, r, g, b)
                val step = dp(44f)
                var row = 0
                var y = dp(14f)
                while (y < height + step) {
                    var x = if (row % 2 == 0) dp(14f) else dp(36f)
                    while (x < width + step) {
                        val rad = dp(6f)
                        if (x + rad >= clip.left && x - rad <= clip.right &&
                            y + rad >= clip.top && y - rad <= clip.bottom
                        ) {
                            path.reset()
                            path.moveTo(x, y - rad)
                            path.quadTo(x + rad, y, x, y + rad)
                            path.quadTo(x - rad, y, x, y - rad)
                            path.close()
                            canvas.drawPath(path, paint)
                        }
                        x += step
                    }
                    y += step * 0.85f
                    row++
                }
            }
            KeyboardBgMotif.HONEYCOMB -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = dp(1.1f)
                paint.color = Color.argb(52, r, g, b)
                val rad = dp(18f)
                val stepX = rad * 1.75f
                val stepY = rad * 1.52f
                var row = 0
                var y = -rad
                while (y < height + rad * 2) {
                    var x = if (row % 2 == 0) -rad else -rad + stepX / 2f
                    while (x < width + rad * 2) {
                        if (x + rad >= clip.left && x - rad <= clip.right &&
                            y + rad >= clip.top && y - rad <= clip.bottom
                        ) {
                            path.reset()
                            path.moveTo(x, y - rad)
                            path.lineTo(x + rad * 0.86f, y - rad * 0.5f)
                            path.lineTo(x + rad * 0.86f, y + rad * 0.5f)
                            path.lineTo(x, y + rad)
                            path.lineTo(x - rad * 0.86f, y + rad * 0.5f)
                            path.lineTo(x - rad * 0.86f, y - rad * 0.5f)
                            path.close()
                            canvas.drawPath(path, paint)
                        }
                        x += stepX
                    }
                    y += stepY
                    row++
                }
                paint.style = Paint.Style.FILL
            }
            KeyboardBgMotif.SNOW -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = dp(1.2f)
                paint.color = Color.argb(80, r, g, b)
                val step = dp(48f)
                var row = 0
                var y = dp(16f)
                while (y < height + step) {
                    var x = if (row % 2 == 0) dp(18f) else dp(42f)
                    while (x < width + step) {
                        val s = dp(6f)
                        if (x + s >= clip.left && x - s <= clip.right &&
                            y + s >= clip.top && y - s <= clip.bottom
                        ) {
                            canvas.drawLine(x - s, y, x + s, y, paint)
                            canvas.drawLine(x, y - s, x, y + s, paint)
                            val d = s * 0.7f
                            canvas.drawLine(x - d, y - d, x + d, y + d, paint)
                            canvas.drawLine(x - d, y + d, x + d, y - d, paint)
                        }
                        x += step
                    }
                    y += step * 0.9f
                    row++
                }
                paint.style = Paint.Style.FILL
            }
            KeyboardBgMotif.SUNBURST -> {
                paint.style = Paint.Style.FILL
                paint.color = Color.argb(38, r, g, b)
                val cx = width / 2f
                val cy = 0f
                val rayLen = (width + height).toFloat()
                var angle = -1.0f
                while (angle <= 1.0f) {
                    val a1 = angle * 1.45f
                    val a2 = (angle + 0.14f) * 1.45f
                    path.reset()
                    path.moveTo(cx, cy)
                    path.lineTo(cx + kotlin.math.sin(a1) * rayLen, cy + kotlin.math.cos(a1) * rayLen)
                    path.lineTo(cx + kotlin.math.sin(a2) * rayLen, cy + kotlin.math.cos(a2) * rayLen)
                    path.close()
                    canvas.drawPath(path, paint)
                    angle += 0.28f
                }
            }
            KeyboardBgMotif.STRIPES -> {
                paint.style = Paint.Style.FILL
                paint.color = Color.argb(24, r, g, b)
                val band = dp(22f)
                var y = 0f
                while (y < height) {
                    if (y + band >= clip.top && y <= clip.bottom) {
                        canvas.drawRect(0f, y, width.toFloat(), y + band * 0.42f, paint)
                    }
                    y += band
                }
            }
            KeyboardBgMotif.NONE -> Unit
        }
    }
}
