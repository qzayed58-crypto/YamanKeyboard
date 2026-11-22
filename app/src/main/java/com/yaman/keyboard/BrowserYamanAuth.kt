package com.yaman.keyboard

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import com.yaman.keyboard.sync.YamanConfig
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.RSAKeyGenParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.Cipher
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import java.security.spec.MGF1ParameterSpec

/** Browser sign-in bridge. Integrators must expose a dedicated callback Activity and call acceptCallback(). */
object BrowserYamanAuth {
    // Configure to the deployed Supabase function origin before enabling this flow.
    const val AUTH_PAGE = "https://scpdruukjorxbsbunrne.supabase.co/functions/v1/browser-yaman-auth"
    const val CALLBACK_SCHEME = "yaman"
    const val CALLBACK_HOST = "auth"
    const val CALLBACK_PATH = "/callback"
    private const val ALIAS = "yaman.browser.auth.rsa.v1"
    private const val PREF = "browser_yaman_auth_no_backup"
    private const val STATE = "state"
    private const val EXPIRY = "expiry"
    private const val TTL_MS = 10 * 60 * 1000L
    private const val MAX_CIPHER_CHARS = 24000
    private const val MAX_CALLBACK_URI_CHARS = 25000

    data class Pending(val state: String, val launchUri: Uri)
    data class Session(val accessToken: String, val refreshToken: String, val email: String, val userId: String)

    /** Must be called on a user gesture. Launch the returned HTTPS URI in a Custom Tab/browser. */
    @Synchronized
    fun begin(context: Context): Pending {
        val prefs = prefs(context)
        // Only one active browser attempt. Revoke old key so an older tab cannot complete it.
        prefs.edit().clear().commit()
        deleteKey()
        val pair = KeyPairGenerator.getInstance("RSA", "AndroidKeyStore").run {
            initialize(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(2048).setDigests(KeyProperties.DIGEST_SHA1, KeyProperties.DIGEST_SHA256)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
                .setUserAuthenticationRequired(false).build())
            generateKeyPair()
        }
        val stateBytes = ByteArray(32).also(SecureRandom()::nextBytes)
        val state = b64(stateBytes)
        val publicDer = b64(pair.public.encoded)
        prefs.edit().putString(STATE, state).putLong(EXPIRY, System.currentTimeMillis() + TTL_MS).commit()
        val uri = Uri.parse(AUTH_PAGE).buildUpon()
            .appendQueryParameter("state", state)
            .appendQueryParameter("pub", publicDer)
            .build()
        return Pending(state, uri)
    }

    /** Accept only exact custom URI shape, consume state before decrypt/network, then validate tokens at Auth /user. */
    @Synchronized
    fun acceptCallback(context: Context, intent: Intent): Session {
        val uri = intent.data ?: throw SecurityException("Missing callback URI")
        require(uri.toString().length <= MAX_CALLBACK_URI_CHARS) { "Callback URI is too large" }
        require(uri.scheme == CALLBACK_SCHEME && uri.host == CALLBACK_HOST && uri.path == CALLBACK_PATH &&
            uri.userInfo == null && uri.port == -1 && uri.fragment == null) { "Unexpected callback URI" }
        val states = uri.getQueryParameters("state")
        val payloads = uri.getQueryParameters("payload")
        require(states.size == 1 && payloads.size == 1) { "Malformed callback" }
        val state = states.single()
        val prefs = prefs(context)
        val expected = prefs.getString(STATE, null)
        val expiry = prefs.getLong(EXPIRY, 0)
        require(expected != null && expiry >= System.currentTimeMillis() && constantTimeEquals(expected, state)) { "Expired or unknown login attempt" }
        // Atomic consumption before any expensive/remote work prevents duplicate callbacks and replay.
        require(prefs.edit().clear().commit()) { "Could not consume login attempt" }
        try {
            require(payloads.single().length in 16..MAX_CIPHER_CHARS) { "Invalid encrypted response size" }
            val privateKey = (KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getKey(ALIAS, null))
                as? java.security.PrivateKey ?: throw SecurityException("Login key unavailable; restart sign-in")
            // Android Keystore API 24–34 supports MGF1-SHA1 for OAEP; MGF1-SHA256 is only
            // configurable on newer Android. Match WebCrypto RSA-OAEP/SHA-1 for portability.
            val cipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding")
            cipher.init(Cipher.DECRYPT_MODE, privateKey, OAEPParameterSpec("SHA-1", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT))
            val envelope = JSONObject(String(Base64.decode(payloads.single(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING), Charsets.UTF_8))
            val wrappedKey = Base64.decode(envelope.getString("ek"), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            val aesKey = cipher.doFinal(wrappedKey)
            val aes = Cipher.getInstance("AES/GCM/NoPadding")
            aes.init(Cipher.DECRYPT_MODE, javax.crypto.spec.SecretKeySpec(aesKey, "AES"), GCMParameterSpec(128,
                Base64.decode(envelope.getString("iv"), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)))
            val json = JSONObject(String(aes.doFinal(Base64.decode(envelope.getString("ct"), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)), Charsets.UTF_8))
            require(json.getString("state") == state) { "State mismatch" }
            val encryptedUserId = json.getString("user_id")
            val access = json.getString("access_token")
            val refresh = json.getString("refresh_token")
            require(access.length in 20..8192 && refresh.length in 20..8192) { "Invalid token response" }
            val user = fetchUser(access)
            require(encryptedUserId.isNotBlank() && MessageDigest.isEqual(encryptedUserId.toByteArray(Charsets.UTF_8), user.getString("id").toByteArray(Charsets.UTF_8))) { "Authenticated user mismatch" }
            val email = user.optString("email")
            require(email.isNotBlank() && user.optBoolean("email_confirmed_at_present")) { "Email is not confirmed" }
            return Session(access, refresh, email, user.getString("id"))
        } finally {
            deleteKey()
        }
    }

    /** Remove stale attempt/key when user cancels or on explicit logout. */
    @Synchronized fun cancel(context: Context) { prefs(context).edit().clear().commit(); deleteKey() }

    private fun fetchUser(token: String): JSONObject {
        require(YamanConfig.PROJECT_URL.startsWith("https://")) { "Supabase HTTPS URL is not configured" }
        val connection = (URL(YamanConfig.PROJECT_URL.trimEnd('/') + "/auth/v1/user").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = 12000; readTimeout = 12000
            setRequestProperty("apikey", YamanConfig.PUBLISHABLE_KEY)
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
        }
        try {
            require(connection.responseCode == 200) { "Supabase rejected the browser session" }
            val user = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            // Supabase user API returns email_confirmed_at (timestamp) for confirmed accounts.
            user.put("email_confirmed_at_present", !user.isNull("email_confirmed_at") && user.optString("email_confirmed_at").isNotBlank())
            return user
        } finally { connection.disconnect() }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    private fun deleteKey() { runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) } }
    private fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    private fun constantTimeEquals(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
}
