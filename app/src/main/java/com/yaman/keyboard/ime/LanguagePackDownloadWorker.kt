package com.yaman.keyboard.ime

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.IOException
import java.util.concurrent.TimeUnit

internal enum class LanguagePackDownloadStage {
    QUEUED,
    CONNECTING,
    DOWNLOADING,
    VERIFYING,
    EXTRACTING,
    INSTALLING,
    PREPARING,
    RETRYING,
    COMPLETE,
    FAILED,
}

internal data class LanguagePackDownloadProgress(
    val stage: LanguagePackDownloadStage,
    val percent: Int = 0,
    val bytesReceived: Long = 0L,
    val totalBytes: Long = 0L,
    val updatedAtMillis: Long = 0L,
) {
    val isActive: Boolean get() = stage in ACTIVE_STAGES

    fun label(isArabic: Boolean): String = when (stage) {
        LanguagePackDownloadStage.QUEUED -> if (isArabic) "في قائمة التنزيل" else "Queued"
        LanguagePackDownloadStage.CONNECTING -> if (isArabic) "جارٍ الاتصال لتنزيل الحزمة كاملة" else "Connecting to download the full pack"
        LanguagePackDownloadStage.DOWNLOADING -> if (isArabic) "جارٍ تنزيل الحزمة كاملة · $percent٪" else "Downloading the full pack · $percent%"
        LanguagePackDownloadStage.VERIFYING -> if (isArabic) "جارٍ التحقق من ملفات الحزمة" else "Verifying pack files"
        LanguagePackDownloadStage.EXTRACTING -> if (isArabic) "جارٍ تجهيز القاموس والاقتراحات" else "Preparing dictionary and suggestions"
        LanguagePackDownloadStage.INSTALLING -> if (isArabic) "جارٍ تثبيت الحزمة" else "Installing pack"
        LanguagePackDownloadStage.PREPARING -> if (isArabic) "جارٍ تجهيز اقتراحات اللغة" else "Preparing language suggestions"
        LanguagePackDownloadStage.RETRYING -> if (isArabic) "إعادة محاولة تنزيل الحزمة" else "Retrying pack download"
        LanguagePackDownloadStage.COMPLETE -> if (isArabic) "اكتمل تنزيل الحزمة" else "Pack download complete"
        LanguagePackDownloadStage.FAILED -> if (isArabic) "تعذّر تنزيل الحزمة" else "Pack download failed"
    }

    companion object {
        private val ACTIVE_STAGES = setOf(
            LanguagePackDownloadStage.QUEUED,
            LanguagePackDownloadStage.CONNECTING,
            LanguagePackDownloadStage.DOWNLOADING,
            LanguagePackDownloadStage.VERIFYING,
            LanguagePackDownloadStage.EXTRACTING,
            LanguagePackDownloadStage.INSTALLING,
            LanguagePackDownloadStage.PREPARING,
            LanguagePackDownloadStage.RETRYING,
        )
    }
}

/** Persistent mirror used to restore the language-row state after the IME service is recreated. */
internal object LanguagePackDownloadStore {
    val packIds = listOf("turkish", "indonesian", "chinese", "korean", "japanese", "french", "spanish")

    fun update(
        context: Context,
        packId: String,
        stage: LanguagePackDownloadStage,
        percent: Int = 0,
        bytesReceived: Long = 0L,
        totalBytes: Long = 0L,
    ) {
        require(packId in packIds)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("$packId.stage", stage.name)
            .putInt("$packId.percent", percent.coerceIn(0, 100))
            .putLong("$packId.bytes", bytesReceived.coerceAtLeast(0L))
            .putLong("$packId.total", totalBytes.coerceAtLeast(0L))
            .putLong("$packId.updated", System.currentTimeMillis())
            .also { if (stage == LanguagePackDownloadStage.QUEUED) it.putBoolean("$packId.auto_activated", false) }
            .apply()
    }

    fun wasAutoActivationHandled(context: Context, packId: String): Boolean =
        packId in packIds && context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("$packId.auto_activated", false)

    fun markAutoActivationHandled(context: Context, packId: String) {
        if (packId !in packIds) return
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("$packId.auto_activated", true).apply()
    }

    fun clear(context: Context, packId: String) {
        if (packId !in packIds) return
        val editor = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        listOf("stage", "percent", "bytes", "total", "updated", "auto_activated")
            .forEach { editor.remove("$packId.$it") }
        editor.apply()
    }

    fun read(context: Context, packId: String): LanguagePackDownloadProgress? {
        if (packId !in packIds) return null
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stage = runCatching {
            LanguagePackDownloadStage.valueOf(prefs.getString("$packId.stage", null) ?: return null)
        }.getOrNull() ?: return null
        val updated = prefs.getLong("$packId.updated", 0L)
        if (stage in setOf(
                LanguagePackDownloadStage.QUEUED, LanguagePackDownloadStage.CONNECTING,
                LanguagePackDownloadStage.DOWNLOADING, LanguagePackDownloadStage.VERIFYING,
                LanguagePackDownloadStage.EXTRACTING, LanguagePackDownloadStage.INSTALLING,
                LanguagePackDownloadStage.PREPARING,
                LanguagePackDownloadStage.RETRYING,
            ) && updated > 0L && System.currentTimeMillis() - updated > MAX_STALE_ACTIVE_MILLIS
        ) {
            update(context, packId, LanguagePackDownloadStage.FAILED)
            return LanguagePackDownloadProgress(LanguagePackDownloadStage.FAILED, updatedAtMillis = System.currentTimeMillis())
        }
        return LanguagePackDownloadProgress(
            stage = stage,
            percent = prefs.getInt("$packId.percent", 0).coerceIn(0, 100),
            bytesReceived = prefs.getLong("$packId.bytes", 0L).coerceAtLeast(0L),
            totalBytes = prefs.getLong("$packId.total", 0L).coerceAtLeast(0L),
            updatedAtMillis = updated,
        )
    }

    fun readAll(context: Context): Map<String, LanguagePackDownloadProgress> =
        packIds.mapNotNull { id -> read(context, id)?.let { id to it } }.toMap()

    fun isActive(context: Context, packId: String): Boolean = read(context, packId)?.isActive == true
    fun isFailed(context: Context, packId: String): Boolean =
        read(context, packId)?.stage == LanguagePackDownloadStage.FAILED

    private const val PREFS = "optional_language_pack_downloads"
    private const val MAX_STALE_ACTIVE_MILLIS = 24L * 60L * 60L * 1000L
}

internal interface LanguagePackDownloadReporter {
    fun onTransfer(bytesReceived: Long, totalBytes: Long)
    fun onStage(stage: LanguagePackDownloadStage)

    companion object {
        val NONE = object : LanguagePackDownloadReporter {
            override fun onTransfer(bytesReceived: Long, totalBytes: Long) = Unit
            override fun onStage(stage: LanguagePackDownloadStage) = Unit
        }
    }
}

/** A unique, durable WorkManager job for each separately downloaded optional language pack. */
class LanguagePackDownloadWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    private val packId: String = inputData.getString(KEY_PACK_ID).orEmpty()
    private var lastProgressPercent = -1

    override fun doWork(): Result {
        if (packId !in LanguagePackDownloadStore.packIds) return Result.failure()
        if (runAttemptCount >= MAX_ATTEMPTS) {
            LanguagePackDownloadStore.update(applicationContext, packId, LanguagePackDownloadStage.FAILED)
            return Result.failure()
        }
        try {
            setForegroundAsync(foregroundInfo(LanguagePackDownloadProgress(LanguagePackDownloadStage.CONNECTING))).get()
            reportStage(LanguagePackDownloadStage.CONNECTING)
            val reporter = object : LanguagePackDownloadReporter {
                override fun onTransfer(bytesReceived: Long, totalBytes: Long) {
                    val percent = LanguagePackProgressPolicy.transferPercent(bytesReceived, totalBytes)
                    LanguagePackDownloadStore.update(
                        applicationContext, packId, LanguagePackDownloadStage.DOWNLOADING,
                        percent, bytesReceived, totalBytes,
                    )
                    if (percent != lastProgressPercent) {
                        lastProgressPercent = percent
                        updateForeground(LanguagePackDownloadProgress(
                            LanguagePackDownloadStage.DOWNLOADING, percent, bytesReceived, totalBytes,
                        ))
                    }
                }

                override fun onStage(stage: LanguagePackDownloadStage) = reportStage(stage)
            }
            runPackDownload(reporter)
            reportStage(LanguagePackDownloadStage.PREPARING)
            val language = languageForPack(packId)
            val prepared = SuggestionEngine.loadInitialWarmup(applicationContext, setOf(language.id))
            if (!prepared.hasOptionalLanguageSuggestions(language)) {
                throw IOException("The downloaded ${language.id} suggestion index is not ready")
            }
            LanguagePackDownloadStore.update(applicationContext, packId, LanguagePackDownloadStage.COMPLETE, 100)
            setProgressAsync(progressData(LanguagePackDownloadProgress(LanguagePackDownloadStage.COMPLETE, 100)))
            return Result.success()
        } catch (failure: Exception) {
            if (runAttemptCount + 1 < MAX_ATTEMPTS && failure !is IllegalArgumentException) {
                reportStage(LanguagePackDownloadStage.RETRYING)
                return Result.retry()
            }
            LanguagePackDownloadStore.update(applicationContext, packId, LanguagePackDownloadStage.FAILED)
            return Result.failure()
        }
    }

    private fun languageForPack(packId: String): Lang = when (packId) {
        "turkish" -> Lang.TR
        "indonesian" -> Lang.ID
        "chinese" -> Lang.ZH
        "korean" -> Lang.KO
        "japanese" -> Lang.JA
        "french" -> Lang.FR
        "spanish" -> Lang.ES
        else -> throw IllegalArgumentException("Unknown language pack")
    }

    private fun runPackDownload(reporter: LanguagePackDownloadReporter) {
        when (packId) {
            "turkish" -> TurkishLanguagePackManager(applicationContext) {}.downloadForWorker(reporter)
            "indonesian" -> IndonesianLanguagePackManager(applicationContext) {}.downloadForWorker(reporter)
            "chinese" -> ChineseLanguagePackManager(applicationContext) {}.downloadForWorker(reporter)
            "korean" -> KoreanLanguagePackManager(applicationContext) {}.downloadForWorker(reporter)
            "japanese" -> JapaneseLanguagePackManager(applicationContext) {}.downloadForWorker(reporter)
            "french" -> RomanceLanguagePackManager(applicationContext, Lang.FR) {}.downloadForWorker(reporter)
            "spanish" -> RomanceLanguagePackManager(applicationContext, Lang.ES) {}.downloadForWorker(reporter)
            else -> throw IllegalArgumentException("Unknown language pack")
        }
    }

    private fun reportStage(stage: LanguagePackDownloadStage) {
        val progress = LanguagePackDownloadProgress(stage, LanguagePackProgressPolicy.stagePercent(stage))
        LanguagePackDownloadStore.update(applicationContext, packId, stage, progress.percent)
        setProgressAsync(progressData(progress))
        updateForeground(progress)
    }

    private fun updateForeground(progress: LanguagePackDownloadProgress) {
        runCatching {
            val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(notificationId(packId), notification(progress))
        }
    }

    private fun foregroundInfo(progress: LanguagePackDownloadProgress): ForegroundInfo {
        ensureNotificationChannel()
        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(
                notificationId(packId), notification(progress),
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else ForegroundInfo(notificationId(packId), notification(progress))
    }

    private fun notification(progress: LanguagePackDownloadProgress) = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
        .setSmallIcon(applicationContext.applicationInfo.icon)
        .setContentTitle("تنزيل حزمة اللغة كاملة")
        .setContentText(progress.label(isArabic = true))
        .setOnlyAlertOnce(true)
        .setOngoing(progress.isActive)
        .setProgress(100, progress.percent, progress.stage in setOf(
            LanguagePackDownloadStage.CONNECTING, LanguagePackDownloadStage.QUEUED,
            LanguagePackDownloadStage.RETRYING,
        ))
        .setCategory(NotificationCompat.CATEGORY_PROGRESS)
        .build()

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "تنزيل حزم اللغات", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun progressData(progress: LanguagePackDownloadProgress): Data = workDataOf(
        KEY_STAGE to progress.stage.name,
        KEY_PERCENT to progress.percent,
        KEY_BYTES to progress.bytesReceived,
        KEY_TOTAL to progress.totalBytes,
    )

    companion object {
        private const val KEY_PACK_ID = "language_pack_id"
        private const val KEY_STAGE = "language_pack_stage"
        private const val KEY_PERCENT = "language_pack_percent"
        private const val KEY_BYTES = "language_pack_bytes"
        private const val KEY_TOTAL = "language_pack_total_bytes"
        private const val CHANNEL_ID = "optional_language_pack_downloads"
        private const val MAX_ATTEMPTS = 3

        fun enqueue(context: Context, packId: String): Boolean {
            if (packId !in LanguagePackDownloadStore.packIds) return false
            LanguagePackDownloadStore.update(context, packId, LanguagePackDownloadStage.QUEUED)
            return runCatching {
                val request = OneTimeWorkRequestBuilder<LanguagePackDownloadWorker>()
                    .setInputData(workDataOf(KEY_PACK_ID to packId))
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 20, TimeUnit.SECONDS)
                    .build()
                WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                    workName(packId), ExistingWorkPolicy.KEEP, request,
                )
            }.fold(
                onSuccess = { true },
                onFailure = {
                    LanguagePackDownloadStore.update(context, packId, LanguagePackDownloadStage.FAILED)
                    false
                },
            )
        }

        fun workName(packId: String): String = "yaman_language_pack_$packId"
        fun notificationId(packId: String): Int = 74_100 + LanguagePackDownloadStore.packIds.indexOf(packId).coerceAtLeast(0)
    }
}

internal object LanguagePackProgressPolicy {
    private const val DOWNLOAD_WEIGHT_PERCENT = 90

    fun transferPercent(bytesReceived: Long, totalBytes: Long): Int {
        if (totalBytes <= 0L) return 0
        val boundedBytes = bytesReceived.coerceIn(0L, totalBytes)
        return ((boundedBytes * DOWNLOAD_WEIGHT_PERCENT) / totalBytes).toInt().coerceIn(0, DOWNLOAD_WEIGHT_PERCENT)
    }

    fun stagePercent(stage: LanguagePackDownloadStage): Int = when (stage) {
        LanguagePackDownloadStage.QUEUED, LanguagePackDownloadStage.CONNECTING,
        LanguagePackDownloadStage.RETRYING -> 0
        LanguagePackDownloadStage.DOWNLOADING -> 0
        LanguagePackDownloadStage.VERIFYING -> 93
        LanguagePackDownloadStage.EXTRACTING -> 96
        LanguagePackDownloadStage.INSTALLING -> 99
        LanguagePackDownloadStage.PREPARING -> 99
        LanguagePackDownloadStage.COMPLETE -> 100
        LanguagePackDownloadStage.FAILED -> 0
    }
}
