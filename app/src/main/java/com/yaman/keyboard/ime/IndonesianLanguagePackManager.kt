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

/** Downloads on request, validates the indexed archive, and atomically replaces Indonesian data. */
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
    private var localStatus: IndonesianLanguagePackStatus = if (isInstalled(appContext)) {
        IndonesianLanguagePackStatus.INSTALLED
    } else if (LanguagePackDownloadStore.isActive(appContext, PACK_ID)) {
        IndonesianLanguagePackStatus.DOWNLOADING
    } else if (LanguagePackDownloadStore.isFailed(appContext, PACK_ID)) {
        IndonesianLanguagePackStatus.FAILED
    } else {
        IndonesianLanguagePackStatus.NOT_DOWNLOADED
    }

    var status: IndonesianLanguagePackStatus
        get() = when {
            localStatus == IndonesianLanguagePackStatus.DOWNLOADING && LanguagePackDownloadStore.read(appContext, PACK_ID)?.stage == LanguagePackDownloadStage.COMPLETE -> IndonesianLanguagePackStatus.INSTALLED
            localStatus == IndonesianLanguagePackStatus.DOWNLOADING && LanguagePackDownloadStore.isFailed(appContext, PACK_ID) -> IndonesianLanguagePackStatus.FAILED
            else -> localStatus
        }
        private set(value) { localStatus = value }

    @Synchronized
    fun download() {
        if (status == IndonesianLanguagePackStatus.DOWNLOADING || status == IndonesianLanguagePackStatus.DELETING) return
        if (isInstalled(appContext)) {
            publish(IndonesianLanguagePackStatus.INSTALLED)
            return
        }
        publish(IndonesianLanguagePackStatus.DOWNLOADING)
        if (!LanguagePackDownloadWorker.enqueue(appContext, PACK_ID)) publish(IndonesianLanguagePackStatus.FAILED)
    }

    /** Runs from the connected-network update worker and leaves the installed language active. */
    internal fun downloadForWorker(reporter: LanguagePackDownloadReporter) {
        downloadAndInstall(LanguagePackUpdateIndex.fetch(PACK_ID), reporter)
        publish(IndonesianLanguagePackStatus.INSTALLED)
    }

    fun updateInstalledPackIfNeeded(): Boolean = synchronized(installLock) {
        if (status == IndonesianLanguagePackStatus.DELETING || !isInstalled(appContext)) return@synchronized false
        val release = runCatching { LanguagePackUpdateIndex.fetch(PACK_ID) }.getOrNull() ?: return@synchronized false
        val currentManifest = File(installDirectory(appContext), IndonesianLanguagePackPolicy.MANIFEST_FILE)
        val currentHash = runCatching { LanguagePackManifestPolicy.sha256(currentManifest.readBytes()) }.getOrNull()
        if (!LanguagePackUpdateIndex.needsUpdate(currentHash, release)) return@synchronized false
        runCatching {
            downloadAndInstall(release)
            publish(IndonesianLanguagePackStatus.INSTALLED)
            true
        }.getOrDefault(false)
    }

    /** Deletes only the local pack; callers must first ensure Indonesian is inactive. */
    @Synchronized
    fun deleteDownloadedPack(onComplete: (Boolean) -> Unit = {}): Boolean {
        if (status == IndonesianLanguagePackStatus.DOWNLOADING || status == IndonesianLanguagePackStatus.DELETING) return false
        publish(IndonesianLanguagePackStatus.DELETING)
        executor.execute {
            val removed = synchronized(installLock) {
                val destination = installDirectory(appContext)
                val artifacts = destination.parentFile?.listFiles()
                    ?.filter { candidate ->
                        candidate.name.startsWith("indonesian-pack-backup-") ||
                            candidate.name.startsWith("indonesian-pack-staging-") ||
                            candidate.name.startsWith("indonesian-pack-download")
                    }
                    .orEmpty()
                val deleted = (listOf(destination) + artifacts).distinct().all { !it.exists() || it.deleteRecursively() }
                invalidateValidationCache()
                deleted
            }
            if (removed) LanguagePackDownloadStore.clear(appContext, PACK_ID)
            val nextStatus = when {
                removed -> IndonesianLanguagePackStatus.NOT_DOWNLOADED
                isInstalled(appContext) -> IndonesianLanguagePackStatus.INSTALLED
                else -> IndonesianLanguagePackStatus.FAILED
            }
            runCatching { onComplete(removed) }
            publish(nextStatus)
        }
        return true
    }

    fun close() {
        if (status == IndonesianLanguagePackStatus.DELETING) executor.shutdown() else executor.shutdownNow()
    }

    private fun publish(next: IndonesianLanguagePackStatus) {
        KeyboardLanguageAvailability.invalidate()
        status = next
        onStatusChanged(next)
    }

    private fun downloadAndInstall(release: LanguagePackRelease, reporter: LanguagePackDownloadReporter = LanguagePackDownloadReporter.NONE) = synchronized(installLock) {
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
                setRequestProperty("Cache-Control", "no-cache")
            }
            try {
                connection.connect()
                if (connection.responseCode !in 200..299) throw IOException("Indonesian pack download failed")
                reporter.onStage(LanguagePackDownloadStage.DOWNLOADING)
                val expectedArchiveBytes = release.archiveBytes
                val contentLength = connection.contentLengthLong
                LanguagePackArchiveSizePolicy.validateDeclaration(
                    expectedArchiveBytes, contentLength, IndonesianLanguagePackPolicy.MAX_ARCHIVE_BYTES, "Indonesian",
                )
                var total = 0L
                connection.inputStream.use { input ->
                    FileOutputStream(archiveFile).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            LanguagePackArchiveSizePolicy.validateNotTooLong(total, expectedArchiveBytes, "Indonesian")
                            reporter.onTransfer(total, expectedArchiveBytes)
                            if (total > IndonesianLanguagePackPolicy.MAX_ARCHIVE_BYTES) throw IOException("Indonesian pack is too large")
                            output.write(buffer, 0, count)
                        }
                    }
                }
                LanguagePackArchiveSizePolicy.validateDownloaded(total, expectedArchiveBytes, "Indonesian")
            } finally {
                connection.disconnect()
            }
            reporter.onStage(LanguagePackDownloadStage.VERIFYING)
            if (LanguagePackManifestPolicy.sha256(archiveFile.readBytes()) != release.archiveSha256) {
                throw IOException("Indonesian pack archive checksum mismatch")
            }
            reporter.onStage(LanguagePackDownloadStage.EXTRACTING)
            extractAndVerify(archiveFile, staging, release)
            reporter.onStage(LanguagePackDownloadStage.INSTALLING)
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

    private fun extractAndVerify(archive: File, staging: File, release: LanguagePackRelease) {
        if (!staging.mkdirs()) throw IOException("Could not prepare Indonesian pack installation")
        val expected = ENTRY_NAMES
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
        validateDirectory(staging, release.manifestSha256)
    }

    private fun validateDirectory(directory: File, expectedManifestSha256: String? = null): LanguagePackManifest {
        val manifestFile = File(directory, IndonesianLanguagePackPolicy.MANIFEST_FILE)
        val manifestBytes = manifestFile.readBytes()
        if (expectedManifestSha256 != null && LanguagePackManifestPolicy.sha256(manifestBytes) != expectedManifestSha256) {
            throw IOException("Indonesian pack manifest checksum mismatch")
        }
        val manifest = LanguagePackManifestPolicy.parse(manifestBytes, LANGUAGE_NAME, listOf(WORD_FILE_NAMES))
        if (directory.listFiles()?.map { it.name }?.toSet() != ENTRY_NAMES) {
            throw IOException("Indonesian pack has missing or unexpected files")
        }
        manifest.files.forEach { (name, spec) ->
            val words = LanguagePackManifestPolicy.verifyWordFile(File(directory, name).readBytes(), spec, Lang.ID)
            if (words.isEmpty()) throw IOException("Indonesian pack word list is empty")
        }
        SUPPORT_FILE_NAMES.filter { it != IndonesianLanguagePackPolicy.MANIFEST_FILE }.forEach { name ->
            val file = File(directory, name)
            if (!file.isFile || file.length() !in 1..MAX_SUPPORT_FILE_BYTES) throw IOException("Indonesian pack notice or license is invalid")
        }
        return manifest
    }

    companion object {
        private const val PACK_ID = "indonesian"
        private const val LANGUAGE_NAME = "Indonesian (Bahasa Indonesia)"
        private const val MAX_SUPPORT_FILE_BYTES = 256_000L
        private val WORD_FILE_NAMES = setOf(
            IndonesianLanguagePackPolicy.LEMMA_FILE,
            IndonesianLanguagePackPolicy.SUGGESTIONS_FILE,
        )
        private val SUPPORT_FILE_NAMES = setOf(
            IndonesianLanguagePackPolicy.NOTICE_FILE,
            IndonesianLanguagePackPolicy.LICENSE_FILE,
            IndonesianLanguagePackPolicy.MANIFEST_FILE,
        )
        private val ENTRY_NAMES = WORD_FILE_NAMES + SUPPORT_FILE_NAMES
        private val installLock = Any()
        private val validationLock = Any()
        @Volatile private var validatedDirectorySignature: String? = null

        fun installDirectory(context: Context): File = File(context.filesDir, "language-packs/indonesian")

        fun isInstalled(context: Context): Boolean {
            val directory = installDirectory(context)
            val manifest = File(directory, IndonesianLanguagePackPolicy.MANIFEST_FILE)
            if (!directory.isDirectory || !manifest.isFile) return false
            val manifestHash = runCatching { LanguagePackManifestPolicy.sha256(manifest.readBytes()) }.getOrNull() ?: return false
            val files = directory.listFiles()?.filter { it.isFile }.orEmpty()
            val signature = "${directory.absolutePath}:$manifestHash:${files.sortedBy { it.name }.joinToString(":") { "${it.name}:${it.length()}:${it.lastModified()}" }}"
            if (validatedDirectorySignature == signature) return true
            return synchronized(validationLock) {
                if (validatedDirectorySignature == signature) return@synchronized true
                val valid = runCatching { validateInstalledDirectory(directory); true }.getOrDefault(false)
                if (valid) validatedDirectorySignature = signature
                valid
            }
        }

        private fun validateInstalledDirectory(directory: File) {
            val manifestBytes = File(directory, IndonesianLanguagePackPolicy.MANIFEST_FILE).readBytes()
            val manifest = LanguagePackManifestPolicy.parse(manifestBytes, LANGUAGE_NAME, listOf(WORD_FILE_NAMES))
            require(directory.listFiles()?.map { it.name }?.toSet() == ENTRY_NAMES)
            manifest.files.forEach { (name, spec) ->
                LanguagePackManifestPolicy.verifyWordFile(File(directory, name).readBytes(), spec, Lang.ID)
            }
            SUPPORT_FILE_NAMES.filter { it != IndonesianLanguagePackPolicy.MANIFEST_FILE }.forEach { name ->
                require(File(directory, name).isFile && File(directory, name).length() in 1..MAX_SUPPORT_FILE_BYTES)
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
            chineseInstalled = ChineseLanguagePackManager.isInstalled(context),
            koreanInstalled = KoreanLanguagePackManager.isInstalled(context),
            japaneseInstalled = JapaneseLanguagePackManager.isInstalled(context),
            frenchInstalled = RomanceLanguagePackManager.isInstalled(context, Lang.FR),
            spanishInstalled = RomanceLanguagePackManager.isInstalled(context, Lang.ES),
        )

        private fun invalidateValidationCache() {
            synchronized(validationLock) { validatedDirectorySignature = null }
        }
    }
}
