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

/** Downloads only on request, verifies the pinned archive and vocabularies, then installs atomically. */
internal class TurkishLanguagePackManager(
    context: Context,
    private val onStatusChanged: (TurkishLanguagePackStatus) -> Unit,
) {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "yaman-turkish-pack").apply {
            isDaemon = true
            priority = (Thread.NORM_PRIORITY - 1).coerceAtLeast(Thread.MIN_PRIORITY)
        }
    }

    @Volatile
    private var currentStatus: TurkishLanguagePackStatus = if (hasInstalledPackFiles(appContext)) {
        TurkishLanguagePackStatus.INSTALLED
    } else {
        TurkishLanguagePackStatus.NOT_DOWNLOADED
    }

    val status: TurkishLanguagePackStatus
        get() = if (currentStatus == TurkishLanguagePackStatus.INSTALLED && verifiedPackAvailability == false) {
            TurkishLanguagePackStatus.FAILED
        } else {
            currentStatus
        }

    @Synchronized
    fun download() {
        if (status == TurkishLanguagePackStatus.DOWNLOADING) return
        if (status == TurkishLanguagePackStatus.INSTALLED) {
            publish(TurkishLanguagePackStatus.INSTALLED)
            return
        }
        publish(TurkishLanguagePackStatus.DOWNLOADING)
        executor.execute {
            val result = runCatching { downloadAndInstall() }
            publish(if (result.isSuccess) TurkishLanguagePackStatus.INSTALLED else TurkishLanguagePackStatus.FAILED)
        }
    }

    /** Deletes only the downloaded local data; callers must first ensure Turkish is inactive. */
    @Synchronized
    fun deleteDownloadedPack(): Boolean {
        if (status == TurkishLanguagePackStatus.DOWNLOADING) return false
        val destination = installDirectory(appContext)
        val backupDirectories = destination.parentFile?.listFiles()
            ?.filter { it.isDirectory && it.name.startsWith("turkish-pack-backup-") }
            .orEmpty()
        val removed = (listOf(destination) + backupDirectories).all { !it.exists() || it.deleteRecursively() }
        invalidateValidationCache()
        publish(if (removed) TurkishLanguagePackStatus.NOT_DOWNLOADED else TurkishLanguagePackStatus.FAILED)
        return removed
    }

    fun close() = executor.shutdownNow()

    private fun publish(next: TurkishLanguagePackStatus) {
        if (next == TurkishLanguagePackStatus.INSTALLED) verifiedPackAvailability = true
        if (next == TurkishLanguagePackStatus.NOT_DOWNLOADED || next == TurkishLanguagePackStatus.FAILED) {
            verifiedPackAvailability = false
        }
        currentStatus = next
        onStatusChanged(next)
    }

    private fun downloadAndInstall() {
        val parent = installDirectory(appContext).parentFile ?: throw IOException("No private storage directory")
        if (!parent.exists() && !parent.mkdirs()) throw IOException("Could not create private storage directory")
        val archiveFile = File(parent, "turkish-pack-download.tmp")
        val staging = File(parent, "turkish-pack-staging-${System.nanoTime()}")
        try {
            val connection = (URL(TurkishLanguagePackPolicy.ARCHIVE_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 45_000
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("Accept", "application/zip")
            }
            try {
                connection.connect()
                if (connection.responseCode !in 200..299) throw IOException("Turkish pack download failed")
                val declaredLength = connection.contentLengthLong
                if (declaredLength > TurkishLanguagePackPolicy.MAX_ARCHIVE_BYTES) throw IOException("Turkish pack is too large")
                connection.inputStream.use { input ->
                    FileOutputStream(archiveFile).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var total = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > TurkishLanguagePackPolicy.MAX_ARCHIVE_BYTES) throw IOException("Turkish pack is too large")
                            output.write(buffer, 0, count)
                        }
                    }
                }
            } finally {
                connection.disconnect()
            }
            val archiveBytes = archiveFile.readBytes()
            if (TurkishLanguagePackPolicy.sha256(archiveBytes) != TurkishLanguagePackPolicy.ARCHIVE_SHA256) {
                throw IOException("Turkish pack checksum mismatch")
            }
            extractAndVerify(archiveFile, staging)
            val destination = installDirectory(appContext)
            val backup = File(parent, "turkish-pack-backup-${System.nanoTime()}")
            var originalBackedUp = false
            var newPackInstalled = false
            try {
                if (destination.exists()) {
                    if (!destination.renameTo(backup)) throw IOException("Could not preserve existing pack")
                    originalBackedUp = true
                }
                if (!staging.renameTo(destination)) throw IOException("Could not install verified pack")
                invalidateValidationCache()
                if (!isInstalled(appContext)) throw IOException("Installed Turkish pack failed verification")
                newPackInstalled = true
                if (originalBackedUp) {
                    backup.deleteRecursively()
                    originalBackedUp = false
                }
                parent.listFiles()
                    ?.filter { it.isDirectory && it.name.startsWith("turkish-pack-backup-") }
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
        if (!staging.mkdirs()) throw IOException("Could not prepare pack installation")
        val expected = setOf(
            TurkishLanguagePackPolicy.LEMMA_FILE,
            TurkishLanguagePackPolicy.SUGGESTIONS_FILE,
            TurkishLanguagePackPolicy.NOTICE_FILE,
            TurkishLanguagePackPolicy.LICENSE_FILE,
            TurkishLanguagePackPolicy.MANIFEST_FILE,
        )
        val seen = linkedSetOf<String>()
        var totalBytes = 0L
        ZipInputStream(BufferedInputStream(FileInputStream(archive))).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory || entry.name !in expected || !seen.add(entry.name)) {
                    throw IOException("Unexpected Turkish pack entry")
                }
                val output = File(staging, entry.name)
                FileOutputStream(output).use { fileOutput ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val count = zip.read(buffer)
                        if (count < 0) break
                        totalBytes += count
                        if (totalBytes > TurkishLanguagePackPolicy.MAX_UNCOMPRESSED_BYTES) throw IOException("Turkish pack expands beyond its limit")
                        fileOutput.write(buffer, 0, count)
                    }
                }
                zip.closeEntry()
            }
        }
        if (seen != expected) throw IOException("Turkish pack is incomplete")
        TurkishLanguagePackPolicy.verifiedWords(
            File(staging, TurkishLanguagePackPolicy.LEMMA_FILE).readBytes(),
            TurkishLanguagePackPolicy.LEMMA_COUNT,
            TurkishLanguagePackPolicy.LEMMA_SHA256,
        )
        TurkishLanguagePackPolicy.verifiedWords(
            File(staging, TurkishLanguagePackPolicy.SUGGESTIONS_FILE).readBytes(),
            TurkishLanguagePackPolicy.SUGGESTION_COUNT,
            TurkishLanguagePackPolicy.SUGGESTION_SHA256,
        )
        val pinnedFiles = listOf(
            Triple(TurkishLanguagePackPolicy.NOTICE_FILE, TurkishLanguagePackPolicy.NOTICE_BYTES, TurkishLanguagePackPolicy.NOTICE_SHA256),
            Triple(TurkishLanguagePackPolicy.LICENSE_FILE, TurkishLanguagePackPolicy.LICENSE_BYTES, TurkishLanguagePackPolicy.LICENSE_SHA256),
            Triple(TurkishLanguagePackPolicy.MANIFEST_FILE, TurkishLanguagePackPolicy.MANIFEST_BYTES, TurkishLanguagePackPolicy.MANIFEST_SHA256),
        )
        pinnedFiles.forEach { (name, expectedBytes, expectedHash) ->
            if (!TurkishLanguagePackPolicy.matchesPinnedFile(File(staging, name).readBytes(), expectedBytes, expectedHash)) {
                throw IOException("Turkish pack metadata verification failed")
            }
        }
    }

    companion object {
        private val validationLock = Any()
        @Volatile private var validatedDirectorySignature: String? = null
        @Volatile private var verifiedPackAvailability: Boolean? = null

        fun installDirectory(context: Context): File = File(context.filesDir, "language-packs/turkish")

        fun isInstalled(context: Context): Boolean {
            val directory = installDirectory(context)
            val lemmas = File(directory, TurkishLanguagePackPolicy.LEMMA_FILE)
            val suggestions = File(directory, TurkishLanguagePackPolicy.SUGGESTIONS_FILE)
            val pinnedFiles = listOf(
                Triple(TurkishLanguagePackPolicy.NOTICE_FILE, TurkishLanguagePackPolicy.NOTICE_BYTES, TurkishLanguagePackPolicy.NOTICE_SHA256),
                Triple(TurkishLanguagePackPolicy.LICENSE_FILE, TurkishLanguagePackPolicy.LICENSE_BYTES, TurkishLanguagePackPolicy.LICENSE_SHA256),
                Triple(TurkishLanguagePackPolicy.MANIFEST_FILE, TurkishLanguagePackPolicy.MANIFEST_BYTES, TurkishLanguagePackPolicy.MANIFEST_SHA256),
            ).map { (name, expectedBytes, expectedHash) ->
                Triple(File(directory, name), expectedBytes, expectedHash)
            }
            if (!directory.isDirectory || pinnedFiles.any { !it.first.isFile }) {
                verifiedPackAvailability = false
                return false
            }
            if (lemmas.length() != TurkishLanguagePackPolicy.LEMMA_BYTES || suggestions.length() != TurkishLanguagePackPolicy.SUGGESTION_BYTES) {
                verifiedPackAvailability = false
                return false
            }
            if (pinnedFiles.any { it.first.length() != it.second }) {
                verifiedPackAvailability = false
                return false
            }
            val allFiles = listOf(lemmas, suggestions) + pinnedFiles.map { it.first }
            val signature = "${directory.absolutePath}:${allFiles.joinToString(":") { "${it.name}:${it.length()}:${it.lastModified()}" }}"
            if (validatedDirectorySignature == signature) {
                verifiedPackAvailability = true
                return true
            }
            return synchronized(validationLock) {
                if (validatedDirectorySignature == signature) {
                    verifiedPackAvailability = true
                    return@synchronized true
                }
                val valid = runCatching {
                    TurkishLanguagePackPolicy.verifiedWords(lemmas.readBytes(), TurkishLanguagePackPolicy.LEMMA_COUNT, TurkishLanguagePackPolicy.LEMMA_SHA256)
                    TurkishLanguagePackPolicy.verifiedWords(suggestions.readBytes(), TurkishLanguagePackPolicy.SUGGESTION_COUNT, TurkishLanguagePackPolicy.SUGGESTION_SHA256)
                    pinnedFiles.forEach { (file, expectedBytes, expectedHash) ->
                        require(TurkishLanguagePackPolicy.matchesPinnedFile(file.readBytes(), expectedBytes, expectedHash))
                    }
                    true
                }.getOrDefault(false)
                if (valid) validatedDirectorySignature = signature
                verifiedPackAvailability = valid
                valid
            }
        }

        fun readInstalledSuggestions(context: Context): List<String> {
            if (!isInstalled(context)) return emptyList()
            return runCatching { File(installDirectory(context), TurkishLanguagePackPolicy.SUGGESTIONS_FILE).readLines(Charsets.UTF_8) }
                .getOrDefault(emptyList())
        }

        fun availableLanguageIds(context: Context): List<String> {
            if (!hasInstalledPackFiles(context)) {
                verifiedPackAvailability = false
                return TurkishLanguagePackPolicy.availableLanguageIds(turkishInstalled = false)
            }
            return TurkishLanguagePackPolicy.availableLanguageIds(verifiedPackAvailability ?: true)
        }

        private fun hasInstalledPackFiles(context: Context): Boolean {
            val directory = installDirectory(context)
            val expectedFiles = listOf(
                TurkishLanguagePackPolicy.LEMMA_FILE to TurkishLanguagePackPolicy.LEMMA_BYTES,
                TurkishLanguagePackPolicy.SUGGESTIONS_FILE to TurkishLanguagePackPolicy.SUGGESTION_BYTES,
                TurkishLanguagePackPolicy.NOTICE_FILE to TurkishLanguagePackPolicy.NOTICE_BYTES,
                TurkishLanguagePackPolicy.LICENSE_FILE to TurkishLanguagePackPolicy.LICENSE_BYTES,
                TurkishLanguagePackPolicy.MANIFEST_FILE to TurkishLanguagePackPolicy.MANIFEST_BYTES,
            )
            return directory.isDirectory && expectedFiles.all { (name, expectedBytes) ->
                File(directory, name).let { it.isFile && it.length() == expectedBytes }
            }
        }

        private fun invalidateValidationCache() {
            synchronized(validationLock) {
                validatedDirectorySignature = null
                verifiedPackAvailability = null
            }
        }
    }
}
