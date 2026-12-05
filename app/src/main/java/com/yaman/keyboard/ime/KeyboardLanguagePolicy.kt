package com.yaman.keyboard.ime

import kotlin.math.abs

/** Shared rules for the keyboard's enabled languages and both language-switch gestures. */
object KeyboardLanguagePolicy {
    const val MAX_ENABLED_LANGUAGES = 9
    private val upgradeDefaults = listOf(Lang.EN.id, Lang.AR.id)

    fun normalizeEnabled(
        requested: List<String>?,
        defaultLanguage: String,
        availableIds: List<String> = Lang.builtInLanguageIds,
    ): List<String> {
        val available = availableIds.distinct()
        if (available.isEmpty()) return emptyList()
        val safeDefault = defaultLanguage.takeIf { it in available } ?: available.first()
        val source = requested ?: (upgradeDefaults + safeDefault)
        val selected = source.filter { it in available }.distinct().take(MAX_ENABLED_LANGUAGES).toMutableList()
        if (selected.isEmpty()) selected += safeDefault
        return selected
    }

    fun normalizeDefault(
        requested: String,
        enabled: List<String>,
        availableIds: List<String> = Lang.builtInLanguageIds,
    ): String = requested.takeIf { it in enabled && it in availableIds }
        ?: enabled.firstOrNull { it in availableIds }
        ?: availableIds.firstOrNull()
        ?: Lang.EN.id

    fun isEnabled(languageId: String, enabledLanguageIds: Collection<String>): Boolean =
        languageId in enabledLanguageIds

    /** Keeps the user's enabled order at the top and the remaining bundled languages below it. */
    fun enabledFirst(enabled: List<String>, availableIds: List<String> = Lang.builtInLanguageIds): List<String> {
        val normalized = normalizeEnabled(enabled, enabled.firstOrNull() ?: Lang.EN.id, availableIds)
        return normalized + availableIds.distinct().filterNot { it in normalized }
    }

    /** Toggling never removes the last active language; instead it selects another bundled language. */
    fun toggleEnabled(
        enabled: List<String>,
        languageId: String,
        defaultLanguage: String,
        availableIds: List<String> = Lang.builtInLanguageIds,
    ): List<String> {
        val available = availableIds.distinct()
        val selected = normalizeEnabled(enabled, defaultLanguage, available).toMutableList()
        if (languageId !in available) return selected
        if (languageId in selected) {
            selected.remove(languageId)
            if (selected.isEmpty()) {
                selected += available.firstOrNull { it != languageId } ?: languageId
            }
        } else if (selected.size < MAX_ENABLED_LANGUAGES) {
            selected += languageId
        }
        return normalizeEnabled(selected, defaultLanguage, available)
    }

    /** Cycle in the user's enabled order; a single selected language remains unchanged. */
    fun nextLanguage(
        currentLanguage: String,
        enabled: List<String>,
        availableIds: List<String> = Lang.builtInLanguageIds,
    ): String {
        val fallback = currentLanguage.takeIf { it in availableIds } ?: availableIds.firstOrNull() ?: Lang.EN.id
        val selected = normalizeEnabled(enabled, fallback, availableIds)
        if (selected.size <= 1) return selected.firstOrNull() ?: fallback
        val currentIndex = selected.indexOf(currentLanguage)
        return selected[(if (currentIndex < 0) 0 else currentIndex + 1) % selected.size]
    }

    /** Cycle backward in the user's enabled order; the first language wraps to the last. */
    fun previousLanguage(
        currentLanguage: String,
        enabled: List<String>,
        availableIds: List<String> = Lang.builtInLanguageIds,
    ): String {
        val fallback = currentLanguage.takeIf { it in availableIds } ?: availableIds.firstOrNull() ?: Lang.EN.id
        val selected = normalizeEnabled(enabled, fallback, availableIds)
        if (selected.size <= 1) return selected.firstOrNull() ?: fallback
        val currentIndex = selected.indexOf(currentLanguage)
        return selected[if (currentIndex < 0) selected.lastIndex else (currentIndex - 1 + selected.size) % selected.size]
    }

    /** A rightward swipe advances; a leftward swipe goes back, wrapping at either end. */
    fun languageForSpaceSwipe(
        distancePx: Float,
        thresholdPx: Float,
        currentLanguage: String,
        enabled: List<String>,
        availableIds: List<String> = Lang.builtInLanguageIds,
    ): String? {
        if (!shouldSwitchOnSpaceSwipe(distancePx, thresholdPx, enabled.size > 1)) return null
        return if (distancePx > 0f) nextLanguage(currentLanguage, enabled, availableIds)
        else previousLanguage(currentLanguage, enabled, availableIds)
    }

    fun shouldSwitchOnSpaceSwipe(distancePx: Float, thresholdPx: Float, enabled: Boolean): Boolean =
        enabled && abs(distancePx) >= thresholdPx.coerceAtLeast(0f)
}
