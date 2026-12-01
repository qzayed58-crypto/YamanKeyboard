package com.yaman.keyboard.ime

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguagePackDownloadWorkerTest {
    @Test fun transferProgressIsBoundedAndLeavesRoomForVerificationAndInstallation() {
        assertEquals(45, LanguagePackProgressPolicy.transferPercent(50, 100))
        assertEquals(0, LanguagePackProgressPolicy.transferPercent(-10, 100))
        assertEquals(90, LanguagePackProgressPolicy.transferPercent(120, 100))
        assertEquals(0, LanguagePackProgressPolicy.transferPercent(50, 0))
        assertEquals(93, LanguagePackProgressPolicy.stagePercent(LanguagePackDownloadStage.VERIFYING))
        assertEquals(96, LanguagePackProgressPolicy.stagePercent(LanguagePackDownloadStage.EXTRACTING))
        assertEquals(99, LanguagePackProgressPolicy.stagePercent(LanguagePackDownloadStage.INSTALLING))
        assertEquals(100, LanguagePackProgressPolicy.stagePercent(LanguagePackDownloadStage.COMPLETE))
    }

    @Test fun activePackProgressCanBeRestoredFromPersistentPreferences() {
        val savedPreferences = InMemorySharedPreferences()
        val firstServiceContext = PreferenceContext(savedPreferences)
        LanguagePackDownloadStore.update(
            firstServiceContext,
            "turkish",
            LanguagePackDownloadStage.DOWNLOADING,
            percent = 45,
            bytesReceived = 50,
            totalBytes = 100,
        )
        LanguagePackDownloadStore.update(
            firstServiceContext,
            "chinese",
            LanguagePackDownloadStage.EXTRACTING,
            percent = 96,
        )

        // A newly created service context sees the same persisted status, not a reset progress bar.
        val recreatedServiceContext = PreferenceContext(savedPreferences)
        val restored = LanguagePackDownloadStore.readAll(recreatedServiceContext)
        val turkish = restored.getValue("turkish")
        assertEquals(LanguagePackDownloadStage.DOWNLOADING, turkish.stage)
        assertEquals(45, turkish.percent)
        assertEquals(50L, turkish.bytesReceived)
        assertEquals(100L, turkish.totalBytes)
        assertTrue(turkish.isActive)
        assertEquals(LanguagePackDownloadStage.EXTRACTING, restored.getValue("chinese").stage)
        assertFalse(restored.getValue("chinese").stage == LanguagePackDownloadStage.COMPLETE)
    }

    @Test fun handledAutoActivationSurvivesRefreshButResetsForNewDownloadOrDeletion() {
        val savedPreferences = InMemorySharedPreferences()
        val context = PreferenceContext(savedPreferences)

        LanguagePackDownloadStore.markAutoActivationHandled(context, "turkish")
        LanguagePackDownloadStore.update(context, "turkish", LanguagePackDownloadStage.COMPLETE, percent = 100)
        assertTrue(LanguagePackDownloadStore.wasAutoActivationHandled(context, "turkish"))

        LanguagePackDownloadStore.update(context, "turkish", LanguagePackDownloadStage.QUEUED)
        assertFalse(LanguagePackDownloadStore.wasAutoActivationHandled(context, "turkish"))
        LanguagePackDownloadStore.markAutoActivationHandled(context, "turkish")
        LanguagePackDownloadStore.clear(context, "turkish")
        assertFalse(LanguagePackDownloadStore.wasAutoActivationHandled(context, "turkish"))
    }

    private class PreferenceContext(private val preferences: SharedPreferences) : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = preferences
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val values = linkedMapOf<String, Any>()

        override fun getAll(): MutableMap<String, *> = values.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = values[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (values[key] as? Set<String>)?.toMutableSet() ?: defValues?.toMutableSet()
        override fun getInt(key: String?, defValue: Int): Int = values[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = values[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = values[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = values[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = key in values
        override fun edit(): SharedPreferences.Editor = InMemoryEditor()
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        private inner class InMemoryEditor : SharedPreferences.Editor {
            private val updates = linkedMapOf<String, Any?>()
            private var clearRequested = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = put(key, value)
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor =
                put(key, values?.toMutableSet())
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = put(key, value)
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = put(key, value)
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = put(key, value)
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = put(key, value)
            override fun remove(key: String?): SharedPreferences.Editor = put(key, null)
            override fun clear(): SharedPreferences.Editor = apply { clearRequested = true }

            private fun put(key: String?, value: Any?): SharedPreferences.Editor = apply {
                if (key != null) updates[key] = value
            }

            override fun commit(): Boolean {
                if (clearRequested) values.clear()
                updates.forEach { (key, value) ->
                    if (value == null) values.remove(key) else values[key] = value
                }
                return true
            }

            override fun apply() { commit() }
        }
    }
}
