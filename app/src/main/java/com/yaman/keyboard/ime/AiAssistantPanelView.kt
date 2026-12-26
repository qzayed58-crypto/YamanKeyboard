package com.yaman.keyboard.ime

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.yaman.keyboard.ai.AiAnswerStyle

/** In-keyboard AI panel; prompts and answers remain in memory and are never added to typing history. */
internal class AiAssistantPanelView(
    context: Context,
    private val onReturnToKeyboard: () -> Unit,
    private val onDictatePrompt: () -> Unit,
    private val onPromptInputActivated: () -> Unit,
    private val onPromptChanged: (String) -> Unit,
    private val onSubmit: (String, AiAnswerStyle, Int?) -> Unit,
    private val onPreferenceChanged: (AiAnswerStyle, Int?, String, Boolean) -> Unit,
    private val onCopy: (String) -> Unit,
    private val onPaste: (String) -> Unit,
    private val onKeyboardVisibilityToggle: (Boolean) -> Unit,
) : FrameLayout(context) {
    private val promptInput: EditText
    private val answerText: TextView
    private val statusText: TextView
    private val keyboardToggleButton: TextView
    private val choiceButtons = linkedMapOf<AnswerChoice, TextView>()
    private var answer = ""
    private var searchEntryPointHtml = ""
    private var status = ""
    private var style = AiAnswerStyle.AUTO
    private var wordLimit: Int? = null
    private var keyboardVisible = true
    private var requestInFlight = false
    private var isArabic = true
    private var answerIsArabic = true
    private var textColor = Color.BLACK
    private var mutedColor = Color.DKGRAY
    private var panelColor = Color.WHITE
    private var keyColor = Color.WHITE
    private var accent = Color.BLUE
    private val answerScroll: ScrollView
    private val groundingAttributionView: WebView
    private val answerActions: LinearLayout
    private val copyButton: TextView
    private val pasteButton: TextView
    private val returnButton: TextView
    private val sendButton: TextView
    private val dictatePromptButton: ImageView

    internal val promptInputForTesting: EditText get() = promptInput
    internal val answerTextForTesting: TextView get() = answerText
    internal val copyButtonForTesting: TextView get() = copyButton
    internal val pasteButtonForTesting: TextView get() = pasteButton
    internal val keyboardToggleButtonForTesting: TextView get() = keyboardToggleButton
    internal val sendButtonForTesting: TextView get() = sendButton
    internal val dictatePromptButtonForTesting: ImageView get() = dictatePromptButton
    internal val answerChoiceLabelsForTesting: List<String> get() = choiceButtons.values.map { it.text.toString() }
    internal fun answerChoiceForTesting(label: String): TextView? = choiceButtons.values.firstOrNull { it.text.toString() == label }
    internal val answerScrollForTesting: ScrollView get() = answerScroll

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    init {
        isArabic = languageIsArabic(context)
        val initialColors = KeyboardThemes.resolve(context, currentTheme(context))
        panelColor = initialColors.background
        keyColor = initialColors.key
        textColor = initialColors.text
        accent = initialColors.accent
        mutedColor = if (isLightColor(textColor)) Color.parseColor("#A6AAB8") else Color.parseColor("#5B6070")
        setBackgroundColor(panelColor)

        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP
            layoutDirection = direction()
            setPadding(dp(6), dp(3), dp(6), dp(3))
            setBackgroundColor(panelColor)
        }
        addView(column, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = direction()
        }
        column.addView(topBar, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(48)))

        returnButton = smallButton("⌨", label("إغلاق الذكاء الاصطناعي والعودة للكتابة", "Close AI and return to typing")) {
            onReturnToKeyboard()
        }
        topBar.addView(returnButton, LinearLayout.LayoutParams(dp(38), dp(38)))

        promptInput = EditText(context).apply {
            textSize = 14f
            typeface = if (isArabic) Typeface.DEFAULT else Typeface.DEFAULT_BOLD
            setTextColor(this@AiAssistantPanelView.textColor)
            setHintTextColor(mutedColor)
            hint = label("اكتب طلبك للذكاء الاصطناعي…", "Write a request for AI…")
            gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
            layoutDirection = direction()
            setPadding(dp(9), dp(3), dp(9), dp(3))
            minLines = 1
            maxLines = 2
            isSingleLine = false
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            textDirection = if (isArabic) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
            textAlignment = if (isArabic) View.TEXT_ALIGNMENT_VIEW_END else View.TEXT_ALIGNMENT_VIEW_START
            imeOptions = EditorInfo.IME_ACTION_SEND
            showSoftInputOnFocus = false
            isFocusable = true
            isFocusableInTouchMode = true
            background = roundedStroke(keyColor, 10, withAlpha(this@AiAssistantPanelView.accent, 150), dp(1))
            contentDescription = hint
            setOnFocusChangeListener { _, focused -> if (focused) onPromptInputActivated() }
            setOnClickListener { onPromptInputActivated() }
            setOnEditorActionListener { _, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_SEND || event?.keyCode == android.view.KeyEvent.KEYCODE_ENTER) {
                    submitCurrentPrompt()
                    true
                } else false
            }
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    onPromptChanged(s?.toString().orEmpty())
                }
                override fun afterTextChanged(s: android.text.Editable?) = Unit
            })
        }
        topBar.addView(promptInput, LinearLayout.LayoutParams(0, dp(42), 1f).apply {
            if (isArabic) setMargins(0, 0, dp(4), 0) else setMargins(dp(4), 0, dp(4), 0)
        })

        sendButton = smallButton("AI", label("إرسال الطلب إلى الذكاء الاصطناعي", "Send request to AI")) {
            submitCurrentPrompt()
        }.apply {
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            background = rounded(accent, 8)
            setTextColor(Color.WHITE)
        }
        topBar.addView(sendButton, LinearLayout.LayoutParams(dp(40), dp(38)).apply { setMargins(dp(2), 0, dp(2), 0) })
        dictatePromptButton = ImageView(context).apply {
            setImageResource(com.yaman.keyboard.R.drawable.ic_tool_microphone)
            imageTintList = ColorStateList.valueOf(textColor)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            contentDescription = label("إملاء طلب الذكاء الاصطناعي", "Dictate AI prompt")
            isClickable = true
            isFocusable = true
            isSoundEffectsEnabled = false
            background = outlinedBackground()
            setOnClickListener { onDictatePrompt() }
        }
        topBar.addView(dictatePromptButton, LinearLayout.LayoutParams(dp(38), dp(38)))

        val choicesRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = direction()
        }
        ANSWER_CHOICES.forEach { choice ->
            val button = TextView(context).apply {
                text = choiceLabel(choice)
                textSize = 9f
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                contentDescription = text
                setOnClickListener { chooseChoice(choice) }
            }
            choiceButtons[choice] = button
            choicesRow.addView(button, LinearLayout.LayoutParams(0, dp(27), 1f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            })
        }
        column.addView(choicesRow, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(29)))

        statusText = TextView(context).apply {
            textSize = 10f
            gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
            textAlignment = if (isArabic) View.TEXT_ALIGNMENT_VIEW_END else View.TEXT_ALIGNMENT_VIEW_START
            setTextColor(mutedColor)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(4), 0, dp(4), 0)
        }
        column.addView(statusText, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(22)))

        answerScroll = ScrollView(context).apply {
            isFillViewport = false
            isVerticalScrollBarEnabled = true
            background = null
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }
        answerText = TextView(context).apply {
            textSize = 14f
            gravity = if (isArabic) Gravity.RIGHT or Gravity.TOP else Gravity.LEFT or Gravity.TOP
            textAlignment = if (isArabic) View.TEXT_ALIGNMENT_VIEW_END else View.TEXT_ALIGNMENT_VIEW_START
            textDirection = if (isArabic) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
            setTextColor(textColor)
            typeface = if (answerIsArabic) Typeface.SERIF else Typeface.DEFAULT
            setPadding(dp(7), dp(48), dp(7), dp(4))
            setBackgroundColor(Color.TRANSPARENT)
            setTextIsSelectable(true)
            contentDescription = label("الإجابة", "Answer")
        }
        answerText.movementMethod = LinkMovementMethod.getInstance()
        groundingAttributionView = WebView(context).apply {
            setBackgroundColor(Color.TRANSPARENT)
            isFocusable = false
            isFocusableInTouchMode = false
            visibility = View.GONE
            settings.apply {
                javaScriptEnabled = false
                domStorageEnabled = false
                allowFileAccess = false
                allowContentAccess = false
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val uri = request?.url ?: return true
                    val host = uri.host.orEmpty().lowercase()
                    return uri.scheme != "https" || !(host == "google.com" || host.endsWith(".google.com") ||
                        host == "googleusercontent.com" || host.endsWith(".googleusercontent.com"))
                }
            }
        }
        val answerContent = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        answerContent.addView(answerText, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        answerContent.addView(groundingAttributionView, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(68)))
        answerScroll.addView(answerContent, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        val answerArea = FrameLayout(context).apply { layoutDirection = direction() }
        answerArea.addView(answerScroll, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        answerActions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = direction()
            setPadding(dp(4), dp(3), dp(4), dp(3))
            background = roundedStroke(panelColor, 10, withAlpha(accent, 160), dp(1))
            elevation = dp(3).toFloat()
        }
        copyButton = floatingAction(label("نسخ", "Copy"), label("نسخ الإجابة", "Copy answer"), keyColor, textColor, accent) {
            if (answer.isNotBlank()) onCopy(answer)
        }
        pasteButton = floatingAction(label("لصق", "Paste"), label("لصق الإجابة في موضع الكتابة", "Paste answer at the typing cursor"), accent, Color.WHITE, accent) {
            if (answer.isNotBlank()) onPaste(answer)
        }
        answerActions.addView(copyButton, LinearLayout.LayoutParams(dp(78), dp(36)).apply { setMargins(dp(3), 0, dp(3), 0) })
        answerActions.addView(pasteButton, LinearLayout.LayoutParams(dp(78), dp(36)).apply { setMargins(dp(3), 0, dp(3), 0) })
        answerArea.addView(answerActions, FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(44), Gravity.TOP or Gravity.END).apply {
            topMargin = dp(3)
            marginEnd = dp(3)
        })
        column.addView(answerArea, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply {
            setMargins(dp(2), dp(2), dp(2), dp(2))
        })

        keyboardToggleButton = TextView(context).apply {
            text = "⌄"
            textSize = 17f
            gravity = Gravity.CENTER
            contentDescription = label("إخفاء لوحة المفاتيح", "Hide keyboard")
            isClickable = true
            isFocusable = false
            setTextColor(textColor)
            background = outlinedBackground()
            setOnClickListener { onKeyboardVisibilityToggle(!keyboardVisible) }
        }
        addView(keyboardToggleButton, LayoutParams(dp(34), dp(28), Gravity.BOTTOM or Gravity.RIGHT).apply {
            rightMargin = dp(7)
            bottomMargin = dp(4)
        })
        refreshAnswer()
    }

    private fun choiceLabel(choice: AnswerChoice): String = when {
        choice.words != null -> choice.words.toString()
        choice.style == AiAnswerStyle.DETAILED -> label("مفصل", "Detailed")
        else -> label("تلقائي", "Auto")
    }

    private fun choiceDescription(choice: AnswerChoice): String = when {
        choice.words != null -> label("نحو ${choice.words} كلمة", "About ${choice.words} words")
        choice.style == AiAnswerStyle.DETAILED -> label("إجابة مفصلة بلا عدد كلمات محدد", "Detailed answer with no word-count target")
        else -> label("إجابة تلقائية بلا عدد كلمات محدد", "Natural answer with no word-count target")
    }

    private fun chooseChoice(choice: AnswerChoice) {
        if (choice.words != null) {
            chooseWordLimit(choice.words)
        } else {
            chooseStyle(choice.style)
        }
    }

    private fun chooseStyle(next: AiAnswerStyle) {
        if (style == next && wordLimit == null) return
        style = next
        wordLimit = null
        val shouldRegenerate = promptInput.text?.isNotBlank() == true && (answer.isNotBlank() || requestInFlight)
        val currentPrompt = promptInput.text?.toString().orEmpty()
        if (shouldRegenerate) {
            status = label("جارٍ إنشاء الإجابة بالنمط المحدد…", "Regenerating in the selected style…")
            refreshAnswer()
        }
        updateChoiceButtons()
        onPreferenceChanged(next, null, currentPrompt, shouldRegenerate)
    }

    private fun chooseWordLimit(next: Int) {
        if (next !in WORD_LIMITS || (wordLimit == next && style == AiAnswerStyle.AUTO)) return
        style = AiAnswerStyle.AUTO
        wordLimit = next
        val shouldRegenerate = promptInput.text?.isNotBlank() == true && (answer.isNotBlank() || requestInFlight)
        val currentPrompt = promptInput.text?.toString().orEmpty()
        if (shouldRegenerate) {
            status = label("جارٍ إنشاء الإجابة بالعدد المحدد…", "Regenerating with the selected length…")
            refreshAnswer()
        }
        updateChoiceButtons()
        onPreferenceChanged(AiAnswerStyle.AUTO, next, currentPrompt, shouldRegenerate)
    }

    private fun submitCurrentPrompt() {
        val prompt = promptInput.text?.toString().orEmpty().trim()
        if (prompt.isNotEmpty()) {
            if (keyboardVisible) {
                setKeyboardVisible(false)
                onKeyboardVisibilityToggle(false)
            }
            onSubmit(prompt, style, wordLimit)
        }
    }

    private fun smallButton(textValue: String, description: String, action: () -> Unit) = TextView(context).apply {
        text = textValue
        textSize = 21f
        gravity = Gravity.CENTER
        contentDescription = description
        isClickable = true
        isFocusable = true
        setTextColor(textColor)
        background = outlinedBackground()
        setOnClickListener { action() }
    }

    private fun floatingAction(
        textValue: String,
        description: String,
        fillColor: Int,
        foregroundColor: Int,
        strokeColor: Int,
        action: () -> Unit,
    ) = TextView(context).apply {
        text = textValue
        textSize = 12f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        contentDescription = description
        isClickable = true
        isFocusable = true
        setTextColor(foregroundColor)
        background = roundedStroke(fillColor, 8, withAlpha(strokeColor, 180), dp(1))
        setOnClickListener { action() }
    }

    private fun updateChoiceButtons() {
        choiceButtons.forEach { (item, button) ->
            val selected = if (item.words == null) {
                item.style == style && wordLimit == null
            } else {
                style == AiAnswerStyle.AUTO && item.words == wordLimit
            }
            button.text = choiceLabel(item)
            button.contentDescription = choiceDescription(item)
            button.setTextColor(if (selected) Color.WHITE else textColor)
            button.background = if (selected) rounded(accent, 8) else roundedStroke(keyColor, 8, withAlpha(textColor, 38), dp(1))
        }
    }

    private fun refreshLocalizedLabels() {
        returnButton.contentDescription = label("إغلاق الذكاء الاصطناعي والعودة للكتابة", "Close AI and return to typing")
        promptInput.hint = label("اكتب طلبك للذكاء الاصطناعي…", "Write a request for AI…")
        promptInput.contentDescription = promptInput.hint
        promptInput.textDirection = if (isArabic) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        promptInput.textAlignment = if (isArabic) View.TEXT_ALIGNMENT_VIEW_END else View.TEXT_ALIGNMENT_VIEW_START
        sendButton.contentDescription = label("إرسال الطلب إلى الذكاء الاصطناعي", "Send request to AI")
        dictatePromptButton.contentDescription = label("إملاء طلب الذكاء الاصطناعي", "Dictate AI prompt")
        copyButton.text = label("نسخ", "Copy")
        copyButton.contentDescription = label("نسخ الإجابة", "Copy answer")
        pasteButton.text = label("لصق", "Paste")
        pasteButton.contentDescription = label("لصق الإجابة في موضع الكتابة", "Paste answer at the typing cursor")
        answerText.contentDescription = label("الإجابة", "Answer")
        updateChoiceButtons()
    }

    private fun refreshAnswer() {
        answerText.text = answer
        if (answer.isNotBlank()) Linkify.addLinks(answerText, Linkify.WEB_URLS)
        answerText.setLinkTextColor(accent)
        answerText.textDirection = if (answerIsArabic) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        answerText.textAlignment = if (answerIsArabic) View.TEXT_ALIGNMENT_VIEW_END else View.TEXT_ALIGNMENT_VIEW_START
        statusText.text = status
        val enabled = answer.isNotBlank()
        copyButton.isEnabled = enabled
        pasteButton.isEnabled = enabled
        copyButton.alpha = if (enabled) 1f else 0.55f
        pasteButton.alpha = if (enabled) 1f else 0.55f
        updateChoiceButtons()
    }

    fun setState(
        answer: String,
        status: String,
        style: AiAnswerStyle,
        wordLimit: Int?,
        isArabic: Boolean,
        answerIsArabic: Boolean,
        requestInFlight: Boolean,
        keyboardVisible: Boolean,
        colors: KeyboardColors,
        searchEntryPointHtml: String = "",
        isRecording: Boolean = false,
    ) {
        val answerChanged = this.answer != answer
        this.answer = answer
        if (this.searchEntryPointHtml != searchEntryPointHtml) {
            this.searchEntryPointHtml = searchEntryPointHtml
            if (searchEntryPointHtml.isBlank()) {
                groundingAttributionView.stopLoading()
                groundingAttributionView.loadUrl("about:blank")
                groundingAttributionView.visibility = View.GONE
            } else {
                groundingAttributionView.visibility = View.VISIBLE
                groundingAttributionView.loadDataWithBaseURL(
                    "https://www.google.com/",
                    searchEntryPointHtml,
                    "text/html",
                    "UTF-8",
                    null,
                )
            }
        }
        this.status = status
        this.style = style
        this.wordLimit = wordLimit?.takeIf { it in WORD_LIMITS }
        this.isArabic = isArabic
        this.answerIsArabic = answerIsArabic
        this.requestInFlight = requestInFlight
        this.textColor = colors.text
        this.mutedColor = if (isLightColor(colors.text)) Color.parseColor("#A6AAB8") else Color.parseColor("#5B6070")
        this.panelColor = colors.background
        this.keyColor = colors.key
        this.accent = colors.accent
        this.keyboardVisible = keyboardVisible
        dictatePromptButton.imageTintList = ColorStateList.valueOf(if (isRecording) Color.WHITE else textColor)
        dictatePromptButton.background = if (isRecording) rounded(Color.parseColor("#E5484D"), 9) else outlinedBackground()
        layoutDirection = direction()
        promptInput.layoutDirection = direction()
        promptInput.hint = label("اكتب طلبك للذكاء الاصطناعي…", "Write a request for AI…")
        promptInput.contentDescription = promptInput.hint
        promptInput.gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
        promptInput.typeface = if (isArabic) Typeface.DEFAULT else Typeface.DEFAULT_BOLD
        statusText.gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
        statusText.textAlignment = if (isArabic) View.TEXT_ALIGNMENT_VIEW_END else View.TEXT_ALIGNMENT_VIEW_START
        answerText.gravity = if (answerIsArabic) Gravity.RIGHT or Gravity.TOP else Gravity.LEFT or Gravity.TOP
        answerText.textAlignment = if (answerIsArabic) View.TEXT_ALIGNMENT_VIEW_END else View.TEXT_ALIGNMENT_VIEW_START
        answerText.typeface = if (answerIsArabic) Typeface.SERIF else Typeface.DEFAULT_BOLD
        answerText.setLineSpacing(if (answerIsArabic) 0f else dp(1).toFloat(), if (answerIsArabic) 1f else 1.08f)
        answerText.setTextColor(textColor)
        answerActions.background = roundedStroke(panelColor, 10, withAlpha(accent, 160), dp(1))
        copyButton.setTextColor(textColor)
        copyButton.background = roundedStroke(keyColor, 8, withAlpha(accent, 180), dp(1))
        pasteButton.setTextColor(Color.WHITE)
        pasteButton.background = roundedStroke(accent, 8, withAlpha(Color.WHITE, 180), dp(1))
        keyboardToggleButton.text = if (keyboardVisible) "⌄" else "⌃"
        keyboardToggleButton.contentDescription = if (keyboardVisible) label("إخفاء لوحة المفاتيح", "Hide keyboard")
            else label("إظهار لوحة المفاتيح", "Show keyboard")
        refreshLocalizedLabels()
        setBackgroundColor(panelColor)
        refreshAnswer()
        if (answerChanged) answerScroll.post { answerScroll.fullScroll(View.FOCUS_DOWN) }
    }

    fun appendText(value: String) {
        if (value.isEmpty()) return
        val editable = promptInput.text
        val start = promptInput.selectionStart
        val end = promptInput.selectionEnd
        val safeStart = if (start < 0 || end < 0) editable.length else minOf(start, end).coerceIn(0, editable.length)
        val safeEnd = if (start < 0 || end < 0) editable.length else maxOf(start, end).coerceIn(0, editable.length)
        editable.replace(safeStart, safeEnd, value)
        promptInput.setSelection((safeStart + value.length).coerceAtMost(editable.length))
        promptInput.requestFocus()
        onPromptInputActivated()
    }

    fun undoCursorText(): Pair<String, String>? {
        val text = promptInput.text?.toString().orEmpty()
        val start = promptInput.selectionStart
        val end = promptInput.selectionEnd
        if (start < 0 || end < 0 || start != end) return null
        val cursor = start.coerceIn(0, text.length)
        return text.substring(0, cursor) to text.substring(cursor)
    }

    /** Yaman suggestions represent a whole search/request phrase, so selecting one replaces the draft. */
    fun setPrompt(value: String) {
        promptInput.setText(value)
        promptInput.setSelection(promptInput.text.length)
        promptInput.requestFocus()
        onPromptInputActivated()
    }

    fun clearPrompt() {
        promptInput.text?.clear()
        promptInput.setSelection(0)
        promptInput.requestFocus()
        onPromptInputActivated()
    }

    fun replaceSuggestionAtCursor(value: String) {
        if (value.isBlank()) return
        val editable = promptInput.text
        val rawStart = promptInput.selectionStart
        val rawEnd = promptInput.selectionEnd
        val start = if (rawStart < 0 || rawEnd < 0) editable.length else minOf(rawStart, rawEnd).coerceIn(0, editable.length)
        val end = if (rawStart < 0 || rawEnd < 0) editable.length else maxOf(rawStart, rawEnd).coerceIn(0, editable.length)
        val replacement = replaceAiSuggestionAtCursor(editable.toString(), start, end, value)
        editable.replace(0, editable.length, replacement.text)
        promptInput.setSelection(replacement.cursor.coerceIn(0, editable.length))
        promptInput.requestFocus()
        onPromptInputActivated()
    }

    fun deleteBackward(): String? {
        val editable = promptInput.text
        val start = promptInput.selectionStart
        val end = promptInput.selectionEnd
        val safeStart = if (start < 0 || end < 0) editable.length else minOf(start, end).coerceIn(0, editable.length)
        val safeEnd = if (start < 0 || end < 0) editable.length else maxOf(start, end).coerceIn(0, editable.length)
        var deletedText: String? = null
        if (safeStart != safeEnd) {
            deletedText = editable.substring(safeStart, safeEnd)
            editable.delete(safeStart, safeEnd)
            promptInput.setSelection(safeStart)
        } else if (safeStart > 0) {
            val previous = Character.offsetByCodePoints(editable, safeStart, -1)
            deletedText = editable.substring(previous, safeStart)
            editable.delete(previous, safeStart)
            promptInput.setSelection(previous)
        }
        promptInput.requestFocus()
        onPromptInputActivated()
        return deletedText
    }

    fun submit() = submitCurrentPrompt()

    fun setKeyboardVisible(visible: Boolean) {
        keyboardVisible = visible
        keyboardToggleButton.text = if (visible) "⌄" else "⌃"
        keyboardToggleButton.contentDescription = if (visible) label("إخفاء لوحة المفاتيح", "Hide keyboard")
            else label("إظهار لوحة المفاتيح", "Show keyboard")
    }

    fun destroy() {
        promptInput.text?.clear()
        answer = ""
        searchEntryPointHtml = ""
        status = ""
        groundingAttributionView.stopLoading()
        groundingAttributionView.loadUrl("about:blank")
        groundingAttributionView.destroy()
        (parent as? ViewGroup)?.removeView(this)
    }

    private fun direction() = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
    private fun label(ar: String, en: String) = if (isArabic) ar else en
    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }
    private fun roundedStroke(color: Int, radius: Int, stroke: Int, strokeWidth: Int) = rounded(color, radius).apply {
        setStroke(strokeWidth, stroke)
    }
    private fun outlinedBackground() = rounded(keyColor, 9).apply { setStroke(dp(1), withAlpha(textColor, 45)) }
    private fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00ffffff) or (alpha.coerceIn(0, 255) shl 24)

    private fun isLightColor(color: Int): Boolean {
        val red = Color.red(color); val green = Color.green(color); val blue = Color.blue(color)
        return (red * 299 + green * 587 + blue * 114) / 1000 >= 160
    }

    private data class AnswerChoice(val style: AiAnswerStyle, val words: Int? = null)

    companion object {
        private val ANSWER_CHOICES = buildList {
            add(AnswerChoice(AiAnswerStyle.AUTO))
            listOf(30, 50, 75, 100, 150).forEach { add(AnswerChoice(AiAnswerStyle.AUTO, it)) }
            add(AnswerChoice(AiAnswerStyle.DETAILED))
        }
        private val WORD_LIMITS = listOf(30, 50, 75, 100, 150)
        private fun currentTheme(context: Context) = context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
            .getString("theme", KeyboardPreferences.DEFAULT_THEME) ?: ""
        private fun languageIsArabic(context: Context): Boolean {
            val language = context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
                .getString("app_language", "ar") ?: "ar"
            return language == "ar" || (language == "system" &&
                (context.resources.configuration.locales[0]?.language ?: "en").startsWith("ar"))
        }
    }
}
