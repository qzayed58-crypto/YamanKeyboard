package com.yaman.keyboard.ime

import android.content.Context
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.zip.ZipInputStream

/** Downloads, verifies, and atomically installs the optional Japanese Romaji suggestion pack. */
internal class JapaneseLanguagePackManager(
    context: Context,
    private val onStatusChanged: (JapaneseLanguagePackStatus) -> Unit,
) {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "yaman-japanese-pack").apply {
            isDaemon = true
            priority = (Thread.NORM_PRIORITY - 1).coerceAtLeast(Thread.MIN_PRIORITY)
        }
    }

    @Volatile
    private var localStatus: JapaneseLanguagePackStatus = if (isInstalled(appContext)) {
        JapaneseLanguagePackStatus.INSTALLED
    } else if (LanguagePackDownloadStore.isActive(appContext, JapaneseLanguagePackPolicy.PACK_ID)) {
        JapaneseLanguagePackStatus.DOWNLOADING
    } else if (LanguagePackDownloadStore.isFailed(appContext, JapaneseLanguagePackPolicy.PACK_ID)) {
        JapaneseLanguagePackStatus.FAILED
    } else {
        JapaneseLanguagePackStatus.NOT_DOWNLOADED
    }

    var status: JapaneseLanguagePackStatus
        get() = when {
            localStatus == JapaneseLanguagePackStatus.DOWNLOADING && LanguagePackDownloadStore.read(appContext, JapaneseLanguagePackPolicy.PACK_ID)?.stage == LanguagePackDownloadStage.COMPLETE -> JapaneseLanguagePackStatus.INSTALLED
            localStatus == JapaneseLanguagePackStatus.DOWNLOADING && LanguagePackDownloadStore.isFailed(appContext, JapaneseLanguagePackPolicy.PACK_ID) -> JapaneseLanguagePackStatus.FAILED
            else -> localStatus
        }
        private set(value) { localStatus = value }

    @Synchronized
    fun download() {
        if (status == JapaneseLanguagePackStatus.DOWNLOADING || status == JapaneseLanguagePackStatus.DELETING) return
        if (isInstalled(appContext)) {
            publish(JapaneseLanguagePackStatus.INSTALLED)
            return
        }
        publish(JapaneseLanguagePackStatus.DOWNLOADING)
        if (!LanguagePackDownloadWorker.enqueue(appContext, JapaneseLanguagePackPolicy.PACK_ID)) publish(JapaneseLanguagePackStatus.FAILED)
    }

    /** Updates only an installed pack; downloading never activates Japanese. */
    internal fun downloadForWorker(reporter: LanguagePackDownloadReporter) {
        downloadAndInstall(LanguagePackUpdateIndex.fetch(JapaneseLanguagePackPolicy.PACK_ID), reporter)
        publish(JapaneseLanguagePackStatus.INSTALLED)
    }

    fun updateInstalledPackIfNeeded(): Boolean = synchronized(installLock) {
        if (status == JapaneseLanguagePackStatus.DELETING || !isInstalled(appContext)) return@synchronized false
        val release = runCatching { LanguagePackUpdateIndex.fetch(JapaneseLanguagePackPolicy.PACK_ID) }.getOrNull()
            ?: return@synchronized false
        val manifestFile = File(installDirectory(appContext), JapaneseLanguagePackPolicy.MANIFEST_FILE)
        val currentHash = runCatching { LanguagePackManifestPolicy.sha256(manifestFile.readBytes()) }.getOrNull()
        if (!LanguagePackUpdateIndex.needsUpdate(currentHash, release)) return@synchronized false
        runCatching {
            downloadAndInstall(release)
            publish(JapaneseLanguagePackStatus.INSTALLED)
            true
        }.getOrDefault(false)
    }

    /** Deletes local pack files only; deactivation is a separate operation. */
    @Synchronized
    fun deleteDownloadedPack(onComplete: (Boolean) -> Unit = {}): Boolean {
        if (status == JapaneseLanguagePackStatus.DOWNLOADING || status == JapaneseLanguagePackStatus.DELETING) return false
        publish(JapaneseLanguagePackStatus.DELETING)
        executor.execute {
            val removed = synchronized(installLock) {
                val destination = installDirectory(appContext)
                val artifacts = destination.parentFile?.listFiles()
                    ?.filter { it.name.startsWith("japanese-pack-") }
                    .orEmpty()
                val deleted = (listOf(destination) + artifacts).distinct().all { !it.exists() || it.deleteRecursively() }
                invalidateValidationCache()
                deleted
            }
            if (removed) LanguagePackDownloadStore.clear(appContext, JapaneseLanguagePackPolicy.PACK_ID)
            val nextStatus = when {
                removed -> JapaneseLanguagePackStatus.NOT_DOWNLOADED
                isInstalled(appContext) -> JapaneseLanguagePackStatus.INSTALLED
                else -> JapaneseLanguagePackStatus.FAILED
            }
            runCatching { onComplete(removed) }
            publish(nextStatus)
        }
        return true
    }

    fun close() {
        if (status == JapaneseLanguagePackStatus.DELETING) executor.shutdown() else executor.shutdownNow()
    }

    private fun publish(next: JapaneseLanguagePackStatus) {
        KeyboardLanguageAvailability.invalidate()
        status = next
        onStatusChanged(next)
    }

    private fun downloadAndInstall(release: LanguagePackRelease, reporter: LanguagePackDownloadReporter = LanguagePackDownloadReporter.NONE) = synchronized(installLock) {
        val parent = installDirectory(appContext).parentFile ?: throw IOException("No private storage directory")
        if (!parent.exists() && !parent.mkdirs()) throw IOException("Could not create private storage directory")
        val archiveFile = File(parent, "japanese-pack-download.tmp")
        val staging = File(parent, "japanese-pack-staging-${System.nanoTime()}")
        try {
            val connection = (URL(JapaneseLanguagePackPolicy.ARCHIVE_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("Accept", "application/zip")
                setRequestProperty("Cache-Control", "no-cache")
            }
            try {
                connection.connect()
                if (connection.responseCode !in 200..299) throw IOException("Japanese pack download failed")
                reporter.onStage(LanguagePackDownloadStage.DOWNLOADING)
                val expectedArchiveBytes = release.archiveBytes
                val contentLength = connection.contentLengthLong
                LanguagePackArchiveSizePolicy.validateDeclaration(
                    expectedArchiveBytes, contentLength, JapaneseLanguagePackPolicy.MAX_ARCHIVE_BYTES, "Japanese",
                )
                var total = 0L
                connection.inputStream.use { input ->
                    FileOutputStream(archiveFile).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            LanguagePackArchiveSizePolicy.validateNotTooLong(total, expectedArchiveBytes, "Japanese")
                            reporter.onTransfer(total, expectedArchiveBytes)
                            if (total > JapaneseLanguagePackPolicy.MAX_ARCHIVE_BYTES) throw IOException("Japanese pack is too large")
                            output.write(buffer, 0, count)
                        }
                    }
                }
                LanguagePackArchiveSizePolicy.validateDownloaded(total, expectedArchiveBytes, "Japanese")
            } finally {
                connection.disconnect()
            }
            reporter.onStage(LanguagePackDownloadStage.VERIFYING)
            if (LanguagePackManifestPolicy.sha256(archiveFile.readBytes()) != release.archiveSha256) {
                throw IOException("Japanese pack archive checksum mismatch")
            }
            reporter.onStage(LanguagePackDownloadStage.EXTRACTING)
            extractAndVerify(archiveFile, staging, release)

            reporter.onStage(LanguagePackDownloadStage.INSTALLING)
            val destination = installDirectory(appContext)
            val backup = File(parent, "japanese-pack-backup-${System.nanoTime()}")
            var originalBackedUp = false
            var newPackInstalled = false
            try {
                if (destination.exists()) {
                    if (!destination.renameTo(backup)) throw IOException("Could not preserve existing Japanese pack")
                    originalBackedUp = true
                }
                if (!staging.renameTo(destination)) throw IOException("Could not install verified Japanese pack")
                invalidateValidationCache()
                if (!isInstalled(appContext)) throw IOException("Installed Japanese pack failed verification")
                newPackInstalled = true
                if (originalBackedUp) {
                    backup.deleteRecursively()
                    originalBackedUp = false
                }
                parent.listFiles()?.filter { it.isDirectory && it.name.startsWith("japanese-pack-backup-") }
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
        if (!staging.mkdirs()) throw IOException("Could not prepare Japanese pack installation")
        val seen = linkedSetOf<String>()
        var totalBytes = 0L
        ZipInputStream(BufferedInputStream(FileInputStream(archive))).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory || entry.name !in JapaneseLanguagePackPolicy.entryNames || !seen.add(entry.name)) {
                    throw IOException("Unexpected Japanese pack entry")
                }
                FileOutputStream(File(staging, entry.name)).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val count = zip.read(buffer)
                        if (count < 0) break
                        totalBytes += count
                        if (totalBytes > JapaneseLanguagePackPolicy.MAX_UNCOMPRESSED_BYTES) {
                            throw IOException("Japanese pack expands beyond its limit")
                        }
                        output.write(buffer, 0, count)
                    }
                }
                zip.closeEntry()
            }
        }
        if (seen != JapaneseLanguagePackPolicy.entryNames) throw IOException("Japanese pack is incomplete")
        validateDirectory(staging, release.manifestSha256)
    }

    private fun validateDirectory(directory: File, expectedManifestSha256: String? = null) {
        val manifestFile = File(directory, JapaneseLanguagePackPolicy.MANIFEST_FILE)
        val manifestBytes = manifestFile.readBytes()
        if (expectedManifestSha256 != null && LanguagePackManifestPolicy.sha256(manifestBytes) != expectedManifestSha256) {
            throw IOException("Japanese pack manifest checksum mismatch")
        }
        val manifest = LanguagePackManifestPolicy.parse(
            manifestBytes,
            JapaneseLanguagePackPolicy.LANGUAGE_NAME,
            listOf(setOf(JapaneseLanguagePackPolicy.WORD_FILE, JapaneseLanguagePackPolicy.READINGS_FILE)),
        )
        if (directory.listFiles()?.map { it.name }?.toSet() != JapaneseLanguagePackPolicy.entryNames) {
            throw IOException("Japanese pack has missing or unexpected files")
        }
        LanguagePackManifestPolicy.verifyWordFile(
            File(directory, JapaneseLanguagePackPolicy.WORD_FILE).readBytes(),
            manifest.files.getValue(JapaneseLanguagePackPolicy.WORD_FILE),
            Lang.JA,
        )
        verifyReadingFile(
            File(directory, JapaneseLanguagePackPolicy.READINGS_FILE).readBytes(),
            manifest.files.getValue(JapaneseLanguagePackPolicy.READINGS_FILE),
        )
        verifySupportFiles(directory, manifestBytes)
    }

    companion object {
        private val installLock = Any()
        private val validationLock = Any()
        @Volatile private var validatedDirectorySignature: String? = null

        fun installDirectory(context: Context): File = File(context.filesDir, "language-packs/japanese")

        fun isInstalled(context: Context): Boolean {
            val directory = installDirectory(context)
            val manifest = File(directory, JapaneseLanguagePackPolicy.MANIFEST_FILE)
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
            JapaneseLanguagePackPolicy.entryNames.forEach { require(File(directory, it).isFile) }
            require(directory.listFiles()?.map { it.name }?.toSet() == JapaneseLanguagePackPolicy.entryNames)
            val manifestBytes = File(directory, JapaneseLanguagePackPolicy.MANIFEST_FILE).readBytes()
            val manifest = LanguagePackManifestPolicy.parse(
                manifestBytes,
                JapaneseLanguagePackPolicy.LANGUAGE_NAME,
                listOf(setOf(JapaneseLanguagePackPolicy.WORD_FILE, JapaneseLanguagePackPolicy.READINGS_FILE)),
            )
            LanguagePackManifestPolicy.verifyWordFile(
                File(directory, JapaneseLanguagePackPolicy.WORD_FILE).readBytes(),
                manifest.files.getValue(JapaneseLanguagePackPolicy.WORD_FILE),
                Lang.JA,
            )
            verifyReadingFile(
                File(directory, JapaneseLanguagePackPolicy.READINGS_FILE).readBytes(),
                manifest.files.getValue(JapaneseLanguagePackPolicy.READINGS_FILE),
            )
            verifySupportFiles(directory, manifestBytes)
        }

        private fun verifySupportFiles(directory: File, manifestBytes: ByteArray) {
            val licenses = JSONObject(manifestBytes.toString(Charsets.UTF_8)).getJSONObject("licenses")
            JapaneseLanguagePackPolicy.supportFiles.forEach { name ->
                val file = File(directory, name)
                val spec = licenses.getJSONObject(name)
                val bytes = file.readBytes()
                if (!file.isFile || bytes.size.toLong() != spec.getLong("bytes") ||
                    LanguagePackManifestPolicy.sha256(bytes) != spec.getString("sha256") ||
                    bytes.size > JapaneseLanguagePackPolicy.MAX_SUPPORT_FILE_BYTES
                ) throw IOException("Japanese pack attribution or license is invalid")
            }
        }

        internal fun verifyReadingFile(bytes: ByteArray, spec: LanguagePackManifestFile): List<JapaneseReadingRecord> {
            if (bytes.isEmpty() || bytes.size > JapaneseLanguagePackPolicy.MAX_READINGS_FILE_BYTES) {
                throw IOException("Invalid Japanese reading-file size")
            }
            if (spec.bytes != null && bytes.size.toLong() != spec.bytes) throw IOException("Japanese reading-file size mismatch")
            if (LanguagePackManifestPolicy.sha256(bytes) != spec.sha256) throw IOException("Japanese reading-file checksum mismatch")
            val text = bytes.toString(Charsets.UTF_8)
            if (!text.endsWith("\n")) throw IOException("Japanese reading file is missing its final line ending")
            val lines = text.dropLast(1).split('\n')
            if (lines.size != spec.entries || lines.toSet().size != lines.size) {
                throw IOException("Japanese reading-file entry count or uniqueness check failed")
            }
            return lines.map { line ->
                val fields = line.split('\t', limit = 2)
                if (fields.size != 2 || fields[0] != JapaneseScriptPolicy.normalizeReading(fields[0]) ||
                    !JapaneseScriptPolicy.isHiraganaReading(fields[0]) || !isLearnableSuggestionWord(fields[1], Lang.JA)
                ) throw IOException("Japanese reading file contains an invalid entry")
                JapaneseReadingRecord(fields[0], fields[1])
            }
        }

        fun readInstalledReadings(context: Context): List<JapaneseReadingRecord> {
            if (!isInstalled(context)) return emptyList()
            val localExclusions = ArabicWordExclusionPolicyProvider.current()
            return runCatching {
                verifyReadingFile(
                    File(installDirectory(context), JapaneseLanguagePackPolicy.READINGS_FILE).readBytes(),
                    LanguagePackManifestPolicy.parse(
                        File(installDirectory(context), JapaneseLanguagePackPolicy.MANIFEST_FILE).readBytes(),
                        JapaneseLanguagePackPolicy.LANGUAGE_NAME,
                        listOf(setOf(JapaneseLanguagePackPolicy.WORD_FILE, JapaneseLanguagePackPolicy.READINGS_FILE)),
                    ).files.getValue(JapaneseLanguagePackPolicy.READINGS_FILE),
                ).filterNot { record ->
                    SharedSuggestionPolicy.containsBlockedWord(record.word) || localExclusions.containsBlockedWord(record.word) ||
                        localExclusions.containsBlockedWord(record.reading)
                }
            }.getOrDefault(emptyList())
        }

        fun readBundledReadings(context: Context): List<JapaneseReadingRecord> = runCatching {
            val assetPrefix = "${JapaneseLanguagePackPolicy.ASSET_DIRECTORY}/"
            fun readAsset(name: String) = context.assets.open(assetPrefix + name).use { it.readBytes() }
            val manifestBytes = readAsset(JapaneseLanguagePackPolicy.MANIFEST_FILE)
            val manifest = LanguagePackManifestPolicy.parse(
                manifestBytes,
                JapaneseLanguagePackPolicy.LANGUAGE_NAME,
                listOf(setOf(JapaneseLanguagePackPolicy.WORD_FILE, JapaneseLanguagePackPolicy.READINGS_FILE)),
            )
            val words = LanguagePackManifestPolicy.verifyWordFile(
                readAsset(JapaneseLanguagePackPolicy.WORD_FILE),
                manifest.files.getValue(JapaneseLanguagePackPolicy.WORD_FILE),
                Lang.JA,
            )
            require(words.isNotEmpty())
            val readings = verifyReadingFile(
                readAsset(JapaneseLanguagePackPolicy.READINGS_FILE),
                manifest.files.getValue(JapaneseLanguagePackPolicy.READINGS_FILE),
            )
            val licenses = JSONObject(manifestBytes.toString(Charsets.UTF_8)).getJSONObject("licenses")
            require(licenses.length() == JapaneseLanguagePackPolicy.supportFiles.size)
            JapaneseLanguagePackPolicy.supportFiles.forEach { name ->
                val bytes = readAsset(name)
                val spec = licenses.getJSONObject(name)
                require(bytes.size in 1..JapaneseLanguagePackPolicy.MAX_SUPPORT_FILE_BYTES.toInt())
                require(bytes.size.toLong() == spec.getLong("bytes"))
                require(LanguagePackManifestPolicy.sha256(bytes) == spec.getString("sha256"))
            }
            val localExclusions = ArabicWordExclusionPolicyProvider.current()
            readings.filterNot { record ->
                SharedSuggestionPolicy.containsBlockedWord(record.word) || localExclusions.containsBlockedWord(record.word) ||
                    localExclusions.containsBlockedWord(record.reading)
            }
        }.getOrDefault(emptyList())

        private fun invalidateValidationCache() {
            synchronized(validationLock) { validatedDirectorySignature = null }
        }
    }
}
