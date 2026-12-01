package com.yaman.keyboard.ime

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BundledTurkishIndonesianSuggestionTest {
    @Test
    fun bundledTurkishAndIndonesianAssetsSuggestImmediatelyWithoutPackInstallation() {
        val root = listOf(File("."), File(".."), File("../.."))
            .map { it.canonicalFile }
            .firstOrNull { File(it, "app/src/main/assets/suggestion_words_tr.txt").isFile }
            ?: error("Could not locate repository root from ${File(".").canonicalPath}")
        val turkishWords = File(root, "app/src/main/assets/suggestion_words_tr.txt").readLines(Charsets.UTF_8)
        val indonesianWords = File(root, "app/src/main/assets/suggestion_words_id.txt").readLines(Charsets.UTF_8)
        val available = KeyboardLanguageAvailability.availableLanguageIds()
        val initialEnabled = listOf(Lang.EN.id, Lang.AR.id)
        val withTurkish = KeyboardLanguagePolicy.toggleEnabled(initialEnabled, Lang.TR.id, Lang.EN.id, available)
        val withBoth = KeyboardLanguagePolicy.toggleEnabled(withTurkish, Lang.ID.id, Lang.EN.id, available)
        val engine = SuggestionEngine.defaultForTests(
            turkishWords = turkishWords,
            indonesianWords = indonesianWords,
        )

        assertTrue(Lang.TR.id in available)
        assertTrue(Lang.ID.id in available)
        assertEquals(listOf(Lang.EN.id, Lang.AR.id, Lang.TR.id, Lang.ID.id), withBoth)
        assertTrue(engine.hasOptionalLanguageSuggestions(Lang.TR))
        assertTrue(engine.hasOptionalLanguageSuggestions(Lang.ID))
        assertEquals(7, engine.suggest("m", "", enabled = false, language = Lang.TR, maxSuggestions = 7).size)
        assertEquals(7, engine.suggest("m", "", enabled = false, language = Lang.ID, maxSuggestions = 7).size)

        val withIndonesianOnly = KeyboardLanguagePolicy.toggleEnabled(withBoth, Lang.TR.id, Lang.EN.id, available)
        assertEquals(listOf(Lang.EN.id, Lang.AR.id, Lang.ID.id), withIndonesianOnly)
        assertTrue(Lang.TR.id in KeyboardLanguageAvailability.availableLanguageIds())
    }
}
