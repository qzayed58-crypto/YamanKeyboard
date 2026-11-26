package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.json.JSONObject

class LanguagePackManifestPolicyTest {
    @Test fun acceptsLegacyTurkishManifestAndVerifiesItsWordFile() {
        val words = "ankara\n".toByteArray()
        val checksum = LanguagePackManifestPolicy.sha256(words)
        val files = JSONObject()
            .put("turkish_lemmas_10000.txt", JSONObject().put("entries", 1).put("sha256", checksum))
            .put("turkish_suggestions_10000.txt", JSONObject().put("entries", 1).put("sha256", checksum))
        val manifestBytes = JSONObject()
            .put("language", "Turkish (standard Türkiye Turkish)")
            .put("files", files)
            .toString().toByteArray()

        val manifest = LanguagePackManifestPolicy.parse(
            manifestBytes,
            "Turkish (standard Türkiye Turkish)",
            listOf(
                setOf("turkish_lemmas_expanded.txt", "turkish_suggestions_expanded.txt"),
                setOf("turkish_lemmas_10000.txt", "turkish_suggestions_10000.txt"),
            ),
        )

        assertEquals(1, manifest.files.getValue("turkish_suggestions_10000.txt").entries)
        assertEquals(listOf("ankara"), LanguagePackManifestPolicy.verifyWordFile(
            words, manifest.files.getValue("turkish_suggestions_10000.txt"), Lang.TR,
        ))
    }

    @Test fun rejectsUnexpectedManifestLanguageAndTamperedWords() {
        val words = "rumah\n".toByteArray()
        val checksum = LanguagePackManifestPolicy.sha256(words)
        val fileName = "indonesian_suggestions_expanded.txt"
        val manifestBytes = JSONObject()
            .put("language", "Indonesian (Bahasa Indonesia)")
            .put("files", JSONObject().put(fileName, JSONObject().put("entries", 1).put("sha256", checksum).put("bytes", words.size)))
            .toString().toByteArray()
        val manifest = LanguagePackManifestPolicy.parse(
            manifestBytes,
            "Indonesian (Bahasa Indonesia)",
            listOf(setOf(fileName)),
        )

        assertThrows(IllegalArgumentException::class.java) {
            LanguagePackManifestPolicy.verifyWordFile(
                "rumahh\n".toByteArray(), manifest.files.getValue(fileName), Lang.ID,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            LanguagePackManifestPolicy.parse(manifestBytes, "Turkish (standard Türkiye Turkish)", listOf(setOf(fileName)))
        }
    }
}
