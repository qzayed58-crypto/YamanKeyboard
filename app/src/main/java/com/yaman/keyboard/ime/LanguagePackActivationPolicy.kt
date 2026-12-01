package com.yaman.keyboard.ime

/** Keeps optional language packs out of the active list until the user explicitly adds them. */
internal object LanguagePackActivationPolicy {
    private val optionalLanguageIds = listOf(
        Lang.TR.id, Lang.ID.id, Lang.ZH.id, Lang.KO.id, Lang.JA.id, Lang.FR.id, Lang.ES.id,
    )

    fun isOptionalLanguage(language: Lang): Boolean = language.id in optionalLanguageIds

    fun activeOptionalIds(enabledIds: List<String>): List<String> =
        optionalLanguageIds.filter { it in enabledIds }

    fun requiresSuggestionEngineReload(previousEnabledIds: List<String>, nextEnabledIds: List<String>): Boolean =
        activeOptionalIds(previousEnabledIds) != activeOptionalIds(nextEnabledIds)

    fun otherLanguageIds(enabledIds: List<String>): List<String> =
        optionalLanguageIds.filterNot { it in enabledIds }
}
