package com.yaman.keyboard.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class LanguagePackUpdateIndexTest {
    private val latest = LanguagePackRelease(
        archiveSha256 = "a".repeat(64),
        manifestSha256 = "b".repeat(64),
        archiveBytes = 1024L,
    )

    @Test fun matchingManifestDoesNotRedownloadThePack() {
        assertFalse(LanguagePackUpdateIndex.needsUpdate("b".repeat(64), latest))
    }

    @Test fun aNewManifestUpdatesAnAlreadyInstalledPack() {
        assertTrue(LanguagePackUpdateIndex.needsUpdate("c".repeat(64), latest))
        assertTrue(LanguagePackUpdateIndex.needsUpdate(null, latest))
    }

    @Test fun archiveIndexSizeIsAuthoritativeWhenContentLengthIsMissingOrPresent() {
        LanguagePackArchiveSizePolicy.validateDeclaration(1024L, -1L, 2048L, "test")
        LanguagePackArchiveSizePolicy.validateDeclaration(1024L, 1024L, 2048L, "test")

        assertIOException { LanguagePackArchiveSizePolicy.validateDeclaration(0L, -1L, 2048L, "test") }
        assertIOException { LanguagePackArchiveSizePolicy.validateDeclaration(2049L, 2049L, 2048L, "test") }
        assertIOException { LanguagePackArchiveSizePolicy.validateDeclaration(1024L, 1025L, 2048L, "test") }
        assertIOException { LanguagePackArchiveSizePolicy.validateDeclaration(1024L, 4096L, 2048L, "test") }
    }

    @Test fun streamedArchiveMustMatchTheIndexedSizeExactly() {
        LanguagePackArchiveSizePolicy.validateNotTooLong(1024L, 1024L, "test")
        LanguagePackArchiveSizePolicy.validateDownloaded(1024L, 1024L, "test")

        assertIOException { LanguagePackArchiveSizePolicy.validateNotTooLong(1025L, 1024L, "test") }
        assertIOException { LanguagePackArchiveSizePolicy.validateDownloaded(1023L, 1024L, "test") }
    }

    private fun assertIOException(block: () -> Unit) {
        val failure = runCatching(block).exceptionOrNull()
        assertTrue("Expected an archive-size IOException, got $failure", failure is IOException)
    }
}
