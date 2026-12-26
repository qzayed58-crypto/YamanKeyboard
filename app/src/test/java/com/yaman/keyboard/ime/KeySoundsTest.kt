package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class KeySoundsTest {
    private fun exists(asset: String) = File("src/main/assets/sounds/$asset.ogg").isFile

    @Test
    fun everySoundHasItsAssets() {
        assertEquals(42, KeySounds.options.size)
        assertEquals(KeySounds.options.size, KeySounds.options.map { it.first }.distinct().size)
        val effects = KeySounds.options.map { it.first }.filterNot {
            it.isEmpty() || it == "speak" || it == "cry" || it == "laugh" || (it.length == 2 && it[0] == 'v')
        }
        val voiced = (KeySounds.phrases + KeySounds.cries + KeySounds.laughs).map { it.asset }
        (effects + voiced + KeySounds.letterNames.keys.map(KeySounds::letterAsset)).forEach {
            assertTrue(it, exists(it))
        }
    }

    @Test
    fun soundIsOffUnlessChosen() {
        assertEquals("", KeyboardPreferences().keySound)
        assertEquals("", KeySounds.normalize(null))
        assertEquals("", KeySounds.normalize("unknown"))
        assertEquals("cry", KeySounds.normalize("cry"))
    }
}
