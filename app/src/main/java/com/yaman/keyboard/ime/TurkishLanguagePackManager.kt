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

/** Downloads on request, validates the indexed archive, and atomically replaces Turkish data. */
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
    private var localStatus: TurkishLanguagePackStatus = if (isInstalled(appContext)) {
        TurkishLanguagePackStatus.INSTALLED
    } else if (LanguagePackDownloadStore.isActive(appContext, PACK_ID)) {
        TurkishLanguagePackStatus.DOWNLOADING
    } else if (LanguagePackDownloadStore.isFailed(appContext, PACK_ID)) {
        TurkishLanguagePackStatus.FAILED
    } else {
        TurkishLanguagePackStatus.NOT_DOWNLOADED
    }

    var status: TurkishLanguagePackStatus
        get() = when {
            localStatus == TurkishLanguagePackStatus.DOWNLOADING && LanguagePackDownloadStore.read(appContext, PACK_ID)?.stage == LanguagePackDownloadStage.COMPLETE -> TurkishLanguagePackStatus.INSTALLED
            localStatus == TurkishLanguagePackStatus.DOWNLOADING && LanguagePackDownloadStore.isFailed(appContext, PACK_ID) -> TurkishLanguagePackStatus.FAILED
            else -> localStatus
        }
        private set(value) { localStatus = value }

    @Synchronized
    fun download() {
        if (status == TurkishLanguagePackStatus.DOWNLOADING || status == TurkishLanguagePackStatus.DELETING) return
        if (isInstalled(appContext)) {
            publish(TurkishLanguagePackStatus.INSTALLED)
            return
        }
        publish(TurkishLanguagePackStatus.DOWNLOADING)
        if (!LanguagePackDownloadWorker.enqueue(appContext, PACK_ID)) publish(TurkishLanguagePackStatus.FAILED)
    }

    /** Runs from the connected-network update worker; already active languages stay available. */
    internal fun downloadForWorker(reporter: LanguagePackDownloadReporter) {
        downloadAndInstall(LanguagePackUpdateIndex.fetch(PACK_ID), reporter)
        publish(TurkishLanguagePackStatus.INSTALLED)
    }

    fun updateInstalledPackIfNeeded(): Boolean = synchronized(installLock) {
        if (status == TurkishLanguagePackStatus.DELETING || !isInstalled(appContext)) return@synchronized false
        val release = runCatching { LanguagePackUpdateIndex.fetch(PACK_ID) }.getOrNull() ?: return@synchronized false
        val currentManifest = File(installDirectory(appContext), TurkishLanguagePackPolicy.MANIFEST_FILE)
        val currentHash = runCatching { LanguagePackManifestPolicy.sha256(currentManifest.readBytes()) }.getOrNull()
        if (!LanguagePackUpdateIndex.needsUpdate(currentHash, release)) return@synchronized false
        runCatching {
            downloadAndInstall(release)
            publish(TurkishLanguagePackStatus.INSTALLED)
            true
        }.getOrDefault(false)
    }

    /** Deletes only the downloaded local data; callers must first ensure Turkish is inactive. */
    @Synchronized
    fun deleteDownloadedPack(onComplete: (Boolean) -> Unit = {}): Boolean {
        if (status == TurkishLanguagePackStatus.DOWNLOADING || status == TurkishLanguagePackStatus.DELETING) return false
        publish(TurkishLanguagePackStatus.DELETING)
        executor.execute {
            val removed = synchronized(installLock) {
                val destination = installDirectory(appContext)
                val artifacts = destination.parentFile?.listFiles()
                    ?.filter { candidate ->
                        candidate.name.startsWith("turkish-pack-backup-") ||
                            candidate.name.startsWith("turkish-pack-staging-") ||
                            candidate.name.startsWith("turkish-pack-download")
                    }
                    .orEmpty()
                val deleted = (listOf(destination) + artifacts).distinct().all { !it.exists() || it.deleteRecursively() }
                invalidateValidationCache()
                deleted
            }
            if (removed) LanguagePackDownloadStore.clear(appContext, PACK_ID)
            val nextStatus = when {
                removed -> TurkishLanguagePackStatus.NOT_DOWNLOADED
                isInstalled(appContext) -> TurkishLanguagePackStatus.INSTALLED
                else -> TurkishLanguagePackStatus.FAILED
            }
            runCatching { onComplete(removed) }
            publish(nextStatus)
        }
        return true
    }

    fun close() {
        if (status == TurkishLanguagePackStatus.DELETING) executor.shutdown() else executor.shutdownNow()
    }

    private fun publish(next: TurkishLanguagePackStatus) {
        KeyboardLanguageAvailability.invalidate()
        status = next
        onStatusChanged(next)
    }

    private fun downloadAndInstall(release: LanguagePackRelease, reporter: LanguagePackDownloadReporter = LanguagePackDownloadReporter.NONE) = synchronized(installLock) {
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
                setRequestProperty("Cache-Control", "no-cache")
            }
            try {
                connection.connect()
                if (connection.responseCode !in 200..299) throw IOException("Turkish pack download failed")
                reporter.onStage(LanguagePackDownloadStage.DOWNLOADING)
                val expectedArchiveBytes = release.archiveBytes
                val contentLength = connection.contentLengthLong
                LanguagePackArchiveSizePolicy.validateDeclaration(
                    expectedArchiveBytes, contentLength, TurkishLanguagePackPolicy.MAX_ARCHIVE_BYTES, "Turkish",
                )
                var total = 0L
                connection.inputStream.use { input ->
                    FileOutputStream(archiveFile).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            LanguagePackArchiveSizePolicy.validateNotTooLong(total, expectedArchiveBytes, "Turkish")
                            reporter.onTransfer(total, expectedArchiveBytes)
                            if (total > TurkishLanguagePackPolicy.MAX_ARCHIVE_BYTES) throw IOException("Turkish pack is too large")
                            output.write(buffer, 0, count)
                        }
                    }
                }
                LanguagePackArchiveSizePolicy.validateDownloaded(total, expectedArchiveBytes, "Turkish")
            } finally {
                connection.disconnect()
            }
            reporter.onStage(LanguagePackDownloadStage.VERIFYING)
            if (LanguagePackManifestPolicy.sha256(archiveFile.readBytes()) != release.archiveSha256) {
                throw IOException("Turkish pack archive checksum mismatch")
            }
            reporter.onStage(LanguagePackDownloadStage.EXTRACTING)
            extractAndVerify(archiveFile, staging, release)
            reporter.onStage(LanguagePackDownloadStage.INSTALLING)
            val destination = installDirectory(appContext)
            val backup = File(parent, "turkish-pack-backup-${System.nanoTime()}")
            var originalBackedUp = false
            var newPackInstalled = false
            try {
                if (destination.exists()) {
                    if (!destination.renameTo(backup)) throw IOException("Could not preserve existing Turkish pack")
                    originalBackedUp = true
                }
                if (!staging.renameTo(destination)) throw IOException("Could not install verified Turkish pack")
                invalidateValidationCache()
                if (!isInstalled(appContext)) throw IOException("Installed Turkish pack failed verification")
                newPackInstalled = true
                if (originalBackedUp) {
                    backup.deleteRecursively()
                    originalBackedUp = false
                }
                parent.listFiles()?.filter { it.isDirectory && it.name.startsWith("turkish-pack-backup-") }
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
        if (!staging.mkdirs()) throw IOException("Could not prepare Turkish pack installation")
        val expected = CURRENT_ENTRY_NAMES
        val seen = linkedSetOf<String>()
        var totalBytes = 0L
        ZipInputStream(BufferedInputStream(FileInputStream(archive))).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory || entry.name !in expected || !seen.add(entry.name)) {
                    throw IOException("Unexpected Turkish pack entry")
                }
                FileOutputStream(File(staging, entry.name)).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val count = zip.read(buffer)
                        if (count < 0) break
                        totalBytes += count
                        if (totalBytes > TurkishLanguagePackPolicy.MAX_UNCOMPRESSED_BYTES) {
                            throw IOException("Turkish pack expands beyond its limit")
                        }
                        output.write(buffer, 0, count)
                    }
                }
                zip.closeEntry()
            }
        }
        if (seen != expected) throw IOException("Turkish pack is incomplete")
        validateDirectory(staging, release.manifestSha256, allowLegacy = false)
    }

    private fun validateDirectory(directory: File, expectedManifestSha256: String? = null, allowLegacy: Boolean): LanguagePackManifest {
        val manifestFile = File(directory, TurkishLanguagePackPolicy.MANIFEST_FILE)
        val manifestBytes = manifestFile.readBytes()
        if (expectedManifestSha256 != null && LanguagePackManifestPolicy.sha256(manifestBytes) != expectedManifestSha256) {
            throw IOException("Turkish pack manifest checksum mismatch")
        }
        val manifest = LanguagePackManifestPolicy.parse(
            manifestBytes,
            LANGUAGE_NAME,
            if (allowLegacy) listOf(CURRENT_WORD_FILE_NAMES, LEGACY_WORD_FILE_NAMES) else listOf(CURRENT_WORD_FILE_NAMES),
        )
        val isCurrent = manifest.files.keys == CURRENT_WORD_FILE_NAMES
        val support = if (isCurrent) CURRENT_SUPPORT_FILE_NAMES else LEGACY_SUPPORT_FILE_NAMES
        if (directory.listFiles()?.map { it.name }?.toSet() != manifest.files.keys + support) {
            throw IOException("Turkish pack has missing or unexpected files")
        }
        manifest.files.forEach { (name, spec) ->
            val words = LanguagePackManifestPolicy.verifyWordFile(File(directory, name).readBytes(), spec, Lang.TR)
            if (words.isEmpty()) throw IOException("Turkish pack word list is empty")
        }
        support.filter { it != TurkishLanguagePackPolicy.MANIFEST_FILE }.forEach { name ->
            val file = File(directory, name)
            if (!file.isFile || file.length() !in 1..MAX_SUPPORT_FILE_BYTES) throw IOException("Turkish pack notice or license is invalid")
        }
        return manifest
    }

    companion object {
        private const val PACK_ID = "turkish"
        private const val LANGUAGE_NAME = "Turkish (standard Türkiye Turkish)"
        private const val MAX_SUPPORT_FILE_BYTES = 256_000L
        private val CURRENT_WORD_FILE_NAMES = setOf(
            TurkishLanguagePackPolicy.LEMMA_FILE,
            TurkishLanguagePackPolicy.SUGGESTIONS_FILE,
        )
        private val LEGACY_WORD_FILE_NAMES = setOf("turkish_lemmas_10000.txt", "turkish_suggestions_10000.txt")
        private val CURRENT_SUPPORT_FILE_NAMES = setOf(
            TurkishLanguagePackPolicy.NOTICE_FILE,
            TurkishLanguagePackPolicy.LICENSE_FILE,
            TurkishLanguagePackPolicy.TRMORPH_LICENSE_FILE,
            TurkishLanguagePackPolicy.UNICODE_LICENSE_FILE,
            TurkishLanguagePackPolicy.MANIFEST_FILE,
        )
        private val LEGACY_SUPPORT_FILE_NAMES = setOf(
            TurkishLanguagePackPolicy.NOTICE_FILE,
            TurkishLanguagePackPolicy.LICENSE_FILE,
            TurkishLanguagePackPolicy.MANIFEST_FILE,
        )
        private val CURRENT_ENTRY_NAMES = CURRENT_WORD_FILE_NAMES + CURRENT_SUPPORT_FILE_NAMES
        private val installLock = Any()
        private val validationLock = Any()
        @Volatile private var validatedDirectorySignature: String? = null

        fun installDirectory(context: Context): File = File(context.filesDir, "language-packs/turkish")

        fun isInstalled(context: Context): Boolean {
            val directory = installDirectory(context)
            val manifest = File(directory, TurkishLanguagePackPolicy.MANIFEST_FILE)
            if (!directory.isDirectory || !manifest.isFile) return false
            val manifestHash = runCatching { LanguagePackManifestPolicy.sha256(manifest.readBytes()) }.getOrNull() ?: return false
            val files = directory.listFiles()?.filter { it.isFile }.orEmpty()
            val signature = "${directory.absolutePath}:$manifestHash:${files.sortedBy { it.name }.joinToString(":") { "${it.name}:${it.length()}:${it.lastModified()}" }}"
            if (validatedDirectorySignature == signature) return true
            return synchronized(validationLock) {
                if (validatedDirectorySignature == signature) return@synchronized true
                val valid = runCatching {
                    validateInstalledDirectory(directory)
                    true
                }.getOrDefault(false)
                if (valid) validatedDirectorySignature = signature
                valid
            }
        }

        private fun validateInstalledDirectory(directory: File) {
            val manifest = LanguagePackManifestPolicy.parse(
                File(directory, TurkishLanguagePackPolicy.MANIFEST_FILE).readBytes(),
                LANGUAGE_NAME,
                listOf(CURRENT_WORD_FILE_NAMES, LEGACY_WORD_FILE_NAMES),
            )
            val support = if (manifest.files.keys == CURRENT_WORD_FILE_NAMES) CURRENT_SUPPORT_FILE_NAMES else LEGACY_SUPPORT_FILE_NAMES
            require(directory.listFiles()?.map { it.name }?.toSet() == manifest.files.keys + support)
            manifest.files.forEach { (name, spec) ->
                LanguagePackManifestPolicy.verifyWordFile(File(directory, name).readBytes(), spec, Lang.TR)
            }
            support.filter { it != TurkishLanguagePackPolicy.MANIFEST_FILE }.forEach { name ->
                require(File(directory, name).isFile && File(directory, name).length() in 1..MAX_SUPPORT_FILE_BYTES)
            }
        }

        fun readInstalledSuggestions(context: Context): List<String> {
            if (!isInstalled(context)) return emptyList()
            return runCatching {
                val directory = installDirectory(context)
                val manifest = LanguagePackManifestPolicy.parse(
                    File(directory, TurkishLanguagePackPolicy.MANIFEST_FILE).readBytes(),
                    LANGUAGE_NAME,
                    listOf(CURRENT_WORD_FILE_NAMES, LEGACY_WORD_FILE_NAMES),
                )
                val name = manifest.files.keys.first { it.contains("suggestions") }
                File(directory, name).readLines(Charsets.UTF_8)
            }.getOrDefault(emptyList())
        }

        fun availableLanguageIds(context: Context): List<String> = TurkishLanguagePackPolicy.availableLanguageIds(
            turkishInstalled = isInstalled(context),
            indonesianInstalled = IndonesianLanguagePackManager.isInstalled(context),
            chineseInstalled = ChineseLanguagePackManager.isInstalled(context),
            koreanInstalled = KoreanLanguagePackManager.isInstalled(context),
        )

        private fun invalidateValidationCache() {
            synchronized(validationLock) { validatedDirectorySignature = null }
        }
    }
}
