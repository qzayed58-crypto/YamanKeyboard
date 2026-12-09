package com.yaman.keyboard.ime

import org.junit.Assert.*
import org.junit.Test

class KeyboardLayoutsTest {
    private val japanesePages = (0..1).map { KeyboardLayouts.japanesePage(it) }
    private val all = listOf(KeyboardLayouts.english, KeyboardLayouts.arabic, Lang.ID.layout) + japanesePages +
        listOf(Lang.EN, Lang.AR, Lang.ID).flatMap { language ->
            (0..1).flatMap { page -> listOf(false, true).map { shifted -> KeyboardLayouts.symbolsFor(language, page, shifted) } }
        }
    private fun KeyboardLayout.keys() = rows.flatten()
    private fun KeyboardLayout.texts() =
        keys().map { it.action }.filterIsInstance<KeyAction.Text>().map { it.text }

    @Test fun everyRowIsNonEmpty() = all.forEach { l -> l.rows.forEach { assertTrue(l.id, it.isNotEmpty()) } }

    @Test fun everyLayoutHasCoreKeys() = all.forEach { l ->
        val actions = l.keys().map { it.action }
        assertTrue(l.id, KeyAction.Space in actions)
        assertTrue(l.id, KeyAction.Enter in actions)
        assertTrue(l.id, KeyAction.Backspace in actions)
        assertTrue(l.id, KeyAction.SwitchLanguage in actions)
    }

    @Test fun noDuplicatePrimaryKeys() = all.forEach { l ->
        assertEquals(l.id, l.texts().size, l.texts().toSet().size)
    }

    @Test fun longPressPopupsNeverRepeatTheirOwnKeys() = all.forEach { layout ->
        layout.keys().forEach { key ->
            val baseCharacter = (key.action as? KeyAction.Text)?.text ?: key.label
            assertEquals("${layout.id}: duplicate options for ${key.label}", key.popup.size, key.popup.toSet().size)
            assertFalse("${layout.id}: ${key.label} repeats itself in its popup", baseCharacter in key.popup)
        }
    }

    @Test fun arabicHasAll28BaseLetters() {
        val present = KeyboardLayouts.arabic.texts().toSet()
        "ابتثجحخدذرزسشصضطظعغفقكلمنهوي".forEach { assertTrue("missing $it", it.toString() in present) }
    }

    @Test fun arabicWawShowsPlainWawAndOffersHamzaOnLongPress() {
        val waw = KeyboardLayouts.arabic.keys().single { (it.action as? KeyAction.Text)?.text == "و" }
        val alif = KeyboardLayouts.arabic.keys().single { (it.action as? KeyAction.Text)?.text == "ا" }
        assertEquals(listOf("ؤ"), waw.popup)
        assertFalse("ؤ must not remain a separate primary key", "ؤ" in KeyboardLayouts.arabic.texts())
        assertFalse("ؤ belongs under waw, not alif", "ؤ" in alif.popup)
    }

    @Test fun arabicLongPressKeepsDistinctVariantsWithoutRepeatingItsBase() {
        val layout = KeyboardLayouts.arabic
        fun popupFor(character: String) = layout.keys()
            .single { (it.action as? KeyAction.Text)?.text == character }
            .popup

        assertEquals(listOf("إ", "آ"), popupFor("ا"))
        assertEquals(listOf("ئ"), popupFor("ى"))
        assertEquals(listOf("ة"), popupFor("ه"))
        assertEquals(emptyList<String>(), popupFor("ي"))
        assertTrue("أ remains a regular key", "أ" in layout.texts())
        assertTrue("ة stays as a distinct variant under ه", "ة" in layout.texts())
        assertTrue("ء remains a regular key", "ء" in layout.texts())
        assertFalse("ئ is a long-press variant, not a regular key", "ئ" in layout.texts())
    }

    @Test fun arabicLetterRowsKeepDdadAndMatchRequestedBottomSequence() {
        val layout = KeyboardLayouts.arabic
        fun textRow(index: Int) = layout.rows[index]
            .filter { it.action is KeyAction.Text }
            .joinToString("") { it.label }

        assertEquals("ضصثقفغعهخحج", textRow(1))
        assertEquals("شسيبلاتنمكط", textRow(2))
        assertEquals("زرذدأىءةوظ", textRow(3))
    }

    @Test fun arabicLetterRowKeepsWideBackspaceAfterDdadIsAdded() {
        val row = KeyboardLayouts.arabic.rows[3]
        val backspace = row.last()
        assertEquals(KeyAction.Backspace, backspace.action)
        assertEquals(2.5f, backspace.weight)
        assertEquals(12.5f, row.sumOf { it.weight.toDouble() }.toFloat())
    }

    @Test fun englishHasAll26Letters() {
        val present = KeyboardLayouts.english.texts().toSet()
        ('a'..'z').forEach { assertTrue("missing $it", it.toString() in present) }
    }

    @Test fun englishHasNoGeneratedAccentOptionsAndOtherLatinLayoutsKeepTheirs() {
        val englishLetters = KeyboardLayouts.english.keys().filter { key ->
            val text = (key.action as? KeyAction.Text)?.text
            text?.length == 1 && text[0] in 'a'..'z'
        }
        assertEquals(26, englishLetters.size)
        assertTrue(englishLetters.all { it.popup.isEmpty() })
        fun iPopup(layout: KeyboardLayout) = layout.keys()
            .single { (it.action as? KeyAction.Text)?.text == "i" }
            .popup
        val iAccents = listOf("ì", "í", "î", "ï")
        assertEquals(iAccents, iPopup(KeyboardLayouts.indonesian))
        assertEquals(iAccents, iPopup(KeyboardLayouts.french))
        assertEquals(iAccents, iPopup(KeyboardLayouts.spanish))
        assertEquals("I agree.", LetterShortcutDefaults.phrase("en", "i"))
    }

    @Test fun arabicDigitsAvailableOnNumberRow() {
        val one = KeyboardLayouts.arabic.rows[0].first { (it.action as KeyAction.Text).text == "1" }
        assertEquals(listOf("١"), one.popup)
    }

    @Test fun englishNumberRowOffersArabicIndicDigitsOnLongPress() {
        val row = KeyboardLayouts.english.rows[0]
        assertEquals("1234567890", row.map { (it.action as KeyAction.Text).text }.joinToString(""))
        assertEquals("١٢٣٤٥٦٧٨٩٠", row.map { it.popup.single() }.joinToString(""))
    }

    @Test fun symbolsLayoutShowsArabicIndicDigitsUnderWesternDigits() {
        assertEquals("1234567890", KeyboardLayouts.symbols.rows[0].map { (it.action as KeyAction.Text).text }.joinToString(""))
        assertEquals("٠١٢٣٤٥٦٧٨٩", KeyboardLayouts.symbols.rows[1].map { (it.action as KeyAction.Text).text }.joinToString(""))
    }

    @Test fun backspaceRepeatRateIsTenPerSecondAfterInitialHold() {
        assertEquals(250L, KeyboardTiming.BACKSPACE_INITIAL_HOLD_MS)
        assertEquals(100L, KeyboardTiming.BACKSPACE_REPEAT_INTERVAL_MS)
    }

    @Test fun backspaceFromEmojiPanelKeepsThePanelOpen() {
        assertTrue(shouldKeepEmojiPanelVisible("emo", KeyAction.Backspace))
        assertFalse(shouldKeepEmojiPanelVisible("emo", KeyAction.Space))
        assertFalse(shouldKeepEmojiPanelVisible("clip", KeyAction.Backspace))
    }

    @Test fun dictationFallbackFollowsKeyboardAndOffersArabicEnglishSwitching() {
        assertEquals(DictationLanguagePolicy.ARABIC, DictationLanguagePolicy.fallbackFor(Lang.AR))
        assertEquals(DictationLanguagePolicy.ENGLISH, DictationLanguagePolicy.fallbackFor(Lang.EN))
        assertEquals(DictationLanguagePolicy.INDONESIAN, DictationLanguagePolicy.fallbackFor(Lang.ID))
        assertEquals(listOf("ar-SA", "en-US"), DictationLanguagePolicy.bilingualTags)
    }

    @Test fun indonesianUsesTheExistingLatinQwertyLayout() {
        assertEquals("id", Lang.ID.layout.id)
        assertEquals("qwertyuiop", Lang.ID.layout.rows[1].joinToString("") { it.label })
        assertEquals(Lang.ID, Lang.fromId("id"))
    }

    @Test fun japanesePagesContainTwentyThreeHiraganaKeysAndKeepThePageToggleInPlace() {
        val pageLetters = japanesePages.map { page ->
            page.rows.drop(1).take(2).flatten().map { (it.action as? KeyAction.Text)?.text.orEmpty() } +
                page.rows[3].filter { it.action is KeyAction.Text }.map { (it.action as KeyAction.Text).text }
        }
        assertEquals(listOf(23, 23), pageLetters.map { it.size })
        assertTrue(pageLetters.all { it.size == it.toSet().size })
        assertEquals(
            listOf("のにたいはをとるしてなかれらもうすりこまさきめ", "くあけんえよつやそわちみせろおほへむねひふゆぬ"),
            pageLetters.map { it.joinToString("") },
        )
        assertEquals(46, pageLetters.flatten().size)
        assertEquals(46, pageLetters.flatten().toSet().size)
        assertEquals(
            "あいうえおかきくけこさしすせそたちつてとなにぬねのはひふへほまみむめもやゆよらりるれろわをん".map { it.toString() }.toSet(),
            pageLetters.flatten().toSet(),
        )
        assertEquals(
            listOf(listOf(9, 9, 5), listOf(9, 9, 5)),
            japanesePages.map { page ->
                page.rows.drop(1).take(2).map { it.size } +
                    page.rows[3].count { it.action is KeyAction.Text }
            },
        )
        val pageLabels = listOf("くあ…", "のに…")
        japanesePages.forEachIndexed { index, page ->
            val pageKey = page.rows[3].first()
            assertEquals(pageLabels[index], pageKey.label)
            assertEquals(KeyAction.ToggleSymbolPage, pageKey.action)
            assertEquals(2.5f, pageKey.weight)
            assertEquals(KeyAction.Backspace, page.rows[3].last().action)
        }
        assertEquals(KeyboardLayouts.japanese.rows[3].first(), japanesePages[0].rows[3].first())
        val smallKanaKey = KeyboardLayouts.japanese.rows.last()[4]
        assertEquals("ぁ", smallKanaKey.label)
        assertEquals(KeyAction.SwitchHarakat, smallKanaKey.action)
    }

    @Test fun japaneseSmallKanaPopupUsesFiveFiveThenTwoExactSmallForms() {
        assertEquals(
            listOf(
                listOf("ぁ", "ぃ", "ぅ", "ぇ", "ぉ"),
                listOf("ゃ", "ゅ", "ょ", "っ", "ゎ"),
                listOf("゛", "゜"),
            ),
            KeyboardLayouts.japaneseSmallKanaRows,
        )
        assertEquals(listOf(5, 5, 2), KeyboardLayouts.japaneseSmallKanaRows.map { it.size })
    }

    @Test fun japanesePagePersistsOnTypedInputUntilThePageToggleIsPressedAgain() {
        val ordinaryInput = listOf(
            KeyAction.Text("の"), KeyAction.Space, KeyAction.Backspace, KeyAction.Enter, KeyAction.SwitchHarakat,
        )
        (0..1).forEach { page ->
            ordinaryInput.forEach { action -> assertEquals(page, japanesePageAfterKey(page, action)) }
            assertEquals(1 - page, japanesePageAfterKey(page, KeyAction.ToggleSymbolPage))
        }
    }

    @Test fun japanesePageToggleMatchesBottomControlColorsNotKanaOrSymbolKeys() {
        val appearance = KeyboardAppearanceColors(1, 2, 3, 4, 5, 6, 7, 8, 9, 10)
        val japaneseToggle = KeyboardLayouts.japanese.rows[3].first()
        val hiraganaKey = KeyboardLayouts.japanese.rows[3].first { it.action is KeyAction.Text }
        val backspace = KeyboardLayouts.japanese.rows[3].last()
        val bottomRow = KeyboardLayouts.japanese.rows.last()
        val space = bottomRow.first { it.action == KeyAction.Space }
        val enter = bottomRow.first { it.action == KeyAction.Enter }
        val symbolKey = KeyboardLayouts.symbols.rows[3].first { it.action is KeyAction.Text }

        listOf(
            japaneseToggle to (3 to 4),
            backspace to (3 to 4),
            space to (4 to 4),
            enter to (4 to 4),
        ).forEach { (key, row) ->
            assertEquals(9, appearance.keyBackground(row.first, row.second, key))
            assertEquals(10, appearance.keyGlyph(row.first, row.second, key))
        }
        assertEquals(8, appearance.keyBackground(3, 4, hiraganaKey))
        assertEquals(7, appearance.keyGlyph(3, 4, hiraganaKey))
        assertEquals(8, appearance.keyBackground(3, 4, symbolKey))
        assertEquals(7, appearance.keyGlyph(3, 4, symbolKey))
    }

    @Test fun arabicBottomRowHasHarakatKeyInsteadOfDot() {
        val bottom = KeyboardLayouts.arabic.rows.last()
        assertTrue(bottom.any { it.action == KeyAction.SwitchHarakat })
        assertTrue(bottom.none { (it.action as? KeyAction.Text)?.text == "." })
        val comma = bottom.first { (it.action as? KeyAction.Text)?.text == "،" }
        assertTrue("." in comma.popup)
    }

    @Test fun englishAndSymbolsKeepTheDot() {
        assertTrue("." in KeyboardLayouts.english.texts())
        assertTrue("." in KeyboardLayouts.symbols.texts())
    }

    @Test fun chineseToneKeyShowsFourMarksAndKeepsChinesePunctuationOnCommaLongPress() {
        val tone = KeyboardLayouts.chinese.keys().single { (it.action as? KeyAction.Text)?.text == "ǎ" }
        assertEquals("ˉˊˇˋ", tone.label)
        assertTrue(tone.popup.isEmpty())
        assertTrue(isChinesePinyinTonePickerKey(KeyboardLayouts.chinese.id, tone.action))
        assertFalse(isChinesePinyinTonePickerKey(KeyboardLayouts.chinese.id, KeyAction.Text(".")))
        val comma = KeyboardLayouts.chinese.keys().single { (it.action as? KeyAction.Text)?.text == "," }
        assertEquals(listOf("。", "、", "，", "！", "？"), comma.popup)
        assertFalse("." in KeyboardLayouts.chinese.texts())
    }

    @Test fun symbolsQuestionMarkFollowsLanguageDirectionAndInsertsTheShownMark() {
        val arabicQuestion = KeyboardLayouts.symbolsFor(Lang.AR).keys().first { (it.action as? KeyAction.Text)?.text == "؟" }
        assertEquals("؟", (arabicQuestion.action as KeyAction.Text).text)
        assertEquals(listOf("?"), arabicQuestion.popup)
        val englishQuestion = KeyboardLayouts.symbolsFor(Lang.EN).keys().first { (it.action as? KeyAction.Text)?.text == "?" }
        assertEquals("?", (englishQuestion.action as KeyAction.Text).text)
        assertEquals(listOf("؟"), englishQuestion.popup)
    }

    @Test fun primarySymbolsIncludeRequestedMarksAndPlacePunctuationByLanguageDirection() {
        val english = KeyboardLayouts.symbolsFor(Lang.EN)
        val arabic = KeyboardLayouts.symbolsFor(Lang.AR)
        val englishSymbols = english.texts().toSet()
        val arabicSymbols = arabic.texts().toSet()
        listOf("?", "!", ":", ";", "'", "\"", "٫", "/", "(", ")", "+", "-", "=", "÷", "×", "%", "@", ",").forEach {
            assertTrue("English symbol missing: $it", it in englishSymbols)
        }
        listOf("؟", "!", ":", "؛", "'", "\"", "٫", "\\", ")", "(", "+", "-", "=", "÷", "×", "%", "@", "،").forEach {
            assertTrue("Arabic symbol missing: $it", it in arabicSymbols)
        }
        assertEquals("?", (english.rows[2].first().action as KeyAction.Text).text)
        assertEquals("؟", (arabic.rows[2].first().action as KeyAction.Text).text)
        assertEquals(",", (english.rows.last()[2].action as KeyAction.Text).text)
        assertEquals("،", (arabic.rows.last()[2].action as KeyAction.Text).text)
        assertEquals(KeyAction.Space, arabic.rows.last()[3].action)
    }

    @Test fun symbolControlsSwitchPagesAndShiftAlternateMarks() {
        val main = KeyboardLayouts.symbolsFor(Lang.EN)
        val other = KeyboardLayouts.symbolsFor(Lang.EN, page = 1)
        val shifted = KeyboardLayouts.symbolsFor(Lang.EN, page = 0, shifted = true)
        assertEquals(KeyAction.ToggleSymbolPage, main.rows[3].first().action)
        assertEquals("=\\<", main.rows[3].first().label)
        assertEquals(KeyAction.ToggleSymbolPage, other.rows[3].first().action)
        assertEquals("123", other.rows[3].first().label)
        assertTrue(other.texts().containsAll(listOf("[", "]", "{", "}", "←", "↑", "↓", "→")))
        assertTrue(shifted.texts().containsAll(listOf("¿", "¡", "≠", "±")))
        assertTrue(main.rows[3].any { it.action == KeyAction.ToggleSymbolShift })
    }

    @Test fun secondSymbolPageReplacesBothDigitRowsWithTwentyDistinctSymbols() {
        listOf(Lang.EN, Lang.AR).forEach { language ->
            listOf(false, true).forEach { shifted ->
                val top = KeyboardLayouts.symbolsFor(language, page = 1, shifted = shifted).rows
                    .take(2).flatten().map { (it.action as KeyAction.Text).text }
                assertEquals("${language.id}, shifted=$shifted", 20, top.size)
                assertEquals("${language.id}, shifted=$shifted", 20, top.toSet().size)
                assertTrue("${language.id}, shifted=$shifted", top.none { it in "0123456789٠١٢٣٤٥٦٧٨٩" })
            }
        }
    }

    @Test fun bracketPairsKeepOpeningThenClosingOrderInEveryLanguageAndSymbolPage() {
        listOf(Lang.EN, Lang.AR).forEach { language ->
            val primary = KeyboardLayouts.symbolsFor(language)
            val primaryShifted = KeyboardLayouts.symbolsFor(language, shifted = true)
            assertEquals(listOf("(", ")"), primary.rows[2].takeLast(2).map { (it.action as KeyAction.Text).text })
            assertEquals(listOf("{", "}"), primaryShifted.rows[2].takeLast(2).map { (it.action as KeyAction.Text).text })

            val secondary = KeyboardLayouts.symbolsFor(language, page = 1)
            assertEquals(listOf("{", "}", "[", "]", "<", ">"), secondary.rows[2].take(6).map { (it.action as KeyAction.Text).text })
            val secondaryShifted = KeyboardLayouts.symbolsFor(language, page = 1, shifted = true)
            assertEquals(listOf("【", "】", "「", "」", "‹", "›"), secondaryShifted.rows[2].take(6).map { (it.action as KeyAction.Text).text })
        }
    }

    @Test fun languageSpecificSymbolsChangeInPlaceWithoutReversingRows() {
        val english = KeyboardLayouts.symbolsFor(Lang.EN)
        val arabic = KeyboardLayouts.symbolsFor(Lang.AR)
        fun textAt(layout: KeyboardLayout, row: Int, column: Int) =
            (layout.rows[row][column].action as KeyAction.Text).text

        assertEquals("?", textAt(english, 2, 0))
        assertEquals("؟", textAt(arabic, 2, 0))
        assertEquals(";", textAt(english, 2, 3))
        assertEquals("؛", textAt(arabic, 2, 3))
        assertEquals("/", textAt(english, 2, 7))
        assertEquals("\\", textAt(arabic, 2, 7))
        assertEquals(listOf("(", ")"), (8..9).map { textAt(english, 2, it) })
        assertEquals(listOf("(", ")"), (8..9).map { textAt(arabic, 2, it) })
        assertEquals(KeyAction.Space, english.rows.last()[3].action)
        assertEquals(KeyAction.Space, arabic.rows.last()[3].action)
    }

    @Test fun koreanLayoutUsesStandardTwoBeolsikRowsAndKoreanDictationTag() {
        assertEquals("ko", Lang.KO.layout.id)
        assertEquals("ㅂㅈㄷㄱㅅㅛㅕㅑㅐㅔ", KeyboardLayouts.korean.rows[1].joinToString("") { (it.action as KeyAction.Text).text })
        assertEquals("ㅁㄴㅇㄹㅎㅗㅓㅏㅣ", KeyboardLayouts.korean.rows[2].joinToString("") { (it.action as KeyAction.Text).text })
        assertEquals("ㅋㅌㅊㅍㅠㅜㅡ", KeyboardLayouts.korean.rows[3].drop(1).dropLast(1).joinToString("") { (it.action as KeyAction.Text).text })
        assertEquals("ko-KR", DictationLanguagePolicy.fallbackFor(Lang.KO))
        assertEquals(Lang.KO, Lang.fromId("ko"))
    }

    @Test fun harakatPaletteRowsMatchTheApprovedRightToLeftOrder() {
        assertEquals(listOf("\u064E", "\u064F", "\u0650", "\u0652", "\u0651"), KeyboardLayouts.harakatRows[0])
        assertEquals(listOf("\u064B", "\u064C", "\u064D", "\u0651\u064B", "\u0651\u064C"), KeyboardLayouts.harakatRows[1])
        assertEquals(listOf("\u0651\u064E", "\u0651\u064F", "\u0651\u0650", "\u0651\u064D"), KeyboardLayouts.harakatRows[2])
        assertEquals(4, KeyboardLayouts.harakatRows[2].size)
        assertTrue(KeyboardLayouts.harakatMarks.none { "\u0640" in it })
        val toggle = KeyboardLayouts.arabic.rows.last().first { it.action == KeyAction.SwitchHarakat }
        assertEquals("\u0651\u0650", toggle.label)
    }

    @Test fun symbolsParenthesesHaveBracketAlternatives() {
        val open = KeyboardLayouts.symbols.keys().first { (it.action as? KeyAction.Text)?.text == "(" }
        assertTrue("[" in open.popup && "{" in open.popup)
    }

    @Test fun langRoundTrip() {
        assertEquals(Lang.AR, Lang.fromId("ar"))
        assertEquals(Lang.ID, Lang.fromId("id"))
        assertEquals(Lang.EN, Lang.fromId("zz"))
    }
}
