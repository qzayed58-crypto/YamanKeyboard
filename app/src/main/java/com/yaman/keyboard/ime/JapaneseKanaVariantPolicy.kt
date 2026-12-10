package com.yaman.keyboard.ime

/** Japanese-only mappings from a base hiragana to valid small or voiced hiragana forms. */
internal object JapaneseKanaVariantPolicy {
    const val LONG_PRESS_DELAY_MS = 330L
    const val DAKUTEN = "゛"
    const val HANDAKUTEN = "゜"
    val markKeys = setOf(DAKUTEN, HANDAKUTEN)

    private val smallKana = mapOf(
        "あ" to "ぁ", "い" to "ぃ", "う" to "ぅ", "え" to "ぇ", "お" to "ぉ",
        "や" to "ゃ", "ゆ" to "ゅ", "よ" to "ょ", "つ" to "っ", "わ" to "ゎ",
    )

    private val dakutenForms = mapOf(
        "う" to "ゔ",
        "か" to "が", "き" to "ぎ", "く" to "ぐ", "け" to "げ", "こ" to "ご",
        "さ" to "ざ", "し" to "じ", "す" to "ず", "せ" to "ぜ", "そ" to "ぞ",
        "た" to "だ", "ち" to "ぢ", "つ" to "づ", "て" to "で", "と" to "ど",
        "は" to "ば", "ひ" to "び", "ふ" to "ぶ", "へ" to "べ", "ほ" to "ぼ",
    )

    private val handakutenForms = mapOf(
        "は" to "ぱ", "ひ" to "ぴ", "ふ" to "ぷ", "へ" to "ぺ", "ほ" to "ぽ",
    )

    fun optionsFor(baseKana: String): List<String> = listOfNotNull(
        smallKana[baseKana],
        dakutenForms[baseKana],
        handakutenForms[baseKana],
    )

    fun hasVariants(baseKana: String): Boolean = optionsFor(baseKana).isNotEmpty()

    /** Returns the precomposed kana only when the requested mark is valid for the preceding kana. */
    fun applyMark(previousKana: String, mark: String): String? = when (mark) {
        DAKUTEN -> dakutenForms[previousKana]
        HANDAKUTEN -> handakutenForms[previousKana]
        else -> null
    }
}
