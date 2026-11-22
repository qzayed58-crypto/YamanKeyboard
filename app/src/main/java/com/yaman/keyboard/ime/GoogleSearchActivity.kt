package com.yaman.keyboard.ime

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputConnection
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONTokener

/** A short-lived bridge to the editor that was active before Google Search opened. */
internal object GoogleSearchSession {
    @Volatile var active: Boolean = false
        private set
    @Volatile private var hostInputConnection: InputConnection? = null

    fun begin(connection: InputConnection?) {
        hostInputConnection = connection
        active = true
    }

    fun end() {
        active = false
        hostInputConnection = null
    }

    fun insertSelectedText(text: String): Boolean {
        val connection = hostInputConnection ?: return false
        return runCatching { connection.commitText(text, 1) }.getOrDefault(false)
    }
}

/** Displays Google's regular mobile search page directly; it does not call a search API. */
class GoogleSearchActivity : Activity() {
    private lateinit var webView: WebView
    private lateinit var insertButton: TextView
    private var pendingSelectedText = ""
    private val density get() = resources.displayMetrics.density
    private fun dp(value: Int) = (value * density + 0.5f).toInt()
    private val isArabic: Boolean
        get() {
            val appLanguage = getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
                .getString("app_language", "ar") ?: "ar"
            return appLanguage == "ar" || (appLanguage == "system" &&
                (resources.configuration.locales[0]?.language ?: "en").startsWith("ar"))
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.WHITE
        window.navigationBarColor = Color.WHITE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        val frame = FrameLayout(this).apply {
            setBackgroundColor(Color.WHITE)
            layoutDirection = View.LAYOUT_DIRECTION_LOCALE
        }
        webView = WebView(this).apply {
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
            webChromeClient = WebChromeClient()
            webViewClient = WebViewClient()
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_UP) scheduleSelectionCheck()
                false
            }
        }
        CookieManager.getInstance().setAcceptCookie(true)
        frame.addView(webView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val returnButton = TextView(this).apply {
            text = "⌨"
            textSize = 23f
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT
            contentDescription = if (isArabic) "الرجوع إلى لوحة المفاتيح" else "Return to keyboard"
            isClickable = true
            isFocusable = true
            setTextColor(Color.rgb(32, 33, 36))
            background = floatingButtonBackground()
            elevation = dp(4).toFloat()
            setOnClickListener { finishSearch() }
        }
        val corner = if (isArabic) Gravity.TOP or Gravity.RIGHT else Gravity.TOP or Gravity.LEFT
        frame.addView(returnButton, FrameLayout.LayoutParams(dp(48), dp(48), corner).apply {
            val margin = dp(12)
            if (isArabic) setMargins(0, margin, margin, 0) else setMargins(margin, margin, 0, 0)
        })

        insertButton = TextView(this).apply {
            text = if (isArabic) "إدراج" else "Insert"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            contentDescription = if (isArabic) "إدراج النص المحدد في خانة الكتابة" else "Insert selected text into the active field"
            visibility = View.GONE
            isClickable = true
            isFocusable = false
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.rgb(26, 115, 232))
                cornerRadius = dp(22).toFloat()
            }
            elevation = dp(4).toFloat()
            setPadding(dp(16), 0, dp(16), 0)
            setOnClickListener { insertCurrentSelection() }
        }
        val oppositeCorner = if (isArabic) Gravity.TOP or Gravity.LEFT else Gravity.TOP or Gravity.RIGHT
        frame.addView(insertButton, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44), oppositeCorner).apply {
            val margin = dp(14)
            if (isArabic) setMargins(margin, margin, 0, 0) else setMargins(0, margin, margin, 0)
        })

        setContentView(frame)
        if (savedInstanceState != null) {
            if (webView.restoreState(savedInstanceState) == null) webView.loadUrl(GOOGLE_HOME_URL)
        } else {
            webView.loadUrl(GOOGLE_HOME_URL)
        }
    }

    private fun floatingButtonBackground() = GradientDrawable().apply {
        setColor(Color.WHITE)
        cornerRadius = dp(24).toFloat()
        setStroke(dp(1), Color.rgb(218, 220, 224))
    }

    private fun scheduleSelectionCheck() {
        webView.postDelayed({
            readSelectedText { selected ->
                pendingSelectedText = selected
                insertButton.visibility = if (selected.isNotBlank()) View.VISIBLE else View.GONE
            }
        }, 350L)
    }

    private fun readSelectedText(onRead: (String) -> Unit) {
        webView.evaluateJavascript("(function(){return window.getSelection ? window.getSelection().toString() : '';})()") { result ->
            val text = runCatching { JSONTokener(result ?: "\"\"").nextValue() as? String }.getOrNull().orEmpty()
            onRead(text)
        }
    }

    private fun insertCurrentSelection() {
        val selected = pendingSelectedText
        if (selected.isBlank()) {
            insertButton.visibility = View.GONE
            return
        }
        val inserted = GoogleSearchSession.insertSelectedText(selected)
        val message = when {
            inserted -> if (isArabic) "تم إدراج النص المحدد" else "Selected text inserted"
            else -> if (isArabic) "تعذّر الوصول إلى خانة الكتابة الأصلية" else "The original input field is no longer available"
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        if (inserted) {
            pendingSelectedText = ""
            insertButton.visibility = View.GONE
        }
    }

    private fun finishSearch() {
        GoogleSearchSession.end()
        finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        webView.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Use the in-page return button to close Google Search")
    override fun onBackPressed() {
        finishSearch()
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.setOnTouchListener(null)
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.destroy()
        }
        if (isFinishing) GoogleSearchSession.end()
        super.onDestroy()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !isFinishing) finishSearch()
    }

    companion object {
        private const val GOOGLE_HOME_URL = "https://www.google.com/"

        fun launch(context: Context) {
            context.startActivity(Intent(context, GoogleSearchActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
