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
import android.widget.Toast
import org.json.JSONArray
import java.util.Locale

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
    private val themeAccentColor: () -> Int = { KeyboardThemes.resolve(context, KeyboardPreferences.read(context).theme).accent },
    private val onDictateSearch: () -> Unit = {},
    private val onSearchSubmitted: () -> Unit = {},
    private val onKeyboardVisibilityToggle: (Boolean) -> Unit = {},
    private val onQueryChanged: (String, Int, Int) -> Unit = { _, _, _ -> },
    private val onInsertSelectedText: (String) -> Unit = {},
    /** When set, the same panel asks this assistant instead of searching Google. */
    val assistant: SmartAssistant? = null,
) : FrameLayout(context) {
    private var destroyed = false
    private var voiceInputListening = false
    private var keyboardVisible = true
    private var suppressQueryChangeDispatch = false
    private var hasSubmittedSearch = false
    private var resultsReady = false
    private var searchRequestToken = 0
    private var activeSearchUri: Uri? = null
    private var googleSignInRestrictionShown = false
    private var assistantNote: String? = null
    private var conversationStarted = false
    private var geminiFallbackActive = false
    private var awaitingNewDocument = false
    private var signInDemanded = false
    private val queryInput: EditText
    private val searchWebView: WebView
    private val resultsArea: FrameLayout
    private val infoNote: TextView
    private val returnButton: ImageView
    private val resultsReturnButton: ImageView
    private val resultsInsertButton: TextView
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
    internal val returnButtonForTesting: ImageView get() = returnButton
    internal val returnButtonBackgroundColorForTesting: Int
        get() = KeyboardAccentContrast.forWhiteGlyph(themeAccentColor())
    internal val voiceSearchButtonForTesting: FrameLayout get() = voiceSearchButton
    internal val topBarForTesting: LinearLayout get() = topBarLayout
    internal val resultsAreaForTesting: FrameLayout get() = resultsArea
    internal val resultsReturnButtonForTesting: ImageView get() = resultsReturnButton
    internal val resultsInsertButtonForTesting: TextView get() = resultsInsertButton

    private val isArabic: Boolean
        get() {
            val language = context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
                .getString("app_language", "ar") ?: "ar"
            return language == "ar" || (language == "system" &&
                (resources.configuration.locales[0]?.language ?: "en").startsWith("ar"))
        }

    private fun queryHint(): String = when {
        assistant != null -> if (isArabic) "اسأل ${assistant.title}" else "Ask ${assistant.title}"
        else -> if (isArabic) "ابحث أو أدخل نصاً" else "Search or enter text"
    }

    private fun submitLabel(): String = when {
        assistant != null -> if (isArabic) "اسأل" else "Ask"
        else -> if (isArabic) "بحث" else "Search"
    }

    private fun submitDescription(): String = when {
        assistant != null -> if (isArabic) "اسأل ${assistant.title} داخل لوحة Yaman" else "Ask ${assistant.title} inside Yaman"
        else -> if (isArabic) "بحث داخل لوحة Yaman" else "Search inside Yaman"
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun themedKeyboardButtonBackground(): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(KeyboardAccentContrast.forWhiteGlyph(themeAccentColor()))
    }

    private val hideGoogleChromeScript = """
        (() => {
          const selectors = ['#gb', '#gbw', '#hdtb', '#hdtb-msb', '#hdtb-tls', '#appbar', '#top_nav', '#searchform', 'form[role="search"]', '#footcnt', '#botstuff', '#footer'];
          for (const selector of selectors) {
            document.querySelectorAll(selector).forEach((node) => node.style.setProperty('display', 'none', 'important'));
          }
          document.documentElement.style.setProperty('scroll-padding-top', '0', 'important');
          return true;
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
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }

        returnButton = ImageView(context).apply {
            setImageResource(com.yaman.keyboard.R.drawable.ic_keyboard_white)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(7), dp(7), dp(7), dp(7))
            contentDescription = if (isArabic) "العودة إلى لوحة المفاتيح العادية" else "Return to the regular keyboard"
            isClickable = true
            isFocusable = true
            background = themedKeyboardButtonBackground()
            setOnClickListener { onReturnToKeyboard() }
        }
        topBarLayout.addView(returnButton, LinearLayout.LayoutParams(dp(40), dp(40)))

        queryInput = EditText(context).apply {
            textSize = 15f
            typeface = Typeface.DEFAULT
            setTextColor(Color.rgb(32, 33, 36))
            setHintTextColor(Color.rgb(95, 99, 104))
            hint = queryHint()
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
            setOnClickListener {
                if (!keyboardVisible) onKeyboardVisibilityToggle(true)
            }
        }
        queryInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                if (!suppressQueryChangeDispatch) dispatchQueryChanged()
            }
        })
        topBarLayout.addView(queryInput, LinearLayout.LayoutParams(0, dp(40), 1f).apply {
            if (isArabic) setMargins(0, 0, dp(5), 0) else setMargins(dp(5), 0, dp(5), 0)
        })

        searchButton = TextView(context).apply {
            text = submitLabel()
            textSize = 11f
            includeFontPadding = false
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(2), 0, dp(2), 0)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            contentDescription = submitDescription()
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
                // An assistant page's own frames (for example a human check) are left alone.
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean =
                    if (assistant != null && request?.isForMainFrame == false) false
                    else shouldBlockNavigation(request?.url)

                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean =
                    shouldBlockNavigation(url?.let(Uri::parse))

                override fun onPageCommitVisible(view: WebView?, url: String?) {
                    super.onPageCommitVisible(view, url)
                    awaitingNewDocument = false
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    awaitingNewDocument = false
                    val activeView = view ?: return
                    if (destroyed || assistant != null) return
                    val pageUri = url?.let(Uri::parse) ?: return
                    if (!isActiveSearchResultsPage(pageUri)) return
                    val requestToken = searchRequestToken
                    if (isGoogleHost(pageUri.host.orEmpty().lowercase(Locale.ROOT))) {
                        activeView.evaluateJavascript(hideGoogleChromeScript) {
                            if (destroyed || requestToken != searchRequestToken) return@evaluateJavascript
                            val currentUri = activeView.url?.let(Uri::parse) ?: pageUri
                            if (!isActiveSearchResultsPage(currentUri)) return@evaluateJavascript
                            resultsReady = true
                            updateResultsVisibility()
                        }
                    } else {
                        resultsReady = true
                        updateResultsVisibility()
                    }
                }
            }
        }
        resultsReturnButton = ImageView(context).apply {
            setImageResource(com.yaman.keyboard.R.drawable.ic_keyboard_restore_up)
            imageTintList = ColorStateList.valueOf(Color.rgb(220, 53, 69))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = if (isArabic) "إظهار لوحة المفاتيح مع البحث" else "Show keyboard in Search"
            isClickable = true
            isFocusable = true
            background = null
            visibility = View.GONE
            setOnClickListener { onKeyboardVisibilityToggle(true) }
        }
        resultsInsertButton = TextView(context).apply {
            text = if (isArabic) "لصق" else "Paste"
            textSize = 13f
            includeFontPadding = false
            maxLines = 1
            gravity = Gravity.CENTER
            contentDescription = if (isArabic) "لصق النص المحدد في حقل الكتابة" else "Paste selected page text at the host cursor"
            isClickable = true
            isFocusable = false
            setTextColor(Color.WHITE)
            setPadding(dp(14), 0, dp(14), 0)
            background = roundedBackground(KeyboardAccentContrast.forWhiteGlyph(themeAccentColor()), dp(8))
            visibility = View.GONE
            setOnClickListener { insertSelectedWebText() }
        }
        resultsArea = FrameLayout(context).apply {
            setBackgroundColor(Color.WHITE)
            addView(
                searchWebView,
                FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
                    // زرا إظهار اللوحة واللصق لا يغطيان خانة صفحة المساعد وزرها.
                    if (assistant != null) bottomMargin = dp(50)
                },
            )
            addView(
                resultsReturnButton,
                FrameLayout.LayoutParams(dp(32), dp(32), Gravity.BOTTOM or Gravity.LEFT).apply {
                    leftMargin = dp(8)
                    bottomMargin = dp(8)
                },
            )
            addView(
                resultsInsertButton,
                FrameLayout.LayoutParams(dp(104), dp(42), Gravity.BOTTOM or Gravity.RIGHT).apply {
                    rightMargin = dp(8)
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
        returnButton.contentDescription = if (isArabic) "العودة إلى لوحة المفاتيح العادية" else "Return to the regular keyboard"
        returnButton.background = themedKeyboardButtonBackground()
        resultsReturnButton.contentDescription = if (isArabic) "إظهار لوحة المفاتيح مع البحث" else "Show keyboard in Search"
        resultsReturnButton.visibility = if (!keyboardVisible && hasSubmittedSearch) View.VISIBLE else View.GONE
        resultsInsertButton.text = if (isArabic) "لصق" else "Paste"
        resultsInsertButton.contentDescription = if (isArabic) "لصق النص المحدد في حقل الكتابة" else "Paste selected page text at the host cursor"
        resultsInsertButton.background = roundedBackground(KeyboardAccentContrast.forWhiteGlyph(themeAccentColor()), dp(8))
        resultsInsertButton.visibility = if (!keyboardVisible && hasSubmittedSearch) View.VISIBLE else View.GONE
    }

    fun setKeyboardVisible(visible: Boolean) {
        if (destroyed) return
        keyboardVisible = visible
        updateResultsVisibility()
        updateReturnButtonState()
        if (visible && assistant != null) queryInput.requestFocus()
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
        return sameHost
    }

    private fun isGoogleHost(host: String): Boolean = host == "google.com" || host.endsWith(".google.com")

    fun refreshLanguage() {
        val rtl = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        layoutDirection = rtl
        columnLayout.layoutDirection = rtl
        topBarLayout.layoutDirection = rtl
        queryInput.hint = queryHint()
        queryInput.gravity = (if (isArabic) Gravity.RIGHT else Gravity.LEFT) or Gravity.CENTER_VERTICAL
        queryInput.layoutDirection = rtl
        updateReturnButtonState()
        searchButton.text = submitLabel()
        searchButton.contentDescription = submitDescription()
        voiceSearchButton.contentDescription = voiceSearchDescription()
        applyInfoNote()
        infoNote.gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
        infoNote.textAlignment = if (isArabic) View.TEXT_ALIGNMENT_VIEW_END else View.TEXT_ALIGNMENT_VIEW_START
    }

    private fun applyInfoNote() {
        val message = assistantNote ?: when {
            !googleSignInRestrictionShown -> ""
            assistant != null -> if (isArabic) "تسجيل الدخول لا يعمل داخل لوحة المفاتيح."
                else "Signing in doesn't work inside the keyboard."
            else -> if (isArabic) "صفحات تسجيل الدخول الخارجي لا تُفتح داخل نافذة البحث."
                else "External sign-in pages can't open in the search panel."
        }
        infoNote.text = message
        infoNote.contentDescription = message
        infoNote.visibility = if (message.isEmpty()) View.GONE else View.VISIBLE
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
        signInDemanded = true
        applyInfoNote()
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
        updateQuery {
            val editable = queryInput.text
            val selectionStart = queryInput.selectionStart
            val selectionEnd = queryInput.selectionEnd
            val start = if (selectionStart < 0 || selectionEnd < 0) editable.length
                else minOf(selectionStart, selectionEnd).coerceIn(0, editable.length)
            val end = if (selectionStart < 0 || selectionEnd < 0) editable.length
                else maxOf(selectionStart, selectionEnd).coerceIn(0, editable.length)
            editable.replace(start, end, value)
            queryInput.setSelection((start + value.length).coerceAtMost(editable.length))
        }
        queryInput.requestFocus()
    }

    private fun insertSelectedWebText() {
        if (destroyed) return
        searchWebView.evaluateJavascript(
            "window.getSelection ? window.getSelection().toString() : ''",
        ) { encodedResult ->
            if (destroyed) return@evaluateJavascript
            val selectedText = runCatching {
                encodedResult?.let { JSONArray("[$it]").getString(0) }
            }.getOrNull()
            if (selectedText.isNullOrBlank()) {
                Toast.makeText(
                    context,
                    when {
                        assistant != null -> if (isArabic) "حدّد نصًا من الإجابة أولًا." else "Select text in the answer first."
                        else -> if (isArabic) "حدّد نصًا من نتائج البحث أولًا." else "Select text in the results first."
                    },
                    Toast.LENGTH_SHORT,
                ).show()
                return@evaluateJavascript
            }
            onInsertSelectedText(selectedText)
        }
    }

    fun textBeforeCursor(): String {
        val text = queryInput.text?.toString().orEmpty()
        val start = queryInput.selectionStart
        val end = queryInput.selectionEnd
        if (start < 0 || end < 0 || start != end) return ""
        return text.substring(0, start.coerceIn(0, text.length))
    }

    fun undoCursorText(): Pair<String, String>? {
        val text = queryInput.text?.toString().orEmpty()
        val start = queryInput.selectionStart
        val end = queryInput.selectionEnd
        if (start < 0 || end < 0 || start != end) return null
        val cursor = start.coerceIn(0, text.length)
        return text.substring(0, cursor) to text.substring(cursor)
    }

    fun replacePinyinToneAtCursor(tone: String): Boolean {
        if (destroyed) return false
        val editable = queryInput.text
        val replacement = replacePinyinToneAtCursor(
            editable.toString(), queryInput.selectionStart, queryInput.selectionEnd, tone,
        ) ?: return false
        updateQuery {
            editable.replace(0, editable.length, replacement.text)
            queryInput.setSelection(replacement.cursorPosition.coerceIn(0, editable.length))
        }
        queryInput.requestFocus()
        return true
    }

    fun deleteBackward(): String? {
        if (destroyed) return null
        var deletedText: String? = null
        updateQuery {
            val editable = queryInput.text
            val selectionStart = queryInput.selectionStart
            val selectionEnd = queryInput.selectionEnd
            val start = if (selectionStart < 0 || selectionEnd < 0) editable.length
                else minOf(selectionStart, selectionEnd).coerceIn(0, editable.length)
            val end = if (selectionStart < 0 || selectionEnd < 0) editable.length
                else maxOf(selectionStart, selectionEnd).coerceIn(0, editable.length)
            if (start != end) {
                deletedText = editable.substring(start, end)
                editable.delete(start, end)
                queryInput.setSelection(start)
            } else if (start > 0) {
                val previous = Character.offsetByCodePoints(editable, start, -1)
                deletedText = editable.substring(previous, start)
                editable.delete(previous, start)
                queryInput.setSelection(previous)
            }
        }
        queryInput.requestFocus()
        return deletedText
    }

    fun clearQuery() {
        if (destroyed) return
        updateQuery {
            queryInput.text?.clear()
            queryInput.setSelection(0)
        }
        queryInput.requestFocus()
    }

    fun setQuery(value: String) {
        if (destroyed) return
        updateQuery {
            queryInput.setText(value)
            queryInput.setSelection(queryInput.text.length)
        }
        queryInput.requestFocus()
    }

    fun replaceCurrentWordWithSuggestion(suggestion: String) {
        if (destroyed || suggestion.isEmpty()) return
        val editable = queryInput.text
        val text = editable.toString()
        val range = googleSearchSuggestionRange(
            textLength = text.length,
            selectionStart = queryInput.selectionStart,
            selectionEnd = queryInput.selectionEnd,
            composingStart = android.view.inputmethod.BaseInputConnection.getComposingSpanStart(editable),
            composingEnd = android.view.inputmethod.BaseInputConnection.getComposingSpanEnd(editable),
        )
        val replacement = replaceGoogleSearchSuggestionAtCursor(text, range.first, range.second, suggestion)
        updateQuery {
            editable.replace(replacement.replaceStart, replacement.replaceEnd, replacement.insertedText)
            queryInput.setSelection(replacement.cursor.coerceIn(0, editable.length))
        }
        queryInput.requestFocus()
    }

    private fun updateQuery(block: () -> Unit) {
        suppressQueryChangeDispatch = true
        try {
            block()
        } finally {
            suppressQueryChangeDispatch = false
        }
        dispatchQueryChanged()
    }

    private fun dispatchQueryChanged() {
        if (destroyed) return
        val text = queryInput.text?.toString().orEmpty()
        val start = queryInput.selectionStart.takeIf { it in 0..text.length } ?: text.length
        val end = queryInput.selectionEnd.takeIf { it in 0..text.length } ?: start
        onQueryChanged(text, start, end)
    }

    fun submitSearch() {
        if (destroyed) return
        val query = queryInput.text.toString().trim()
        if (query.isEmpty()) return
        assistant?.let {
            askAssistant(it, query)
            return
        }
        val url = GoogleSearchUrlPolicy.searchUrl(initialUrl, query)
        if (shouldBlockNavigation(Uri.parse(url))) return
        searchRequestToken++
        activeSearchUri = Uri.parse(url)
        resultsReady = false
        hasSubmittedSearch = true
        searchWebView.stopLoading()
        setKeyboardVisible(false)
        searchWebView.loadUrl(url)
        onSearchSubmitted()
    }

    private fun askAssistant(target: SmartAssistant, question: String) {
        val token = ++searchRequestToken
        hasSubmittedSearch = true
        resultsReady = true
        assistantNote = null
        googleSignInRestrictionShown = false
        signInDemanded = false
        applyInfoNote()
        setKeyboardVisible(false)
        if (geminiFallbackActive) {
            showGeminiFallback(question)
            onSearchSubmitted()
            return
        }
        // A follow-up question goes into the open conversation; otherwise the page is loaded.
        val followUp = conversationStarted && target.owns(searchWebView.url)
        if (!followUp) {
            conversationStarted = false
            awaitingNewDocument = true
            searchWebView.stopLoading()
            searchWebView.loadUrl(target.pageUrl(question))
        }
        onSearchSubmitted()
        searchWebView.requestFocus()
        pollAssistant(target, question, token, fresh = !followUp, attempt = 0, verifying = false)
    }

    private fun pollAssistant(
        target: SmartAssistant,
        question: String,
        token: Int,
        fresh: Boolean,
        attempt: Int,
        verifying: Boolean,
        round: Int = 1,
    ) {
        searchWebView.postDelayed({
            if (destroyed || token != searchRequestToken) return@postDelayed
            if (signInDemanded) {
                onAssistantUnavailable(target, question)
                return@postDelayed
            }
            val step = { result: String ->
                when (SmartAssistantSendPolicy.next(result, attempt, verifying, round)) {
                    SmartAssistantNext.FILL -> pollAssistant(target, question, token, fresh, attempt + 1, false, round)
                    SmartAssistantNext.VERIFY ->
                        pollAssistant(target, question, token, fresh, if (verifying) attempt + 1 else 0, true, round)
                    SmartAssistantNext.RETRY -> pollAssistant(target, question, token, fresh, 0, false, round + 1)
                    SmartAssistantNext.SENT -> {
                        conversationStarted = true
                        clearSentQuestion(question)
                        searchWebView.evaluateJavascript(SmartAssistantScript.focusAnswer(), null)
                    }
                    SmartAssistantNext.PRESS_SEND -> {
                        conversationStarted = true
                        showAssistantNote(if (isArabic) "اضغط زر الإرسال داخل الصفحة." else "Press the send button on the page.")
                    }
                    SmartAssistantNext.UNAVAILABLE -> onAssistantUnavailable(target, question)
                }
            }
            // Never type into another site or into the page that is being replaced.
            if (awaitingNewDocument || !target.owns(searchWebView.url)) {
                step("wait")
                return@postDelayed
            }
            val script = SmartAssistantScript.send(question, fresh && target.fillsFromAddress, round, verifying)
            searchWebView.evaluateJavascript(script) { encoded ->
                if (destroyed || token != searchRequestToken) return@evaluateJavascript
                step(encoded.orEmpty().trim('"'))
            }
        }, SmartAssistantSendPolicy.POLL_MILLIS)
    }

    private fun onAssistantUnavailable(target: SmartAssistant, question: String) {
        if (target == SmartAssistant.GEMINI) {
            geminiFallbackActive = true
            showGeminiFallback(question)
        } else {
            showAssistantNote(
                if (isArabic) "تعذّر إرسال السؤال. أكمل ما تطلبه الصفحة ثم اسأل مجدداً."
                else "Couldn't send. Finish what the page asks, then ask again.",
            )
        }
    }

    private fun showGeminiFallback(question: String) {
        showAssistantNote(
            if (isArabic) "تعذّر فتح Gemini، فهذه إجابة الذكاء الاصطناعي من جوجل."
            else "Gemini didn't open, so this is Google's AI answer.",
        )
        searchWebView.stopLoading()
        searchWebView.loadUrl(SmartAssistant.geminiFallbackUrl(question))
        clearSentQuestion(question)
    }

    private fun showAssistantNote(message: String) {
        assistantNote = message
        applyInfoNote()
    }

    /** Empties the box for the next question unless the user already started typing another. */
    private fun clearSentQuestion(question: String) {
        if (queryInput.text?.toString()?.trim() != question) return
        updateQuery { queryInput.text?.clear() }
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
