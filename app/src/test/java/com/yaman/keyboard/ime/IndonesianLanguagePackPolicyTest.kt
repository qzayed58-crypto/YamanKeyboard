package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class IndonesianLanguagePackPolicyTest {
    @Test fun IndonesianIsNotAvailableBeforeDownloadAndFollowsTurkishWhenInstalled() {
        assertEquals(listOf("en", "ar"), IndonesianLanguagePackPolicy.availableLanguageIds(false, false))
        assertEquals(listOf("en", "ar", "tr"), IndonesianLanguagePackPolicy.availableLanguageIds(true, false))
        assertEquals(listOf("en", "ar", "id"), IndonesianLanguagePackPolicy.availableLanguageIds(false, true))
        assertEquals(listOf("en", "ar", "tr", "id"), IndonesianLanguagePackPolicy.availableLanguageIds(true, true))
    }

    @Test fun ChineseFollowsTurkishAndIndonesianInTheInstalledLanguageList() {
        assertEquals(
            listOf("en", "ar", "zh"),
            IndonesianLanguagePackPolicy.availableLanguageIds(
                turkishInstalled = false,
                indonesianInstalled = false,
                chineseInstalled = true,
            ),
        )
        assertEquals(
            listOf("en", "ar", "tr", "id", "zh"),
            IndonesianLanguagePackPolicy.availableLanguageIds(
                turkishInstalled = true,
                indonesianInstalled = true,
                chineseInstalled = true,
            ),
        )
    }

    @Test fun KoreanAppearsOnlyAfterItsPackIsInstalledAndRemainsAvailableWhenDeactivated() {
        val base = listOf(Lang.EN.id, Lang.AR.id)
        val unavailable = IndonesianLanguagePackPolicy.availableLanguageIds(
            turkishInstalled = false, indonesianInstalled = false, koreanInstalled = false,
        )
        assertEquals(base, KeyboardLanguagePolicy.toggleEnabled(base, Lang.KO.id, Lang.EN.id, unavailable))

        val installed = IndonesianLanguagePackPolicy.availableLanguageIds(
            turkishInstalled = false, indonesianInstalled = false, koreanInstalled = true,
        )
        val added = KeyboardLanguagePolicy.toggleEnabled(base, Lang.KO.id, Lang.EN.id, installed)
        assertEquals(listOf(Lang.EN.id, Lang.AR.id, Lang.KO.id), added)
        assertEquals(base, KeyboardLanguagePolicy.toggleEnabled(added, Lang.KO.id, Lang.EN.id, installed))
        assertTrue(Lang.KO.id in installed)
    }

    @Test fun JapaneseAppearsOnlyAfterItsPackIsInstalledAndRemainsAvailableWhenDeactivated() {
        val base = listOf(Lang.EN.id, Lang.AR.id)
        val unavailable = IndonesianLanguagePackPolicy.availableLanguageIds(
            turkishInstalled = false, indonesianInstalled = false, japaneseInstalled = false,
        )
        assertEquals(base, KeyboardLanguagePolicy.toggleEnabled(base, Lang.JA.id, Lang.EN.id, unavailable))

        val installed = IndonesianLanguagePackPolicy.availableLanguageIds(
            turkishInstalled = false, indonesianInstalled = false, japaneseInstalled = true,
        )
        val added = KeyboardLanguagePolicy.toggleEnabled(base, Lang.JA.id, Lang.EN.id, installed)
        assertEquals(listOf(Lang.EN.id, Lang.AR.id, Lang.JA.id), added)
        assertEquals(base, KeyboardLanguagePolicy.toggleEnabled(added, Lang.JA.id, Lang.EN.id, installed))
        assertTrue(Lang.JA.id in installed)
    }

    @Test fun verifiedWordListAcceptsIndonesianReduplicationAndChecksBytesCountAndUniqueness() {
        val bytes = "buku\nbuku-buku\nkeadaan\n".toByteArray(Charsets.UTF_8)
        val digest = IndonesianLanguagePackPolicy.sha256(bytes)
        assertEquals(listOf("buku", "buku-buku", "keadaan"), IndonesianLanguagePackPolicy.verifiedWords(bytes, 3, digest))
        assertTrue(isLearnableSuggestionWord("anak-anak", Lang.ID))
        assertTrue(isLearnableSuggestionWord("berjalan-jalan", Lang.ID))
        assertFalse(isLearnableSuggestionWord("anak--anak", Lang.ID))
        assertFalse(isLearnableSuggestionWord("anak-", Lang.ID))
        assertThrows(IllegalArgumentException::class.java) {
            IndonesianLanguagePackPolicy.verifiedWords(bytes, 4, digest)
        }
        val duplicates = "kata\nkata\n".toByteArray(Charsets.UTF_8)
        assertThrows(IllegalArgumentException::class.java) {
            IndonesianLanguagePackPolicy.verifiedWords(duplicates, 2, IndonesianLanguagePackPolicy.sha256(duplicates))
        }
        val invalidShape = "kata1\n".toByteArray(Charsets.UTF_8)
        assertThrows(IllegalArgumentException::class.java) {
            IndonesianLanguagePackPolicy.verifiedWords(invalidShape, 1, IndonesianLanguagePackPolicy.sha256(invalidShape))
        }
        assertThrows(IllegalArgumentException::class.java) {
            IndonesianLanguagePackPolicy.verifiedWords(bytes, 3, "0".repeat(64))
        }
    }

    @Test fun IndonesianCanBeActivatedOnlyAfterInstallAndDeactivationKeepsItsDownloadAvailable() {
        val enabled = listOf(Lang.EN.id, Lang.AR.id)
        val unavailable = IndonesianLanguagePackPolicy.availableLanguageIds(false, false)
        assertEquals(enabled, KeyboardLanguagePolicy.toggleEnabled(enabled, Lang.ID.id, Lang.EN.id, unavailable))
        assertEquals(enabled, KeyboardLanguagePolicy.normalizeEnabled(enabled + Lang.ID.id, Lang.EN.id, unavailable))

        val installed = IndonesianLanguagePackPolicy.availableLanguageIds(false, true)
        val added = KeyboardLanguagePolicy.toggleEnabled(enabled, Lang.ID.id, Lang.EN.id, installed)
        assertEquals(listOf(Lang.EN.id, Lang.AR.id, Lang.ID.id), added)
        val removed = KeyboardLanguagePolicy.toggleEnabled(added, Lang.ID.id, Lang.EN.id, installed)
        assertEquals(enabled, removed)
        assertTrue(Lang.ID.id in installed)
    }
}
