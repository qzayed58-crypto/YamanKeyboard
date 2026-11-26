package com.yaman.keyboard.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguagePackUpdateIndexTest {
    private val latest = LanguagePackRelease(
        archiveSha256 = "a".repeat(64),
        manifestSha256 = "b".repeat(64),
    )

    @Test fun matchingManifestDoesNotRedownloadThePack() {
        assertFalse(LanguagePackUpdateIndex.needsUpdate("b".repeat(64), latest))
    }

    @Test fun aNewManifestUpdatesAnAlreadyInstalledPack() {
        assertTrue(LanguagePackUpdateIndex.needsUpdate("c".repeat(64), latest))
        assertTrue(LanguagePackUpdateIndex.needsUpdate(null, latest))
    }
}
