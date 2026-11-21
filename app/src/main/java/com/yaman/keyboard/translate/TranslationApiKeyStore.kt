package com.yaman.keyboard.translate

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

/** Public metadata only; the API key itself is never returned to the UI. */
data class TranslationApiKeySummary(
    val id: String,
    val maskedKey: String,
    val selected: Boolean,
)

/**
 * Stores user-provided keys encrypted at rest with an Android Keystore AES-GCM key.
 * The ciphertext lives under noBackupFilesDir and is never written to preferences or logs.
 */
class TranslationApiKeyStore(context: Context) {
    private val file = File(context.noBackupFilesDir, FILE_NAME)
    private val lock = Any()

    fun summaries(): List<TranslationApiKeySummary> = synchronized(lock) {
        val state = readState()
        state.keys.map { entry ->
            TranslationApiKeySummary(
                id = entry.id,
                maskedKey = mask(entry.key),
                selected = state.selectedId == entry.id,
            )
        }
    }

    fun selectedKey(): String? = synchronized(lock) {
        val state = readState()
        state.keys.firstOrNull { it.id == state.selectedId }?.key
    }

    /** Adds a key only after the caller has validated it, and selects it for use. */
    fun addVerifiedKey(rawKey: String): String = synchronized(lock) {
        val key = rawKey.trim()
        require(key.isNotEmpty())
        val state = readState()
        val existing = state.keys.firstOrNull { it.key == key }
        val id = existing?.id ?: UUID.randomUUID().toString().also { state.keys += Entry(it, key) }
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

    private data class Entry(val id: String, val key: String)
    private data class State(val keys: MutableList<Entry> = mutableListOf(), var selectedId: String? = null)

    private fun readState(): State {
        if (!file.exists()) return State()
        val bytes = file.readBytes()
        require(bytes.size > IV_LENGTH) { "Invalid encrypted key store" }
        val iv = bytes.copyOfRange(0, IV_LENGTH)
        val ciphertext = bytes.copyOfRange(IV_LENGTH, bytes.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(AAD.toByteArray(Charsets.UTF_8))
        val json = JSONObject(String(cipher.doFinal(ciphertext), Charsets.UTF_8))
        val keys = mutableListOf<Entry>()
        val stored = json.optJSONArray("keys") ?: JSONArray()
        for (index in 0 until stored.length()) {
            val item = stored.optJSONObject(index) ?: continue
            val id = item.optString("id").takeIf(String::isNotBlank) ?: continue
            val key = item.optString("key").takeIf(String::isNotBlank) ?: continue
            if (keys.none { it.id == id }) keys += Entry(id, key)
        }
        val selectedId = json.optString("selectedId").takeIf(String::isNotBlank)
            ?.takeIf { selected -> keys.any { it.id == selected } }
        return State(keys, selectedId)
    }

    private fun writeState(state: State) {
        val json = JSONObject().apply {
            put("keys", JSONArray().also { array ->
                state.keys.forEach { entry ->
                    array.put(JSONObject().put("id", entry.id).put("key", entry.key))
                }
            })
            put("selectedId", state.selectedId ?: JSONObject.NULL)
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        cipher.updateAAD(AAD.toByteArray(Charsets.UTF_8))
        val encrypted = cipher.doFinal(json.toString().toByteArray(Charsets.UTF_8))
        val bytes = cipher.iv + encrypted
        val temporary = File(file.parentFile, "$FILE_NAME.tmp")
        FileOutputStream(temporary).use { stream ->
            stream.write(bytes)
            stream.fd.sync()
        }
        if (file.exists() && !file.delete()) {
            temporary.delete()
            throw IllegalStateException("Could not replace encrypted key store")
        }
        if (!temporary.renameTo(file)) {
            temporary.delete()
            throw IllegalStateException("Could not save encrypted key store")
        }
    }

    private fun getOrCreateKey(): SecretKey = synchronized(KEY_LOCK) {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return@synchronized it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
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
        private const val FILE_NAME = "translation_api_keys.enc"
        private const val ANDROID_KEY_STORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "yaman_translation_api_keys_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_LENGTH = 12
        private const val TAG_BITS = 128
        private const val AAD = "com.yaman.keyboard.translation-keys.v1"
        private val KEY_LOCK = Any()
    }
}
