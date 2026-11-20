package com.yaman.keyboard.ime

import android.content.Context
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters

/** Local-only migration for installs that may still contain old community-sharing work. */
object CommunitySuggestions {
    private const val PREFS = "yaman_community"
    private const val UPLOAD_WORK = "community_suggestions_upload"
    private const val DAILY_WORK = "community_suggestions_daily"

    /** Legacy policy hook retained for tests; no value can enable sharing in this release. */
    @Suppress("UNUSED_PARAMETER")
    internal fun isSharingActive(communitySharing: Boolean, noticeShown: Boolean): Boolean = false

    /** Persist local-only mode and remove only unsent remote queues/caches on this device. */
    fun disable(context: Context) {
        context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
            .edit().putBoolean("community_sharing", false).apply()
        clear(context)
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove("queue").remove("cache").remove("emoji_queue").remove("emoji_cache").apply()
        runCatching {
            val workManager = WorkManager.getInstance(context.applicationContext)
            workManager.cancelUniqueWork(UPLOAD_WORK)
            workManager.cancelUniqueWork(DAILY_WORK)
        }
    }
}

/** Old persisted work stays instantiable so it can clear itself safely without sending anything. */
class CommunityUploadWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        CommunitySuggestions.disable(applicationContext)
        return Result.success()
    }
}
