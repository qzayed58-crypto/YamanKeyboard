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

/** Exclusive Android/Groq/Gemini/Cloudflare/Deepgram provider selector and local key manager for all voice-input buttons. */
internal class VoiceTranscriptionSettingsPopup(
    private val context: Context,
    private val anchor: View,
    private val popupHost: View,
    private val topRow: () -> View,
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
                .getString("theme", KeyboardPreferences.DEFAULT_THEME) ?: ""
            return KeyboardThemes.resolve(context, theme)
        }
    private var provider = "android"
    private var viewedProvider: String? = null
    private var groqKeys: List<VoiceTranscriptionApiKeySummary> = emptyList()
    private var geminiKeys: List<VoiceTranscriptionApiKeySummary> = emptyList()
    private var cloudflareKeys: List<VoiceTranscriptionApiKeySummary> = emptyList()
    private var deepgramKeys: List<VoiceTranscriptionApiKeySummary> = emptyList()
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
        status: String,
        geminiKeys: List<VoiceTranscriptionApiKeySummary> = emptyList(),
        cloudflareKeys: List<VoiceTranscriptionApiKeySummary> = emptyList(),
        deepgramKeys: List<VoiceTranscriptionApiKeySummary> = emptyList(),
    ) {
        this.provider = provider
        if (viewedProvider == null) viewedProvider = provider
        this.groqKeys = groqKeys
        this.geminiKeys = geminiKeys
        this.cloudflareKeys = cloudflareKeys
        this.deepgramKeys = deepgramKeys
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
            is KeyAction.Text -> {
                val oldLength = editable.length
                val replacedLength = end - start
                editable.replace(start, end, action.text)
                val acceptedLength = (editable.length - (oldLength - replacedLength)).coerceAtLeast(0)
                input.setSelection((start + acceptedLength).coerceIn(0, editable.length))
            }
            KeyAction.Space -> {
                val oldLength = editable.length
                val replacedLength = end - start
                editable.replace(start, end, " ")
                val acceptedLength = (editable.length - (oldLength - replacedLength)).coerceAtLeast(0)
                input.setSelection((start + acceptedLength).coerceIn(0, editable.length))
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
        viewedProvider = null
    }

    private fun render() {
        val target = settingsBody ?: return
        val scroll = settingsScroll ?: return
        val previousScroll = scroll.scrollY
        target.removeAllViews()
        val displayedProvider = viewedProvider ?: provider
        val providerRows = listOf(
            listOf("android" to "Android", "groq" to "Groq", "gemini" to "Gemini"),
            listOf("cloudflare" to "Cloudflare", "deepgram" to "Deepgram"),
        )
        providerRows.forEach { rowItems ->
            val providerChoices = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutDirection = direction()
            }
            rowItems.forEach { (id, title) ->
                val selected = provider == id
                val viewing = displayedProvider == id
                val bgColor = when {
                    selected -> ApiKeyUiPalette.SELECTED_PROVIDER_GREEN
                    viewing -> withAlpha(colors.accent, 36)
                    else -> colors.background
                }
                val fgColor = when {
                    selected -> Color.WHITE
                    viewing -> colors.accent
                    else -> colors.text
                }
                providerChoices.addView(actionButton(
                    title,
                    bgColor,
                    fgColor,
                ) {
                    viewedProvider = id
                    if (!selected) onSelectProvider(id)
                    render()
                }.apply {
                    contentDescription = "$title ${if (selected) label("محدد", "selected") else label("غير محدد", "not selected")}"
                }, LinearLayout.LayoutParams(0, dp(38), 1f).apply { setMargins(dp(2), 0, dp(2), 0) })
            }
            target.addView(providerChoices, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)).apply {
                bottomMargin = dp(2)
            })
        }
        target.addView(text(
            label(
                "يُفعّل مزوّد واحد فقط. اضغط على أي مزوّد لإضافة مفتاح API الخاص به، ثم اختره يدويًا لتفعيله. خيار Android يبقي التعرّف الحالي عبر النظام. لا يبدأ AI أو الترجمة تلقائيًا.",
                "Exactly one provider is active. Tap any provider to add its API key, then select it manually to activate it. Android keeps the existing system recognizer. AI and translation are never started automatically.",
            ), 11,
        ).apply { gravity = Gravity.CENTER; setPadding(dp(4), dp(2), dp(4), dp(7)) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val isDisplayedActive = provider == displayedProvider
        when (displayedProvider) {
            "android" -> providerSection(target, isDisplayedActive) { card ->
                card.addView(text(
                    label("التعرّف الحالي عبر نظام Android هو الخيار الافتراضي.", "The existing Android system recognizer is the default voice provider."),
                    12, true,
                ).apply { gravity = Gravity.CENTER; setPadding(dp(4), dp(5), dp(4), dp(5)) },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
            "groq" -> providerSection(target, isDisplayedActive) { card ->
                card.addView(text("Groq API", 13, true).apply { gravity = Gravity.CENTER },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(30)))
                keySection(card, "groq", groqKeys)
                card.addView(text(
                    label(
                        "حدود Groq المجانية المنشورة: 20 طلبًا/دقيقة، 2,000/يوم، 7,200 ثانية صوت/ساعة، و28,800/يوم؛ الحد الأقصى للملف 25 MB. قد تختلف الحصة حسب الحساب. عند رفض الحصة يتوقف الطلب بلا إعادة أو تدوير للمفاتيح.",
                        "Published Groq Free limits: 20 requests/minute, 2,000/day, 7,200 audio seconds/hour, and 28,800/day; maximum file size is 25 MB. Account limits vary. Quota errors stop the request without retry or key rotation.",
                    ), 10,
                ).apply { setTextColor(mutedColor()); gravity = if (arabic) Gravity.RIGHT else Gravity.LEFT; setPadding(dp(6), dp(5), dp(6), dp(3)) },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
            "gemini" -> providerSection(target, isDisplayedActive) { card ->
                card.addView(text("Gemini API", 13, true).apply { gravity = Gravity.CENTER },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(30)))
                keySection(card, "gemini", geminiKeys)
                card.addView(text(
                    label(
                        "يستخدم Gemini نموذج التفريغ الصوتي المخصّص (gemini-3.5-transcribe). الحد الأقصى للملف 12 MB. قد تختلف الحصة حسب الحساب. عند رفض الحصة يتوقف الطلب بلا إعادة أو تدوير للمفاتيح.",
                        "Gemini uses the dedicated transcription model (gemini-3.5-transcribe). Maximum file size is 12 MB. Account limits vary. Quota errors stop the request without retry or key rotation.",
                    ), 10,
                ).apply { setTextColor(mutedColor()); gravity = if (arabic) Gravity.RIGHT else Gravity.LEFT; setPadding(dp(6), dp(5), dp(6), dp(3)) },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
            "cloudflare" -> providerSection(target, isDisplayedActive) { card ->
                card.addView(text("Cloudflare Workers AI", 13, true).apply { gravity = Gravity.CENTER },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(30)))
                keySection(card, "cloudflare", cloudflareKeys)
                card.addView(text(
                    label(
                        "أدخل المفتاح بصيغة ACCOUNT_ID:API_TOKEN (معرّف الحساب ثم نقطتان ثم رمز API). يستخدم نموذج @cf/openai/whisper؛ الحد الأقصى للملف 25 MB. عند رفض الحصة يتوقف الطلب بلا إعادة أو تدوير للمفاتيح.",
                        "Enter the credential as ACCOUNT_ID:API_TOKEN (Account ID, colon, then API token). Uses @cf/openai/whisper; maximum file size is 25 MB. Quota errors stop the request without retry or key rotation.",
                    ), 10,
                ).apply { setTextColor(mutedColor()); gravity = if (arabic) Gravity.RIGHT else Gravity.LEFT; setPadding(dp(6), dp(5), dp(6), dp(3)) },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
            "deepgram" -> providerSection(target, isDisplayedActive) { card ->
                card.addView(text("Deepgram API", 13, true).apply { gravity = Gravity.CENTER },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(30)))
                keySection(card, "deepgram", deepgramKeys)
                card.addView(text(
                    label(
                        "يستخدم Deepgram نموذج nova-3 مع التنسيق الذكي واكتشاف اللغة تلقائيًا؛ الحد الأقصى للملف 25 MB. عند رفض الحصة يتوقف الطلب بلا إعادة أو تدوير للمفاتيح.",
                        "Deepgram uses nova-3 with smart formatting and automatic language detection; maximum file size is 25 MB. Quota errors stop the request without retry or key rotation.",
                    ), 10,
                ).apply { setTextColor(mutedColor()); gravity = if (arabic) Gravity.RIGHT else Gravity.LEFT; setPadding(dp(6), dp(5), dp(6), dp(3)) },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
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

    private fun providerDisplayName(api: String): String = when (api) {
        "gemini" -> "Gemini"
        "cloudflare" -> "Cloudflare"
        "deepgram" -> "Deepgram"
        else -> "Groq"
    }

    private fun keySection(target: LinearLayout, api: String, keys: List<VoiceTranscriptionApiKeySummary>) {
        val title = providerDisplayName(api)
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
        val title = providerDisplayName(api)
        onEntryOpened()
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = direction()
            setPadding(dp(11), dp(10), dp(11), dp(10))
            background = rounded(colors.background, 14, colors.accent, dp(2))
        }
        panel.addView(text(
            label("مفتاح $title API", "$title API key"), 14, true,
        ).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(30)))
        val input = EditText(context).apply {
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(colors.text)
            setHintTextColor(withAlpha(colors.text, 120))
            hint = if (api == "cloudflare") {
                label("ACCOUNT_ID:API_TOKEN", "ACCOUNT_ID:API_TOKEN")
            } else {
                label("ألصق أو اكتب المفتاح", "Paste or type the key")
            }
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD or
                android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_DONE
            setSingleLine(true)
            filters = filters + ApiKeyInputFilter()
            showSoftInputOnFocus = false
            isFocusable = true
            isFocusableInTouchMode = true
            isCursorVisible = true
            background = rounded(colors.key, 10, withAlpha(colors.text, 36), dp(1))
            setPadding(dp(8), 0, dp(8), 0)
            contentDescription = label("مفتاح $title API", "$title API key")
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
                window.showAboveKeyboard(anchor, popupHost, topRow())
            }
        }
        input.requestFocus()
        keyInputFocused = true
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
