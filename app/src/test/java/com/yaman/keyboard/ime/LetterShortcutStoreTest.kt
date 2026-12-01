package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.yaman.keyboard.sync.YamanSync
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class LetterShortcutStoreTest {
    private class MemoryStorage : LetterShortcutStorage {
        private val values = mutableMapOf<String, String>()
        override fun getString(key: String): String? = values[key]
        override fun putString(key: String, value: String?) {
            if (value == null) values.remove(key) else values[key] = value
        }
    }

    private fun store() = LetterShortcutStore(MemoryStorage())

    @Test
    fun everyArabicAndEnglishBaseLetterHasOneBuiltInPhrase() {
        val store = store()
        assertEquals(28, LetterShortcutDefaults.arabicLetters.size)
        assertEquals(26, LetterShortcutDefaults.englishLetters().size)
        LetterShortcutDefaults.arabicLetters.forEach { letter ->
            assertNotNull("Missing Arabic phrase for $letter", store.defaultPhrase("ar", letter))
        }
        LetterShortcutDefaults.englishLetters().forEach { letter ->
            assertNotNull("Missing English phrase for $letter", store.defaultPhrase("en", letter))
        }
        assertEquals(33, LetterShortcutDefaults.supportedArabicLetters.size)
        LetterShortcutDefaults.supportedArabicLetters.forEach { letter ->
            assertNotNull("Missing Arabic keyboard-key phrase for $letter", store.defaultPhrase("ar", letter))
        }
    }

    @Test
    fun examplesMatchTheRequestedLetters() {
        val store = store()
        assertEquals("كيف حالك؟", store.defaultPhrase("ar", "ك"))
        assertEquals("How are you?", store.defaultPhrase("en", "h"))
        assertEquals("I agree.", store.defaultPhrase("en", "i"))
        assertEquals("How are you?", store.defaultPhrase("en", "H"))
    }

    @Test
    fun customPhrasesStayScopedToTheirLanguageAndLetter() {
        val store = store()
        assertEquals(LetterShortcutStore.AddResult.ADDED, store.add("ar", "ك", "كل شيء بخير"))
        assertEquals(listOf("كل شيء بخير"), store.customPhrases("ar", "ك"))
        assertTrue(store.customPhrases("en", "k").isEmpty())
        assertTrue(store.customPhrases("ar", "م").isEmpty())
    }

    @Test
    fun customPhrasesPersistInStorageAndCanBeRemoved() {
        val storage = MemoryStorage()
        val first = LetterShortcutStore(storage)
        assertEquals(LetterShortcutStore.AddResult.ADDED, first.add("en", "h", "Hope to see you soon."))
        val reloaded = LetterShortcutStore(storage)
        assertEquals(listOf("Hope to see you soon."), reloaded.customPhrases("en", "h"))
        assertTrue(reloaded.remove("en", "h", "Hope to see you soon."))
        assertTrue(reloaded.customPhrases("en", "h").isEmpty())
    }

    @Test
    fun deletingDefaultPhraseRequiresASeparateLocalHiddenFlag() {
        val storage = MemoryStorage()
        val first = LetterShortcutStore(storage)
        val default = first.defaultPhrase("en", "h")!!
        assertTrue(first.isDefaultVisible("en", "h"))
        assertTrue(first.remove("en", "h", default))
        val reloaded = LetterShortcutStore(storage)
        assertFalse(reloaded.isDefaultVisible("en", "h"))
        assertTrue(reloaded.isDefaultVisible("en", "a"))
        assertNull(reloaded.defaultPhrase("fr", "h"))
    }

    @Test
    fun blankAndDuplicatePhrasesAreRejectedWhileAnySingleUnicodeKeyIsAccepted() {
        val store = store()
        assertEquals(LetterShortcutStore.AddResult.EMPTY, store.add("en", "h", "   "))
        assertEquals(LetterShortcutStore.AddResult.INVALID_LETTER, store.add("fr", "h", "Bonjour"))
        assertEquals(LetterShortcutStore.AddResult.ADDED, store.add("en", "?", "Hello"))
        assertEquals(listOf("Hello"), store.customPhrases("en", "?"))
        assertEquals(LetterShortcutStore.AddResult.ADDED, store.add("en", "h", "Hello there"))
        assertEquals(LetterShortcutStore.AddResult.ALREADY_EXISTS, store.add("en", "h", "Hello there"))
        assertEquals(
            LetterShortcutStore.AddResult.ALREADY_EXISTS,
            store.add("en", "h", store.defaultPhrase("en", "h")!!),
        )
        assertEquals(listOf("Hello there"), store.customPhrases("en", "h"))
    }

    @Test
    fun mixedLanguagesSymbolsAndEmojiAreSavedWithoutCharacterRestrictions() {
        val store = store()
        val mixedPhrase = "مرحباً hello 世界 🌍 👩🏽‍💻 #١"
        assertEquals(LetterShortcutStore.AddResult.ADDED, store.add("ar", "أ", mixedPhrase))
        assertEquals(listOf(mixedPhrase), store.customPhrases("ar", "أ"))

        val emojiKeyPhrase = "🌈 Всё хорошо! こんにちは؟"
        assertEquals(LetterShortcutStore.AddResult.ADDED, store.add("en", "🙂", emojiKeyPhrase))
        assertEquals(listOf(emojiKeyPhrase), store.customPhrases("en", "🙂"))
    }

    @Test
    fun tooLongPhraseIsRejected() {
        val store = store()
        val tooLong = "x".repeat(LetterShortcutStore.MAX_PHRASE_CODE_POINTS + 1)
        assertEquals(LetterShortcutStore.AddResult.TOO_LONG, store.add("en", "h", tooLong))
    }

    @Test
    fun localShortcutStoreIsIndependentFromCommunityPreferenceNames() {
        assertEquals("yaman_letter_shortcuts_local_v1", LetterShortcutStore.PREFERENCES_FILE)
        assertFalse(LetterShortcutStore.PREFERENCES_FILE.contains("community", ignoreCase = true))
        assertFalse(LetterShortcutStore.PREFERENCES_FILE.contains("vercel", ignoreCase = true))
    }

    @Test
    fun shortcutReadModifyWriteWaitsForOwnerTransitionLock() {
        val entered = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val worker = Thread {
            entered.countDown()
            store().add("en", "h", "Owner-specific phrase")
            finished.countDown()
        }
        synchronized(YamanSync.identityLock) {
            worker.start()
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            assertFalse("Shortcut mutation must not pass an account restore", finished.await(100, TimeUnit.MILLISECONDS))
        }
        assertTrue("Shortcut mutation should continue after owner transition", finished.await(2, TimeUnit.SECONDS))
        worker.join(2000)
    }
}
