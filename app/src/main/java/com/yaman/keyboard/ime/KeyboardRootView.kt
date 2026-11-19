package com.yaman.keyboard.ime

import android.content.ClipData
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.yaman.keyboard.translate.TranslationLanguages

/** Native toolbar and panels shown above the real Android keyboard input grid. */
class KeyboardRootView(context: Context, private val listener: Listener) : LinearLayout(context) {
    interface Listener {
        fun onKey(action: KeyAction)
        fun onUiAction(action: String, value: String = "")
    }

    private val toolbar = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val suggestions = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER }
    private val body = FrameLayout(context)
    private val keyboard = KeyboardView(context).apply { listener = object : KeyboardView.Listener { override fun onKey(action: KeyAction) { this@KeyboardRootView.listener.onKey(action) } } }
    private var selectedPanel: String? = null
    private var selectedEmojiCategory = "flowers"
    private var currentTarget = "en"
    private var lastPrefs = KeyboardPreferences()
    private var isArabic = true
    private var lastClipRows: List<Pair<String, Boolean>> = emptyList()
    private var lastRecents: List<String> = emptyList()
    private var selectedText: String = ""
    private var suggestionsNow: List<String> = emptyList()
    private var keyboardLayout: KeyboardLayout = KeyboardLayouts.english
    private var shiftState = ShiftState.OFF
    private var enterText = "⏎"
    private var spaceText = "English"
    private var speechMessage = ""

    private val accent: Int get() = KeyboardThemes.resolve(context, lastPrefs.theme).accent
    private val textColor: Int get() = KeyboardThemes.resolve(context, lastPrefs.theme).text
    private val panelColor: Int get() = KeyboardThemes.resolve(context, lastPrefs.theme).background
    private val keyColor: Int get() = KeyboardThemes.resolve(context, lastPrefs.theme).key
    private val specialColor: Int get() = KeyboardThemes.resolve(context, lastPrefs.theme).special
    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()

    init {
        orientation = VERTICAL
        setBackgroundColor(panelColor)
        addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(toolbar, LayoutParams(LayoutParams.WRAP_CONTENT, dp(42)))
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(42)))
        addView(suggestions, LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
        addView(body, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        showKeyboard()
    }

    fun render(
        prefs: KeyboardPreferences,
        layout: KeyboardLayout,
        shift: ShiftState,
        enterLabel: String,
        lang: Lang,
        suggested: List<String>,
        clipItems: List<Pair<String, Boolean>>,
        recentItems: List<String>,
        chosenText: String,
        micMessage: String,
    ) {
        lastPrefs = prefs; keyboardLayout = layout; shiftState = shift; enterText = enterLabel
        spaceText = lang.displayName; suggestionsNow = suggested; lastClipRows = clipItems
        lastRecents = recentItems; selectedText = chosenText; speechMessage = micMessage
        currentTarget = context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
            .getString("translate_target", currentTarget) ?: currentTarget
        isArabic = prefs.appLanguage == "ar" || (prefs.appLanguage == "system" &&
            (resources.configuration.locales[0]?.language ?: "en").startsWith("ar"))
        setBackgroundColor(panelColor)
        val panelHeight = dp(prefs.keyHeight * layout.rows.size + prefs.keyGap * (layout.rows.size - 1) + 8)
        body.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, panelHeight)
        keyboard.preferences = prefs
        keyboard.layout = layout
        keyboard.shift = shift
        keyboard.enterLabel = enterLabel
        keyboard.spaceLabel = lang.displayName
        renderToolbar()
        renderSuggestions()
        renderBody()
    }

    fun setPanel(panel: String?) { selectedPanel = panel; renderSuggestions(); renderBody() }

    private fun label(ar: String, en: String) = if (isArabic) ar else en

    private fun renderToolbar() {
        toolbar.removeAllViews()
        val data = listOf(
            "set" to "⚙", "clip" to "▤", "emo" to "☺", "tr" to "文", "mic" to "🎙"
        ).toMap()
        val names = mapOf("set" to label("الإعدادات", "Settings"), "clip" to label("الحافظة", "Clipboard"),
            "emo" to label("الرموز التعبيرية", "Emoji"), "tr" to label("الترجمة", "Translate"), "mic" to label("الإملاء", "Dictation"))
        lastPrefs.toolbarOrder.forEach { id ->
            val v = TextView(context).apply {
                text = data[id] ?: "•"
                textSize = 21f
                gravity = Gravity.CENTER
                contentDescription = names[id]
                isFocusable = true
                setTextColor(if (selectedPanel == id || (id == "tr" && selectedPanel == "translate")) accent else textColor)
                setBackgroundColor(Color.TRANSPARENT)
                setOnClickListener { listener.onUiAction("tool", id) }
                if (Build.VERSION.SDK_INT >= 24) {
                    setOnLongClickListener {
                        val payload = ClipData.newPlainText("yaman-tool", id)
                        startDragAndDrop(payload, DragShadowBuilder(this), id, 0)
                    }
                    setOnDragListener { view, event ->
                        when (event.action) {
                            android.view.DragEvent.ACTION_DROP -> {
                                val source = event.localState as? String
                                val target = view.tag as? String
                                if (source != null && target != null && source != target) {
                                    val order = lastPrefs.toolbarOrder.toMutableList()
                                    order.remove(source); order.add(order.indexOf(target).coerceAtLeast(0), source)
                                    listener.onUiAction("toolbar_order", order.joinToString(","))
                                }
                                true
                            }
                            else -> true
                        }
                    }
                }
                tag = id
            }
            toolbar.addView(v, LayoutParams(dp(54), dp(42)))
        }
    }

    private fun renderSuggestions() {
        suggestions.removeAllViews()
        suggestions.visibility = if (suggestionsNow.isEmpty() || keyboardLayout.id != "en" || selectedPanel != null) View.GONE else View.VISIBLE
        if (suggestions.visibility == View.GONE) return
        repeat(3) { index ->
            val word = suggestionsNow.getOrNull(index).orEmpty()
            val v = TextView(context).apply {
                text = word; textSize = 15f; gravity = Gravity.CENTER
                setTextColor(textColor); isClickable = word.isNotEmpty()
                setOnClickListener { if (word.isNotEmpty()) listener.onUiAction("suggest", word) }
                if (index == 1) background = rounded(specialColor, 8)
            }
            suggestions.addView(v, LayoutParams(0, dp(32), 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
    }

    private fun renderBody() {
        body.removeAllViews()
        if (selectedPanel == null) {
            body.addView(keyboard, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            return
        }
        val panel = LinearLayout(context).apply { orientation = VERTICAL; setBackgroundColor(panelColor); setPadding(dp(6), dp(4), dp(6), dp(4)) }
        body.addView(ScrollView(context).apply { isFillViewport = true; addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)) },
            FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        when (selectedPanel) {
            "set" -> settingsPanel(panel)
            "clip" -> clipboardPanel(panel)
            "emo" -> emojiPanel(panel)
            "translate" -> translatePanel(panel)
            "mic" -> micPanel(panel)
            else -> showKeyboard()
        }
    }

    private fun settingsPanel(panel: LinearLayout) {
        val row = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(title(label("ارتفاع المفاتيح", "Key height")), LayoutParams(0, dp(38), 1f))
        row.addView(title("${lastPrefs.keyHeight} dp"), LayoutParams(dp(56), dp(38)))
        panel.addView(row)
        val seek = SeekBar(context).apply {
            max = 32; progress = lastPrefs.keyHeight - 34
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) { row.getChildAt(1).let { (it as TextView).text = "${value + 34} dp" } }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) { listener.onUiAction("setting", "key_height|${(bar?.progress ?: 12) + 34}") }
            })
        }
        panel.addView(seek, LayoutParams(LayoutParams.MATCH_PARENT, dp(42)))
        choiceRow(panel, label("اللغة الافتراضية", "Default language"), "default_language", listOf("ar" to "العربية", "en" to "English"), lastPrefs.defaultLanguage)
        choiceRow(panel, label("لغة الواجهة", "App language"), "app_language", listOf("ar" to "العربية", "system" to label("النظام", "System")), lastPrefs.appLanguage)
        choiceRow(panel, label("حجم الأحرف", "Letter size"), "font_size", listOf("16" to "16", "19" to "19", "22" to "22", "25" to "25"), lastPrefs.fontSize.toString())
        choiceRow(panel, label("سمك الأحرف", "Letter weight"), "font_weight", listOf("300" to label("رفيع", "Thin"), "400" to label("عادي", "Regular"), "700" to label("عريض", "Bold")), lastPrefs.fontWeight.toString())
        choiceRow(panel, label("تباعد المفاتيح", "Key spacing"), "key_gap", listOf("2" to label("ضيق", "Tight"), "4" to label("متوسط", "Medium"), "8" to label("واسع", "Wide")), lastPrefs.keyGap.toString())
        val themes = listOf("" to label("تلقائي", "Auto"), "light" to label("فاتح", "Light"), "dark" to label("داكن", "Dark"),
            "ocean" to label("محيطي", "Ocean"), "midnight" to label("ليلي", "Midnight"), "ruby" to label("ياقوتي", "Ruby"),
            "rose" to label("وردي", "Rose"), "emerald" to label("زمردي", "Emerald"), "mint" to label("نعناعي", "Mint"),
            "violet" to label("بنفسجي", "Violet"), "sunset" to label("غروب", "Sunset"), "gold" to label("ذهبي", "Gold"), "graphite" to label("فحمي", "Graphite"))
        choiceRow(panel, label("المظهر", "Theme"), "theme", themes, lastPrefs.theme)
        choiceRow(panel, label("تعلّم الكلمات", "Word learning"), "learn_words", listOf("true" to label("مفعّل", "On"), "false" to label("متوقف", "Off")), lastPrefs.learnWords.toString())
        panel.addView(title(label("اسحب رموز شريط الأدوات لإعادة ترتيبها.", "Drag toolbar icons to reorder them.")), LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
    }

    private fun choiceRow(parent: LinearLayout, heading: String, key: String, options: List<Pair<String, String>>, current: String) {
        parent.addView(title(heading), LayoutParams(LayoutParams.MATCH_PARENT, dp(28)))
        val scroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        options.forEach { (value, caption) ->
            val b = button(caption, if (value == current) accent else specialColor) {
                listener.onUiAction("setting", "$key|$value")
            }
            b.textSize = 13f
            row.addView(b, LayoutParams(LayoutParams.WRAP_CONTENT, dp(34)).apply { setMargins(dp(2), 0, dp(2), dp(2)) })
        }
        scroll.addView(row); parent.addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, dp(38)))
    }

    private fun clipboardPanel(panel: LinearLayout) {
        panel.addView(title(label("الحافظة — اضغط على النص للصقه", "Clipboard — tap text to paste")), LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
        if (lastClipRows.isEmpty()) {
            panel.addView(title(label("لا توجد مقاطع محفوظة. انسخ نصاً ثم افتح الحافظة.", "No clips yet. Copy text, then open the clipboard.")), LayoutParams(LayoutParams.MATCH_PARENT, dp(52)))
            return
        }
        lastClipRows.forEachIndexed { index, (text, pinned) ->
            val card = LinearLayout(context).apply { orientation = VERTICAL; setPadding(dp(7), dp(4), dp(7), dp(4)); background = rounded(keyColor, 8) }
            val value = TextView(context).apply { this.text = (if (pinned) "📌 " else "") + text; textSize = 14f; setTextColor(textColor); maxLines = 2; gravity = if (isArabic) Gravity.RIGHT else Gravity.LEFT; setOnClickListener { listener.onUiAction("clip_paste", index.toString()) } }
            card.addView(value, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            val buttons = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.END }
            buttons.addView(button(label("لصق", "Paste"), "clip_paste", index.toString()), LayoutParams(0, dp(32), 1f))
            buttons.addView(button(if (pinned) label("إلغاء التثبيت", "Unpin") else label("تثبيت", "Pin"), "clip_pin", index.toString()), LayoutParams(0, dp(32), 1f))
            buttons.addView(button(label("حذف", "Delete"), "clip_delete", index.toString()), LayoutParams(0, dp(32), 1f))
            card.addView(buttons); panel.addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, dp(5)) })
        }
    }

    private fun emojiPanel(panel: LinearLayout) {
        val categoriesScroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
        val categories = LinearLayout(context).apply { orientation = HORIZONTAL }
        EmojiCatalog.categories.forEach { cat ->
            val b = button(cat.icon, if (cat.id == selectedEmojiCategory) accent else specialColor) {
                selectedEmojiCategory = cat.id; renderBody()
            }
            b.contentDescription = if (isArabic) cat.nameAr else cat.nameEn
            categories.addView(b, LayoutParams(dp(46), dp(38)).apply { setMargins(dp(2), 0, dp(2), 0) })
        }
        categoriesScroll.addView(categories); panel.addView(categoriesScroll)
        val items = if (selectedEmojiCategory == "recent") lastRecents.map { EmojiItem(it, it) } else EmojiCatalog.load(context).items(selectedEmojiCategory)
        if (items.isEmpty()) {
            panel.addView(title(label("لا توجد رموز حديثة بعد.", "No recent symbols yet.")), LayoutParams(LayoutParams.MATCH_PARENT, dp(46)))
            return
        }
        val grid = GridLayout(context).apply { columnCount = 8; alignmentMode = GridLayout.ALIGN_BOUNDS }
        items.forEach { item ->
            val cell = TextView(context).apply {
                text = item.label; textSize = if (item.label.length > 3) 18f else 23f; gravity = Gravity.CENTER
                setTextColor(textColor); background = rounded(keyColor, 5)
                contentDescription = item.label
                setOnClickListener {
                    if (item.after.isNotEmpty()) listener.onUiAction("emoji_pair", item.before + "\u0000" + item.after)
                    else listener.onUiAction("emoji_insert", item.before)
                }
            }
            grid.addView(cell, GridLayout.LayoutParams().apply { width = dp(40); height = dp(40); setMargins(dp(2), dp(2), dp(2), dp(2)) })
        }
        panel.addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private fun translatePanel(panel: LinearLayout) {
        panel.addView(title(label("الترجمة — المصدر يُكتشف تلقائياً", "Translate — source language is automatic")), LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
        val preview = TextView(context).apply {
            text = if (selectedText.isBlank()) label("لا يوجد نص محدد؛ سيُستخدم آخر 300 حرف قبل المؤشر.", "No selection; the last 300 characters before the cursor will be used.") else selectedText
            textSize = 15f; setTextColor(textColor); setPadding(dp(8), dp(8), dp(8), dp(8)); maxLines = 4; background = rounded(keyColor, 8)
        }
        panel.addView(preview, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        panel.addView(title(label("لغة الهدف", "Target language")), LayoutParams(LayoutParams.MATCH_PARENT, dp(30)))
        val languageScroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
        val languageRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        TranslationLanguages.all.forEach { language ->
            val b = button(language.code, if (language.code == currentTarget) accent else specialColor) {
                currentTarget = language.code
                listener.onUiAction("translate_target", language.code)
                renderBody()
            }
            b.contentDescription = language.name
            languageRow.addView(b, LayoutParams(dp(56), dp(36)).apply { setMargins(dp(2), 0, dp(2), 0) })
        }
        languageScroll.addView(languageRow); panel.addView(languageScroll)
        panel.addView(button(label("فتح Google Translate", "Open Google Translate"), "translate", selectedText), LayoutParams(LayoutParams.MATCH_PARENT, dp(42)))
        panel.addView(title(label("سيُرسل النص الظاهر أعلاه إلى Google عند الضغط على زر الفتح فقط.", "The text shown above is sent to Google only when you tap Open.")), LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
    }

    private fun micPanel(panel: LinearLayout) {
        panel.addView(title(label("الإملاء الصوتي", "Voice dictation")), LayoutParams(LayoutParams.MATCH_PARENT, dp(36)))
        panel.addView(button(label("بدء الإملاء", "Start dictation"), "dictate", ""), LayoutParams(LayoutParams.MATCH_PARENT, dp(46)))
        panel.addView(title(speechMessage.ifBlank { label("تستخدم هذه الميزة خدمة التعرف الصوتي المتاحة على جهازك.", "Uses the speech recognition service available on your device.") }), LayoutParams(LayoutParams.MATCH_PARENT, dp(46)))
    }

    private fun showKeyboard() {
        body.removeAllViews()
        body.addView(keyboard, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private fun button(text: String, action: String, value: String): TextView = button(text, specialColor) {
        listener.onUiAction(action, value)
    }

    private fun button(text: String, color: Int, click: () -> Unit): TextView = TextView(context).apply {
        this.text = text; textSize = 14f; gravity = Gravity.CENTER; setTextColor(textColor)
        background = rounded(color, 7); isClickable = true; isFocusable = true; setOnClickListener { click() }
    }

    private fun title(text: String): TextView = TextView(context).apply {
        this.text = text; textSize = 14f; gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
        setTextColor(textColor); typeface = Typeface.DEFAULT
    }

    private fun rounded(color: Int, radius: Int): GradientDrawable = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }
}
