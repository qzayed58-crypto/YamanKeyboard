package com.yaman.keyboard.ime

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/** State used by the input method while Google is shown inside its own keyboard window. */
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

/** Google Search hosted inside the keyboard area, with the keyboard itself kept below it. */
internal class GoogleSearchPanelView(
    context: Context,
    private val onReturnToKeyboard: () -> Unit,
    private val initialUrl: String = GOOGLE_HOME_URL,
    private val loadTimeoutMs: Long = LOAD_TIMEOUT_MS,
) : FrameLayout(context) {
    private val handler = Handler(Looper.getMainLooper())
    private var destroyed = false
    @Volatile private var loading = false
    @Volatile private var loadFailed = false
    @Volatile private var loadTimedOut = false
    private val webView: WebView
    private val queryInput: EditText
    private lateinit var progress: ProgressBar
    private lateinit var errorMessage: TextView
    private lateinit var loadTimeout: Runnable
    internal val isLoadingForTesting: Boolean get() = loading
    internal val hasLoadFailedForTesting: Boolean get() = loadFailed
    internal val didLoadTimeoutFireForTesting: Boolean get() = loadTimedOut
    internal val queryTextForTesting: String get() = queryInput.text?.toString().orEmpty()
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
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }
        addView(column, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(6), dp(3), dp(6), dp(3))
        }
        column.addView(topBar, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(54)))

        queryInput = EditText(context).apply {
            textSize = 15f
            typeface = Typeface.DEFAULT
            setTextColor(Color.rgb(32, 33, 36))
            setHintTextColor(Color.rgb(95, 99, 104))
            hint = if (isArabic) "بحث Google" else "Search Google"
            gravity = (if (isArabic) Gravity.RIGHT else Gravity.LEFT) or Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(14), 0, dp(14), 0)
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            showSoftInputOnFocus = false
            isFocusable = true
            isFocusableInTouchMode = true
            background = GradientDrawable().apply {
                setColor(Color.rgb(241, 243, 244))
                cornerRadius = dp(24).toFloat()
            }
            setOnEditorActionListener { _, actionId, event ->
                val enterPressed = event?.keyCode == android.view.KeyEvent.KEYCODE_ENTER
                if (actionId == EditorInfo.IME_ACTION_SEARCH || enterPressed) {
                    submitSearch()
                    true
                } else false
            }
        }
        val returnButton = TextView(context).apply {
            text = "⌨"
            textSize = 22f
            gravity = Gravity.CENTER
            contentDescription = if (isArabic) "الرجوع إلى لوحة المفاتيح" else "Return to keyboard"
            isClickable = true
            isFocusable = true
            setTextColor(Color.rgb(32, 33, 36))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.rgb(218, 220, 224))
            }
            setOnClickListener { onReturnToKeyboard() }
        }
        topBar.addView(returnButton, LinearLayout.LayoutParams(dp(46), dp(46)))
        topBar.addView(queryInput, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
            if (isArabic) setMargins(0, 0, dp(6), 0) else setMargins(dp(6), 0, 0, 0)
        })

        val pageFrame = FrameLayout(context).apply { setBackgroundColor(Color.WHITE) }
        column.addView(pageFrame, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        webView = WebView(context).apply {
            setBackgroundColor(Color.WHITE)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) settings.safeBrowsingEnabled = true
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    this@GoogleSearchPanelView.progress.progress = newProgress.coerceIn(0, 100)
                    if (newProgress >= 100 && !loading) this@GoogleSearchPanelView.progress.visibility = View.GONE
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    this@GoogleSearchPanelView.onNavigationStarted()
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    loading = false
                    handler.removeCallbacks(loadTimeout)
                    this@GoogleSearchPanelView.progress.visibility = View.GONE
                    if (!loadFailed) this@GoogleSearchPanelView.errorMessage.visibility = View.GONE
                }

                @Suppress("DEPRECATION")
                override fun onReceivedError(view: WebView?, errorCode: Int, description: String?, failingUrl: String?) {
                    if (failingUrl == null || failingUrl == view?.url) showLoadError()
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: android.webkit.WebResourceRequest?,
                    error: android.webkit.WebResourceError?,
                ) {
                    if (request?.isForMainFrame != false) showLoadError()
                }

                override fun onReceivedHttpError(
                    view: WebView?,
                    request: android.webkit.WebResourceRequest?,
                    errorResponse: android.webkit.WebResourceResponse?,
                ) {
                    if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 0) >= 400) showLoadError()
                }
            }
        }
        pageFrame.addView(webView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
        }
        pageFrame.addView(progress, LayoutParams(LayoutParams.MATCH_PARENT, dp(3), Gravity.TOP))

        errorMessage = TextView(context).apply {
            text = if (isArabic) "تعذّر تحميل صفحة Google. تحقق من الاتصال ثم أعد البحث." else "Google could not load. Check the connection, then search again."
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(95, 99, 104))
            setPadding(dp(16), dp(8), dp(16), dp(8))
            visibility = View.GONE
        }
        pageFrame.addView(errorMessage, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        loadTimeout = Runnable {
            if (loading && !destroyed) {
                loadTimedOut = true
                showLoadError()
            }
        }

        CookieManager.getInstance().setAcceptCookie(true)
        startLoading(initialUrl)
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

    fun setQuery(value: String) {
        if (destroyed) return
        queryInput.setText(value)
        queryInput.setSelection(queryInput.text.length)
        queryInput.requestFocus()
    }

    private fun startLoading(url: String) {
        if (destroyed) return
        loading = true
        loadFailed = false
        loadTimedOut = false
        errorMessage.visibility = View.GONE
        progress.progress = 0
        progress.visibility = View.VISIBLE
        handler.removeCallbacks(loadTimeout)
        handler.postDelayed(loadTimeout, loadTimeoutMs.coerceAtLeast(1L))
        webView.loadUrl(url)
    }

    private fun onNavigationStarted() {
        loading = true
        loadFailed = false
        loadTimedOut = false
        errorMessage.visibility = View.GONE
        progress.progress = 0
        progress.visibility = View.VISIBLE
        handler.removeCallbacks(loadTimeout)
        handler.postDelayed(loadTimeout, loadTimeoutMs.coerceAtLeast(1L))
    }

    fun submitSearch() {
        if (destroyed) return
        val query = queryInput.text.toString().trim()
        val url = if (query.isBlank()) GOOGLE_HOME_URL else "$GOOGLE_SEARCH_URL${URLEncoder.encode(query, StandardCharsets.UTF_8.name())}"
        startLoading(url)
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        loading = false
        handler.removeCallbacks(loadTimeout)
        webView.stopLoading()
        webView.setWebViewClient(WebViewClient())
        webView.setWebChromeClient(null)
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
    }

    private fun showLoadError() {
        if (destroyed || !loading) return
        loading = false
        loadFailed = true
        handler.removeCallbacks(loadTimeout)
        progress.visibility = View.GONE
        errorMessage.visibility = View.VISIBLE
        webView.stopLoading()
    }

    companion object {
        private const val LOAD_TIMEOUT_MS = 25_000L
        private const val GOOGLE_HOME_URL = "https://www.google.com/"
        private const val GOOGLE_SEARCH_URL = "https://www.google.com/search?q="
    }
}
