package com.yaman.keyboard.ime

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import com.yaman.keyboard.ai.AiAnswerProvider
import com.yaman.keyboard.ai.AiApiKeySummary

/** Popup UI for locally stored AI keys; adding a key never sends a validation request. */
internal class AiApiKeySettingsPopup(
    private val context: Context,
    private val anchor: View,
    private val onClose: () -> Unit,
    private val onProviderSelected: (AiAnswerProvider) -> Unit,
    private val onAddKey: (String) -> Unit,
    private val onSelectKey: (String) -> Unit,
    private val onDeleteKey: (String) -> Unit,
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
                .getString("theme", "") ?: ""
            return KeyboardThemes.resolve(context, theme)
        }
    private var keys: List<AiApiKeySummary> = emptyList()
    private var status: String = ""
    private var provider: AiAnswerProvider = AiAnswerProvider.GEMINI
    private var content: LinearLayout? = null
    private var popup: PopupWindow? = null
    private var entryPopup: PopupWindow? = null
    private var keyInput: EditText? = null
    private var keyDoneButton: View? = null
    private var keyPasteButton: View? = null
    private var keyInputFocused = false
    private var suppressDismissCallback = false
    private var settingsPopupSuspendedForEntry = false
    val isKeyInputFocused: Boolean get() = keyInputFocused
    internal val keyInputForTesting: EditText? get() = keyInput
    internal val isEntryPopupShowingForTesting: Boolean get() = entryPopup?.isShowing == true
    internal val isSettingsPopupShowingForTesting: Boolean get() = popup?.isShowing == true
    internal val entryContentForTesting: View? get() = entryPopup?.contentView
    internal val doneButtonForTesting: View? get() = keyDoneButton
    internal val pasteButtonForTesting: View? get() = keyPasteButton
    internal val isEntryPopupFocusableForTesting: Boolean get() = entryPopup?.isFocusable == true

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density + 0.5f).toInt()
    private fun label(ar: String, en: String) = if (arabic) ar else en
    private fun direction() = if (arabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR

    fun update(keys: List<AiApiKeySummary>, status: String, provider: AiAnswerProvider) {
        this.keys = keys
        this.status = status
        this.provider = provider
        if (popup?.isShowing == true && entryPopup?.isShowing != true) render()
    }

    fun show() {
        if (popup?.isShowing == true) {
            render()
            return
        }
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = direction()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundedStroke(colors.background, 18, withAlpha(colors.text, 60), dp(1))
        }
        content = panel
        val width = minOf(dp(340), context.resources.displayMetrics.widthPixels - dp(28)).coerceAtLeast(dp(220))
        popup = PopupWindow(panel, width, dp(410).coerceAtMost((context.resources.displayMetrics.heightPixels * 0.8f).toInt()), true).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            elevation = dp(12).toFloat()
            setOnDismissListener {
                if (!suppressDismissCallback && entryPopup?.isShowing != true) onClose()
            }
        }
        render()
        popup?.showAtLocation(anchor, Gravity.CENTER, 0, 0)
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
                editable.replace(start, end, action.text)
                input.setSelection(start + action.text.length)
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

    internal fun showKeyEntryForTesting() = showKeyEntry()

    fun destroy() {
        suppressDismissCallback = true
        settingsPopupSuspendedForEntry = false
        entryPopup?.dismiss()
        popup?.dismiss()
        entryPopup = null
        popup = null
        content = null
        keyInput?.text?.clear()
        keyInput = null
        keyDoneButton = null
        keyPasteButton = null
        keyInputFocused = false
    }

    private fun render() {
        val target = content ?: return
        target.removeAllViews()
        val heading = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = direction()
        }
        heading.addView(text(label("الذكاء الاصطناعي", "AI"), 16, bold = true).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(0, dp(42), 1f))
        heading.addView(actionButton("+", colors.accent, Color.WHITE) { showKeyEntry() }, LinearLayout.LayoutParams(dp(42), dp(38)).apply {
            setMargins(dp(3), 0, dp(3), 0)
        })
        heading.addView(actionButton("×", colors.special, colors.text) { close() }, LinearLayout.LayoutParams(dp(42), dp(38)))
        target.addView(heading, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)))

        val providerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = direction()
        }
        AiAnswerProvider.entries.forEach { option ->
            providerRow.addView(actionButton(
                option.displayName,
                if (option == provider) colors.accent else colors.special,
                if (option == provider) Color.WHITE else colors.text,
            ) { if (option != provider) onProviderSelected(option) },
                LinearLayout.LayoutParams(0, dp(36), 1f).apply { setMargins(dp(3), 0, dp(3), 0) },
            )
        }
        target.addView(providerRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40)))

        target.addView(text(
            label(
                when (provider) {
                    AiAnswerProvider.GROQ -> "مفاتيح Groq مشفّرة على الجهاز. GPT-OSS 20B: حد Free Plan هو 1,000 طلب/يوم؛ قد تُحتسب رسوم على Developer Plan."
                    AiAnswerProvider.GEMINI_SEARCH -> "بحث Google يستخدم Gemini 2.5 Flash-Lite: حد Free Tier هو 500 طلب/يوم مشترك مع Flash. لهذا التطبيق حد 500 يوميًا؛ التطبيقات الأخرى قد تستهلك الحصة قبل ذلك. لا يوجد تحويل مدفوع تلقائي."
                    AiAnswerProvider.GEMINI -> "مفتاح Gemini مشفّر على الجهاز. الحفظ لا يرسل طلبًا؛ يُستخدم عند الضغط على AI."
                },
                when (provider) {
                    AiAnswerProvider.GROQ -> "Groq keys are encrypted on this device. GPT-OSS 20B Free Plan limit: 1,000 requests/day; Developer Plan usage may be billed."
                    AiAnswerProvider.GEMINI_SEARCH -> "Google Search uses Gemini 2.5 Flash-Lite: Free Tier limit is 500 requests/day shared with Flash. This app caps itself at 500/day; other apps may use the shared quota sooner. No paid fallback."
                    AiAnswerProvider.GEMINI -> "Gemini keys are encrypted on this device. Saving sends no request; the key is used only when you press AI."
                },
            ), 11,
        ).apply {
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(2), dp(4), dp(7))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        if (status.isNotBlank()) {
            target.addView(text(status, 12).apply {
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(2), dp(4), dp(5))
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }

        if (keys.isEmpty()) {
            target.addView(text(label("لم تتم إضافة مفاتيح بعد.", "No API keys added yet."), 13).apply {
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(14), dp(4), dp(14))
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(62)))
        } else {
            val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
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
                    setOnClickListener { onSelectKey(item.id) }
                }
                row.addView(actionButton(
                    if (item.selected) label("✓ نشط", "✓ Active") else label("اختيار", "Select"),
                    if (item.selected) colors.accent else colors.special,
                    if (item.selected) Color.WHITE else colors.text,
                ) { onSelectKey(item.id) }, LinearLayout.LayoutParams(dp(82), dp(36)))
                row.addView(text(item.maskedKey, 14).apply {
                    gravity = Gravity.CENTER
                    typeface = Typeface.MONOSPACE
                }, LinearLayout.LayoutParams(0, dp(42), 1f))
                row.addView(actionButton("×", Color.TRANSPARENT, Color.parseColor("#E5484D")) {
                    onDeleteKey(item.id)
                }, LinearLayout.LayoutParams(dp(38), dp(38)))
                list.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply {
                    setMargins(0, dp(2), 0, dp(2))
                })
            }
            val scroll = ScrollView(context).apply {
                isVerticalScrollBarEnabled = true
                addView(list, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
            target.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(minOf(keys.size * 50, 220))))
        }
        popup?.takeIf { it.isShowing }?.update()
    }

    private fun showKeyEntry() {
        if (entryPopup?.isShowing == true) return
        suspendSettingsPopupForKeyEntry()
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = direction()
            setPadding(dp(10), dp(9), dp(10), dp(9))
            background = roundedStroke(colors.background, 14, colors.accent, dp(2))
        }
        val keyProviderName = if (provider == AiAnswerProvider.GROQ) "Groq" else "Gemini"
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
        val modelNote = when (provider) {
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
        keyDoneButton = actionButton(label("تم", "Done"), colors.accent, Color.WHITE) {
            finishKeyEntry()
        }
        keyPasteButton = actionButton(label("لصق", "Paste"), colors.special, colors.text) {
            pasteLatestClipboardText(context, input)
        }
        actions.addView(keyDoneButton, LinearLayout.LayoutParams(0, dp(38), 1f).apply {
            marginEnd = dp(4)
        })
        actions.addView(keyPasteButton, LinearLayout.LayoutParams(0, dp(38), 1f).apply {
            marginStart = dp(4)
        })
        panel.addView(actions, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38)))
        val width = minOf(dp(320), context.resources.displayMetrics.widthPixels - dp(28)).coerceAtLeast(dp(220))
        entryPopup = PopupWindow(panel, width, LinearLayout.LayoutParams.WRAP_CONTENT, false).apply {
            isOutsideTouchable = false
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            elevation = dp(12).toFloat()
            setOnDismissListener {
                keyInputFocused = false
                keyInput?.text?.clear()
                keyInput = null
                keyDoneButton = null
                keyPasteButton = null
                entryPopup = null
                val restoreSettings = settingsPopupSuspendedForEntry
                settingsPopupSuspendedForEntry = false
                if (!suppressDismissCallback && restoreSettings) show()
                else if (!suppressDismissCallback && popup?.isShowing == true) render()
            }
        }
        entryPopup?.showAboveKeyboard(anchor)
        input.requestFocus()
        keyInputFocused = true
    }

    private fun suspendSettingsPopupForKeyEntry() {
        val activePopup = popup ?: return
        if (!activePopup.isShowing) return
        settingsPopupSuspendedForEntry = true
        suppressDismissCallback = true
        try {
            activePopup.dismiss()
        } finally {
            suppressDismissCallback = false
        }
    }

    private fun finishKeyEntry() {
        val entered = keyInput?.text?.toString().orEmpty()
        keyInput?.text?.clear()
        keyInputFocused = false
        val activePopup = entryPopup
        entryPopup = null
        keyInput = null
        keyDoneButton = null
        keyPasteButton = null
        activePopup?.dismiss()
        if (entered.isNotBlank()) onAddKey(entered)
        if (popup?.isShowing == true) render()
    }

    private fun close() {
        suppressDismissCallback = true
        popup?.dismiss()
        popup = null
        content = null
        onClose()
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
