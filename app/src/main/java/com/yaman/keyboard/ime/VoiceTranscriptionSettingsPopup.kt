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
import com.yaman.keyboard.voice.VoiceTranscriptionApiKeySummary

/** Exclusive provider selector and local key manager for all three voice-input buttons. */
internal class VoiceTranscriptionSettingsPopup(
    private val context: Context,
    private val anchor: View,
    private val onClose: () -> Unit,
    private val onSelectProvider: (String) -> Unit,
    private val onAddKey: (String, String) -> Unit,
    private val onSelectKey: (String, String) -> Unit,
    private val onDeleteKey: (String, String) -> Unit,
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
    private var provider = "android"
    private var groqKeys: List<VoiceTranscriptionApiKeySummary> = emptyList()
    private var geminiKeys: List<VoiceTranscriptionApiKeySummary> = emptyList()
    private var status = ""
    private var content: LinearLayout? = null
    private var popup: PopupWindow? = null
    private var entryPopup: PopupWindow? = null
    private var keyInput: EditText? = null
    private var keyInputProvider = "groq"
    private var keyInputFocused = false
    private var doneButton: View? = null
    private var pasteButton: View? = null
    private var suppressDismiss = false
    private var suspendedForEntry = false

    val isKeyInputFocused: Boolean get() = keyInputFocused
    internal val keyInputForTesting: EditText? get() = keyInput
    internal val doneButtonForTesting: View? get() = doneButton
    internal val pasteButtonForTesting: View? get() = pasteButton
    internal val isEntryPopupShowingForTesting: Boolean get() = entryPopup?.isShowing == true
    internal val isSettingsPopupShowingForTesting: Boolean get() = popup?.isShowing == true
    internal val settingsContentForTesting: View? get() = popup?.contentView
    internal val entryContentForTesting: View? get() = entryPopup?.contentView
    internal val isEntryPopupFocusableForTesting: Boolean get() = entryPopup?.isFocusable == true

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density + 0.5f).toInt()
    private fun label(ar: String, en: String) = if (arabic) ar else en
    private fun direction() = if (arabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR

    fun update(
        provider: String,
        groqKeys: List<VoiceTranscriptionApiKeySummary>,
        geminiKeys: List<VoiceTranscriptionApiKeySummary>,
        status: String,
    ) {
        this.provider = provider
        this.groqKeys = groqKeys
        this.geminiKeys = geminiKeys
        this.status = status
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
            background = rounded(colors.background, 18, withAlpha(colors.text, 60), dp(1))
        }
        content = panel
        val width = minOf(dp(360), context.resources.displayMetrics.widthPixels - dp(24)).coerceAtLeast(dp(240))
        val anchorLocation = IntArray(2)
        anchor.getLocationOnScreen(anchorLocation)
        val availableHeight = (anchorLocation[1] - dp(24)).coerceAtLeast(dp(220))
        val maxHeight = minOf(dp(560), availableHeight)
        popup = PopupWindow(panel, width, maxHeight, true).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            elevation = dp(12).toFloat()
            setOnDismissListener {
                val wasSuspended = suspendedForEntry
                if (!suppressDismiss && entryPopup?.isShowing != true && !wasSuspended) onClose()
            }
        }
        render()
        popup?.setOverlapAnchor(true)
        popup?.showAsDropDown(anchor, 0, -maxHeight, Gravity.CENTER_HORIZONTAL)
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
            is KeyAction.Text -> { editable.replace(start, end, action.text); input.setSelection(start + action.text.length) }
            KeyAction.Space -> { editable.replace(start, end, " "); input.setSelection(start + 1) }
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

    internal fun showKeyEntryForTesting(provider: String = "groq") = showKeyEntry(provider)

    fun destroy() {
        suppressDismiss = true
        suspendedForEntry = false
        entryPopup?.dismiss()
        popup?.dismiss()
        entryPopup = null
        popup = null
        content = null
        keyInput?.text?.clear()
        keyInput = null
        doneButton = null
        pasteButton = null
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
        heading.addView(text(label("الصوت", "Voice"), 17, true).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(0, dp(40), 1f))
        heading.addView(actionButton("×", colors.special, colors.text) { close() }, LinearLayout.LayoutParams(dp(42), dp(36)))
        target.addView(heading, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)))

        val scroll = ScrollView(context).apply {
            isFillViewport = false
            clipToPadding = false
            isVerticalScrollBarEnabled = true
        }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = direction()
        }
        body.addView(text(
            label(
                "يُفعّل خيار واحد فقط من الخيارات الثلاثة. مع Groq أو Gemini، يُرسل التسجيل الكامل إلى API المختار بعد الضغط على تم أو زر الميكروفون. خيار Android يبقي التعرّف الحالي عبر النظام. لا يبدأ AI أو الترجمة تلقائيًا.",
                "Exactly one of the three providers is active. With Groq or Gemini, the complete recording is sent to that API after Done or the microphone button. Android keeps the existing system recognizer. AI and translation are never started automatically.",
            ), 11,
        ).apply { gravity = Gravity.CENTER; setPadding(dp(4), dp(2), dp(4), dp(7)) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        providerRow(body, "android", label("الافتراضي الحالي (Android)", "Current default (Android)"), label("التعرّف الحالي عبر النظام", "Existing Android recognizer"), provider == "android")
        providerRow(body, "groq", "Groq API", label("تفريغ الصوت عبر Groq", "Transcribe through Groq"), provider == "groq")
        keySection(body, "groq", groqKeys)
        body.addView(text(
            label(
                "حدود Groq المجانية المنشورة: 20 طلبًا/دقيقة، 2,000/يوم، 7,200 ثانية صوت/ساعة، و28,800/يوم؛ الحد الأقصى للملف 25 MB. قد تختلف الحصة حسب الحساب. عند رفض الحصة يتوقف الطلب بلا إعادة أو تدوير للمفاتيح.",
                "Published Groq Free limits: 20 requests/minute, 2,000/day, 7,200 audio seconds/hour, and 28,800/day; maximum file size is 25 MB. Account limits vary. Quota errors stop the request without retry or key rotation.",
            ), 10,
        ).apply { setTextColor(mutedColor()); gravity = if (arabic) Gravity.RIGHT else Gravity.LEFT; setPadding(dp(6), dp(2), dp(6), dp(5)) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        providerRow(body, "gemini", "Gemini API", label("تفريغ الصوت عبر Gemini", "Transcribe through Gemini"), provider == "gemini")
        keySection(body, "gemini", geminiKeys)
        body.addView(text(
            label(
                "خصوصية Gemini: يُرسل الصوت ضمن الطلب، دون Files API أو ملف محفوظ 48 ساعة. قد تستخدم Google مدخلات الخطة المجانية لتحسين منتجاتها. المجاني بلا رسوم؛ التقدير المدفوع نحو 0.005 دولار/دقيقة. لا يستطيع Yaman فرض الخطة المجانية؛ استخدم مشروعًا بلا فوترة لتجنب الرسوم. لا يوجد تبديل مدفوع تلقائيًا، وعند رفض الحصة يتوقف الطلب.",
                "Gemini privacy: audio is inline in the request, without Files API or a file stored for 48 hours. Google may use Free-tier inputs to improve its products. Free tier is no charge; the paid estimate is about $0.005/minute. Yaman cannot enforce the Free tier; use a project without billing to avoid charges. There is no automatic paid fallback, and quota errors stop the request.",
            ), 10,
        ).apply { setTextColor(mutedColor()); gravity = if (arabic) Gravity.RIGHT else Gravity.LEFT; setPadding(dp(4), dp(8), dp(4), dp(4)) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        if (status.isNotBlank()) body.addView(text(status, 11).apply {
            gravity = Gravity.CENTER
            setTextColor(colors.accent)
            setPadding(dp(3), dp(7), dp(3), dp(5))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        scroll.addView(body, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        target.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        popup?.takeIf { it.isShowing }?.update()
    }

    private fun providerRow(target: LinearLayout, id: String, title: String, subtitle: String, selected: Boolean) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = direction()
            setPadding(dp(7), dp(5), dp(7), dp(5))
            background = rounded(
                if (selected) withAlpha(colors.accent, 42) else colors.key,
                11,
                if (selected) colors.accent else withAlpha(colors.text, 36),
                dp(if (selected) 2 else 1),
            )
            isClickable = true
            isFocusable = true
            contentDescription = "$title ${if (selected) label("محدد", "selected") else label("غير محدد", "not selected")}"
            setOnClickListener { onSelectProvider(id) }
        }
        val radio = TextView(context).apply {
            text = if (selected) "●" else "○"
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(if (selected) colors.accent else mutedColor())
        }
        row.addView(radio, LinearLayout.LayoutParams(dp(30), dp(38)))
        val labels = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; layoutDirection = direction() }
        labels.addView(text(title, 12, true))
        labels.addView(text(subtitle, 10).apply { setTextColor(mutedColor()) })
        row.addView(labels, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(5), 0, dp(5), 0) })
        target.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(56)).apply {
            setMargins(dp(2), dp(3), dp(2), dp(3))
        })
    }

    private fun keySection(target: LinearLayout, api: String, keys: List<VoiceTranscriptionApiKeySummary>) {
        val title = if (api == "groq") "Groq" else "Gemini"
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = direction()
            setPadding(dp(3), dp(3), dp(3), dp(1))
        }
        header.addView(text(label("مفاتيح $title", "$title keys"), 11, true),
            LinearLayout.LayoutParams(0, dp(34), 1f))
        header.addView(actionButton(label("إضافة +", "Add +"), colors.special, colors.text) { showKeyEntry(api) },
            LinearLayout.LayoutParams(dp(78), dp(30)))
        target.addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36)))
        if (keys.isEmpty()) {
            target.addView(text(
                label("لا توجد مفاتيح محفوظة.", "No keys saved."), 10,
            ).apply { setTextColor(mutedColor()); gravity = if (arabic) Gravity.RIGHT else Gravity.LEFT; setPadding(dp(9), dp(1), dp(9), dp(3)) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(23)))
            return
        }
        keys.forEach { key ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = direction()
                setPadding(dp(7), dp(2), dp(3), dp(2))
                background = rounded(colors.key, 9, withAlpha(colors.text, 24), dp(1))
            }
            val select = TextView(context).apply {
                text = (if (key.selected) "● " else "○ ") + key.maskedKey
                textSize = 11f
                gravity = if (arabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
                setTextColor(if (key.selected) colors.accent else colors.text)
                isClickable = true
                isFocusable = true
                setOnClickListener { onSelectKey(api, key.id) }
            }
            row.addView(select, LinearLayout.LayoutParams(0, dp(36), 1f))
            row.addView(actionButton(label("حذف", "Delete"), Color.TRANSPARENT, Color.parseColor("#E5484D")) {
                onDeleteKey(api, key.id)
            }, LinearLayout.LayoutParams(dp(58), dp(30)))
            target.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40)).apply {
                setMargins(dp(4), dp(2), dp(4), dp(2))
            })
        }
    }

    private fun showKeyEntry(api: String) {
        if (entryPopup?.isShowing == true) return
        keyInputProvider = api
        suspendSettingsPopup()
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = direction()
            setPadding(dp(11), dp(10), dp(11), dp(10))
            background = rounded(colors.background, 14, colors.accent, dp(2))
        }
        panel.addView(text(
            if (api == "groq") label("مفتاح Groq API", "Groq API key") else label("مفتاح Gemini API", "Gemini API key"), 14, true,
        ).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(30)))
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
            background = rounded(colors.key, 10, withAlpha(colors.text, 36), dp(1))
            setPadding(dp(8), 0, dp(8), 0)
            contentDescription = if (api == "groq") label("مفتاح Groq API", "Groq API key") else label("مفتاح Gemini API", "Gemini API key")
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            }
            setOnFocusChangeListener { _, focused -> keyInputFocused = focused }
        }
        keyInput = input
        panel.addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)).apply {
            topMargin = dp(6)
            bottomMargin = dp(5)
        })
        panel.addView(text(label("سيُحفظ المفتاح مشفّرًا محليًا فقط. لا يُرسل طلب عند الحفظ.", "The key is encrypted locally only. Saving it sends no request."), 10).apply {
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(1), dp(2), dp(6))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = direction()
        }
        doneButton = actionButton(label("تم", "Done"), colors.accent, Color.WHITE) { finishKeyEntry() }
        pasteButton = actionButton(label("لصق", "Paste"), colors.special, colors.text) { pasteLatestClipboardText(context, input) }
        actions.addView(doneButton, LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(4) })
        actions.addView(pasteButton, LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginStart = dp(4) })
        panel.addView(actions, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38)))
        val width = minOf(dp(330), context.resources.displayMetrics.widthPixels - dp(24)).coerceAtLeast(dp(230))
        entryPopup = PopupWindow(panel, width, LinearLayout.LayoutParams.WRAP_CONTENT, false).apply {
            isOutsideTouchable = false
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            elevation = dp(14).toFloat()
            setOnDismissListener {
                keyInputFocused = false
                keyInput?.text?.clear()
                keyInput = null
                doneButton = null
                pasteButton = null
                entryPopup = null
                val restoreSettings = suspendedForEntry
                suspendedForEntry = false
                if (!suppressDismiss && restoreSettings) show()
                else if (!suppressDismiss && popup?.isShowing == true) render()
            }
        }
        entryPopup?.showAboveKeyboard(anchor)
        input.requestFocus()
        keyInputFocused = true
    }

    private fun finishKeyEntry() {
        val entered = keyInput?.text?.toString().orEmpty()
        val provider = keyInputProvider
        keyInput?.text?.clear()
        keyInputFocused = false
        val active = entryPopup
        entryPopup = null
        keyInput = null
        doneButton = null
        pasteButton = null
        active?.dismiss()
        if (entered.isNotBlank()) onAddKey(provider, entered)
        if (popup?.isShowing == true) render()
    }

    private fun suspendSettingsPopup() {
        val active = popup ?: return
        if (!active.isShowing) return
        suspendedForEntry = true
        suppressDismiss = true
        try { active.dismiss() } finally { suppressDismiss = false }
    }

    private fun close() {
        suppressDismiss = true
        popup?.dismiss()
        popup = null
        content = null
        onClose()
    }

    private fun actionButton(caption: String, backgroundColor: Int, foregroundColor: Int, action: () -> Unit) =
        TextView(context).apply {
            text = caption
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(foregroundColor)
            background = rounded(backgroundColor, 8, withAlpha(colors.text, 48), dp(1))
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

    private fun rounded(color: Int, radius: Int, stroke: Int, strokeWidth: Int) = android.graphics.drawable.GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        setStroke(strokeWidth, stroke)
    }

    private fun withAlpha(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)
    private fun mutedColor(): Int = if (isLightColor(colors.text)) Color.parseColor("#A6AAB8") else Color.parseColor("#5B6070")

    private fun isLightColor(color: Int): Boolean {
        val red = Color.red(color); val green = Color.green(color); val blue = Color.blue(color)
        return (red * 299 + green * 587 + blue * 114) / 1000 >= 160
    }
}
