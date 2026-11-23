package com.yaman.keyboard.voice

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class VoiceTranscriptionApiKeyStoreInstrumentedTest {
    @Test
    fun groqAndGeminiKeysRoundTripOnlyAsCiphertext() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val groqStore = VoiceTranscriptionApiKeyStore(context, VoiceTranscriptionApiKeyProvider.GROQ)
        val geminiStore = VoiceTranscriptionApiKeyStore(context, VoiceTranscriptionApiKeyProvider.GEMINI)
        val groqKey = "gsk-test-${UUID.randomUUID()}"
        val geminiKey = "AIza-test-${UUID.randomUUID()}"
        var groqId: String? = null
        var geminiId: String? = null

        try {
            groqId = groqStore.addKey(groqKey)
            geminiId = geminiStore.addKey(geminiKey)
            assertNull("Adding a key must not implicitly select it", groqStore.selectedKey())
            assertNull("Adding a key must not implicitly select it", geminiStore.selectedKey())
            assertTrue(groqStore.select(checkNotNull(groqId)))
            assertTrue(geminiStore.select(checkNotNull(geminiId)))

            assertEquals(groqKey, VoiceTranscriptionApiKeyStore(context, VoiceTranscriptionApiKeyProvider.GROQ).selectedKey())
            assertEquals(geminiKey, VoiceTranscriptionApiKeyStore(context, VoiceTranscriptionApiKeyProvider.GEMINI).selectedKey())

            val groqFile = File(context.noBackupFilesDir, "groq_transcription_api_keys_v1.enc")
            val geminiFile = File(context.noBackupFilesDir, "gemini_transcription_api_keys_v1.enc")
            assertTrue(groqFile.isFile)
            assertTrue(geminiFile.isFile)
            assertFalse(String(groqFile.readBytes(), StandardCharsets.ISO_8859_1).contains(groqKey))
            assertFalse(String(geminiFile.readBytes(), StandardCharsets.ISO_8859_1).contains(geminiKey))
        } finally {
            groqId?.let { groqStore.delete(it) }
            geminiId?.let { geminiStore.delete(it) }
        }
    }
}
