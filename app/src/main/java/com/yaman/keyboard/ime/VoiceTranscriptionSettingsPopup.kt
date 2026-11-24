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
    private val popupHost: View,
    private val onClose: () -> Unit,
    private val onSelectProvider: (String) -> Unit,
    private val onAddKey: (String, String) -> Unit,
    private val onSelectKey: (String, String) -> Unit,
    private val onDeleteKey: (String, String) -> Unit,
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
                .getString("theme", "") ?: ""
            return KeyboardThemes.resolve(context, theme)
        }
    private var provider = "android"
    private var groqKeys: List<VoiceTranscriptionApiKeySummary> = emptyList()
    private var geminiKeys: List<VoiceTranscriptionApiKeySummary> = emptyList()
    private var status = ""
    private var content: LinearLayout? = null
    private var settingsScroll: ScrollView? = null
    private var settingsBody: LinearLayout? = null
    private var entryPopup: PopupWindow? = null
    private var keyInput: EditText? = null
    private var keyInputProvider = "groq"
    private var keyInputFocused = false
    private var doneButton: View? = null
    private var pasteButton: View? = null
    private var suppressDismiss = false

    val isKeyInputFocused: Boolean get() = keyInputFocused
    internal val keyInputForTesting: EditText? get() = keyInput
    internal val doneButtonForTesting: View? get() = doneButton
    internal val pasteButtonForTesting: View? get() = pasteButton
    internal val isEntryPopupShowingForTesting: Boolean get() = entryPopup?.isShowing == true
    internal val isSettingsViewAttachedForTesting: Boolean get() = content?.parent != null
    internal val settingsContentForTesting: View? get() = content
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
        if (content?.parent != null && entryPopup?.isShowing != true) render()
    }

    fun contentView(): View {
        if (content == null) {
            val panel = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = direction()
                setPadding(dp(8), dp(4), dp(8), dp(6))
                setBackgroundColor(colors.background)
            }
            val heading = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = direction()
            }
            heading.addView(text(label("الصوت", "Voice"), 17, true).apply { gravity = Gravity.CENTER },
                LinearLayout.LayoutParams(0, dp(40), 1f))
            heading.addView(actionButton("×", colors.special, colors.text) { close() },
                LinearLayout.LayoutParams(dp(42), dp(36)))
            val scroll = ScrollView(context).apply {
                isFillViewport = true
                clipToPadding = false
                isVerticalScrollBarEnabled = true
            }
            val body = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = direction()
            }
            scroll.addView(body, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ))
            panel.addView(heading, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)))
            panel.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            content = panel
            settingsScroll = scroll
            settingsBody = body
        }
        render()
        return checkNotNull(content)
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
        entryPopup?.dismiss()
        entryPopup = null
        content = null
        settingsScroll = null
        settingsBody = null
        keyInput?.text?.clear()
        keyInput = null
        doneButton = null
        pasteButton = null
        keyInputFocused = false
    }

    private fun render() {
        val target = settingsBody ?: return
        val scroll = settingsScroll ?: return
        val previousScroll = scroll.scrollY
        target.removeAllViews()
        target.addView(text(
            label(
                "يُفعّل خيار واحد فقط من الخيارات الثلاثة. مع Groq أو Gemini، يُرسل التسجيل الكامل إلى API المختار بعد الضغط على تم أو زر الميكروفون. خيار Android يبقي التعرّف الحالي عبر النظام. لا يبدأ AI أو الترجمة تلقائيًا.",
                "Exactly one of the three providers is active. With Groq or Gemini, the complete recording is sent to that API after Done or the microphone button. Android keeps the existing system recognizer. AI and translation are never started automatically.",
            ), 11,
        ).apply { gravity = Gravity.CENTER; setPadding(dp(4), dp(2), dp(4), dp(7)) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        providerRow(target, "android", label("الافتراضي الحالي (Android)", "Current default (Android)"), label("التعرّف الحالي عبر النظام", "Existing Android recognizer"), provider == "android")
        providerSection(target, provider == "groq") { card ->
            providerRow(card, "groq", "Groq API", label("تفريغ الصوت عبر Groq", "Transcribe through Groq"), provider == "groq")
            keySection(card, "groq", groqKeys)
            card.addView(text(
                label(
                    "حدود Groq المجانية المنشورة: 20 طلبًا/دقيقة، 2,000/يوم، 7,200 ثانية صوت/ساعة، و28,800/يوم؛ الحد الأقصى للملف 25 MB. قد تختلف الحصة حسب الحساب. عند رفض الحصة يتوقف الطلب بلا إعادة أو تدوير للمفاتيح.",
                    "Published Groq Free limits: 20 requests/minute, 2,000/day, 7,200 audio seconds/hour, and 28,800/day; maximum file size is 25 MB. Account limits vary. Quota errors stop the request without retry or key rotation.",
                ), 10,
            ).apply { setTextColor(mutedColor()); gravity = if (arabic) Gravity.RIGHT else Gravity.LEFT; setPadding(dp(6), dp(5), dp(6), dp(3)) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        providerSection(target, provider == "gemini") { card ->
            providerRow(card, "gemini", "Gemini API", label("تفريغ الصوت عبر Gemini", "Transcribe through Gemini"), provider == "gemini")
            keySection(card, "gemini", geminiKeys)
            card.addView(text(
                label(
                    "خصوصية Gemini: يُرسل الصوت ضمن الطلب، دون Files API أو ملف محفوظ 48 ساعة. قد تستخدم Google مدخلات الخطة المجانية لتحسين منتجاتها. المجاني بلا رسوم؛ التقدير المدفوع نحو 0.005 دولار/دقيقة. لا يستطيع Yaman فرض الخطة المجانية؛ استخدم مشروعًا بلا فوترة لتجنب الرسوم. لا يوجد تبديل مدفوع تلقائيًا، وعند رفض الحصة يتوقف الطلب.",
                    "Gemini privacy: audio is inline in the request, without Files API or a file stored for 48 hours. Google may use Free-tier inputs to improve its products. Free tier is no charge; the paid estimate is about $0.005/minute. Yaman cannot enforce the Free tier; use a project without billing to avoid charges. There is no automatic paid fallback, and quota errors stop the request.",
                ), 10,
            ).apply { setTextColor(mutedColor()); gravity = if (arabic) Gravity.RIGHT else Gravity.LEFT; setPadding(dp(4), dp(5), dp(4), dp(3)) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        if (status.isNotBlank()) target.addView(text(status, 11).apply {
            gravity = Gravity.CENTER
            setTextColor(colors.accent)
            setPadding(dp(3), dp(7), dp(3), dp(5))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        scroll.post { scroll.scrollTo(0, previousScroll) }
    }

    private fun providerSection(target: LinearLayout, selected: Boolean, content: (LinearLayout) -> Unit) {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = direction()
            setPadding(dp(8), dp(7), dp(8), dp(7))
            background = rounded(
                if (selected) withAlpha(colors.accent, 28) else colors.key,
                14,
                if (selected) colors.accent else withAlpha(colors.text, 55),
                dp(if (selected) 2 else 1),
            )
        }
        content(card)
        target.addView(card, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { setMargins(dp(2), dp(5), dp(2), dp(5)) })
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
        target.addView(text(label("مفاتيح $title", "$title keys"), 12, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(3), dp(3), dp(3), 0)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(32)))
        val addButton = actionButton(label("إضافة +", "Add +"), colors.accent, Color.WHITE) { showKeyEntry(api) }
        target.addView(addButton, LinearLayout.LayoutParams(dp(150), dp(42)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setMargins(0, dp(2), 0, dp(5))
        })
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
        onEntryOpened()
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
                if (!suppressDismiss) onEntryClosed()
            }
        }
        val window = checkNotNull(entryPopup)
        popupHost.post {
            if (entryPopup === window && !window.isShowing && popupHost.isAttachedToWindow) {
                showEntryLikeLetterShortcut(window)
            }
        }
        input.requestFocus()
        keyInputFocused = true
    }

    private fun showEntryLikeLetterShortcut(window: PopupWindow) {
        val width = window.width.takeIf { it > 0 } ?: return
        if (anchor.width <= 0 || popupHost.width <= 0) return
        window.contentView.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val height = window.contentView.measuredHeight.coerceAtLeast(1)
        val anchorLocation = IntArray(2)
        val hostLocation = IntArray(2)
        anchor.getLocationInWindow(anchorLocation)
        popupHost.getLocationInWindow(hostLocation)
        val leftLimit = (popupHost.width - width - dp(4)).coerceAtLeast(dp(4))
        val left = (anchorLocation[0] - hostLocation[0] + anchor.width / 2 - width / 2)
            .coerceIn(dp(4), leftLimit)
        val topLimit = (popupHost.height - height - dp(4)).coerceAtLeast(dp(4))
        val top = (anchorLocation[1] - hostLocation[1] - height - dp(6))
            .coerceIn(dp(4), topLimit)
        window.showAtLocation(popupHost, Gravity.TOP or Gravity.LEFT, left, top)
    }

    private fun finishKeyEntry() {
        val entered = keyInput?.text?.toString().orEmpty()
        val provider = keyInputProvider
        val active = entryPopup
        active?.dismiss()
        if (entered.isNotBlank()) onAddKey(provider, entered)
        if (content?.parent != null) render()
    }

    private fun close() {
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
