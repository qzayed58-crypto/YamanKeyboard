# Yaman Keyboard: updates and status

Two parts ship together in this zip:

* `app/` is the real Android keyboard (Kotlin). **Written, never compiled or run on a device.** The first GitHub Actions run is its first real test.
* `preview/yaman-preview.html` is a browser preview used to design the features. It is **not** the keyboard. Open it in a browser to try the layouts and panels.

## Preview features (design reference)

| Area | Details |
|---|---|
| Layouts | Arabic, English, symbols. Long-press alternatives. Shift and caps lock. Backspace repeat. Number row. |
| Toolbar | One row of icons only: settings, clipboard, microphone, emoji, translate. |
| Settings panel | Key height, key spacing, theme (auto, light, dark). |
| Clipboard | Up to 100 entries, FIFO, pinned entries never evicted ("full" notice if all pinned), tap to paste at once, delete icon, three-dot menu (paste, delete, pin/unpin), pinned on top. |
| Microphone | One tap starts dictation and asks for permission once. |
| Emoji | 19 tabs: recent, flowers, hearts, brackets, Arabic, smileys, people, animals, food, travel, activities, objects, symbols, flags (269), drawings, punctuation, math, misc, Greek. Unicode up to 15.1. |
| Flowers tab | Flower emoji, plants, garden friends, flower symbols, 80+ rose and flower packs, romantic combos, dividers, ASCII roses. |
| Hearts tab | Outline-only heart and shapes, outline heart combos, mono hearts, colored hearts. |
| Brackets tab | About 70 bracket pairs (inserts both, caret between), code and formatting pairs, single brackets. |
| Arabic tab | Diacritics, Quranic marks, Arabic symbols, digits, extra letters. |
| Arabic layout | The dot key is replaced by a diacritics key. One tap opens all diacritics. The dot is in the symbols layout and under long-press of the Arabic comma. |
| Translate popup | One compact row: input field and target-language chip. Source language is auto-detected. Translates live while typing (re-translating the whole sentence and replacing the previous result in the main field). Tapping the chip opens a scrollable list (5 visible) of 250 Google Translate languages. |

Preview limits: the browser preview translates with Claude (pages cannot reach Google). The real app is planned to use Google ML Kit on-device translation.

## Android project status

| Item | State |
|---|---|
| Phase 1 keyboard (Arabic, English, symbols, long-press, shift, auto-cap, IME actions) | Written, untested on device |
| Arabic diacritics key and layout | A compact floating palette overlays the regular keyboard; marks use direct, enlarged glyphs and remain open until the key is tapped again. |
| Dot moved out of Arabic layout, bracket alternatives on ( and ) in symbols | Written |
| `TranslationLanguages.kt` (250 languages) with unit tests | Written, translation itself not built |
| Clipboard manager, emoji/symbol panels, toolbar, voice, translation, AI, themes | **Not ported yet** (preview only) |

Unit tests: `KeyboardLayoutsTest`, `TranslationLanguagesTest`.

## Update 2: settings tiles, height handle, movable toolbar

The preview is now one fixed screen: a text field above the keyboard, no scrolling, no extra pages.

| Area | Details |
|---|---|
| Settings panel | Rectangular tiles, two per row: key height, default language, app language, letter size, letter weight, key spacing, theme, word learning (on/off). Tapping a tile with choices opens its list; tap a choice to apply it. |
| Key height | Tapping the tile returns to the keyboard. A handle appears above the keys: drag it up or down (34 to 66). A **Done** button under the keys saves the value. |
| Default language | The language the keyboard opens in (Arabic or English). |
| App language | Arabic (default) or the system language. In the preview it changes the settings panel only. |
| Letter size | Small, medium, large, extra large (16 to 25). |
| Letter weight | Thin, regular, bold. |
| Toolbar order | Long-press an icon, then drag it sideways. The other icons slide over to make room. The order is saved. |
| Saving | Settings are kept in the browser (`localStorage`). |

Not ported to Android yet: everything in this update is preview only. The Android keyboard still has the Phase 1 scope listed above.

## Update 3: space-bar swipe and ten colour themes

| Area | Details |
|---|---|
| Space bar swipe | Drag left or right on the space bar to switch to the next language. While dragging past 40 px the bar shows the next language name with an arrow. A plain tap still types a space. |
| Themes | The Theme tile now offers Auto, Light, Dark and ten colour themes: ocean blue, midnight blue, ruby red, rose, emerald, mint, violet, sunset orange, gold, graphite teal. Each one restyles the keyboard, keys, special keys and the text field. Each choice shows a colour swatch. |

Still preview only: neither feature is ported to the Android code yet.

## Update 4: word learning switch and space-bar label

| Area | Details |
|---|---|
| Word learning | Learning runs silently in the background and learned words are never deleted or listed. The settings tile is only an on/off switch; off stops both learning and using learned words (the data stays). |
| Space-bar label | The language name is drawn at 70% of the chosen letter size, between two small obtuse-angle chevrons (`‹ English ›`). The swipe still shows the next language name while dragging. |

Still preview only.


## Update 5: Native Android keyboard tools and preview feature port

The Android IME now includes the preview's five-tool toolbar (settings, clipboard, emoji, translate, dictation), configurable toolbar order, three English suggestions, optional on-device word learning, Arabic/English language switching by swiping the space bar, and the key height/spacing/font/theme settings. The keyboard includes the preview's 10 color palettes and the bundled Unicode catalog (18 categories, including 269 flags), with recent emoji and paired-bracket cursor placement. Clipboard history is local, supports pin/delete/paste, and is capped at 100 entries with pinned items retained.

The English word list and context suggestions are bundled locally from the preview. Learning is optional and remains in app-private preferences; it is not uploaded. Android clipboard access follows platform restrictions, is read only while the IME is active, and skips password fields and clips marked sensitive. Dictation is handed to the speech recognition service installed on the device and requires that service to be available. Translation offers the preview's language list and opens Google Translate only after the user taps the open button; the selected text or, when there is no selection, the last 300 characters before the cursor are sent to Google, so translation requires a network connection. The app does not implement the planned on-device ML Kit translation.

Validation is performed by the Android CI workflow before signed release publication. Public distribution remains APK-only in `YamanKeyboard-Releases`; source remains in the private repository. The latest APK URL remains `https://github.com/qzayed58-crypto/YamanKeyboard-Releases/releases/latest/download/YamanKeyboard-latest.apk`.

## Update 6: preview-matched panels, in-keyboard translation, and direct dictation

The Android UI now follows the preview's fixed composition: suggestions above the icon-only toolbar, two-column settings tiles with choice panels and colour swatches, a draggable key-height handle, a compact translation row, and emoji-category tabs that stay fixed while the content scrolls. The emoji catalog retains each Arabic section heading and its original grid style; bracket pairs insert both marks and move the caret between them. Clipboard entries use the compact three-dot action menu, and a long press on Backspace repeats at a moderate 100 ms interval after the initial hold delay.

Translation opens inside the keyboard rather than launching another app. It identifies the typed text's language on-device and uses Google ML Kit models for translation; model downloads are requested only over Wi-Fi and are about 30 MB each. The target picker is therefore limited to ML Kit-supported languages, not the preview's roughly 250-language list. Translated text is inserted into the host field and the previous translation is replaced when the input changes.

The microphone requests Android's RECORD_AUDIO permission on first use and then runs the device's SpeechRecognizer directly while the keyboard is visible, without opening a recognition screen. On Android 14 or later it requests Arabic/English language detection and balanced language switching when the installed recognition service supports both languages; older Android versions use the active keyboard language. Android's privacy indicator is system-controlled and remains visible. The platform recognizer may send audio to a remote service and is not designed for truly uninterrupted, single-session recording, so the keyboard reopens recognition sessions after each spoken segment and stops when the user taps the mic or the keyboard closes.

The CI workflow must pass before signing and publishing the APK. Source remains private; only the signed APK is public. The stable download URL remains `https://github.com/qzayed58-crypto/YamanKeyboard-Releases/releases/latest/download/YamanKeyboard-latest.apk`. Real-device behavior still requires a device check after CI.

The single downloadable APK is configured for ARM32 (`armeabi-v7a`) and ARM64 (`arm64-v8a`) Android devices. x86 and x86_64 emulator binaries are excluded to reduce the APK size added by ML Kit's native translation runtime.


## Update 7: stable language list, visible flower packs, and dual-number row

The translation target picker is now a scrollable menu inside the keyboard rather than a separate popup window, so status refreshes no longer dismiss or flash it. Choosing a target keeps the existing flow: recognized or typed source text is translated, and the result is inserted into the active text field. The list contains every language supported by the installed on-device ML Kit translation models; it is not the preview's larger online-service list.

Flower-package buttons now wrap onto two lines instead of replacing long sequences with ellipses. The symbols page shows Arabic-Indic digits (٠١٢٣٤٥٦٧٨٩) directly under the Western number row. Holding Backspace repeats at 100 ms per character after a 400 ms hold delay; each tap still deletes one character.

Dictation now always sends the selected keyboard language as the fallback. On Android 14 and later, it also requests Arabic/English detection and balanced language switching when the installed recognizer supports them; older systems use the keyboard's current language. The app does not include text-to-speech or play recognized words. A sound cue owned by Android or the installed recognition service cannot be reliably muted by the keyboard without changing device-wide audio settings, and automatic language switching may be ignored by the recognition service. The browser preview was updated to match the flower wrapping, digits row, and moderate Backspace repeat.

The APK still requires CI to pass before signed release publication. The source repository remains private, and the stable download address remains `https://github.com/qzayed58-crypto/YamanKeyboard-Releases/releases/latest/download/YamanKeyboard-latest.apk`. Hardware-dependent recognition behavior still needs a physical-device check.

## Update 8: compact Arabic diacritics palette

The Arabic diacritics control now opens a compact floating palette over the regular keyboard instead of replacing it. The keyboard stays visible but dimmed behind the palette. Three rounded rows use blue (basic marks), green (tanween), and purple (shadda combinations), with direct, enlarged diacritic glyphs and no tatweel guide strokes or separator lines. The rows follow the approved right-to-left order; the four marks in the last row are centered. Selecting a mark inserts it and leaves the palette open; tapping the same diacritics key again closes it. In the symbols layout, RTL languages show `؟` and LTR languages show `?`, with a long-press alternative for the other form. The source repository remains private, the public release repository remains APK-only, and the stable APK URL is unchanged.

## Update 9: one package per emoji row

Flower, romantic, decoration, and other package-style emoji sections now use one full-width item per row in both the Android picker and browser preview. This gives long bouquets and text decorations enough room to remain visible; tapping a package still inserts its original unspaced text. Standard emoji grids keep their existing columns. Longer paired-bracket labels now wrap instead of being cut off, while keeping the existing four-pair layout and insertion behavior.


## Update 10: contextual emoji suggestions

While typing, matching partial cues such as `هه` or `مض` can show a relevant emoji. After a completed cue such as `مضحك` and a space, the row can suggest suitable next-token emoji. Small Arabic and English examples work offline from the first use; further associations are learned only when an emoji is selected. Personal cue-to-emoji counts stay in app-private storage and remain subject to the existing word-learning switch.

When the first-run privacy notice has appeared and community sharing remains enabled, the keyboard can batch only aggregate cue-to-selected-emoji or completed-context-to-next-emoji counts. The selected emoji comes from the app catalog. Common lowercase English vocabulary filters and Arabic-script filters still apply; passwords/sensitive fields, email-like text, plain number text, unrelated symbols, sentences, user IDs, and device IDs are excluded. A short lowercase English trigger is eligible only if it prefixes a word in the conservative common-word list. Turning community sharing off clears unsent queues and disables community lookups; previously merged aggregates remain. The disclosure and settings now describe the selected emoji as shared data.

The API stores these counts in the existing `context-stats` branch and hashed per-context files, alongside `nextWords` in schema version 2, under separate `emojiSuggestions` and `nextEmojis` maps. Community results appear only after three aggregate counts. The `context-stats` branch continues to skip production deployments.

The emoji picker also restores the last scroll position independently for each category when the view refreshes or an emoji is inserted. Synthetic API tests cover catalog validation, invalid inputs, aggregation, thresholded lookup, and storage. Android unit tests cover cue extraction, first-run examples, local priority, and unsafe tokens; a real-device check and passing CI are still required before a release.

## Update 11: calculator panel with worked steps
The Android keyboard settings now include a Calculator option. The calculator provides arithmetic operators, parentheses, decimal input, sign toggle, clear, and backspace; calculations are evaluated locally with normal precedence. Tapping `=` previews the reduction, and `Done` inserts the full expression, intermediate reductions, and final result at the active cursor (for example, `12 + 3 × 4 = 12 + 12 = 24`). A fixed keyboard-pictogram button in the calculator footer returns to the regular keyboard; it is part of the panel rather than a floating overlay. Calculator expressions are transient in-memory UI state and are not uploaded or added to learning/history. Unit tests cover precedence, parentheses, decimals, negative and Arabic digits, percentages, and invalid expressions.


## Update 12: centered, direction-aware calculator output

The calculator display is centered and follows the active keyboard language: RTL for Arabic and LTR for English. Pressing `Done` inserts the complete expression, worked reductions, and final answer on one line, with direction marks preserving the layout in the host text field. The calculator tile now appears first at the top of Settings; the fixed keyboard-return button remains in the calculator footer.

After `Done`, the calculator stays open and its expression field is cleared for the next problem. The complete calculation is committed at the current cursor; existing text in the host field is not cleared.

## Update 13 (historical): full-screen Google Search
This describes the earlier v0.1.85/build 115 behavior. It was replaced by Update 14: searches now stay inside the keyboard, and Chrome's login is not shared with the embedded WebView.

## Update 14: search results inside the keyboard

Search results now load in an in-app WebView inside Yaman Keyboard. The search field remains visible when the keys are hidden; a small corner arrow hides or restores the keys without closing search, and tapping the search field restores the keys. Google remains the default destination, while the existing Settings option still supports Gemini, ChatGPT, and other HTTP(S) links and `{query}` templates. Search text and results are handled in the search panel, not the host text field or local learning history.

Chrome and this WebView use separate cookie stores, so being signed in to Google in Chrome does not automatically sign the user in here. Google's OAuth policy blocks OAuth sign-in flows in embedded WebViews; the panel explains this when it reaches a Google account sign-in destination. The WebView can retain its own cookies, but this does not import Chrome's login. See Google's [OAuth policies](https://developers.google.com/identity/protocols/oauth2/policies), its [native-app error guidance](https://developers.google.com/identity/protocols/oauth2/native-app), and Android's [CookieManager reference](https://developer.android.com/reference/android/webkit/CookieManager).


## Update: in-keyboard AI and protected personalization

Google Search remains available inside the keyboard and Google remains the default search provider. A separate square `AI` toolbar button opens an exclusive AI mode; Search and AI switch to one another without being active together. The AI panel accepts a prompt, keeps Yaman's four suggestions visible, and offers compact Auto, Short, and Detailed styles plus approximate 30, 50, 75, 100, or 150-word targets. All styles use the same `gemini-3.5-flash-lite` model. Detailed answers do not claim to search the web. Choosing a different style or length after an answer (or during generation) requests a new answer for the same prompt.

Google's [current Gemini model documentation](https://aistudio.google.com/docs/models/gemini-3.5-flash-lite) lists `gemini-3.5-flash-lite` as the stable model ID and describes Google Search grounding as a supported capability. Yaman does not configure or send a Search tool in these requests, so its Detailed style does not browse.

Users can store multiple Gemini API keys, select one active key, or delete keys. Keys are AES-GCM encrypted with Android Keystore in an app-private, no-backup file; adding or saving a key sends no network request, and the key store is excluded from account sync. The settings explain that Google project charges may apply when the user explicitly requests an answer. Answers can be copied or pasted at the active text cursor. Prompt edits, including pasted text, can feed local learning; pasted answers and clipboard insertions follow the same learning path. Obvious labeled credentials, API keys, bearer strings, and suspicious long token patterns are filtered before learning, and learning data remains on the existing sync allowlist. This pattern-based safeguard cannot recognize every possible secret, so credentials should not be pasted into AI prompts.

Published: signed `0.1.87` (build `117`) is available at the [stable APK URL](https://github.com/qzayed58-crypto/YamanKeyboard-Releases/releases/latest/download/YamanKeyboard-latest.apk). GitHub Actions runs `45046488773` and `45047170886` succeeded; the release run verified the signing certificate and upgrade compatibility before publishing. Earlier distribution releases, including `v0.1.86`, remain available. The source repository stays private, and source tag `v0.1.87` points to release commit `480502ab0f51659f0b4855d6c28d738b685ff833`.

Validation: local `testDebugUnitTest` and `assembleDebug` completed successfully. The signed APK is published only after the private-repository CI and release-signature checks pass.

## Custom keyboard background source
The keyboard appearance panel supports a private, on-device photo background or a solid color from a 50-color palette. By default the chosen source is drawn only behind the keyboard grid, from the number row to the bottom; suggestions and the toolbar keep their existing colors. The optional **Background for everything** setting applies the source to suggestion, toolbar, key, and bottom-button backgrounds while preserving text and icon colors. Choosing a ready-made theme clears the custom keyboard colors and background so the selected theme is shown as designed. The existing panel height and frame remain unchanged; settings stay inside the scrollable panel.

## Arabic suggestions rebuilt on functions

All old Arabic vocabulary (dictionary, corpus, dialect phrases, novel words, next-word maps and the old noun class files) was removed. Arabic suggestions now come from `arabic_function_words.tsv` (1,700 base words, forms generated on request: و/ب/ل/ال, pronouns, plurals, feminine ة, maqsura, tanween) together with the verb engine (`VerbSuggestions`). Settings has a new "Dialects (countries)" section with one switch each: Yemeni (شا، با، ع، ما…ش), Moroccan & Algerian (ك، غ), Iraqi (دا), Palestinian (ش ending), Gulf (ح), Egyptian & Sudanese (ه), and Standard Arabic (س). The general ب present form is always on. Real-device check still required after CI.
