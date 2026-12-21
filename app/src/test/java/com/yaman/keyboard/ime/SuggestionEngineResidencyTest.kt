package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Load-once residency: once suggestions have loaded, nothing in the same
 * process may unload, replace, or reload them.
 */
class SuggestionEngineResidencyTest {
    private fun englishEngine(vararg extra: String) = SuggestionEngine.defaultForTests(
        englishWords = listOf(
            "the", "to", "there", "their", "then", "this", "thanks", "think",
            "hello", "help", "world", "work", "welcome",
        ) + extra,
    )

    @Test
    fun residentEngineIsNeverReplacedByLaterCandidates() {
        val residency = SuggestionEngineResidency()
        val first = residency.install(englishEngine(), completeLanguageIds = setOf("en"))
        // Repeated show/session/service-recreation installs of another
        // candidate must not replace or reload the resident language.
        val second = residency.install(
            englishEngine("qwixotic"),
            completeLanguageIds = setOf("en"),
        )
        assertSame(first, second)
        assertSame(first, residency.engine)
        assertTrue(residency.isComplete("en"))
        assertTrue(
            residency.engine!!.suggest("wel", "", language = Lang.EN).contains("welcome"),
        )
        assertFalse(
            residency.engine!!.suggest("qwi", "", language = Lang.EN).contains("qwixotic"),
        )
    }

    @Test
    fun additiveLanguageLoadKeepsExistingLanguagesResident() {
        val residency = SuggestionEngineResidency()
        val resident = residency.install(englishEngine(), completeLanguageIds = setOf("en"))
        val french = SuggestionEngine.defaultForTests(
            frenchWords = listOf("bonjour", "bonsoir", "bonne", "bonheur"),
        )
        val merged = residency.install(french, completeLanguageIds = setOf("fr"))
        assertSame(resident, merged)
        assertTrue(merged.hasLanguageSuggestions(Lang.EN))
        assertTrue(merged.hasLanguageSuggestions(Lang.FR))
        assertTrue(residency.isFullyResident(setOf("en", "fr")))
        assertEquals(emptyList<String>(), residency.incompleteLanguageIds(setOf("en", "fr")))
    }

    @Test
    fun failedOrFallbackCandidateNeverOverwritesResident() {
        val residency = SuggestionEngineResidency()
        val resident = residency.install(englishEngine(), completeLanguageIds = setOf("en"))
        // Fallback-sized candidate (12 English words = not real suggestions),
        // as produced when an asset read fails during a reload attempt.
        val fallback = SuggestionEngine.defaultForTests(
            englishWords = listOf(
                "the", "to", "and", "of", "a", "in", "i", "is", "for", "that", "you", "it",
            ),
        )
        val merged = residency.install(fallback, completeLanguageIds = setOf("en"))
        assertSame(resident, merged)
        assertTrue(
            merged.suggest("wel", "", language = Lang.EN).contains("welcome"),
        )
    }

    @Test
    fun warmupUpgradesToCompleteOnceThenSticks() {
        val residency = SuggestionEngineResidency()
        val warmup = SuggestionEngine.defaultForTests(
            arabicWords = listOf(
                "أنا", "أريد", "أحتاج", "أحب", "أذهب", "أدرس", "أعمل", "بخير",
                "اليوم", "هذا", "هذه", "كيف", "ماذا", "هل", "نعم", "لا",
            ),
        )
        val resident = residency.install(warmup)
        assertFalse(residency.isComplete("ar"))
        assertEquals(listOf("ar"), residency.incompleteLanguageIds(setOf("ar")))

        val full = SuggestionEngine.defaultForTests(
            arabicWords = listOf(
                "أنا", "أريد", "أحتاج", "أحب", "أذهب", "أدرس", "أعمل", "بخير",
                "اليوم", "هذا", "هذه", "كيف", "ماذا", "هل", "نعم", "لا", "مرحبا",
            ),
        )
        val merged = residency.install(full, completeLanguageIds = setOf("ar"))
        assertSame(resident, merged)
        assertTrue(residency.isComplete("ar"))
        assertEquals(emptyList<String>(), residency.incompleteLanguageIds(setOf("ar")))
        assertTrue(merged.suggest("مرح", "", language = Lang.AR).contains("مرحبا"))
    }

    @Test
    fun disabledThenReenabledLanguageNeedsNoReload() {
        val residency = SuggestionEngineResidency()
        residency.install(englishEngine(), completeLanguageIds = setOf("en"))
        // Disabling is a serving decision only; residency is untouched, so
        // the enabled set shrinking and growing again is fully resident.
        assertTrue(residency.incompleteLanguageIds(emptySet()).isEmpty())
        assertTrue(residency.incompleteLanguageIds(setOf("en")).isEmpty())
    }
}
