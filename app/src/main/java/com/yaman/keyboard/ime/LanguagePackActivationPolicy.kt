package com.yaman.keyboard.ime

/** Keeps bundled optional languages out of the active list until the user explicitly adds them. */
internal object LanguagePackActivationPolicy {
    data class LanguageGroups(val activeIds: List<String>, val availableIds: List<String>)

    val optionalLanguageIds = listOf(
        Lang.TR.id, Lang.ID.id, Lang.ZH.id, Lang.KO.id, Lang.JA.id, Lang.FR.id, Lang.ES.id,
    )

    fun isOptionalLanguage(language: Lang): Boolean = language.id in optionalLanguageIds

    fun groups(enabledIds: List<String>, availableIds: List<String>): LanguageGroups {
        val available = availableIds.distinct()
        val enabled = enabledIds.toSet()
        return LanguageGroups(
            activeIds = enabledIds.distinct().filter { it in available },
            availableIds = available.filterNot { it in enabled },
        )
    }

    fun activeOptionalIds(enabledIds: List<String>): List<String> =
        optionalLanguageIds.filter { it in enabledIds }

    fun otherLanguageIds(enabledIds: List<String>): List<String> =
        optionalLanguageIds.filterNot { it in enabledIds }
}
