package com.yaman.keyboard.ime

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Downloads on request, verifies the pinned vocabulary, then installs it using a staged directory swap. */
internal class IndonesianLanguagePackManager(
    context: Context,
    private val onStatusChanged: (IndonesianLanguagePackStatus) -> Unit,
) {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "yaman-indonesian-pack").apply {
            isDaemon = true
            priority = (Thread.NORM_PRIORITY - 1).coerceAtLeast(Thread.MIN_PRIORITY)
        }
    }

    @Volatile
    private var currentStatus: IndonesianLanguagePackStatus = if (hasInstalledPackFileMetadata(appContext)) {
        IndonesianLanguagePackStatus.INSTALLED
    } else {
        IndonesianLanguagePackStatus.NOT_DOWNLOADED
    }

    val status: IndonesianLanguagePackStatus
        get() = if (currentStatus == IndonesianLanguagePackStatus.INSTALLED && verifiedPackAvailability == false) {
            IndonesianLanguagePackStatus.FAILED
        } else currentStatus

    @Synchronized
    fun download() {
        if (status == IndonesianLanguagePackStatus.DOWNLOADING) return
        if (status == IndonesianLanguagePackStatus.INSTALLED) {
            publish(IndonesianLanguagePackStatus.INSTALLED)
            return
        }
        publish(IndonesianLanguagePackStatus.DOWNLOADING)
        executor.execute {
            val result = runCatching { downloadAndInstall() }
            publish(if (result.isSuccess) IndonesianLanguagePackStatus.INSTALLED else IndonesianLanguagePackStatus.FAILED)
        }
    }

    /** Removes only this local data pack; callers must first ensure Indonesian is inactive. */
    @Synchronized
    fun deleteDownloadedPack(): Boolean {
        if (status == IndonesianLanguagePackStatus.DOWNLOADING) return false
        val directory = installDirectory(appContext)
        val temporaryPackFiles = directory.parentFile?.listFiles()
            ?.filter { it.name.startsWith("indonesian-pack-download-") ||
                it.name.startsWith("indonesian-pack-staging-") ||
                it.name.startsWith("indonesian-pack-backup-") }
            .orEmpty()
        val removed = (listOf(directory) + temporaryPackFiles).all { !it.exists() || it.deleteRecursively() }
        invalidateValidationCache()
        publish(if (removed) IndonesianLanguagePackStatus.NOT_DOWNLOADED else IndonesianLanguagePackStatus.FAILED)
        return removed
    }

    fun close() = executor.shutdownNow()

    private fun publish(next: IndonesianLanguagePackStatus) {
        if (next == IndonesianLanguagePackStatus.INSTALLED) verifiedPackAvailability = true
        if (next == IndonesianLanguagePackStatus.NOT_DOWNLOADED || next == IndonesianLanguagePackStatus.FAILED) {
            verifiedPackAvailability = false
        }
        currentStatus = next
        onStatusChanged(next)
    }

    private fun downloadAndInstall() {
        val parent = installDirectory(appContext).parentFile ?: throw IOException("No private storage directory")
        if (!parent.exists() && !parent.mkdirs()) throw IOException("Could not create private storage directory")
        val archiveFile = File(parent, "indonesian-pack-download-${System.nanoTime()}.tmp")
        val staging = File(parent, "indonesian-pack-staging-${System.nanoTime()}")
        try {
            val connection = (URL(IndonesianLanguagePackPolicy.PACK_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 45_000
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("Accept", "text/plain")
            }
            try {
                connection.connect()
                if (connection.responseCode !in 200..299) throw IOException("Indonesian pack download failed")
                if (connection.contentLengthLong > IndonesianLanguagePackPolicy.MAX_PACK_BYTES) {
                    throw IOException("Indonesian pack is too large")
                }
                connection.inputStream.use { input ->
                    FileOutputStream(archiveFile).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var total = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > IndonesianLanguagePackPolicy.MAX_PACK_BYTES) throw IOException("Indonesian pack is too large")
                            output.write(buffer, 0, count)
                        }
                    }
                }
            } finally {
                connection.disconnect()
            }

            val bytes = archiveFile.readBytes()
            val words = IndonesianLanguagePackPolicy.verifiedWords(bytes)
            if (!staging.mkdirs()) throw IOException("Could not prepare Indonesian pack installation")
            File(staging, IndonesianLanguagePackPolicy.SUGGESTIONS_FILE).writeBytes(bytes)
            if (words.size != IndonesianLanguagePackPolicy.ENTRY_COUNT) throw IOException("Indonesian pack is incomplete")

            val destination = installDirectory(appContext)
            val backup = File(parent, "indonesian-pack-backup-${System.nanoTime()}")
            var originalBackedUp = false
            var newPackInstalled = false
            try {
                if (destination.exists()) {
                    if (!destination.renameTo(backup)) throw IOException("Could not preserve existing Indonesian pack")
                    originalBackedUp = true
                }
                if (!staging.renameTo(destination)) throw IOException("Could not install verified Indonesian pack")
                invalidateValidationCache()
                if (!isInstalled(appContext)) throw IOException("Installed Indonesian pack failed verification")
                newPackInstalled = true
                if (originalBackedUp) {
                    backup.deleteRecursively()
                    originalBackedUp = false
                }
                parent.listFiles()?.filter { it.isDirectory && it.name.startsWith("indonesian-pack-backup-") }
                    ?.forEach { it.deleteRecursively() }
            } catch (failure: Throwable) {
                if (!newPackInstalled) {
                    if (destination.exists()) destination.deleteRecursively()
                    if (originalBackedUp && backup.exists()) backup.renameTo(destination)
                    invalidateValidationCache()
                }
                throw failure
            }
        } finally {
            archiveFile.delete()
            staging.deleteRecursively()
        }
    }

    companion object {
        private val validationLock = Any()
        @Volatile private var validatedFileSignature: String? = null
        @Volatile private var verifiedPackAvailability: Boolean? = null

        fun installDirectory(context: Context): File = File(context.filesDir, "language-packs/indonesian")

        fun isInstalled(context: Context): Boolean {
            val directory = installDirectory(context)
            val file = File(directory, IndonesianLanguagePackPolicy.SUGGESTIONS_FILE)
            if (!directory.isDirectory || !file.isFile || file.length() != IndonesianLanguagePackPolicy.FILE_BYTES) {
                verifiedPackAvailability = false
                return false
            }
            val signature = "${directory.absolutePath}:${file.length()}:${file.lastModified()}"
            if (validatedFileSignature == signature) {
                verifiedPackAvailability = true
                return true
            }
            return synchronized(validationLock) {
                if (validatedFileSignature == signature) {
                    verifiedPackAvailability = true
                    return@synchronized true
                }
                val valid = runCatching { IndonesianLanguagePackPolicy.matchesPinnedFile(file.readBytes()) }.getOrDefault(false)
                if (valid) validatedFileSignature = signature
                verifiedPackAvailability = valid
                valid
            }
        }

        fun readInstalledSuggestions(context: Context): List<String> {
            if (!isInstalled(context)) return emptyList()
            return runCatching {
                File(installDirectory(context), IndonesianLanguagePackPolicy.SUGGESTIONS_FILE)
                    .readLines(Charsets.UTF_8)
                    .filter { isLearnableSuggestionWord(it, Lang.ID) }
            }.getOrDefault(emptyList())
        }

        fun availableLanguageIds(context: Context): List<String> {
            if (!hasInstalledPackFileMetadata(context)) {
                verifiedPackAvailability = false
                return IndonesianLanguagePackPolicy.availableLanguageIds(indonesianInstalled = false)
            }
            return IndonesianLanguagePackPolicy.availableLanguageIds(verifiedPackAvailability ?: true)
        }

        private fun hasInstalledPackFileMetadata(context: Context): Boolean {
            val file = File(installDirectory(context), IndonesianLanguagePackPolicy.SUGGESTIONS_FILE)
            return file.isFile && file.length() == IndonesianLanguagePackPolicy.FILE_BYTES
        }

        private fun invalidateValidationCache() {
            synchronized(validationLock) {
                validatedFileSignature = null
                verifiedPackAvailability = null
            }
        }
    }
}
