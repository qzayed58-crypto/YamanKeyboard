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

/** Downloads, verifies, and atomically installs the optional Korean Hangul suggestion pack. */
internal class KoreanLanguagePackManager(
    context: Context,
    private val onStatusChanged: (KoreanLanguagePackStatus) -> Unit,
) {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "yaman-korean-pack").apply {
            isDaemon = true
            priority = (Thread.NORM_PRIORITY - 1).coerceAtLeast(Thread.MIN_PRIORITY)
        }
    }

    @Volatile
    private var localStatus: KoreanLanguagePackStatus = if (isInstalled(appContext)) {
        KoreanLanguagePackStatus.INSTALLED
    } else if (LanguagePackDownloadStore.isActive(appContext, KoreanLanguagePackPolicy.PACK_ID)) {
        KoreanLanguagePackStatus.DOWNLOADING
    } else if (LanguagePackDownloadStore.isFailed(appContext, KoreanLanguagePackPolicy.PACK_ID)) {
        KoreanLanguagePackStatus.FAILED
    } else {
        KoreanLanguagePackStatus.NOT_DOWNLOADED
    }

    var status: KoreanLanguagePackStatus
        get() = when {
            localStatus == KoreanLanguagePackStatus.DOWNLOADING && LanguagePackDownloadStore.read(appContext, KoreanLanguagePackPolicy.PACK_ID)?.stage == LanguagePackDownloadStage.COMPLETE -> KoreanLanguagePackStatus.INSTALLED
            localStatus == KoreanLanguagePackStatus.DOWNLOADING && LanguagePackDownloadStore.isFailed(appContext, KoreanLanguagePackPolicy.PACK_ID) -> KoreanLanguagePackStatus.FAILED
            else -> localStatus
        }
        private set(value) { localStatus = value }

    @Synchronized
    fun download() {
        if (status == KoreanLanguagePackStatus.DOWNLOADING || status == KoreanLanguagePackStatus.DELETING) return
        if (isInstalled(appContext)) {
            publish(KoreanLanguagePackStatus.INSTALLED)
            return
        }
        publish(KoreanLanguagePackStatus.DOWNLOADING)
        if (!LanguagePackDownloadWorker.enqueue(appContext, KoreanLanguagePackPolicy.PACK_ID)) publish(KoreanLanguagePackStatus.FAILED)
    }

    /** Updates only an installed pack; downloading never activates Korean. */
    internal fun downloadForWorker(reporter: LanguagePackDownloadReporter) {
        downloadAndInstall(LanguagePackUpdateIndex.fetch(KoreanLanguagePackPolicy.PACK_ID), reporter)
        publish(KoreanLanguagePackStatus.INSTALLED)
    }

    fun updateInstalledPackIfNeeded(): Boolean = synchronized(installLock) {
        if (status == KoreanLanguagePackStatus.DELETING || !isInstalled(appContext)) return@synchronized false
        val release = runCatching { LanguagePackUpdateIndex.fetch(KoreanLanguagePackPolicy.PACK_ID) }.getOrNull()
            ?: return@synchronized false
        val manifestFile = File(installDirectory(appContext), KoreanLanguagePackPolicy.MANIFEST_FILE)
        val currentHash = runCatching { LanguagePackManifestPolicy.sha256(manifestFile.readBytes()) }.getOrNull()
        if (!LanguagePackUpdateIndex.needsUpdate(currentHash, release)) return@synchronized false
        runCatching {
            downloadAndInstall(release)
            publish(KoreanLanguagePackStatus.INSTALLED)
            true
        }.getOrDefault(false)
    }

    /** Deletes downloaded data only; callers keep it when merely deactivating Korean. */
    @Synchronized
    fun deleteDownloadedPack(onComplete: (Boolean) -> Unit = {}): Boolean {
        if (status == KoreanLanguagePackStatus.DOWNLOADING || status == KoreanLanguagePackStatus.DELETING) return false
        publish(KoreanLanguagePackStatus.DELETING)
        executor.execute {
            val removed = synchronized(installLock) {
                val destination = installDirectory(appContext)
                val artifacts = destination.parentFile?.listFiles()
                    ?.filter { it.name.startsWith("korean-pack-backup-") || it.name.startsWith("korean-pack-staging-") || it.name == "korean-pack-download.tmp" }
                    .orEmpty()
                val deleted = (listOf(destination) + artifacts).distinct().all { !it.exists() || it.deleteRecursively() }
                invalidateValidationCache()
                deleted
            }
            if (removed) LanguagePackDownloadStore.clear(appContext, KoreanLanguagePackPolicy.PACK_ID)
            val nextStatus = when {
                removed -> KoreanLanguagePackStatus.NOT_DOWNLOADED
                isInstalled(appContext) -> KoreanLanguagePackStatus.INSTALLED
                else -> KoreanLanguagePackStatus.FAILED
            }
            runCatching { onComplete(removed) }
            publish(nextStatus)
        }
        return true
    }

    fun close() {
        if (status == KoreanLanguagePackStatus.DELETING) executor.shutdown() else executor.shutdownNow()
    }

    private fun publish(next: KoreanLanguagePackStatus) {
        KeyboardLanguageAvailability.invalidate()
        status = next
        onStatusChanged(next)
    }

    private fun downloadAndInstall(release: LanguagePackRelease, reporter: LanguagePackDownloadReporter = LanguagePackDownloadReporter.NONE) = synchronized(installLock) {
        val parent = installDirectory(appContext).parentFile ?: throw IOException("No private storage directory")
        if (!parent.exists() && !parent.mkdirs()) throw IOException("Could not create private storage directory")
        val archiveFile = File(parent, "korean-pack-download.tmp")
        val staging = File(parent, "korean-pack-staging-${System.nanoTime()}")
        try {
            val connection = (URL(KoreanLanguagePackPolicy.ARCHIVE_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("Accept", "application/zip")
                setRequestProperty("Cache-Control", "no-cache")
            }
            try {
                connection.connect()
                if (connection.responseCode !in 200..299) throw IOException("Korean pack download failed")
                reporter.onStage(LanguagePackDownloadStage.DOWNLOADING)
                val expectedArchiveBytes = release.archiveBytes
                val contentLength = connection.contentLengthLong
                LanguagePackArchiveSizePolicy.validateDeclaration(
                    expectedArchiveBytes, contentLength, KoreanLanguagePackPolicy.MAX_ARCHIVE_BYTES, "Korean",
                )
                var total = 0L
                connection.inputStream.use { input ->
                    FileOutputStream(archiveFile).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            LanguagePackArchiveSizePolicy.validateNotTooLong(total, expectedArchiveBytes, "Korean")
                            reporter.onTransfer(total, expectedArchiveBytes)
                            if (total > KoreanLanguagePackPolicy.MAX_ARCHIVE_BYTES) throw IOException("Korean pack is too large")
                            output.write(buffer, 0, count)
                        }
                    }
                }
                LanguagePackArchiveSizePolicy.validateDownloaded(total, expectedArchiveBytes, "Korean")
            } finally {
                connection.disconnect()
            }
            reporter.onStage(LanguagePackDownloadStage.VERIFYING)
            if (LanguagePackManifestPolicy.sha256(archiveFile.readBytes()) != release.archiveSha256) {
                throw IOException("Korean pack archive checksum mismatch")
            }
            reporter.onStage(LanguagePackDownloadStage.EXTRACTING)
            extractAndVerify(archiveFile, staging, release)

            reporter.onStage(LanguagePackDownloadStage.INSTALLING)
            val destination = installDirectory(appContext)
            val backup = File(parent, "korean-pack-backup-${System.nanoTime()}")
            var originalBackedUp = false
            var newPackInstalled = false
            try {
                if (destination.exists()) {
                    if (!destination.renameTo(backup)) throw IOException("Could not preserve existing Korean pack")
                    originalBackedUp = true
                }
                if (!staging.renameTo(destination)) throw IOException("Could not install verified Korean pack")
                invalidateValidationCache()
                if (!isInstalled(appContext)) throw IOException("Installed Korean pack failed verification")
                newPackInstalled = true
                if (originalBackedUp) {
                    backup.deleteRecursively()
                    originalBackedUp = false
                }
                parent.listFiles()?.filter { it.isDirectory && it.name.startsWith("korean-pack-backup-") }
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
        if (!staging.mkdirs()) throw IOException("Could not prepare Korean pack installation")
        val seen = linkedSetOf<String>()
        var totalBytes = 0L
        ZipInputStream(BufferedInputStream(FileInputStream(archive))).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory || entry.name !in KoreanLanguagePackPolicy.entryNames || !seen.add(entry.name)) {
                    throw IOException("Unexpected Korean pack entry")
                }
                FileOutputStream(File(staging, entry.name)).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val count = zip.read(buffer)
                        if (count < 0) break
                        totalBytes += count
                        if (totalBytes > KoreanLanguagePackPolicy.MAX_UNCOMPRESSED_BYTES) {
                            throw IOException("Korean pack expands beyond its limit")
                        }
                        output.write(buffer, 0, count)
                    }
                }
                zip.closeEntry()
            }
        }
        if (seen != KoreanLanguagePackPolicy.entryNames) throw IOException("Korean pack is incomplete")
        validateInstalledDirectory(staging, release.manifestSha256)
    }

    companion object {
        private val installLock = Any()
        private val validationLock = Any()
        @Volatile private var validatedDirectorySignature: String? = null

        fun installDirectory(context: Context): File = File(context.filesDir, "language-packs/korean")

        fun isInstalled(context: Context): Boolean {
            val directory = installDirectory(context)
            val manifest = File(directory, KoreanLanguagePackPolicy.MANIFEST_FILE)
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
            val manifestBytes = File(directory, KoreanLanguagePackPolicy.MANIFEST_FILE).readBytes()
            validateInstalledDirectory(directory, manifestBytes, null)
        }

        private fun validateInstalledDirectory(directory: File, expectedManifestSha256: String) {
            val manifestBytes = File(directory, KoreanLanguagePackPolicy.MANIFEST_FILE).readBytes()
            validateInstalledDirectory(directory, manifestBytes, expectedManifestSha256)
        }

        private fun validateInstalledDirectory(directory: File, manifestBytes: ByteArray, expectedManifestSha256: String?) {
            if (expectedManifestSha256 != null && LanguagePackManifestPolicy.sha256(manifestBytes) != expectedManifestSha256) {
                throw IOException("Korean pack manifest checksum mismatch")
            }
            val manifest = LanguagePackManifestPolicy.parse(
                manifestBytes,
                KoreanLanguagePackPolicy.LANGUAGE_NAME,
                listOf(setOf(KoreanLanguagePackPolicy.WORD_FILE)),
            )
            require(directory.listFiles()?.map { it.name }?.toSet() == KoreanLanguagePackPolicy.entryNames)
            val words = File(directory, KoreanLanguagePackPolicy.WORD_FILE).readBytes()
            LanguagePackManifestPolicy.verifyWordFile(words, manifest.files.getValue(KoreanLanguagePackPolicy.WORD_FILE), Lang.KO)
            verifySupportFiles(directory, manifestBytes)
        }

        private fun verifySupportFiles(directory: File, manifestBytes: ByteArray) {
            val supportNames = setOf(
                KoreanLanguagePackPolicy.NOTICE_FILE,
                KoreanLanguagePackPolicy.SOURCE_README_FILE,
                KoreanLanguagePackPolicy.LICENSE_FILE,
            )
            val licenses = org.json.JSONObject(manifestBytes.toString(Charsets.UTF_8)).getJSONObject("licenses")
            require(licenses.length() == supportNames.size && supportNames.all(licenses::has))
            supportNames.forEach { name ->
                val file = File(directory, name)
                require(file.isFile && file.length() in 1..KoreanLanguagePackPolicy.MAX_SUPPORT_FILE_BYTES)
                val bytes = file.readBytes()
                val spec = licenses.getJSONObject(name)
                require(bytes.size.toLong() == spec.getLong("bytes"))
                require(LanguagePackManifestPolicy.sha256(bytes) == spec.getString("sha256"))
            }
        }

        fun readInstalledSuggestions(context: Context): List<String> {
            if (!isInstalled(context)) return emptyList()
            val localExclusions = ArabicWordExclusionPolicyProvider.current()
            return runCatching {
                File(installDirectory(context), KoreanLanguagePackPolicy.WORD_FILE)
                    .readLines(Charsets.UTF_8)
                    .filterNot { SharedSuggestionPolicy.containsBlockedWord(it) || localExclusions.containsBlockedWord(it) }
            }.getOrDefault(emptyList())
        }

        fun readBundledSuggestions(context: Context): List<String> = runCatching {
            val assetPrefix = "${KoreanLanguagePackPolicy.ASSET_DIRECTORY}/"
            fun readAsset(name: String) = context.assets.open(assetPrefix + name).use { it.readBytes() }
            val manifestBytes = readAsset(KoreanLanguagePackPolicy.MANIFEST_FILE)
            val manifest = LanguagePackManifestPolicy.parse(
                manifestBytes,
                KoreanLanguagePackPolicy.LANGUAGE_NAME,
                listOf(setOf(KoreanLanguagePackPolicy.WORD_FILE)),
            )
            val words = LanguagePackManifestPolicy.verifyWordFile(
                readAsset(KoreanLanguagePackPolicy.WORD_FILE),
                manifest.files.getValue(KoreanLanguagePackPolicy.WORD_FILE),
                Lang.KO,
            )
            val licenses = org.json.JSONObject(manifestBytes.toString(Charsets.UTF_8)).getJSONObject("licenses")
            val supportNames = setOf(
                KoreanLanguagePackPolicy.NOTICE_FILE,
                KoreanLanguagePackPolicy.SOURCE_README_FILE,
                KoreanLanguagePackPolicy.LICENSE_FILE,
            )
            require(licenses.length() == supportNames.size && supportNames.all(licenses::has))
            supportNames.forEach { name ->
                val bytes = readAsset(name)
                val spec = licenses.getJSONObject(name)
                require(bytes.size in 1..KoreanLanguagePackPolicy.MAX_SUPPORT_FILE_BYTES.toInt())
                require(bytes.size.toLong() == spec.getLong("bytes"))
                require(LanguagePackManifestPolicy.sha256(bytes) == spec.getString("sha256"))
            }
            val localExclusions = ArabicWordExclusionPolicyProvider.current()
            words.filterNot { SharedSuggestionPolicy.containsBlockedWord(it) || localExclusions.containsBlockedWord(it) }
        }.getOrDefault(emptyList())

        fun availableLanguageIds(context: Context): List<String> = IndonesianLanguagePackPolicy.availableLanguageIds(
            turkishInstalled = TurkishLanguagePackManager.isInstalled(context),
            indonesianInstalled = IndonesianLanguagePackManager.isInstalled(context),
            chineseInstalled = ChineseLanguagePackManager.isInstalled(context),
            koreanInstalled = isInstalled(context),
            japaneseInstalled = JapaneseLanguagePackManager.isInstalled(context),
        )

        private fun invalidateValidationCache() {
            synchronized(validationLock) { validatedDirectorySignature = null }
        }
    }
}
