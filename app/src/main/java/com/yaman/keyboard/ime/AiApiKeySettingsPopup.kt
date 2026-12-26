package com.yaman.keyboard.ime

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import com.yaman.keyboard.ai.AiAnswerProvider
import com.yaman.keyboard.ai.AiApiKeySummary

/** Scrollable AI key-management page; adding a key never sends a validation request. */
internal class AiApiKeySettingsPopup(
    private val context: Context,
    private val anchor: View,
    private val popupHost: View,
    private val topRow: () -> View,
    private val onClose: () -> Unit,
    private val onProviderSelected: (AiAnswerProvider) -> Unit,
    private val onAddKey: (AiAnswerProvider, String) -> Unit,
    private val onSelectKey: (AiAnswerProvider, String) -> Unit,
    private val onDeleteKey: (AiAnswerProvider, String) -> Unit,
    private val onEntryOpened: () -> Unit,
    private val onEntryClosed: () -> Unit,
) {
    private val arabic: Boolean
        get() {
            val language = context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
                .getString("app_language", "ar") ?: "ar"
            return language == "ar" || (language == "system" &&
                (context.resources.configuration.locales[0]?.language ?: "en").startsWith("ar"))
        }
    private val colors: KeyboardColors
        get() {
            val theme = context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
                .getString("theme", KeyboardPreferences.DEFAULT_THEME) ?: ""
            return KeyboardThemes.resolve(context, theme)
        }
    private var geminiKeys: List<AiApiKeySummary> = emptyList()
    private var groqKeys: List<AiApiKeySummary> = emptyList()
    private var status: String = ""
    private var provider: AiAnswerProvider = AiAnswerProvider.GEMINI
    private var page: LinearLayout? = null
    private var pageContent: LinearLayout? = null
    private var pageScroll: ScrollView? = null
    private var entryPopup: PopupWindow? = null
    private var entryProvider: AiAnswerProvider = AiAnswerProvider.GEMINI
    private var keyInput: EditText? = null
    private var keyDoneButton: View? = null
    private var keyPasteButton: View? = null
    private var keyCancelButton: View? = null
    private var keyInputFocused = false
    private var suppressDismissCallback = false
    private var entryModeActive = false

    val isKeyInputFocused: Boolean get() = keyInputFocused
    internal val keyInputForTesting: EditText? get() = keyInput
    internal val settingsPageForTesting: View? get() = page
    internal val isEntryPopupShowingForTesting: Boolean get() = entryPopup?.isShowing == true
    internal val isSettingsPopupShowingForTesting: Boolean get() = page?.parent != null
    internal val entryContentForTesting: View? get() = entryPopup?.contentView
    internal val doneButtonForTesting: View? get() = keyDoneButton
    internal val pasteButtonForTesting: View? get() = keyPasteButton
    internal val cancelButtonForTesting: View? get() = keyCancelButton
    internal val isEntryPopupFocusableForTesting: Boolean get() = entryPopup?.isFocusable == true

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density + 0.5f).toInt()
    private fun label(ar: String, en: String) = if (arabic) ar else en
    private fun direction() = if (arabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR

    fun update(
        geminiKeys: List<AiApiKeySummary>,
        groqKeys: List<AiApiKeySummary>,
        status: String,
        provider: AiAnswerProvider,
    ) {
        this.geminiKeys = geminiKeys
        this.groqKeys = groqKeys
        this.status = status
        this.provider = provider
        if (entryPopup?.isShowing != true) render()
    }

    fun contentView(): View {
        val target = page ?: buildPage().also { page = it }
        render()
        return target
    }

    fun handleKey(action: KeyAction) {
        val input = keyInput ?: return
        if (!keyInputFocused) return
        val editable = input.text ?: return
        val rawStart = input.selectionStart.coerceAtLeast(0)
        val rawEnd = input.selectionEnd.coerceAtLeast(0)
        val start = minOf(rawStart, rawEnd).coerceAtMost(editable.length)
        val end = maxOf(rawStart, rawEnd).coerceAtMost(editable.length)
        when (action) {
            is KeyAction.Text -> {
                val oldLength = editable.length
                editable.replace(start, end, action.text)
                val insertedLength = editable.length - (oldLength - (end - start))
                input.setSelection((start + insertedLength).coerceAtMost(editable.length))
            }
            KeyAction.Space -> {
                editable.replace(start, end, " ")
                input.setSelection(start + 1)
            }
            KeyAction.Backspace -> {
                val deleteStart = if (start != end) start else if (start > 0) Character.offsetByCodePoints(editable, start, -1) else start
                if (deleteStart < end || start == end && deleteStart < start) {
                    editable.delete(deleteStart, end)
                    input.setSelection(deleteStart)
                }
            }
            KeyAction.Enter -> finishKeyEntry()
            else -> Unit
        }
    }

    internal fun showKeyEntryForTesting() = showKeyEntry(provider)

    fun destroy() {
        suppressDismissCallback = true
        entryModeActive = false
        entryPopup?.dismiss()
        entryPopup = null
        page = null
        pageContent = null
        pageScroll = null
        keyInput?.text?.clear()
        keyInput = null
        keyDoneButton = null
        keyPasteButton = null
        keyCancelButton = null
        keyInputFocused = false
    }

    private fun buildPage(): LinearLayout {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = direction()
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setBackgroundColor(colors.background)
        }
        val heading = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = direction()
        }
        heading.addView(text(label("مفاتيح الذكاء الاصطناعي", "AI API keys"), 16, bold = true).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(0, dp(42), 1f))
        heading.addView(actionButton("×", colors.special, colors.text) { onClose() }, LinearLayout.LayoutParams(dp(42), dp(38)))
        root.addView(heading, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)))
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = true
        }
        pageScroll = scroll
        val inner = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = direction()
            setPadding(dp(2), dp(2), dp(2), dp(8))
        }
        pageContent = inner
        scroll.addView(inner, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        return root
    }

    private fun render() {
        val target = pageContent ?: return
        val scroll = pageScroll
        val oldScrollY = scroll?.scrollY ?: 0
        target.removeAllViews()
        val providerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = direction()
        }
        val selectedProvider = if (provider == AiAnswerProvider.GROQ) AiAnswerProvider.GROQ else AiAnswerProvider.GEMINI
        listOf(AiAnswerProvider.GEMINI, AiAnswerProvider.GROQ).forEach { option ->
            val selected = option == selectedProvider
            providerRow.addView(actionButton(
                option.displayName,
                if (selected) ApiKeyUiPalette.SELECTED_PROVIDER_GREEN else colors.background,
                if (selected) Color.WHITE else colors.text,
            ) { if (option != provider) onProviderSelected(option) },
                LinearLayout.LayoutParams(0, dp(36), 1f).apply { setMargins(dp(2), 0, dp(2), 0) },
            )
        }
        target.addView(providerRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40)))
        if (status.isNotBlank()) {
            target.addView(text(status, 12).apply {
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(2), dp(4), dp(5))
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        if (selectedProvider == AiAnswerProvider.GEMINI) {
            target.addView(providerCard(
                title = label("Gemini API", "Gemini API"),
                storeProvider = AiAnswerProvider.GEMINI,
                keys = geminiKeys,
                note = if (provider == AiAnswerProvider.GEMINI_SEARCH) {
                    label(
                        "بحث Google يستخدم Gemini 2.5 Flash-Lite: حد Free Tier هو 500 طلب/يوم مشترك مع Flash. لهذا التطبيق حد 500 يوميًا؛ التطبيقات الأخرى قد تستهلك الحصة قبل ذلك. لا يوجد تحويل مدفوع تلقائي.",
                        "Google Search uses Gemini 2.5 Flash-Lite: Free Tier limit is 500 requests/day shared with Flash. This app caps itself at 500/day; other apps may use the shared quota sooner. No paid fallback.",
                    )
                } else {
                    label(
                        "مفتاح Gemini مشفّر على الجهاز. الحفظ لا يرسل طلبًا؛ يُستخدم عند الضغط على AI.",
                        "Gemini keys are encrypted on this device. Saving sends no request; the key is used only when you press AI.",
                    )
                },
            ))
        } else {
            target.addView(providerCard(
                title = label("Groq API", "Groq API"),
                storeProvider = AiAnswerProvider.GROQ,
                keys = groqKeys,
                note = label(
                    "مفاتيح Groq مشفّرة على الجهاز. GPT-OSS 20B: حد Free Plan هو 1,000 طلب/يوم؛ قد تُحتسب رسوم على Developer Plan.",
                    "Groq keys are encrypted on this device. GPT-OSS 20B Free Plan limit: 1,000 requests/day; Developer Plan usage may be billed.",
                ),
            ))
        }
        scroll?.let { scrollView ->
            scrollView.post {
                scrollView.scrollTo(0, oldScrollY.coerceAtMost((target.height - scrollView.height).coerceAtLeast(0)))
            }
        }
    }

    private fun providerCard(
        title: String,
        storeProvider: AiAnswerProvider,
        keys: List<AiApiKeySummary>,
        note: String,
    ): LinearLayout {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = direction()
            setPadding(dp(8), dp(6), dp(8), dp(7))
            background = roundedStroke(colors.background, 12, withAlpha(colors.text, 54), dp(1))
        }
        card.addView(text(title, 14, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(1), dp(2), dp(4))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(28)))
        card.addView(text(note, 10).apply {
            gravity = Gravity.CENTER
            setPadding(dp(2), 0, dp(2), dp(5))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        val add = LinearLayout(context).apply { gravity = Gravity.CENTER }
        add.addView(actionButton(label("+ إضافة مفتاح", "+ Add key"), colors.accent, Color.WHITE) {
            val entryMode = if (storeProvider == AiAnswerProvider.GEMINI && provider == AiAnswerProvider.GEMINI_SEARCH) {
                AiAnswerProvider.GEMINI_SEARCH
            } else {
                storeProvider
            }
            showKeyEntry(entryMode)
        }, LinearLayout.LayoutParams(dp(148), dp(36)))
        card.addView(add, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40)))
        if (keys.isEmpty()) {
            card.addView(text(label("لم تتم إضافة مفاتيح بعد.", "No API keys added yet."), 12).apply {
                gravity = Gravity.CENTER
                setPadding(dp(2), dp(5), dp(2), dp(5))
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36)))
        } else {
            keys.forEach { item ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutDirection = direction()
                    setPadding(dp(5), dp(3), dp(5), dp(3))
                    background = roundedStroke(
                        colors.key,
                        10,
                        if (item.selected) colors.accent else withAlpha(colors.text, 24),
                        dp(if (item.selected) 2 else 1),
                    )
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { onSelectKey(storeProvider, item.id) }
                }
                row.addView(actionButton(
                    if (item.selected) label("✓ نشط", "✓ Active") else label("اختيار", "Select"),
                    if (item.selected) colors.accent else colors.special,
                    if (item.selected) Color.WHITE else colors.text,
                ) { onSelectKey(storeProvider, item.id) }, LinearLayout.LayoutParams(dp(82), dp(36)))
                row.addView(text(item.maskedKey, 14).apply {
                    gravity = Gravity.CENTER
                    typeface = Typeface.MONOSPACE
                }, LinearLayout.LayoutParams(0, dp(42), 1f))
                row.addView(actionButton("×", Color.TRANSPARENT, Color.parseColor("#E5484D")) {
                    onDeleteKey(storeProvider, item.id)
                }, LinearLayout.LayoutParams(dp(38), dp(38)))
                card.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply {
                    setMargins(0, dp(2), 0, dp(2))
                })
            }
        }
        return card.apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, dp(4), 0, dp(4))
            }
        }
    }

    private fun showKeyEntry(targetProvider: AiAnswerProvider) {
        if (entryPopup?.isShowing == true) return
        entryProvider = targetProvider
        entryModeActive = true
        onEntryOpened()
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = direction()
            setPadding(dp(10), dp(9), dp(10), dp(9))
            background = roundedStroke(colors.background, 14, colors.accent, dp(2))
        }
        val keyProviderName = if (entryProvider == AiAnswerProvider.GROQ) "Groq" else "Gemini"
        val keyLabel = label("مفتاح $keyProviderName API", "$keyProviderName API key")
        panel.addView(text(keyLabel, 14, bold = true), LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(28),
        ))
        val input = EditText(context).apply {
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(colors.text)
            setHintTextColor(withAlpha(colors.text, 120))
            hint = label("ألصق أو اكتب المفتاح", "Paste or type the key")
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD or
                android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_DONE
            setSingleLine(true)
            filters = filters + ApiKeyInputFilter()
            showSoftInputOnFocus = false
            isFocusable = true
            isFocusableInTouchMode = true
            isCursorVisible = true
            background = roundedStroke(colors.key, 10, withAlpha(colors.text, 36), dp(1))
            setPadding(dp(8), 0, dp(8), 0)
            contentDescription = keyLabel
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            }
            setOnFocusChangeListener { _, focused -> keyInputFocused = focused }
        }
        keyInput = input
        panel.addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)).apply {
            topMargin = dp(5)
            bottomMargin = dp(5)
        })
        val modelNote = when (entryProvider) {
            AiAnswerProvider.GROQ -> label(
                "نموذج GPT-OSS 20B. حد Free Plan المنشور: 30 طلبًا/دقيقة، 1,000/يوم، 8,000 رمز/دقيقة، 200,000/يوم. سعر Developer Plan: $0.075/مليون رمز إدخال و$0.30/مليون إخراج.",
                "GPT-OSS 20B. Published Free Plan limits: 30 requests/min, 1,000/day, 8,000 tokens/min, 200,000/day. Developer Plan: $0.075/M input tokens and $0.30/M output tokens.",
            )
            AiAnswerProvider.GEMINI_SEARCH -> label(
                "هذا الخيار يستخدم بحث Google المجاني فقط؛ يتوقف هذا التطبيق عند 500 محاولة يوميًا أو عند رفض الحصة. استخدام المفتاح في تطبيقات أخرى غير محسوب هنا.",
                "This option uses free-tier Google Search grounding only; this app stops at 500 attempts/day or when Google rejects the quota. Use by other apps is not tracked here.",
            )
            AiAnswerProvider.GEMINI -> label(
                "Flash Lite واحد لكل الأنماط؛ لا يُرسل المفتاح حتى تضغط AI.",
                "The same Flash Lite model is used for all styles; the key is not used until you press AI.",
            )
        }
        panel.addView(text(modelNote, 10).apply {
            setPadding(dp(2), dp(2), dp(2), dp(5))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = direction()
        }
        keyDoneButton = actionButton(label("تم", "Done"), colors.accent, Color.WHITE) { finishKeyEntry() }
        keyPasteButton = actionButton(label("لصق", "Paste"), colors.special, colors.text) {
            pasteLatestClipboardText(context, input)
        }
        keyCancelButton = actionButton(label("إلغاء", "Cancel"), colors.special, colors.text) { cancelKeyEntry() }
        actions.addView(keyDoneButton, LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(3) })
        actions.addView(keyPasteButton, LinearLayout.LayoutParams(0, dp(38), 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        actions.addView(keyCancelButton, LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginStart = dp(3) })
        panel.addView(actions, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38)))
        val width = minOf(dp(320), context.resources.displayMetrics.widthPixels - dp(28)).coerceAtLeast(dp(220))
        val popup = PopupWindow(panel, width, LinearLayout.LayoutParams.WRAP_CONTENT, false).apply {
            isOutsideTouchable = false
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            elevation = dp(12).toFloat()
            setOnDismissListener {
                keyInputFocused = false
                keyInput?.text?.clear()
                keyInput = null
                keyDoneButton = null
                keyPasteButton = null
                keyCancelButton = null
                entryPopup = null
                val notify = entryModeActive
                entryModeActive = false
                if (!suppressDismissCallback && notify) onEntryClosed()
            }
        }
        entryPopup = popup
        popupHost.post {
            if (entryPopup === popup && !popup.isShowing && popupHost.isAttachedToWindow) {
                popup.showAboveKeyboard(anchor, popupHost, topRow())
            }
        }
        input.requestFocus()
        keyInputFocused = true
    }

    private fun finishKeyEntry() {
        val entered = keyInput?.text?.toString().orEmpty()
        keyInput?.text?.clear()
        keyInputFocused = false
        val activePopup = entryPopup
        activePopup?.dismiss()
        if (entered.isNotBlank()) onAddKey(entryProvider, entered)
    }

    private fun cancelKeyEntry() {
        keyInput?.text?.clear()
        keyInputFocused = false
        entryPopup?.dismiss()
    }

    private fun actionButton(caption: String, backgroundColor: Int, foregroundColor: Int, action: () -> Unit) =
        TextView(context).apply {
            text = caption
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(foregroundColor)
            background = roundedStroke(backgroundColor, 8, withAlpha(colors.text, 48), dp(1))
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }

    private fun text(value: String, size: Int, bold: Boolean = false) = TextView(context).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(colors.text)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun rounded(color: Int, radius: Int) = android.graphics.drawable.GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }
    private fun roundedStroke(color: Int, radius: Int, stroke: Int, strokeWidth: Int) = rounded(color, radius).apply {
        setStroke(strokeWidth, stroke)
    }
    private fun withAlpha(color: Int, alpha: Int) = (color and 0x00ffffff) or ((alpha.coerceIn(0, 255)) shl 24)
}
