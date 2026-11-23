package com.yaman.keyboard.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Public metadata only. The API key itself is never returned to the UI. */
data class AiApiKeySummary(
    val id: String,
    val maskedKey: String,
    val selected: Boolean,
)

/** Stores provider-specific API keys encrypted at rest with Android Keystore AES-GCM. */
class AiApiKeyStore(context: Context, private val provider: AiAnswerProvider = AiAnswerProvider.GEMINI) {
    private val file = File(context.noBackupFilesDir, provider.keyFileName)
    private val lock = Any()

    fun summaries(): List<AiApiKeySummary> = synchronized(lock) {
        val state = readState()
        state.keys.map { entry ->
            AiApiKeySummary(entry.id, mask(entry.key), state.selectedId == entry.id)
        }
    }

    fun selectedKey(): String? = synchronized(lock) {
        val state = readState()
        state.keys.firstOrNull { it.id == state.selectedId }?.key
    }

    /** Adds a key only after the user explicitly saves it; saving never performs a network request. */
    fun addKey(rawKey: String): String = synchronized(lock) {
        val key = rawKey.trim()
        require(key.isNotEmpty())
        val state = readState()
        val existing = state.keys.firstOrNull { it.key == key }
        val id = existing?.id ?: UUID.randomUUID().toString().also {
            require(state.keys.size < MAX_KEYS) { "Too many API keys" }
            state.keys += Entry(it, key)
        }
        state.selectedId = id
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

    fun delete(id: String): Boolean = synchronized(lock) {
        val state = readState()
        val removed = state.keys.removeAll { it.id == id }
        if (!removed) return@synchronized false
        if (state.selectedId == id) state.selectedId = null
        writeState(state)
        true
    }

    /** Copies existing voice-provider keys into this provider's independent encrypted AI vault once. */
    internal fun importKeysIfEmpty(rawKeys: List<String>, preferredSelectedKey: String?): Boolean = synchronized(lock) {
        val state = readState()
        if (state.keys.isNotEmpty()) return@synchronized false
        rawKeys.asSequence().map(String::trim).filter(String::isNotEmpty).distinct().take(MAX_KEYS).forEach { key ->
            state.keys += Entry(UUID.randomUUID().toString(), key)
        }
        if (state.keys.isEmpty()) return@synchronized false
        state.selectedId = state.keys.firstOrNull { it.key == preferredSelectedKey?.trim() }?.id
        writeState(state)
        true
    }

    private data class Entry(val id: String, val key: String)
    private data class State(val keys: MutableList<Entry> = mutableListOf(), var selectedId: String? = null)

    private fun readState(): State {
        if (!file.exists()) return State()
        val bytes = file.readBytes()
        require(bytes.size > IV_LENGTH) { "Invalid encrypted AI key store" }
        val iv = bytes.copyOfRange(0, IV_LENGTH)
        val ciphertext = bytes.copyOfRange(IV_LENGTH, bytes.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(provider.keyAad.toByteArray(Charsets.UTF_8))
        val json = JSONObject(String(cipher.doFinal(ciphertext), Charsets.UTF_8))
        val keys = mutableListOf<Entry>()
        val stored = json.optJSONArray("keys") ?: JSONArray()
        for (index in 0 until stored.length()) {
            val item = stored.optJSONObject(index) ?: continue
            val id = item.optString("id").takeIf(String::isNotBlank) ?: continue
            val key = item.optString("key").takeIf(String::isNotBlank) ?: continue
            if (keys.none { it.id == id } && keys.size < MAX_KEYS) keys += Entry(id, key)
        }
        val selectedId = json.optString("selectedId").takeIf(String::isNotBlank)
            ?.takeIf { selected -> keys.any { it.id == selected } }
        return State(keys, selectedId)
    }

    private fun writeState(state: State) {
        val json = JSONObject().apply {
            put("keys", JSONArray().also { array ->
                state.keys.forEach { entry -> array.put(JSONObject().put("id", entry.id).put("key", entry.key)) }
            })
            put("selectedId", state.selectedId ?: JSONObject.NULL)
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        cipher.updateAAD(provider.keyAad.toByteArray(Charsets.UTF_8))
        val bytes = cipher.iv + cipher.doFinal(json.toString().toByteArray(Charsets.UTF_8))
        val temporary = File(file.parentFile, "${provider.keyFileName}.tmp")
        FileOutputStream(temporary).use { stream ->
            stream.write(bytes)
            stream.fd.sync()
        }
        if (file.exists() && !file.delete()) {
            temporary.delete()
            throw IllegalStateException("Could not replace encrypted AI key store")
        }
        if (!temporary.renameTo(file)) {
            temporary.delete()
            throw IllegalStateException("Could not save encrypted AI key store")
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

    companion object {
        private const val MAX_KEYS = 50
        private const val ANDROID_KEY_STORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_LENGTH = 12
        private const val TAG_BITS = 128
        private val KEY_LOCK = Any()
    }
}
