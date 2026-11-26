package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class IndonesianLanguagePackPolicyTest {
    @Test fun IndonesianIsAvailableOnlyWhenItsPackIsInstalled() {
        assertEquals(emptyList<String>(), IndonesianLanguagePackPolicy.availableLanguageIds(indonesianInstalled = false))
        assertEquals(listOf(Lang.ID.id), IndonesianLanguagePackPolicy.availableLanguageIds(indonesianInstalled = true))
    }

    @Test fun verifiedVocabularyPreservesOrderAndAcceptsHyphenatedIndonesianForms() {
        val expected = listOf("makan", "anak-beranak", "bermain")
        val bytes = (expected.joinToString("\n") + "\n").toByteArray(Charsets.UTF_8)
        assertEquals(
            expected,
            IndonesianLanguagePackPolicy.verifiedWords(
                bytes,
                expectedCount = expected.size,
                expectedSha256 = IndonesianLanguagePackPolicy.sha256(bytes),
                expectedBytes = bytes.size.toLong(),
            ),
        )
        assertTrue(isLearnableSuggestionWord("anak-beranak", Lang.ID))
        assertFalse(isLearnableSuggestionWord("anak-beranak", Lang.EN))
    }

    @Test fun verifiedVocabularyRejectsDuplicatesMalformedEntriesAndIncorrectMetadata() {
        fun verify(text: String, count: Int = text.trimEnd('\n').split('\n').size) {
            val bytes = text.toByteArray(Charsets.UTF_8)
            IndonesianLanguagePackPolicy.verifiedWords(
                bytes,
                expectedCount = count,
                expectedSha256 = IndonesianLanguagePackPolicy.sha256(bytes),
                expectedBytes = bytes.size.toLong(),
            )
        }

        assertThrows(IllegalArgumentException::class.java) { verify("makan\nmakan\n") }
        assertThrows(IllegalArgumentException::class.java) { verify("anak--beranak\n") }
        assertThrows(IllegalArgumentException::class.java) { verify("dua kata\n") }
        assertThrows(IllegalArgumentException::class.java) { verify("makan", count = 1) }
        val valid = "makan\n".toByteArray(Charsets.UTF_8)
        assertThrows(IllegalArgumentException::class.java) {
            IndonesianLanguagePackPolicy.verifiedWords(
                valid,
                expectedCount = 1,
                expectedSha256 = "0".repeat(64),
                expectedBytes = valid.size.toLong(),
            )
        }
    }
}
