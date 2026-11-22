package com.yaman.keyboard.ime

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Search-panel state remains active while a full-screen external browser is open. */
internal object GoogleSearchSession {
    @Volatile var active: Boolean = false
        private set
    @Volatile var externalBrowserPending: Boolean = false
        private set

    fun begin() {
        active = true
        externalBrowserPending = false
    }

    fun markExternalBrowserPending() {
        if (active) externalBrowserPending = true
    }

    fun externalBrowserLaunchFailed() {
        externalBrowserPending = false
    }

    fun resumedFromExternalBrowser() {
        externalBrowserPending = false
    }

    fun isExternalChromeInput(editorPackageName: String?): Boolean =
        active && externalBrowserPending && editorPackageName == GoogleSearchUrlPolicy.CHROME_PACKAGE

    fun end() {
        active = false
        externalBrowserPending = false
    }
}

/** Search launcher shown above Yaman's keyboard; web pages and sign-in run in Chrome. */
internal class GoogleSearchPanelView(
    context: Context,
    private val onReturnToKeyboard: () -> Unit,
    private val initialUrl: String = GoogleSearchUrlPolicy.DEFAULT_URL,
    private val onSearchInputActivated: () -> Unit = {},
    private val onSearchInputBlurred: () -> Unit = {},
    private val onSearchSubmitted: () -> Unit = {},
    private val onOpenInChrome: (String) -> Unit = {},
) : FrameLayout(context) {
    private var destroyed = false
    private val queryInput: EditText

    internal val queryTextForTesting: String get() = queryInput.text?.toString().orEmpty()
    internal val queryInputForTesting: EditText get() = queryInput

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
            gravity = Gravity.TOP
            setBackgroundColor(Color.WHITE)
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(6), dp(3), dp(6), dp(3))
        }
        addView(column, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }
        column.addView(topBar, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(48)))

        val returnButton = TextView(context).apply {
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
        topBar.addView(returnButton, LinearLayout.LayoutParams(dp(44), dp(42)))

        queryInput = EditText(context).apply {
            textSize = 15f
            typeface = Typeface.DEFAULT
            setTextColor(Color.rgb(32, 33, 36))
            setHintTextColor(Color.rgb(95, 99, 104))
            hint = if (isArabic) "ابحث أو أدخل نصاً" else "Search or enter text"
            gravity = (if (isArabic) Gravity.RIGHT else Gravity.LEFT) or Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(14), 0, dp(14), 0)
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
        topBar.addView(queryInput, LinearLayout.LayoutParams(0, dp(42), 1f).apply {
            if (isArabic) setMargins(0, 0, dp(6), 0) else setMargins(dp(6), 0, 0, 0)
        })

        val openButton = TextView(context).apply {
            text = if (isArabic) "فتح البحث في Chrome" else "Open search in Chrome"
            textSize = 13f
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setTextColor(Color.WHITE)
            background = roundedBackground(Color.rgb(26, 115, 232), dp(18))
            setOnClickListener { submitSearch() }
        }
        column.addView(openButton, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(30)).apply {
            setMargins(dp(4), dp(2), dp(4), 0)
        })

        val note = TextView(context).apply {
            text = if (isArabic) {
                "يفتح البحث في Chrome بملء الشاشة. سجّل الدخول هناك مرة واحدة ليبقى محفوظاً في Chrome."
            } else {
                "Search opens full-screen in Chrome. Sign in there once to keep your login saved in Chrome."
            }
            textSize = 11f
            gravity = Gravity.CENTER
            maxLines = 2
            setTextColor(Color.rgb(95, 99, 104))
            setPadding(dp(8), dp(2), dp(8), dp(2))
        }
        column.addView(note, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(32)))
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

    fun setQuery(value: String) {
        if (destroyed) return
        queryInput.setText(value)
        queryInput.setSelection(queryInput.text.length)
        queryInput.requestFocus()
        onSearchInputActivated()
    }

    fun submitSearch() {
        if (destroyed) return
        val url = GoogleSearchUrlPolicy.searchUrl(initialUrl, queryInput.text.toString().trim())
        // Hide only Yaman's key grid; the search field remains present and keeps its query.
        onSearchSubmitted()
        onOpenInChrome(url)
    }

    fun destroy() {
        destroyed = true
    }
}
