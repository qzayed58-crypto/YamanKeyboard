package com.yaman.keyboard.ime

import android.content.Context
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.zip.ZipInputStream

/** Downloads only on request, validates every pinned file, then atomically installs the Indonesian pack. */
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
    var status: IndonesianLanguagePackStatus = if (isInstalled(appContext)) {
        IndonesianLanguagePackStatus.INSTALLED
    } else {
        IndonesianLanguagePackStatus.NOT_DOWNLOADED
    }
        private set

    @Synchronized
    fun download() {
        if (status == IndonesianLanguagePackStatus.DOWNLOADING) return
        if (isInstalled(appContext)) {
            publish(IndonesianLanguagePackStatus.INSTALLED)
            return
        }
        publish(IndonesianLanguagePackStatus.DOWNLOADING)
        executor.execute {
            val result = runCatching { downloadAndInstall() }
            publish(if (result.isSuccess) IndonesianLanguagePackStatus.INSTALLED else IndonesianLanguagePackStatus.FAILED)
        }
    }

    /** Deletes only the downloaded data; the caller must first deactivate Indonesian. */
    @Synchronized
    fun deleteDownloadedPack(): Boolean {
        if (status == IndonesianLanguagePackStatus.DOWNLOADING) return false
        val destination = installDirectory(appContext)
        val backups = destination.parentFile?.listFiles()
            ?.filter { it.isDirectory && it.name.startsWith("indonesian-pack-backup-") }
            .orEmpty()
        val removed = (listOf(destination) + backups).all { !it.exists() || it.deleteRecursively() }
        invalidateValidationCache()
        publish(if (removed) IndonesianLanguagePackStatus.NOT_DOWNLOADED else IndonesianLanguagePackStatus.FAILED)
        return removed
    }

    fun close() = executor.shutdownNow()

    private fun publish(next: IndonesianLanguagePackStatus) {
        status = next
        onStatusChanged(next)
    }

    private fun downloadAndInstall() {
        val parent = installDirectory(appContext).parentFile ?: throw IOException("No private storage directory")
        if (!parent.exists() && !parent.mkdirs()) throw IOException("Could not create private storage directory")
        val archiveFile = File(parent, "indonesian-pack-download.tmp")
        val staging = File(parent, "indonesian-pack-staging-${System.nanoTime()}")
        try {
            val connection = (URL(IndonesianLanguagePackPolicy.ARCHIVE_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 45_000
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("Accept", "application/zip")
            }
            try {
                connection.connect()
                if (connection.responseCode !in 200..299) throw IOException("Indonesian pack download failed")
                if (connection.contentLengthLong > IndonesianLanguagePackPolicy.MAX_ARCHIVE_BYTES) throw IOException("Indonesian pack is too large")
                connection.inputStream.use { input ->
                    FileOutputStream(archiveFile).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var total = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > IndonesianLanguagePackPolicy.MAX_ARCHIVE_BYTES) throw IOException("Indonesian pack is too large")
                            output.write(buffer, 0, count)
                        }
                    }
                }
            } finally {
                connection.disconnect()
            }
            if (IndonesianLanguagePackPolicy.sha256(archiveFile.readBytes()) != IndonesianLanguagePackPolicy.ARCHIVE_SHA256) {
                throw IOException("Indonesian pack checksum mismatch")
            }
            extractAndVerify(archiveFile, staging)
            val destination = installDirectory(appContext)
            val backup = File(parent, "indonesian-pack-backup-${System.nanoTime()}")
            var originalBackedUp = false
            var newPackInstalled = false
            try {
                if (destination.exists()) {
                    if (!destination.renameTo(backup)) throw IOException("Could not preserve existing pack")
                    originalBackedUp = true
                }
                if (!staging.renameTo(destination)) throw IOException("Could not install verified pack")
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

    private fun extractAndVerify(archive: File, staging: File) {
        if (!staging.mkdirs()) throw IOException("Could not prepare Indonesian pack installation")
        val expected = setOf(
            IndonesianLanguagePackPolicy.LEMMA_FILE,
            IndonesianLanguagePackPolicy.SUGGESTIONS_FILE,
            IndonesianLanguagePackPolicy.NOTICE_FILE,
            IndonesianLanguagePackPolicy.LICENSE_FILE,
            IndonesianLanguagePackPolicy.MANIFEST_FILE,
        )
        val seen = linkedSetOf<String>()
        var totalBytes = 0L
        ZipInputStream(BufferedInputStream(FileInputStream(archive))).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory || entry.name !in expected || !seen.add(entry.name)) {
                    throw IOException("Unexpected Indonesian pack entry")
                }
                FileOutputStream(File(staging, entry.name)).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val count = zip.read(buffer)
                        if (count < 0) break
                        totalBytes += count
                        if (totalBytes > IndonesianLanguagePackPolicy.MAX_UNCOMPRESSED_BYTES) {
                            throw IOException("Indonesian pack expands beyond its limit")
                        }
                        output.write(buffer, 0, count)
                    }
                }
                zip.closeEntry()
            }
        }
        if (seen != expected) throw IOException("Indonesian pack is incomplete")
        IndonesianLanguagePackPolicy.verifiedWords(
            File(staging, IndonesianLanguagePackPolicy.LEMMA_FILE).readBytes(),
            IndonesianLanguagePackPolicy.LEMMA_COUNT,
            IndonesianLanguagePackPolicy.LEMMA_SHA256,
        )
        IndonesianLanguagePackPolicy.verifiedWords(
            File(staging, IndonesianLanguagePackPolicy.SUGGESTIONS_FILE).readBytes(),
            IndonesianLanguagePackPolicy.SUGGESTION_COUNT,
            IndonesianLanguagePackPolicy.SUGGESTION_SHA256,
        )
        listOf(
            Triple(IndonesianLanguagePackPolicy.NOTICE_FILE, IndonesianLanguagePackPolicy.NOTICE_BYTES, IndonesianLanguagePackPolicy.NOTICE_SHA256),
            Triple(IndonesianLanguagePackPolicy.LICENSE_FILE, IndonesianLanguagePackPolicy.LICENSE_BYTES, IndonesianLanguagePackPolicy.LICENSE_SHA256),
            Triple(IndonesianLanguagePackPolicy.MANIFEST_FILE, IndonesianLanguagePackPolicy.MANIFEST_BYTES, IndonesianLanguagePackPolicy.MANIFEST_SHA256),
        ).forEach { (name, bytes, hash) ->
            if (!IndonesianLanguagePackPolicy.matchesPinnedFile(File(staging, name).readBytes(), bytes, hash)) {
                throw IOException("Indonesian pack metadata verification failed")
            }
        }
    }

    companion object {
        private val validationLock = Any()
        @Volatile private var validatedDirectorySignature: String? = null

        fun installDirectory(context: Context): File = File(context.filesDir, "language-packs/indonesian")

        fun isInstalled(context: Context): Boolean {
            val directory = installDirectory(context)
            val lemma = File(directory, IndonesianLanguagePackPolicy.LEMMA_FILE)
            val suggestions = File(directory, IndonesianLanguagePackPolicy.SUGGESTIONS_FILE)
            val pinnedFiles = listOf(
                Triple(IndonesianLanguagePackPolicy.NOTICE_FILE, IndonesianLanguagePackPolicy.NOTICE_BYTES, IndonesianLanguagePackPolicy.NOTICE_SHA256),
                Triple(IndonesianLanguagePackPolicy.LICENSE_FILE, IndonesianLanguagePackPolicy.LICENSE_BYTES, IndonesianLanguagePackPolicy.LICENSE_SHA256),
                Triple(IndonesianLanguagePackPolicy.MANIFEST_FILE, IndonesianLanguagePackPolicy.MANIFEST_BYTES, IndonesianLanguagePackPolicy.MANIFEST_SHA256),
            ).map { (name, bytes, hash) -> Triple(File(directory, name), bytes, hash) }
            if (!directory.isDirectory || pinnedFiles.any { !it.first.isFile }) return false
            if (lemma.length() != IndonesianLanguagePackPolicy.LEMMA_BYTES || suggestions.length() != IndonesianLanguagePackPolicy.SUGGESTION_BYTES) return false
            if (pinnedFiles.any { it.first.length() != it.second }) return false
            val allFiles = listOf(lemma, suggestions) + pinnedFiles.map { it.first }
            val signature = "${directory.absolutePath}:${allFiles.joinToString(":") { "${it.name}:${it.length()}:${it.lastModified()}" }}"
            if (validatedDirectorySignature == signature) return true
            return synchronized(validationLock) {
                if (validatedDirectorySignature == signature) return@synchronized true
                val valid = runCatching {
                    IndonesianLanguagePackPolicy.verifiedWords(lemma.readBytes(), IndonesianLanguagePackPolicy.LEMMA_COUNT, IndonesianLanguagePackPolicy.LEMMA_SHA256)
                    IndonesianLanguagePackPolicy.verifiedWords(suggestions.readBytes(), IndonesianLanguagePackPolicy.SUGGESTION_COUNT, IndonesianLanguagePackPolicy.SUGGESTION_SHA256)
                    pinnedFiles.forEach { (file, bytes, hash) ->
                        require(IndonesianLanguagePackPolicy.matchesPinnedFile(file.readBytes(), bytes, hash))
                    }
                    true
                }.getOrDefault(false)
                if (valid) validatedDirectorySignature = signature
                valid
            }
        }

        fun readInstalledSuggestions(context: Context): List<String> {
            if (!isInstalled(context)) return emptyList()
            val localExclusions = ArabicWordExclusionPolicyProvider.current()
            return runCatching {
                File(installDirectory(context), IndonesianLanguagePackPolicy.SUGGESTIONS_FILE)
                    .readLines(Charsets.UTF_8)
                    .filterNot { SharedSuggestionPolicy.containsBlockedWord(it) || localExclusions.containsBlockedWord(it) }
            }.getOrDefault(emptyList())
        }

        fun availableLanguageIds(context: Context): List<String> = IndonesianLanguagePackPolicy.availableLanguageIds(
            turkishInstalled = TurkishLanguagePackManager.isInstalled(context),
            indonesianInstalled = isInstalled(context),
        )

        private fun invalidateValidationCache() {
            synchronized(validationLock) { validatedDirectorySignature = null }
        }
    }
}
