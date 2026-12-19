package com.yaman.keyboard.ime

/**
 * Alif-maqsura function: the prepositions على، إلى، لدى turn their final ى into ي
 * before an attached pronoun (على -> عليه/عليها/عليهم/عليك/علينا ...). For the
 * first-person pronoun ي the ى is simply replaced (على -> علي), nothing is appended.
 * Nouns and verbs such as مستشفى/قضى/فتى keep an alif (مستشفاه) and are excluded.
 */
internal object ArabicAlifMaqsuraPronounPolicy {
    val bases: List<String> = listOf("على", "إلى", "لدى")
    private val pronounSuffixes = listOf("ه", "ها", "هم", "هما", "هن", "ك", "كم", "كما", "كن", "نا")

    fun forms(base: String): List<String> {
        if (!base.endsWith('ى')) return emptyList()
        val stem = base.dropLast(1) + "ي"
        return listOf(stem) + pronounSuffixes.map { stem + it }
    }

    fun allForms(): List<String> = bases.flatMap { forms(it) }
}
