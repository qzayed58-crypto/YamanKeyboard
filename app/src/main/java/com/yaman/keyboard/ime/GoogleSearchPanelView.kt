package com.yaman.keyboard.ime

import android.content.Context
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
import android.widget.LinearLayout
import android.widget.TextView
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
    private val onSearchInputActivated: () -> Unit = {},
    private val onSearchInputBlurred: () -> Unit = {},
    private val onSearchSubmitted: () -> Unit = {},
    private val onKeyboardVisibilityToggle: (Boolean) -> Unit = {},
    private val onAiModeSelected: () -> Unit = {},
) : FrameLayout(context) {
    private var destroyed = false
    private var keyboardVisible = false
    private var googleSignInRestrictionShown = false
    private val queryInput: EditText
    private val searchWebView: WebView
    private val infoNote: TextView
    private val keyboardToggleButton: TextView
    private val returnButton: TextView
    private val searchButton: TextView
    private val aiButton: TextView
    private lateinit var columnLayout: LinearLayout
    private lateinit var topBarLayout: LinearLayout

    internal val queryTextForTesting: String get() = queryInput.text?.toString().orEmpty()
    internal val queryInputForTesting: EditText get() = queryInput
    internal val webViewForTesting: WebView get() = searchWebView
    internal val keyboardToggleButtonForTesting: TextView get() = keyboardToggleButton
    internal val infoNoteForTesting: TextView get() = infoNote
    internal val searchButtonForTesting: TextView get() = searchButton
    internal val returnButtonForTesting: TextView get() = returnButton
    internal val aiButtonForTesting: TextView get() = aiButton

    private val isArabic: Boolean
        get() {
            val language = context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
                .getString("app_language", "ar") ?: "ar"
            return language == "ar" || (language == "system" &&
                (resources.configuration.locales[0]?.language ?: "en").startsWith("ar"))
        }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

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
        columnLayout.addView(topBarLayout, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(44)))

        returnButton = TextView(context).apply {
            text = "⌨"
            textSize = 22f
            gravity = Gravity.CENTER
            contentDescription = if (isArabic) "العودة إلى الكتابة" else "Return to typing"
            isClickable = true
            isFocusable = true
            setTextColor(Color.rgb(32, 33, 36))
            background = outlinedBackground()
            setOnClickListener { onReturnToKeyboard() }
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
            setOnFocusChangeListener { _, focused ->
                if (focused) onSearchInputActivated() else onSearchInputBlurred()
            }
            setOnClickListener { onSearchInputActivated() }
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

        aiButton = TextView(context).apply {
            text = "AI"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            contentDescription = if (isArabic) "الانتقال إلى الذكاء الاصطناعي" else "Switch to AI"
            isClickable = true
            isFocusable = true
            setTextColor(Color.rgb(32, 33, 36))
            background = roundedBackground(Color.WHITE, dp(8)).apply {
                setStroke(dp(1), Color.rgb(218, 220, 224))
            }
            setOnClickListener { onAiModeSelected() }
        }
        topBarLayout.addView(aiButton, LinearLayout.LayoutParams(dp(38), dp(38)).apply {
            if (isArabic) setMargins(dp(4), 0, 0, 0) else setMargins(0, 0, dp(4), 0)
        })

        infoNote = TextView(context).apply {
            text = if (isArabic) {
                "تسجيل Chrome لا ينتقل؛ Google قد يمنع الدخول داخل WebView."
            } else {
                "Chrome login stays separate; Google may block WebView sign-in."
            }
            textSize = 10f
            gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            contentDescription = text
            setTextColor(Color.rgb(95, 99, 104))
            setPadding(dp(5), 0, dp(5), 0)
        }
        columnLayout.addView(infoNote, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(20)))

        searchWebView = WebView(context).apply {
            setBackgroundColor(Color.WHITE)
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
            }
        }
        // WebView's cookie store belongs to this app and is intentionally not copied from Chrome.
        CookieManager.getInstance().setAcceptCookie(true)
        columnLayout.addView(searchWebView, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        val homeUrl = GoogleSearchUrlPolicy.searchUrl(initialUrl, "")
        if (!shouldBlockNavigation(Uri.parse(homeUrl))) searchWebView.loadUrl(homeUrl)

        keyboardToggleButton = TextView(context).apply {
            text = "⌃"
            textSize = 17f
            gravity = Gravity.CENTER
            contentDescription = if (isArabic) "إظهار لوحة المفاتيح" else "Show keyboard"
            isClickable = true
            isFocusable = false
            setTextColor(Color.rgb(32, 33, 36))
            background = outlinedBackground()
            setOnClickListener { onKeyboardVisibilityToggle(!keyboardVisible) }
        }
        addView(keyboardToggleButton, LayoutParams(dp(34), dp(28), Gravity.BOTTOM or Gravity.RIGHT).apply {
            rightMargin = dp(7)
            bottomMargin = dp(4)
        })
    }

    fun setKeyboardVisible(visible: Boolean) {
        if (destroyed) return
        keyboardVisible = visible
        keyboardToggleButton.text = if (visible) "⌄" else "⌃"
        keyboardToggleButton.contentDescription = if (visible) {
            if (isArabic) "إخفاء لوحة المفاتيح" else "Hide keyboard"
        } else {
            if (isArabic) "إظهار لوحة المفاتيح" else "Show keyboard"
        }
    }

    fun refreshLanguage() {
        val rtl = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        layoutDirection = rtl
        columnLayout.layoutDirection = rtl
        topBarLayout.layoutDirection = rtl
        queryInput.hint = if (isArabic) "ابحث أو أدخل نصاً" else "Search or enter text"
        queryInput.gravity = (if (isArabic) Gravity.RIGHT else Gravity.LEFT) or Gravity.CENTER_VERTICAL
        queryInput.layoutDirection = rtl
        returnButton.contentDescription = if (isArabic) "العودة إلى الكتابة" else "Return to typing"
        searchButton.text = if (isArabic) "بحث" else "Go"
        searchButton.contentDescription = if (isArabic) "بحث داخل لوحة Yaman" else "Search inside Yaman"
        aiButton.contentDescription = if (isArabic) "الانتقال إلى الذكاء الاصطناعي" else "Switch to AI"
        infoNote.text = if (googleSignInRestrictionShown) {
            if (isArabic) "Google يمنع تدفق OAuth داخل WebView؛ سجّل الدخول عبر Chrome خارج اللوحة."
            else "Google blocks OAuth in WebView; sign in through Chrome outside the panel."
        } else if (isArabic) {
            "تسجيل Chrome لا ينتقل؛ Google قد يمنع الدخول داخل WebView."
        } else {
            "Chrome login stays separate; Google may block WebView sign-in."
        }
        infoNote.gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
        infoNote.textAlignment = if (isArabic) View.TEXT_ALIGNMENT_VIEW_END else View.TEXT_ALIGNMENT_VIEW_START
        infoNote.contentDescription = infoNote.text
        keyboardToggleButton.contentDescription = if (keyboardVisible) {
            if (isArabic) "إخفاء لوحة المفاتيح" else "Hide keyboard"
        } else {
            if (isArabic) "إظهار لوحة المفاتيح" else "Show keyboard"
        }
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
            "Google يمنع تدفق OAuth داخل WebView؛ سجّل الدخول عبر Chrome خارج اللوحة."
        } else {
            "Google blocks OAuth in WebView; sign in through Chrome outside the panel."
        }
        infoNote.contentDescription = infoNote.text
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
        onSearchInputActivated()
    }

    fun setQuery(value: String) {
        if (destroyed) return
        queryInput.setText(value)
        queryInput.setSelection(queryInput.text.length)
        queryInput.requestFocus()
        onSearchInputActivated()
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
        onSearchInputActivated()
    }

    fun submitSearch() {
        if (destroyed) return
        val url = GoogleSearchUrlPolicy.searchUrl(initialUrl, queryInput.text.toString().trim())
        onSearchSubmitted()
        if (shouldBlockNavigation(Uri.parse(url))) return
        searchWebView.loadUrl(url)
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
