package com.yaman.keyboard.ime

/** Four local visual treatments for Quran results; the source Tanzil asset remains untouched. */
internal data class QuranDisplayStyle(
    val id: String,
    val nameAr: String,
    val nameEn: String,
    val bannerStart: String,
    val bannerEnd: String,
    val ornament: String,
    val paperStart: String,
    val paperEnd: String,
    val verseStart: String,
    val verseEnd: String,
    val verseStroke: String,
    val ink: String,
    val badgeStart: String,
    val badgeEnd: String,
)

internal object QuranDisplayStyles {
    const val PREFERENCE_KEY = "quran_display_style"
    const val BLUE = "blue"
    const val GREEN = "green"
    const val PURPLE = "purple"
    const val CREAM = "cream"
    const val DEFAULT_STYLE = CREAM

    val all = listOf(
        QuranDisplayStyle(
            id = BLUE,
            nameAr = "أزرق مزخرف",
            nameEn = "Blue & gold",
            bannerStart = "#123F79",
            bannerEnd = "#081D43",
            ornament = "#F4C64E",
            paperStart = "#FFF5DF",
            paperEnd = "#FFF9EE",
            verseStart = "#FFF9EA",
            verseEnd = "#F4E5C2",
            verseStroke = "#D9A632",
            ink = "#171412",
            badgeStart = "#FFD85E",
            badgeEnd = "#D9911F",
        ),
        QuranDisplayStyle(
            id = GREEN,
            nameAr = "أخضر زمردي",
            nameEn = "Emerald green",
            bannerStart = "#087244",
            bannerEnd = "#03351F",
            ornament = "#E9C44D",
            paperStart = "#FFF5DE",
            paperEnd = "#FFF9EB",
            verseStart = "#FFF9E8",
            verseEnd = "#F0E3BE",
            verseStroke = "#A98028",
            ink = "#171412",
            badgeStart = "#238341",
            badgeEnd = "#07512D",
        ),
        QuranDisplayStyle(
            id = PURPLE,
            nameAr = "بنفسجي ملكي",
            nameEn = "Royal purple",
            bannerStart = "#4E1B75",
            bannerEnd = "#260B4C",
            ornament = "#EBC75B",
            paperStart = "#F8EBFA",
            paperEnd = "#FFFAFF",
            verseStart = "#FFF9FF",
            verseEnd = "#EAD7F3",
            verseStroke = "#A84EC2",
            ink = "#17121B",
            badgeStart = "#8F43A5",
            badgeEnd = "#4B1D69",
        ),
        QuranDisplayStyle(
            id = CREAM,
            nameAr = "كريمي ذهبي",
            nameEn = "Warm cream & gold",
            bannerStart = "#F6E9CC",
            bannerEnd = "#E4C88E",
            ornament = "#8D5B20",
            paperStart = "#FFF3D8",
            paperEnd = "#FFFAEF",
            verseStart = "#FFF9E9",
            verseEnd = "#F2E2C3",
            verseStroke = "#AD7A35",
            ink = "#1D1711",
            badgeStart = "#D99830",
            badgeEnd = "#744212",
        ),
    )

    fun normalize(value: String?): String = value?.takeIf { id -> all.any { it.id == id } } ?: DEFAULT_STYLE

    fun get(value: String?): QuranDisplayStyle = all.first { it.id == normalize(value) }
}
