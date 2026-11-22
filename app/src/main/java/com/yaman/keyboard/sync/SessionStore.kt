package com.yaman.keyboard.sync

import android.content.Context
import android.util.AtomicFile
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class YamanSession(val userId: String, val accessToken: String, val refreshToken: String, val email: String)

/** AES-GCM encrypted session at rest; plaintext tokens are never placed in preferences or logs. */
class SessionStore(context: Context) {
    private val atomicFile = AtomicFile(File(context.noBackupFilesDir, FILE_NAME))

    fun read(): YamanSession? = synchronized(KEY_LOCK) {
        if (!atomicFile.baseFile.exists()) return@synchronized null
        try {
            val bytes = atomicFile.openRead().use { it.readBytes() }
            require(bytes.size > IV_LENGTH + TAG_LENGTH_BYTES)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, bytes.copyOfRange(0, IV_LENGTH)))
            cipher.updateAAD(AAD.toByteArray(Charsets.UTF_8))
            val json = JSONObject(String(cipher.doFinal(bytes.copyOfRange(IV_LENGTH, bytes.size)), Charsets.UTF_8))
            YamanSession(json.getString("userId"), json.getString("accessToken"), json.getString("refreshToken"), json.getString("email"))
        } catch (_: Exception) {
            // Corrupt data, an invalidated Keystore key, and authentication failures all fail closed.
            runCatching { atomicFile.delete() }
            null
        }
    }

    fun write(session: YamanSession) = synchronized(KEY_LOCK) {
        require(session.userId.isNotBlank() && session.accessToken.isNotBlank())
        val json = JSONObject().put("userId", session.userId).put("accessToken", session.accessToken)
            .put("refreshToken", session.refreshToken).put("email", session.email)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        cipher.updateAAD(AAD.toByteArray(Charsets.UTF_8))
        val bytes = cipher.iv + cipher.doFinal(json.toString().toByteArray(Charsets.UTF_8))
        var stream: java.io.FileOutputStream? = null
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

    fun clear() = synchronized(KEY_LOCK) { atomicFile.delete(); Unit }

    /** Sign-in must never replace a session installed by another concurrent sign-in. */
    fun installIfAbsent(session: YamanSession): Boolean = synchronized(KEY_LOCK) {
        if (read() != null) return@synchronized false
        write(session)
        true
    }

    /** Replace only the exact session that was refreshed, under the same lock as sign-out/sign-in. */
    fun replaceIfUnchanged(expected: YamanSession, replacement: YamanSession): Boolean = synchronized(KEY_LOCK) {
        if (read() != expected || replacement.userId != expected.userId) return@synchronized false
        write(replacement)
        true
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).setRandomizedEncryptionRequired(true).build())
        }.generateKey()
    }

    companion object {
        private const val FILE_NAME = "yaman_session.enc"
        private const val KEY_ALIAS = "yaman_account_session_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_LENGTH = 12
        private const val TAG_BITS = 128
        private const val TAG_LENGTH_BYTES = TAG_BITS / 8
        private const val AAD = "com.yaman.keyboard.account-session.v1"
        // Synchronizes all instances sharing the same file/key within this process.
        private val KEY_LOCK = Any()
    }
}
