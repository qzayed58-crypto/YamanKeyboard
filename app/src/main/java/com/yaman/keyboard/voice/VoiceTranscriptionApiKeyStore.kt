package com.yaman.keyboard.voice

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Providers whose user-managed transcription API keys may be stored by this class. */
enum class VoiceTranscriptionApiKeyProvider {
    GROQ,
    GEMINI,
    CLOUDFLARE,
    DEEPGRAM,
}

/** Safe display metadata; the plaintext API key is available only through [VoiceTranscriptionApiKeyStore.selectedKey]. */
data class VoiceTranscriptionApiKeySummary(
    val id: String,
    val maskedKey: String,
    val selected: Boolean,
)

/**
 * Stores multiple provider-specific transcription keys encrypted at rest with Android Keystore AES-GCM.
 * Ciphertext is written only to [Context.noBackupFilesDir]; provider files, key aliases, and AAD are distinct.
 */
class VoiceTranscriptionApiKeyStore(context: Context, private val provider: VoiceTranscriptionApiKeyProvider) {
    private val atomicFile = AtomicFile(File(context.applicationContext.noBackupFilesDir, provider.fileName))
    private val lock = Any()

    fun summaries(): List<VoiceTranscriptionApiKeySummary> = synchronized(lock) {
        val state = readState()
        state.keys.map { VoiceTranscriptionApiKeySummary(it.id, mask(it.key), state.selectedId == it.id) }
    }

    fun selectedKey(): String? = synchronized(lock) {
        val state = readState()
        state.keys.firstOrNull { it.id == state.selectedId }?.key
    }

    /** Internal migration bridge; callers must re-encrypt keys before retaining them. */
    internal fun allKeysForMigration(): List<String> = synchronized(lock) {
        readState().keys.map { it.key }
    }

    /** Adds the key securely; selection changes only through the explicit [select] call. */
    fun addKey(rawKey: String): String = synchronized(lock) {
        val key = rawKey.trim()
        require(key.isNotEmpty()) { "API key must not be empty" }
        val state = readState()
        val existing = state.keys.firstOrNull { it.key == key }
        val id = existing?.id ?: UUID.randomUUID().toString().also {
            require(state.keys.size < MAX_KEYS) { "Too many API keys for $provider" }
            state.keys += Entry(it, key)
        }
        writeState(state)
        id
    }

    fun select(id: String): Boolean = synchronized(lock) {
        val state = readState()
        if (state.keys.none { it.id == id }) return@synchronized false
        state.selectedId = id
        writeState(state)
        true
    }

    /** Deleting the selected entry leaves the provider with no selected key. */
    fun delete(id: String): Boolean = synchronized(lock) {
        val state = readState()
        val removed = state.keys.removeAll { it.id == id }
        if (!removed) return@synchronized false
        if (state.selectedId == id) state.selectedId = null
        writeState(state)
        true
    }

    private data class Entry(val id: String, val key: String)
    private data class State(val keys: MutableList<Entry> = mutableListOf(), var selectedId: String? = null)

    private fun readState(): State {
        try {
            val bytes = try {
                atomicFile.openRead().use { it.readBytes() }
            } catch (_: FileNotFoundException) {
                return State()
            }
            if (bytes.size <= IV_LENGTH + TAG_LENGTH_BYTES) throw IllegalStateException("Encrypted $provider key store is truncated")
            val iv = bytes.copyOfRange(0, IV_LENGTH)
            val ciphertext = bytes.copyOfRange(IV_LENGTH, bytes.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(provider.aad.toByteArray(Charsets.UTF_8))
            val json = JSONObject(String(cipher.doFinal(ciphertext), Charsets.UTF_8))
            val stored = json.optJSONArray("keys")
                ?: throw IllegalStateException("Encrypted $provider key store has no keys array")
            val keys = mutableListOf<Entry>()
            if (stored.length() > MAX_KEYS) throw IllegalStateException("Encrypted $provider key store exceeds the key limit")
            for (index in 0 until stored.length()) {
                val item = stored.optJSONObject(index)
                    ?: throw IllegalStateException("Encrypted $provider key store contains an invalid entry")
                val id = item.optString("id").takeIf(String::isNotBlank)
                    ?: throw IllegalStateException("Encrypted $provider key store contains an invalid ID")
                val key = item.optString("key").takeIf(String::isNotBlank)
                    ?: throw IllegalStateException("Encrypted $provider key store contains an invalid key")
                if (keys.any { it.id == id }) throw IllegalStateException("Encrypted $provider key store contains duplicate IDs")
                keys += Entry(id, key)
            }
            val selected = if (json.isNull("selectedId")) null else json.optString("selectedId").takeIf(String::isNotBlank)
            if (selected != null && keys.none { it.id == selected }) {
                throw IllegalStateException("Encrypted $provider key store has an invalid selected ID")
            }
            return State(keys, selected)
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException("Could not read encrypted $provider transcription key store", e)
        }
    }

    private fun writeState(state: State) {
        val json = JSONObject().apply {
            put("keys", JSONArray().also { array ->
                state.keys.forEach { array.put(JSONObject().put("id", it.id).put("key", it.key)) }
            })
            put("selectedId", state.selectedId ?: JSONObject.NULL)
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        cipher.updateAAD(provider.aad.toByteArray(Charsets.UTF_8))
        val bytes = cipher.iv + cipher.doFinal(json.toString().toByteArray(Charsets.UTF_8))
        var stream: FileOutputStream? = null
        try {
            stream = atomicFile.startWrite()
            stream.write(bytes)
            atomicFile.finishWrite(stream)
            stream = null
        } catch (e: Exception) {
            stream?.let { atomicFile.failWrite(it) }
            throw e
        }
    }

    private fun getOrCreateKey(): SecretKey = synchronized(KEY_LOCK) {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(provider.keyAlias, null) as? SecretKey)?.let { return@synchronized it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(provider.keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        generator.generateKey()
    }

    private fun mask(key: String): String = "••••" + key.takeLast(4)

    private val VoiceTranscriptionApiKeyProvider.fileName: String
        get() = when (this) {
            VoiceTranscriptionApiKeyProvider.GROQ -> "groq_transcription_api_keys_v1.enc"
            VoiceTranscriptionApiKeyProvider.GEMINI -> "gemini_transcription_api_keys_v1.enc"
            VoiceTranscriptionApiKeyProvider.CLOUDFLARE -> "cloudflare_transcription_api_keys_v1.enc"
            VoiceTranscriptionApiKeyProvider.DEEPGRAM -> "deepgram_transcription_api_keys_v1.enc"
        }

    private val VoiceTranscriptionApiKeyProvider.keyAlias: String
        get() = when (this) {
            VoiceTranscriptionApiKeyProvider.GROQ -> "yaman_groq_transcription_api_keys_v1"
            VoiceTranscriptionApiKeyProvider.GEMINI -> "yaman_gemini_transcription_api_keys_v1"
            VoiceTranscriptionApiKeyProvider.CLOUDFLARE -> "yaman_cloudflare_transcription_api_keys_v1"
            VoiceTranscriptionApiKeyProvider.DEEPGRAM -> "yaman_deepgram_transcription_api_keys_v1"
        }

    private val VoiceTranscriptionApiKeyProvider.aad: String
        get() = when (this) {
            VoiceTranscriptionApiKeyProvider.GROQ -> "com.yaman.keyboard.groq-transcription-api-keys.v1"
            VoiceTranscriptionApiKeyProvider.GEMINI -> "com.yaman.keyboard.gemini-transcription-api-keys.v1"
            VoiceTranscriptionApiKeyProvider.CLOUDFLARE -> "com.yaman.keyboard.cloudflare-transcription-api-keys.v1"
            VoiceTranscriptionApiKeyProvider.DEEPGRAM -> "com.yaman.keyboard.deepgram-transcription-api-keys.v1"
        }

    private companion object {
        const val MAX_KEYS = 50
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
        const val TAG_BITS = 128
        const val TAG_LENGTH_BYTES = TAG_BITS / 8
        val KEY_LOCK = Any()
    }
}
