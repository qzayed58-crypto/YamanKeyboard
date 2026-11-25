package com.yaman.keyboard.ime

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Locale

private const val GOOGLE_RESULTS_EXTRACTION_DELAY_MS = 1_800L

/** Active state for the in-keyboard search panel. */
internal object GoogleSearchSession {
    @Volatile var active: Boolean = false
        private set

    fun begin() {
        active = true
    }

    fun end() {
        active = false
    }
}

/** Search results stay inside Yaman; WebView cookies are app-scoped, not shared with Chrome. */
internal class GoogleSearchPanelView(
    context: Context,
    private val onReturnToKeyboard: () -> Unit,
    private val initialUrl: String = GoogleSearchUrlPolicy.DEFAULT_URL,
    private val onDictateSearch: () -> Unit = {},
    private val onSearchSubmitted: () -> Unit = {},
    private val onKeyboardVisibilityToggle: (Boolean) -> Unit = {},
) : FrameLayout(context) {
    private var destroyed = false
    private var voiceInputListening = false
    private var keyboardVisible = true
    private var hasSubmittedSearch = false
    private var resultsReady = false
    private var sanitizingProviderPage = false
    private var sanitizedResultsDocumentLoading = false
    private var searchRequestToken = 0
    private var enableJavaScriptRetryAttempted = false
    private var activeSearchUri: Uri? = null
    private var googleSignInRestrictionShown = false
    private val queryInput: EditText
    private val searchWebView: WebView
    private val resultsArea: FrameLayout
    private val infoNote: TextView
    private val returnButton: TextView
    private val resultsReturnButton: TextView
    private val searchButton: TextView
    private val voiceSearchButton: FrameLayout
    private val voiceSearchIcon: ImageView
    private lateinit var columnLayout: LinearLayout
    private lateinit var topBarLayout: LinearLayout

    internal val queryTextForTesting: String get() = queryInput.text?.toString().orEmpty()
    internal val queryInputForTesting: EditText get() = queryInput
    internal val webViewForTesting: WebView get() = searchWebView
    internal val infoNoteForTesting: TextView get() = infoNote
    internal val searchButtonForTesting: TextView get() = searchButton
    internal val returnButtonForTesting: TextView get() = returnButton
    internal val voiceSearchButtonForTesting: FrameLayout get() = voiceSearchButton
    internal val topBarForTesting: LinearLayout get() = topBarLayout
    internal val resultsAreaForTesting: FrameLayout get() = resultsArea
    internal val resultsReturnButtonForTesting: TextView get() = resultsReturnButton

    private val isArabic: Boolean
        get() {
            val language = context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
                .getString("app_language", "ar") ?: "ar"
            return language == "ar" || (language == "system" &&
                (resources.configuration.locales[0]?.language ?: "en").startsWith("ar"))
        }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    private data class SearchPageExtraction(val results: JSONArray, val enableJsRetryUrl: String?)

    private val extractSearchResultsScript = """
        (() => {
          const results = [];
          const seenUrls = new Set();
          for (const heading of document.querySelectorAll('h3')) {
            const anchor = heading.closest('a[href]');
            if (!anchor) continue;
            let parsedUrl;
            try { parsedUrl = new URL(anchor.href); } catch (_) { continue; }
            if ((parsedUrl.hostname === 'google.com' || parsedUrl.hostname === 'www.google.com') && parsedUrl.pathname === '/url') {
              const destination = parsedUrl.searchParams.get('q') || parsedUrl.searchParams.get('url');
              if (destination) {
                try { parsedUrl = new URL(destination, document.baseURI); } catch (_) { continue; }
              }
            }
            if (!/^https?:$/.test(parsedUrl.protocol)) continue;
            if (/(^|\.)google\.com$/i.test(parsedUrl.hostname)) continue;
            const resultUrl = parsedUrl.href;
            if (seenUrls.has(resultUrl)) continue;
            seenUrls.add(resultUrl);
            let node = heading.closest('.MjjYud, .g, article');
            if (!node) {
              node = heading.parentElement;
              for (let depth = 0; node && depth < 4 && !node.querySelector('a[href]'); depth++) node = node.parentElement;
            }
            const snippetNode = node ? node.querySelector('.VwiC3b, .aCOpRe, .IsZvec, .s3v9rd') : null;
            let snippet = (snippetNode ? snippetNode.innerText : '').trim();
            if (!snippet && node) {
              const clone = node.cloneNode(true);
              clone.querySelectorAll('h3, a, button, script, style, cite').forEach((part) => part.remove());
              snippet = (clone.innerText || '').trim();
            }
            const title = (heading.innerText || heading.textContent || '').trim();
            if (!title) continue;
            results.push({ title, url: resultUrl, snippet: snippet.replace(/\s+/g, ' ').trim() });
            if (results.length >= 8) break;
          }
          let enableJsRetryUrl = null;
          if (results.length === 0) {
            for (const link of document.querySelectorAll('a[href]')) {
              try {
                const target = new URL(link.href);
                if (/(^|\.)google\.com$/i.test(target.hostname) && target.pathname === '/httpservice/retry/enablejs') {
                  enableJsRetryUrl = target.href;
                  break;
                }
              } catch (_) {}
            }
          }
          return { results, enableJsRetryUrl };
        })()
    """.trimIndent()

    init {
        setBackgroundColor(Color.WHITE)
        columnLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP
            setBackgroundColor(Color.WHITE)
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(6), dp(3), dp(6), dp(3))
        }
        addView(columnLayout, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        topBarLayout = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }

        returnButton = TextView(context).apply {
            text = "⌨"
            textSize = 22f
            gravity = Gravity.CENTER
            contentDescription = if (isArabic) "العودة إلى الكتابة" else "Return to typing"
            isClickable = true
            isFocusable = true
            setTextColor(Color.rgb(32, 33, 36))
            background = outlinedBackground()
            setOnClickListener {
                if (keyboardVisible) onReturnToKeyboard() else onKeyboardVisibilityToggle(true)
            }
        }
        topBarLayout.addView(returnButton, LinearLayout.LayoutParams(dp(42), dp(40)))

        queryInput = EditText(context).apply {
            textSize = 15f
            typeface = Typeface.DEFAULT
            setTextColor(Color.rgb(32, 33, 36))
            setHintTextColor(Color.rgb(95, 99, 104))
            hint = if (isArabic) "ابحث أو أدخل نصاً" else "Search or enter text"
            gravity = (if (isArabic) Gravity.RIGHT else Gravity.LEFT) or Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(12), 0, dp(12), 0)
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            showSoftInputOnFocus = false
            isFocusable = true
            isFocusableInTouchMode = true
            background = roundedBackground(Color.rgb(241, 243, 244), dp(24))
            setOnEditorActionListener { _, actionId, event ->
                val enterPressed = event?.keyCode == android.view.KeyEvent.KEYCODE_ENTER
                if (actionId == EditorInfo.IME_ACTION_SEARCH || enterPressed) {
                    submitSearch()
                    true
                } else false
            }
        }
        topBarLayout.addView(queryInput, LinearLayout.LayoutParams(0, dp(40), 1f).apply {
            if (isArabic) setMargins(0, 0, dp(5), 0) else setMargins(dp(5), 0, dp(5), 0)
        })

        searchButton = TextView(context).apply {
            text = if (isArabic) "بحث" else "Go"
            textSize = 13f
            gravity = Gravity.CENTER
            contentDescription = if (isArabic) "بحث داخل لوحة Yaman" else "Search inside Yaman"
            isClickable = true
            isFocusable = true
            setTextColor(Color.WHITE)
            background = roundedBackground(Color.rgb(26, 115, 232), dp(18))
            setOnClickListener { submitSearch() }
        }
        topBarLayout.addView(searchButton, LinearLayout.LayoutParams(dp(46), dp(38)))

        voiceSearchButton = FrameLayout(context).apply {
            contentDescription = voiceSearchDescription()
            isClickable = true
            isFocusable = true
            background = outlinedBackground()
            setOnClickListener { onDictateSearch() }
        }
        voiceSearchIcon = ImageView(context).apply {
            setImageResource(com.yaman.keyboard.R.drawable.ic_tool_microphone)
            imageTintList = ColorStateList.valueOf(Color.rgb(95, 99, 104))
            contentDescription = null
        }
        voiceSearchButton.addView(voiceSearchIcon, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        topBarLayout.addView(voiceSearchButton, LinearLayout.LayoutParams(dp(38), dp(38)).apply {
            if (isArabic) setMargins(dp(4), 0, 0, 0) else setMargins(0, 0, dp(4), 0)
        })

        infoNote = TextView(context).apply {
            text = ""
            textSize = 10f
            gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            contentDescription = text
            setTextColor(Color.rgb(95, 99, 104))
            setPadding(dp(5), 0, dp(5), 0)
            visibility = View.GONE
        }

        searchWebView = WebView(context).apply {
            setBackgroundColor(Color.WHITE)
            visibility = View.GONE
            isFocusable = true
            isFocusableInTouchMode = true
            scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean =
                    shouldBlockNavigation(request?.url)

                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean =
                    shouldBlockNavigation(url?.let(Uri::parse))

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    val activeView = view ?: return
                    if (destroyed) return
                    if (sanitizedResultsDocumentLoading) {
                        sanitizedResultsDocumentLoading = false
                        sanitizingProviderPage = false
                        resultsReady = true
                        updateResultsVisibility()
                        return
                    }
                    val pageUri = url?.let(Uri::parse) ?: return
                    if ((!isActiveSearchResultsPage(pageUri) && !isGoogleEnableJavaScriptRetryUri(pageUri)) || sanitizingProviderPage) return
                    sanitizingProviderPage = true
                    val requestToken = searchRequestToken
                    activeView.postDelayed({
                        if (destroyed || requestToken != searchRequestToken) return@postDelayed
                        val currentUri = activeView.url?.let(Uri::parse) ?: pageUri
                        if (!isActiveSearchResultsPage(currentUri) && !isGoogleEnableJavaScriptRetryUri(currentUri)) {
                            sanitizingProviderPage = false
                            return@postDelayed
                        }
                        activeView.evaluateJavascript(extractSearchResultsScript) { serializedResults ->
                            if (destroyed || requestToken != searchRequestToken) return@evaluateJavascript
                            val extraction = parseSearchPageExtraction(serializedResults)
                            val retryUri = extraction.enableJsRetryUrl?.let { runCatching { Uri.parse(it) }.getOrNull() }
                            if (extraction.results.length() == 0 && !enableJavaScriptRetryAttempted &&
                                retryUri != null && isGoogleEnableJavaScriptRetryUri(retryUri)
                            ) {
                                enableJavaScriptRetryAttempted = true
                                sanitizingProviderPage = false
                                activeView.loadUrl(retryUri.toString())
                                return@evaluateJavascript
                            }
                            val resultsHtml = buildResultsPage(extraction.results.toString())
                            sanitizedResultsDocumentLoading = true
                            activeView.loadDataWithBaseURL(
                                activeSearchUri?.toString() ?: url,
                                resultsHtml,
                                "text/html",
                                "UTF-8",
                                null,
                            )
                        }
                    }, GOOGLE_RESULTS_EXTRACTION_DELAY_MS)
                }
            }
        }
        resultsReturnButton = TextView(context).apply {
            text = "⌄"
            textSize = 17f
            includeFontPadding = false
            gravity = Gravity.CENTER
            contentDescription = if (isArabic) "إظهار لوحة المفاتيح" else "Show keyboard"
            isClickable = true
            isFocusable = true
            setTextColor(Color.rgb(32, 33, 36))
            background = outlinedBackground()
            visibility = View.GONE
            setOnClickListener { onKeyboardVisibilityToggle(true) }
        }
        resultsArea = FrameLayout(context).apply {
            setBackgroundColor(Color.WHITE)
            addView(searchWebView, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            addView(
                resultsReturnButton,
                FrameLayout.LayoutParams(dp(32), dp(32), Gravity.BOTTOM or Gravity.LEFT).apply {
                    leftMargin = dp(8)
                    bottomMargin = dp(8)
                },
            )
        }
        // WebView's cookie store belongs to this app and is intentionally not copied from Chrome.
        CookieManager.getInstance().setAcceptCookie(true)
        columnLayout.addView(topBarLayout, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(44)))
        columnLayout.addView(infoNote, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(20)))
        columnLayout.addView(resultsArea, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    fun setVoiceInputListening(listening: Boolean) {
        if (destroyed) return
        voiceInputListening = listening
        voiceSearchButton.background = if (listening) roundedBackground(Color.parseColor("#E5484D"), dp(8)) else outlinedBackground()
        voiceSearchIcon.imageTintList = ColorStateList.valueOf(if (listening) Color.WHITE else Color.rgb(95, 99, 104))
        voiceSearchButton.contentDescription = voiceSearchDescription()
    }

    private fun voiceSearchDescription(): String = if (isArabic) {
        if (voiceInputListening) "إيقاف الإدخال الصوتي في البحث" else "الإدخال الصوتي في البحث"
    } else {
        if (voiceInputListening) "Stop voice input" else "Voice input for search"
    }

    private fun updateReturnButtonState() {
        returnButton.text = "⌨"
        returnButton.contentDescription = if (keyboardVisible) {
            if (isArabic) "العودة إلى الكتابة" else "Return to typing"
        } else {
            if (isArabic) "إظهار لوحة المفاتيح" else "Show keyboard"
        }
        resultsReturnButton.contentDescription = if (isArabic) "إظهار لوحة المفاتيح" else "Show keyboard"
        resultsReturnButton.visibility = if (!keyboardVisible && hasSubmittedSearch) View.VISIBLE else View.GONE
    }

    fun setKeyboardVisible(visible: Boolean) {
        if (destroyed) return
        keyboardVisible = visible
        updateResultsVisibility()
        updateReturnButtonState()
    }

    private fun updateResultsVisibility() {
        searchWebView.visibility = when {
            keyboardVisible || !hasSubmittedSearch -> View.GONE
            resultsReady -> View.VISIBLE
            else -> View.INVISIBLE
        }
    }

    private fun isActiveSearchResultsPage(uri: Uri): Boolean {
        val active = activeSearchUri ?: return false
        val pageHost = uri.host.orEmpty().lowercase(Locale.ROOT)
        val activeHost = active.host.orEmpty().lowercase(Locale.ROOT)
        val sameHost = pageHost == activeHost ||
            (isGoogleHost(pageHost) && isGoogleHost(activeHost))
        if (!sameHost) return false
        val pagePath = uri.path.orEmpty().ifBlank { "/" }
        val activePath = active.path.orEmpty().ifBlank { "/" }
        return pagePath == activePath || (isGoogleHost(pageHost) && pagePath == "/search")
    }

    private fun isGoogleHost(host: String): Boolean = host == "google.com" || host.endsWith(".google.com")

    private fun isGoogleEnableJavaScriptRetryUri(uri: Uri): Boolean {
        val scheme = uri.scheme.orEmpty().lowercase(Locale.ROOT)
        val host = uri.host.orEmpty().lowercase(Locale.ROOT)
        return scheme == "https" && isGoogleHost(host) && uri.path == "/httpservice/retry/enablejs"
    }

    internal fun isGoogleEnableJsRetryUrlForTesting(url: String): Boolean = runCatching {
        isGoogleEnableJavaScriptRetryUri(Uri.parse(url))
    }.getOrDefault(false)

    private fun parseSearchPageExtraction(serialized: String?): SearchPageExtraction {
        val raw = serialized?.takeIf { it.isNotBlank() && it != "null" } ?: "[]"
        val firstValue = runCatching { JSONTokener(raw).nextValue() }.getOrNull()
        val value = if (firstValue is String) {
            runCatching { JSONTokener(firstValue).nextValue() }.getOrNull()
        } else {
            firstValue
        }
        return when (value) {
            is JSONObject -> SearchPageExtraction(
                results = value.optJSONArray("results") ?: JSONArray(),
                enableJsRetryUrl = value.optString("enableJsRetryUrl")
                    .takeIf { it.isNotBlank() && it != "null" },
            )
            is JSONArray -> SearchPageExtraction(value, null)
            else -> SearchPageExtraction(JSONArray(), null)
        }
    }

    internal fun extractionSummaryForTesting(serialized: String?): Pair<Int, String?> {
        val extraction = parseSearchPageExtraction(serialized)
        return extraction.results.length() to extraction.enableJsRetryUrl
    }

    private fun buildResultsPage(serializedResults: String?): String {
        val results = parseSearchPageExtraction(serializedResults).results
        val cards = buildString {
            repeat(results.length()) { index ->
                val result = results.optJSONObject(index) ?: return@repeat
                val title = result.optString("title").trim()
                val url = result.optString("url").trim()
                val snippet = result.optString("snippet").trim()
                if (title.isEmpty() || url.isEmpty()) return@repeat
                val host = Uri.parse(url).host.orEmpty()
                append("<article class=\"result\"><a href=\"")
                    .append(escapeHtml(url))
                    .append("\">")
                    .append(escapeHtml(title))
                    .append("</a>")
                if (host.isNotBlank()) append("<div class=\"domain\">").append(escapeHtml(host)).append("</div>")
                if (snippet.isNotBlank()) append("<p>").append(escapeHtml(snippet)).append("</p>")
                append("</article>")
            }
        }
        val body = if (cards.isNotBlank()) cards else {
            if (isArabic) "<p class=\"empty\">لم تظهر نتائج قابلة للعرض.</p>"
            else "<p class=\"empty\">No readable results were found.</p>"
        }
        val language = if (isArabic) "ar" else "en"
        val direction = if (isArabic) "rtl" else "ltr"
        return """
            <!doctype html>
            <html lang="$language" dir="$direction">
              <head>
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <meta charset="utf-8">
                <style>
                  body{margin:0;padding:8px 10px;background:#fff;color:#202124;font-family:Roboto,Arial,sans-serif}
                  .result{padding:10px 2px;border-bottom:1px solid #e8eaed}
                  a{color:#1a0dab;font-size:16px;line-height:1.35;text-decoration:none}
                  .domain{color:#5f6368;font-size:11px;margin-top:3px;overflow-wrap:anywhere}
                  p{color:#3c4043;font-size:13px;line-height:1.45;margin:5px 0 0}
                  .empty{color:#5f6368;font-size:14px;margin:10px 2px}
                </style>
              </head>
              <body><main>$body</main></body>
            </html>
        """.trimIndent()
    }

    private fun escapeHtml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    internal fun resultsPageHtmlForTesting(serializedResults: String?): String = buildResultsPage(serializedResults)

    fun refreshLanguage() {
        val rtl = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        layoutDirection = rtl
        columnLayout.layoutDirection = rtl
        topBarLayout.layoutDirection = rtl
        queryInput.hint = if (isArabic) "ابحث أو أدخل نصاً" else "Search or enter text"
        queryInput.gravity = (if (isArabic) Gravity.RIGHT else Gravity.LEFT) or Gravity.CENTER_VERTICAL
        queryInput.layoutDirection = rtl
        updateReturnButtonState()
        searchButton.text = if (isArabic) "بحث" else "Go"
        searchButton.contentDescription = if (isArabic) "بحث داخل لوحة Yaman" else "Search inside Yaman"
        voiceSearchButton.contentDescription = voiceSearchDescription()
        infoNote.text = if (googleSignInRestrictionShown) {
            if (isArabic) "صفحات تسجيل الدخول الخارجي لا تُفتح داخل نافذة البحث."
            else "External sign-in pages can't open in the search panel."
        } else ""
        infoNote.visibility = if (googleSignInRestrictionShown) View.VISIBLE else View.GONE
        infoNote.gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
        infoNote.textAlignment = if (isArabic) View.TEXT_ALIGNMENT_VIEW_END else View.TEXT_ALIGNMENT_VIEW_START
        infoNote.contentDescription = infoNote.text
    }

    private fun shouldBlockNavigation(uri: Uri?): Boolean {
        if (uri == null) return true
        val host = uri.host.orEmpty().lowercase(Locale.ROOT)
        if (host == "accounts.google.com" || host.endsWith(".accounts.google.com")) {
            showGoogleSignInRestriction()
            return true
        }
        return uri.scheme?.lowercase(Locale.ROOT) !in setOf("http", "https")
    }

    private fun showGoogleSignInRestriction() {
        googleSignInRestrictionShown = true
        infoNote.text = if (isArabic) {
            "صفحات تسجيل الدخول الخارجي لا تُفتح داخل نافذة البحث."
        } else {
            "External sign-in pages can't open in the search panel."
        }
        infoNote.contentDescription = infoNote.text
        infoNote.visibility = View.VISIBLE
    }

    private fun outlinedBackground() = roundedBackground(Color.WHITE, dp(24)).apply {
        setStroke(dp(1), Color.rgb(218, 220, 224))
    }

    private fun roundedBackground(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
    }

    fun appendText(value: String) {
        if (destroyed || value.isEmpty()) return
        val editable = queryInput.text
        val selectionStart = queryInput.selectionStart
        val selectionEnd = queryInput.selectionEnd
        val start = if (selectionStart < 0 || selectionEnd < 0) editable.length
            else minOf(selectionStart, selectionEnd).coerceIn(0, editable.length)
        val end = if (selectionStart < 0 || selectionEnd < 0) editable.length
            else maxOf(selectionStart, selectionEnd).coerceIn(0, editable.length)
        editable.replace(start, end, value)
        queryInput.setSelection((start + value.length).coerceAtMost(editable.length))
        queryInput.requestFocus()
    }

    fun deleteBackward() {
        if (destroyed) return
        val editable = queryInput.text
        val selectionStart = queryInput.selectionStart
        val selectionEnd = queryInput.selectionEnd
        val start = if (selectionStart < 0 || selectionEnd < 0) editable.length
            else minOf(selectionStart, selectionEnd).coerceIn(0, editable.length)
        val end = if (selectionStart < 0 || selectionEnd < 0) editable.length
            else maxOf(selectionStart, selectionEnd).coerceIn(0, editable.length)
        if (start != end) {
            editable.delete(start, end)
            queryInput.setSelection(start)
        } else if (start > 0) {
            val previous = Character.offsetByCodePoints(editable, start, -1)
            editable.delete(previous, start)
            queryInput.setSelection(previous)
        }
        queryInput.requestFocus()
    }

    fun clearQuery() {
        if (destroyed) return
        queryInput.text?.clear()
        queryInput.setSelection(0)
        queryInput.requestFocus()
    }

    fun setQuery(value: String) {
        if (destroyed) return
        queryInput.setText(value)
        queryInput.setSelection(queryInput.text.length)
        queryInput.requestFocus()
    }

    fun replaceCurrentWordWithSuggestion(suggestion: String) {
        if (destroyed || suggestion.isEmpty()) return
        val text = queryInput.text?.toString().orEmpty()
        val start = queryInput.selectionStart.takeIf { it >= 0 } ?: text.length
        val end = queryInput.selectionEnd.takeIf { it >= 0 } ?: start
        val replacement = replaceSuggestionWordInText(text, start, end, suggestion)
        queryInput.setText(replacement.text)
        queryInput.setSelection(replacement.cursor.coerceIn(0, queryInput.text.length))
        queryInput.requestFocus()
    }

    fun submitSearch() {
        if (destroyed) return
        val query = queryInput.text.toString().trim()
        if (query.isEmpty()) return
        val url = GoogleSearchUrlPolicy.searchUrl(initialUrl, query)
        if (shouldBlockNavigation(Uri.parse(url))) return
        searchRequestToken++
        activeSearchUri = Uri.parse(url)
        resultsReady = false
        sanitizingProviderPage = false
        sanitizedResultsDocumentLoading = false
        enableJavaScriptRetryAttempted = false
        hasSubmittedSearch = true
        searchWebView.stopLoading()
        setKeyboardVisible(false)
        searchWebView.loadUrl(url)
        onSearchSubmitted()
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        searchWebView.stopLoading()
        (searchWebView.parent as? ViewGroup)?.removeView(searchWebView)
        searchWebView.destroy()
        CookieManager.getInstance().flush()
    }
}
