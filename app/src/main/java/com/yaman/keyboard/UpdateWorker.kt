package com.yaman.keyboard

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.yaman.keyboard.ime.IndonesianLanguagePackManager
import com.yaman.keyboard.ime.ChineseLanguagePackManager
import com.yaman.keyboard.ime.JapaneseLanguagePackManager
import com.yaman.keyboard.ime.KoreanLanguagePackManager
import com.yaman.keyboard.ime.Lang
import com.yaman.keyboard.ime.RomanceLanguagePackManager
import com.yaman.keyboard.ime.TurkishLanguagePackManager
import com.yaman.keyboard.ime.YamanIME
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class UpdateWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val manual = inputData.getBoolean(KEY_MANUAL, false)
        setStatus(applicationContext, if (manual) "checking" else "background_checking")
        updateInstalledLanguagePacks()
        val lockFile = File(applicationContext.cacheDir, LOCK_FILE)
        try {
            RandomAccessFile(lockFile, "rw").use { raf ->
                val lock = try { raf.channel.tryLock() } catch (_: Exception) { null }
                    ?: return Result.retry()
                lock.use {
                    return checkForUpdate(prefs, manual)
                }
            }
        } catch (e: Exception) {
            setStatus(applicationContext, "error:${e.message ?: "check_failed"}")
            return if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    private fun updateInstalledLanguagePacks() {
        var changed = false
        val turkish = TurkishLanguagePackManager(applicationContext) {}
        try {
            changed = runCatching { turkish.updateInstalledPackIfNeeded() }.getOrDefault(false) || changed
        } finally {
            turkish.close()
        }
        val indonesian = IndonesianLanguagePackManager(applicationContext) {}
        try {
            changed = runCatching { indonesian.updateInstalledPackIfNeeded() }.getOrDefault(false) || changed
        } finally {
            indonesian.close()
        }
        val chinese = ChineseLanguagePackManager(applicationContext) {}
        try {
            changed = runCatching { chinese.updateInstalledPackIfNeeded() }.getOrDefault(false) || changed
        } finally {
            chinese.close()
        }
        val korean = KoreanLanguagePackManager(applicationContext) {}
        try {
            changed = runCatching { korean.updateInstalledPackIfNeeded() }.getOrDefault(false) || changed
        } finally {
            korean.close()
        }
        val japanese = JapaneseLanguagePackManager(applicationContext) {}
        try {
            changed = runCatching { japanese.updateInstalledPackIfNeeded() }.getOrDefault(false) || changed
        } finally {
            japanese.close()
        }
        changed = runCatching {
            RomanceLanguagePackManager.updateInstalledPackIfNeeded(applicationContext, Lang.FR)
        }.getOrDefault(false) || changed
        changed = runCatching {
            RomanceLanguagePackManager.updateInstalledPackIfNeeded(applicationContext, Lang.ES)
        }.getOrDefault(false) || changed
        if (changed) YamanIME.onLanguagePackUpdated()
    }

    private fun checkForUpdate(prefs: android.content.SharedPreferences, manual: Boolean): Result {
        val apk = File(applicationContext.cacheDir, APK_FILE)
        val part = File(applicationContext.cacheDir, PART_FILE)
        try {
            val installed = installedVersion()
            // An AVAILABLE validator is valid only while its exact cached APK still exists.
            // A current-version validator is represented by metadata, not a cached APK.
            val connection = URL(APK_URL).openConnection() as HttpURLConnection
            connection.connectTimeout = 20000
            connection.readTimeout = 60000
            connection.useCaches = false
            connection.setRequestProperty("Cache-Control", "no-cache")
            val etag = prefs.getString("etag", null)
            val etagVersion = prefs.getLong("etag_version", -1L)
            val etagInstalled = prefs.getLong("etag_installed", -1L)
            val etagStatus = prefs.getString("etag_status", null)
            val validAvailable = etagStatus == "available" && apk.isFile && apk.length() > 0 &&
                etagInstalled == installed && runCatching { validateApk(apk).first == etagVersion && etagVersion > installed }.getOrDefault(false)
            val validCurrent = etagStatus == "current" && etagInstalled == installed && etagVersion <= installed
            val validValidator = !etag.isNullOrBlank() && (validAvailable || validCurrent)
            if (validValidator) connection.setRequestProperty("If-None-Match", etag!!)
            else prefs.edit().remove("etag").remove("etag_version").remove("etag_installed").remove("etag_status").apply()
            try {
                val code = connection.responseCode
                if (code == HttpURLConnection.HTTP_NOT_MODIFIED && validValidator) {
                    if (validAvailable) {
                        val version = validateApk(apk)
                        showUpdate(version.second, apk)
                        setStatus(applicationContext, "available:${version.second}")
                    } else setStatus(applicationContext, "current")
                    return Result.success()
                }
                if (code == HttpURLConnection.HTTP_NOT_MODIFIED) error("Unexpected HTTP 304; validator invalidated")
                if (code !in 200..299) error("HTTP $code")
                part.delete()
                connection.inputStream.use { input -> part.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        require(total <= MAX_APK_BYTES) { "APK too large" }
                        output.write(buffer, 0, n)
                    }
                } }
                require(part.isFile && part.length() > 0) { "Empty APK download" }
                val version = validateApk(part)
                if (version.first > installed) {
                    // Atomic replace: existing installer URIs never see a partially overwritten APK.
                    if (apk.exists() && !apk.delete()) error("Cannot replace cached APK")
                    if (!part.renameTo(apk)) error("Cannot finalize APK download")
                    val etag = connection.getHeaderField("ETag")
                    prefs.edit().putString("etag", etag).putLong("etag_version", version.first)
                        .putLong("etag_installed", installed).putString("etag_status", "available").apply()
                    showUpdate(version.second, apk)
                    setStatus(applicationContext, "available:${version.second}")
                } else {
                    part.delete()
                    apk.delete()
                    val responseEtag = connection.getHeaderField("ETag")
                    prefs.edit().putString("etag", responseEtag).putLong("etag_version", version.first)
                        .putLong("etag_installed", installed).putString("etag_status", "current").apply()
                    setStatus(applicationContext, "current")
                }
            } finally { connection.disconnect() }
            return Result.success()
        } catch (e: Exception) {
            part.delete()
            setStatus(applicationContext, "error:${e.message ?: "check_failed"}")
            return if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    private fun installedVersion(): Long {
        val info = applicationContext.packageManager.getPackageInfo(applicationContext.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
    }

    private fun validateApk(file: File): Pair<Long, String> {
        val pm = applicationContext.packageManager
        @Suppress("DEPRECATION")
        val archive = (if (Build.VERSION.SDK_INT >= 28)
            pm.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        else pm.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNATURES)
            ) ?: error("Downloaded file is not a valid APK")
        require(archive.packageName == applicationContext.packageName) { "Wrong app package" }
        val installed = if (Build.VERSION.SDK_INT >= 28)
            pm.getPackageInfo(applicationContext.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        else @Suppress("DEPRECATION") pm.getPackageInfo(applicationContext.packageName, PackageManager.GET_SIGNATURES)
        val candidateCertificates = certificateDigests(archive)
        val installedCertificates = certificateDigests(installed)
        require(candidateCertificates.isNotEmpty() && candidateCertificates.any { it in installedCertificates }) {
            "APK signing certificate does not match installed app"
        }
        val version = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else @Suppress("DEPRECATION") archive.versionCode.toLong()
        return version to (archive.versionName ?: version.toString())
    }

    @Suppress("DEPRECATION")
    private fun certificateDigests(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory }
        } else info.signatures
        return signatures?.map { MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) } }?.toSet() ?: emptySet()
    }

    private fun showUpdate(versionName: String, apk: File) {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "تحديثات التطبيق", NotificationManager.IMPORTANCE_DEFAULT))
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            action = ACTION_INSTALL
            putExtra(EXTRA_APK, apk.absolutePath) // checked against fixed cache path by install()
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pending = PendingIntent.getActivity(applicationContext, 42, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(applicationContext.applicationInfo.icon)
            .setContentTitle("يتوفر تحديث للوحة مفاتيح يمن")
            .setContentText("الإصدار $versionName جاهز للتثبيت")
            .setContentIntent(pending).setAutoCancel(true)
            .addAction(0, "تحديث الآن", pending).build()
        try { manager.notify(NOTIFICATION_ID, notification) } catch (_: SecurityException) { }
    }

    companion object {
        const val ACTION_INSTALL = "com.yaman.keyboard.INSTALL_UPDATE"
        const val EXTRA_APK = "apk_path"
        private const val PREFS = "updater"
        private const val CHANNEL = "app_updates"
        private const val NOTIFICATION_ID = 731
        private const val APK_FILE = "yaman-update.apk"
        private const val PART_FILE = "yaman-update-part.apk"
        private const val LOCK_FILE = "yaman-update.lock"
        private const val MAX_APK_BYTES = 200L * 1024 * 1024
        private const val APK_URL = "https://github.com/qzayed58-crypto/YamanKeyboard-Releases/releases/latest/download/YamanKeyboard-latest.apk"
        private const val KEY_MANUAL = "manual"
        private const val STATUS_KEY = "status"

        fun setStatus(context: Context, value: String) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(STATUS_KEY, value).putLong("status_time", System.currentTimeMillis()).apply()
        }
        fun status(context: Context): String = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(STATUS_KEY, "idle") ?: "idle"

        fun enqueue(context: Context) {
            val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val wm = WorkManager.getInstance(context)
            wm.enqueueUniquePeriodicWork("yaman_periodic_update", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<UpdateWorker>(15, TimeUnit.MINUTES).setConstraints(constraints).build())
            enqueueCheck(context, false)
        }
        fun checkNow(context: Context) = enqueueCheck(context, true)
        private fun enqueueCheck(context: Context, manual: Boolean) {
            val request = OneTimeWorkRequestBuilder<UpdateWorker>()
                .setInputData(androidx.work.workDataOf(KEY_MANUAL to manual))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            // Queue an explicit user check behind an in-flight startup check instead of dropping it.
            val policy = if (manual) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP
            WorkManager.getInstance(context).enqueueUniqueWork("yaman_update_check", policy, request)
            if (manual) setStatus(context, "checking")
        }
        fun install(context: Context, filePath: String?): Boolean {
            val fixed = File(context.cacheDir, APK_FILE).canonicalFile
            if (filePath != null && File(filePath).canonicalFile != fixed) {
                setStatus(context, "error:invalid_install_source")
                return false
            }
            if (!fixed.isFile || fixed.length() == 0L) {
                setStatus(context, "error:download_missing")
                return false
            }
            try {
                val candidate = validateCachedCandidate(context, fixed)
                val installed = context.packageManager.getPackageInfo(context.packageName, 0)
                val current = if (Build.VERSION.SDK_INT >= 28) installed.longVersionCode else @Suppress("DEPRECATION") installed.versionCode.toLong()
                require(candidate.first > current) { "No newer version available" }
            } catch (e: Exception) {
                setStatus(context, "error:${e.message ?: "invalid_apk"}")
                return false
            }
            if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("install_after_settings", true).apply()
                val settings = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(settings)
                return false
            }
            return try {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", fixed)
                val installer = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(installer)
                setStatus(context, "installing")
                true
            } catch (e: Exception) {
                setStatus(context, "error:${e.message ?: "installer_unavailable"}")
                false
            }
        }
        fun resumeInstallAfterSettings(context: Context) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (prefs.getBoolean("install_after_settings", false)) {
                prefs.edit().remove("install_after_settings").apply()
                if (Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()) install(context, null)
                else setStatus(context, "error:allow_unknown_sources")
            }
        }

        @Suppress("DEPRECATION")
        private fun validateCachedCandidate(context: Context, file: File): Pair<Long, String> {
            val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
            val archive = context.packageManager.getPackageArchiveInfo(file.absolutePath, flags)
                ?: error("Downloaded file is not a valid APK")
            require(archive.packageName == context.packageName) { "Wrong app package" }
            val installed = context.packageManager.getPackageInfo(context.packageName, flags)
            fun certs(info: PackageInfo): Set<String> {
                val signatures = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.let {
                    if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory
                } else info.signatures
                return signatures?.map { sig -> MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).joinToString("") { b -> "%02x".format(b) } }?.toSet() ?: emptySet()
            }
            require(certs(archive).isNotEmpty() && certs(archive).any { it in certs(installed) }) {
                "APK signing certificate does not match installed app"
            }
            val version = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong()
            return version to (archive.versionName ?: version.toString())
        }
    }
}
