package com.yaman.keyboard.ime

/** Keeps bundled optional languages out of the active list until the user explicitly adds them. */
internal object LanguagePackActivationPolicy {
    val optionalLanguageIds = listOf(
        Lang.TR.id, Lang.ID.id, Lang.ZH.id, Lang.KO.id, Lang.JA.id, Lang.FR.id, Lang.ES.id,
    )

    fun isOptionalLanguage(language: Lang): Boolean = language.id in optionalLanguageIds

    fun addControlEnabled(
        selected: Boolean,
        enabledLanguageCount: Int,
        maximumEnabledLanguages: Int,
    ): Boolean = selected || enabledLanguageCount < maximumEnabledLanguages

    fun activeOptionalIds(enabledIds: List<String>): List<String> =
        optionalLanguageIds.filter { it in enabledIds }

    fun otherLanguageIds(enabledIds: List<String>): List<String> =
        optionalLanguageIds.filterNot { it in enabledIds }
}
