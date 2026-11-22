package com.yaman.keyboard.ime

import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/** Validates the user's search destination and builds safe URLs opened in Chrome. */
internal object GoogleSearchUrlPolicy {
    const val DEFAULT_URL = "https://www.google.com/"
    const val CHROME_PACKAGE = "com.android.chrome"
    const val QUERY_PLACEHOLDER = "{query}"

    fun normalize(value: String?): String? {
        val entered = value.orEmpty().trim()
        if (entered.isEmpty()) return DEFAULT_URL
        if (entered.any(Char::isWhitespace)) return null
        val candidate = if ("://" in entered) entered else "https://$entered"
        val parsed = parse(candidate) ?: return null
        val scheme = parsed.scheme?.lowercase(Locale.ROOT)
        if (scheme !in setOf("http", "https") || parsed.host.isNullOrBlank() || parsed.userInfo != null) return null
        return candidate
    }

    fun searchUrl(homeUrl: String, query: String): String {
        if (query.isBlank()) return homeUrl.replace(QUERY_PLACEHOLDER, "")
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        if (QUERY_PLACEHOLDER in homeUrl) return homeUrl.replace(QUERY_PLACEHOLDER, encoded)
        val host = parse(homeUrl)?.host.orEmpty().lowercase(Locale.ROOT)
        return if (host == "google.com" || host == "www.google.com") {
            "https://www.google.com/search?q=$encoded"
        } else {
            homeUrl
        }
    }

    private fun parse(url: String): URI? = runCatching {
        URI(url.replace(QUERY_PLACEHOLDER, "YAMAN_QUERY"))
    }.getOrNull()
}
