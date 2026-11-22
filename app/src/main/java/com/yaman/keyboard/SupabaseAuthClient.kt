package com.yaman.keyboard

import com.yaman.keyboard.sync.YamanSession
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Direct Supabase Auth REST calls. Passwords are used only in the TLS request and never retained. */
internal class SupabaseAuthClient(projectUrl: String, private val publishableKey: String) {
    private val baseUrl = projectUrl.trimEnd('/')

    fun authenticate(email: String, password: String, signup: Boolean): YamanSession {
        val path = if (signup) "/auth/v1/signup" else "/auth/v1/token?grant_type=password"
        val json = request(path, JSONObject().put("email", email).put("password", password))
        return parseSession(json, signup, email)
    }

    internal fun parseSession(json: JSONObject, signup: Boolean = false, emailFallback: String = ""): YamanSession {
        val user = json.optJSONObject("user")
            ?: if (signup) throw IllegalStateException(SIGNUP_CONFIGURATION_ERROR)
            else error("تعذر قراءة بيانات الحساب.")
        val accessToken = json.optString("access_token")
        if (accessToken.isBlank()) {
            if (signup) throw IllegalStateException(SIGNUP_CONFIGURATION_ERROR)
            error("تعذر إنشاء جلسة آمنة.")
        }
        val userId = user.optString("id")
        if (userId.isBlank()) error("تعذر قراءة بيانات الحساب.")
        return YamanSession(userId, accessToken, json.optString("refresh_token"), user.optString("email", emailFallback))
    }

    private fun request(path: String, body: JSONObject): JSONObject {
        val conn = (URL(baseUrl + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("apikey", publishableKey)
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val response = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(response) }.getOrDefault(JSONObject())
            if (code !in 200..299) throw IllegalStateException(errorText(json, code))
            return json
        } finally { conn.disconnect() }
    }

    private fun errorText(json: JSONObject, code: Int): String {
        val msg = json.optString("msg").ifBlank { json.optString("message") }
            .ifBlank { json.optJSONObject("error")?.optString("message").orEmpty() }.lowercase()
        return when {
            msg.contains("invalid login") || msg.contains("invalid credentials") -> "البريد أو كلمة المرور غير صحيحة."
            msg.contains("already registered") -> "هذا البريد مسجل بالفعل؛ جرّب تسجيل الدخول."
            msg.contains("password") && (msg.contains("weak") || msg.contains("short")) -> "كلمة المرور قصيرة أو لا تستوفي الشروط."
            else -> "تعذر إتمام الطلب (رمز $code)."
        }
    }

    companion object {
        internal const val SIGNUP_CONFIGURATION_ERROR = "لم يُنشأ الحساب دون جلسة دخول. عطّل تأكيد البريد الإلكتروني في إعدادات Supabase ثم حاول مجدداً؛ لم نرسل رسالة بريد."
        private const val CONNECT_TIMEOUT_MS = 12_000
        private const val READ_TIMEOUT_MS = 15_000
    }
}
