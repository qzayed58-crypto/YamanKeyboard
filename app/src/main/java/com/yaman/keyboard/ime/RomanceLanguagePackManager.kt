package com.yaman.keyboard.ime

import android.content.Context
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.CodingErrorAction
import java.text.Normalizer
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Executors
import java.util.zip.ZipInputStream

/** Downloads, verifies, and atomically installs one optional French or Spanish suggestion pack. */
internal class RomanceLanguagePackManager(
    context: Context,
    val language: Lang,
    private val onStatusChanged: (RomanceLanguagePackStatus) -> Unit,
) {
    private val appContext = context.applicationContext
    private val id = RomanceLanguagePackPolicy.packId(language)
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "yaman-$id-pack").apply {
            isDaemon = true
            priority = (Thread.NORM_PRIORITY - 1).coerceAtLeast(Thread.MIN_PRIORITY)
        }
    }

    @Volatile
    private var localStatus: RomanceLanguagePackStatus = if (isInstalled(appContext, language)) {
        RomanceLanguagePackStatus.INSTALLED
    } else if (LanguagePackDownloadStore.isActive(appContext, id)) {
        RomanceLanguagePackStatus.DOWNLOADING
    } else if (LanguagePackDownloadStore.isFailed(appContext, id)) {
        RomanceLanguagePackStatus.FAILED
    } else {
        RomanceLanguagePackStatus.NOT_DOWNLOADED
    }

    var status: RomanceLanguagePackStatus
        get() = when {
            localStatus == RomanceLanguagePackStatus.DOWNLOADING && LanguagePackDownloadStore.read(appContext, id)?.stage == LanguagePackDownloadStage.COMPLETE -> RomanceLanguagePackStatus.INSTALLED
            localStatus == RomanceLanguagePackStatus.DOWNLOADING && LanguagePackDownloadStore.isFailed(appContext, id) -> RomanceLanguagePackStatus.FAILED
            else -> localStatus
        }
        private set(value) { localStatus = value }

    @Synchronized
    fun download() {
        if (status == RomanceLanguagePackStatus.DOWNLOADING || status == RomanceLanguagePackStatus.DELETING) return
        if (isInstalled(appContext, language)) {
            publish(RomanceLanguagePackStatus.INSTALLED)
            return
        }
        publish(RomanceLanguagePackStatus.DOWNLOADING)
        if (!LanguagePackDownloadWorker.enqueue(appContext, id)) publish(RomanceLanguagePackStatus.FAILED)
    }

    /** Updates an already-installed pack; a background update never downloads an uninstalled language. */
    internal fun downloadForWorker(reporter: LanguagePackDownloadReporter) {
        downloadAndInstall(LanguagePackUpdateIndex.fetch(id), reporter)
        publish(RomanceLanguagePackStatus.INSTALLED)
    }

    fun updateInstalledPackIfNeeded(): Boolean = synchronized(installLock) {
        if (status == RomanceLanguagePackStatus.DELETING || !isInstalled(appContext, language)) return@synchronized false
        val release = runCatching { LanguagePackUpdateIndex.fetch(id) }.getOrNull() ?: return@synchronized false
        val manifestFile = File(installDirectory(appContext, language), RomanceLanguagePackPolicy.MANIFEST_FILE)
        val currentHash = runCatching { sha256File(manifestFile) }.getOrNull()
        if (!LanguagePackUpdateIndex.needsUpdate(currentHash, release)) return@synchronized false
        runCatching {
            downloadAndInstall(release)
            publish(RomanceLanguagePackStatus.INSTALLED)
            true
        }.getOrDefault(false)
    }

    /** Removes local pack files only; callers separately decide whether to clear learned contexts. */
    @Synchronized
    fun deleteDownloadedPack(onComplete: (Boolean) -> Unit = {}): Boolean {
        if (status == RomanceLanguagePackStatus.DOWNLOADING || status == RomanceLanguagePackStatus.DELETING) return false
        publish(RomanceLanguagePackStatus.DELETING)
        executor.execute {
            val removed = synchronized(installLock) {
                val destination = installDirectory(appContext, language)
                val artifacts = destination.parentFile?.listFiles()
                    ?.filter { it.name.startsWith("$id-pack-") }
                    .orEmpty()
                val deleted = (listOf(destination) + artifacts).distinct().all { !it.exists() || it.deleteRecursively() }
                invalidateValidationCache(language)
                deleted
            }
            if (removed) LanguagePackDownloadStore.clear(appContext, id)
            val nextStatus = when {
                removed -> RomanceLanguagePackStatus.NOT_DOWNLOADED
                isInstalled(appContext, language) -> RomanceLanguagePackStatus.INSTALLED
                else -> RomanceLanguagePackStatus.FAILED
            }
            runCatching { onComplete(removed) }
            publish(nextStatus)
        }
        return true
    }

    fun close() {
        if (status == RomanceLanguagePackStatus.DELETING) executor.shutdown() else executor.shutdownNow()
    }

    private fun publish(next: RomanceLanguagePackStatus) {
        KeyboardLanguageAvailability.invalidate()
        status = next
        onStatusChanged(next)
    }

    private fun downloadAndInstall(release: LanguagePackRelease, reporter: LanguagePackDownloadReporter = LanguagePackDownloadReporter.NONE) = synchronized(installLock) {
        val parent = installDirectory(appContext, language).parentFile
            ?: throw IOException("No private storage directory")
        if (!parent.exists() && !parent.mkdirs()) throw IOException("Could not create private storage directory")
        val archiveFile = File(parent, "$id-pack-download.tmp")
        val staging = File(parent, "$id-pack-staging-${System.nanoTime()}")
        try {
            val connection = (URL(RomanceLanguagePackPolicy.archiveUrl(language)).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("Accept", "application/zip")
                setRequestProperty("Cache-Control", "no-cache")
            }
            try {
                connection.connect()
                if (connection.responseCode !in 200..299) throw IOException("$id pack download failed")
                reporter.onStage(LanguagePackDownloadStage.DOWNLOADING)
                val expectedArchiveBytes = release.archiveBytes
                val contentLength = connection.contentLengthLong
                LanguagePackArchiveSizePolicy.validateDeclaration(
                    expectedArchiveBytes, contentLength, RomanceLanguagePackPolicy.MAX_ARCHIVE_BYTES, id,
                )
                var total = 0L
                connection.inputStream.use { input ->
                    FileOutputStream(archiveFile).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            LanguagePackArchiveSizePolicy.validateNotTooLong(total, expectedArchiveBytes, id)
                            reporter.onTransfer(total, expectedArchiveBytes)
                            if (total > RomanceLanguagePackPolicy.MAX_ARCHIVE_BYTES) throw IOException("$id pack archive is too large")
                            output.write(buffer, 0, count)
                        }
                    }
                }
                LanguagePackArchiveSizePolicy.validateDownloaded(total, expectedArchiveBytes, id)
            } finally {
                connection.disconnect()
            }
            reporter.onStage(LanguagePackDownloadStage.VERIFYING)
            if (sha256File(archiveFile) != release.archiveSha256) throw IOException("$id pack archive checksum mismatch")
            reporter.onStage(LanguagePackDownloadStage.EXTRACTING)
            extractAndVerify(archiveFile, staging, release)
            reporter.onStage(LanguagePackDownloadStage.INSTALLING)
            atomicallyInstall(staging, parent)
        } finally {
            archiveFile.delete()
            staging.deleteRecursively()
        }
    }

    private fun atomicallyInstall(staging: File, parent: File) {
        val destination = installDirectory(appContext, language)
        val backup = File(parent, "$id-pack-backup-${System.nanoTime()}")
        var originalBackedUp = false
        var newPackInstalled = false
        try {
            if (destination.exists()) {
                if (!destination.renameTo(backup)) throw IOException("Could not preserve existing $id pack")
                originalBackedUp = true
            }
            if (!staging.renameTo(destination)) throw IOException("Could not install verified $id pack")
            invalidateValidationCache(language)
            if (!isInstalled(appContext, language)) throw IOException("Installed $id pack failed verification")
            newPackInstalled = true
            if (originalBackedUp) {
                backup.deleteRecursively()
                originalBackedUp = false
            }
            parent.listFiles()?.filter { it.isDirectory && it.name.startsWith("$id-pack-backup-") }
                ?.forEach { it.deleteRecursively() }
        } catch (failure: Throwable) {
            if (!newPackInstalled) {
                if (destination.exists()) destination.deleteRecursively()
                if (originalBackedUp && backup.exists()) backup.renameTo(destination)
                invalidateValidationCache(language)
            }
            throw failure
        }
    }

    private fun extractAndVerify(archive: File, staging: File, release: LanguagePackRelease) {
        if (!staging.mkdirs()) throw IOException("Could not prepare $id pack installation")
        val expected = RomanceLanguagePackPolicy.entryNames(language)
        val seen = linkedSetOf<String>()
        var totalBytes = 0L
        ZipInputStream(BufferedInputStream(FileInputStream(archive))).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory || entry.name !in expected || !seen.add(entry.name)) {
                    throw IOException("Unexpected $id pack entry")
                }
                FileOutputStream(File(staging, entry.name)).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val count = zip.read(buffer)
                        if (count < 0) break
                        totalBytes += count
                        if (totalBytes > RomanceLanguagePackPolicy.MAX_UNCOMPRESSED_BYTES) {
                            throw IOException("$id pack expands beyond its limit")
                        }
                        output.write(buffer, 0, count)
                    }
                }
                zip.closeEntry()
            }
        }
        if (seen != expected) throw IOException("$id pack is incomplete")
        validateDirectory(staging, release.manifestSha256)
    }

    private fun validateDirectory(directory: File, expectedManifestSha256: String? = null) {
        val manifestFile = File(directory, RomanceLanguagePackPolicy.MANIFEST_FILE)
        if (!manifestFile.isFile || manifestFile.length() !in 1..64_000) throw IOException("Invalid $id manifest")
        val manifestBytes = manifestFile.readBytes()
        if (expectedManifestSha256 != null && LanguagePackManifestPolicy.sha256(manifestBytes) != expectedManifestSha256) {
            throw IOException("$id pack manifest checksum mismatch")
        }
        val manifest = LanguagePackManifestPolicy.parse(
            manifestBytes,
            RomanceLanguagePackPolicy.manifestLanguage(language),
            listOf(RomanceLanguagePackPolicy.manifestDataNames(language)),
        )
        val licenseArray = JSONObject(manifestBytes.toString(Charsets.UTF_8)).getJSONArray("licenses")
        val declaredLicenses = (0 until licenseArray.length()).map { licenseArray.getString(it) }.toSet()
        require(declaredLicenses.isNotEmpty() && declaredLicenses.size == licenseArray.length() &&
            declaredLicenses.all { it in manifest.files }
        ) { "$language pack has invalid license declarations" }
        if (directory.listFiles()?.map { it.name }?.toSet() != RomanceLanguagePackPolicy.entryNames(language) ||
            manifest.files.keys != RomanceLanguagePackPolicy.manifestDataNames(language)
        ) throw IOException("$id pack has missing or unexpected files")

        manifest.files.forEach { (name, spec) ->
            val file = File(directory, name)
            if (!file.isFile || file.length() !in 1..RomanceLanguagePackPolicy.MAX_UNCOMPRESSED_BYTES ||
                spec.bytes != null && file.length() != spec.bytes || sha256File(file) != spec.sha256
            ) throw IOException("$id pack file checksum or size mismatch: $name")
            when (name) {
                RomanceLanguagePackPolicy.WORD_FILE -> validateWordFile(file, spec, language)
                RomanceLanguagePackPolicy.INDEX_FILE,
                RomanceLanguagePackPolicy.PREFIX_HEADS_FILE -> Unit // Structural and offset validation follows below.
                else -> if (file.length() > RomanceLanguagePackPolicy.MAX_SUPPORT_FILE_BYTES) {
                    throw IOException("$id pack support file is too large: $name")
                }
            }
        }
        val wordCount = manifest.files.getValue(RomanceLanguagePackPolicy.WORD_FILE).entries
        RomanceSuggestionDictionary.validateFiles(directory, language, wordCount)
    }

    companion object {
        private val installLock = Any()
        private val validationLock = Any()
        private val validatedDirectorySignatures = mutableMapOf<Lang, String>()
        private val bundledDirectorySignatures = mutableMapOf<Lang, String>()

        fun installDirectory(context: Context, language: Lang): File = File(
            context.filesDir,
            "language-packs/${RomanceLanguagePackPolicy.packId(language)}",
        )

        fun isInstalled(context: Context, language: Lang): Boolean {
            if (language !in RomanceLanguagePackPolicy.languages) return false
            val directory = installDirectory(context, language)
            val manifestFile = File(directory, RomanceLanguagePackPolicy.MANIFEST_FILE)
            if (!directory.isDirectory || !manifestFile.isFile || manifestFile.length() !in 1..64_000) return false
            val manifestHash = runCatching { sha256File(manifestFile) }.getOrNull() ?: return false
            val files = directory.listFiles()?.filter { it.isFile }.orEmpty()
            val signature = "${directory.absolutePath}:$manifestHash:${files.sortedBy { it.name }.joinToString(":") { "${it.name}:${it.length()}:${it.lastModified()}" }}"
            if (synchronized(validationLock) { validatedDirectorySignatures[language] == signature }) return true
            return synchronized(validationLock) {
                if (validatedDirectorySignatures[language] == signature) return@synchronized true
                val valid = runCatching { validateInstalledDirectory(directory, language); true }.getOrDefault(false)
                if (valid) validatedDirectorySignatures[language] = signature
                valid
            }
        }

        private fun validateInstalledDirectory(directory: File, language: Lang) {
            val expectedEntries = RomanceLanguagePackPolicy.entryNames(language)
            require(directory.listFiles()?.map { it.name }?.toSet() == expectedEntries)
            validateDirectoryContents(directory, language)
        }

        private fun validateDirectoryContents(directory: File, language: Lang) {
            val manifestFile = File(directory, RomanceLanguagePackPolicy.MANIFEST_FILE)
            require(manifestFile.isFile && manifestFile.length() in 1..64_000)
            val manifestBytes = manifestFile.readBytes()
            val manifest = LanguagePackManifestPolicy.parse(
                manifestBytes,
                RomanceLanguagePackPolicy.manifestLanguage(language),
                listOf(RomanceLanguagePackPolicy.manifestDataNames(language)),
            )
            require(manifest.files.keys == RomanceLanguagePackPolicy.manifestDataNames(language))
            manifest.files.forEach { (name, spec) ->
                val file = File(directory, name)
                require(file.isFile && file.length() in 1..RomanceLanguagePackPolicy.MAX_UNCOMPRESSED_BYTES)
                require(spec.bytes == null || file.length() == spec.bytes)
                require(sha256File(file) == spec.sha256)
                if (name == RomanceLanguagePackPolicy.WORD_FILE) validateWordFile(file, spec, language)
                else if (name in RomanceLanguagePackPolicy.supportFiles(language)) {
                    require(file.length() <= RomanceLanguagePackPolicy.MAX_SUPPORT_FILE_BYTES)
                }
            }
            val wordCount = manifest.files.getValue(RomanceLanguagePackPolicy.WORD_FILE).entries
            RomanceSuggestionDictionary.validateFiles(directory, language, wordCount)
        }

        private fun validateWordFile(file: File, spec: LanguagePackManifestFile, language: Lang) {
            require(file.length() in 1..RomanceLanguagePackPolicy.MAX_WORD_FILE_BYTES) {
                "Invalid $language suggestion-word file size"
            }
            require(spec.bytes == null || file.length() == spec.bytes) { "$language suggestion-word file size mismatch" }
            require(sha256File(file) == spec.sha256) { "$language suggestion-word file checksum mismatch" }
            require(lastByte(file) == '\n'.code.toByte()) { "$language suggestion-word file is missing its final newline" }
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val reader = BufferedReader(InputStreamReader(FileInputStream(file), decoder))
            var entries = 0
            reader.use {
                while (true) {
                    val word = it.readLine() ?: break
                    require(word.isNotBlank() && word == word.trim() &&
                        Normalizer.isNormalized(word, Normalizer.Form.NFC) && isLearnableSuggestionWord(word, language)
                    ) { "$language suggestion-word file contains an invalid entry" }
                    entries++
                    require(entries <= RomanceLanguagePackPolicy.MAX_WORD_ENTRIES) {
                        "$language suggestion-word file exceeds the 100,000-entry limit"
                    }
                }
            }
            require(entries == spec.entries) { "$language suggestion-word count mismatch" }
        }

        private fun lastByte(file: File): Byte {
            FileInputStream(file).use { input ->
                input.skip(file.length() - 1)
                return input.read().toByte()
            }
        }

        private fun sha256File(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        fun readInstalledSuggestionDictionary(context: Context, language: Lang): RomanceSuggestionDictionary? {
            if (!isInstalled(context, language)) return null
            return runCatching {
                val directory = installDirectory(context, language)
                val manifest = LanguagePackManifestPolicy.parse(
                    File(directory, RomanceLanguagePackPolicy.MANIFEST_FILE).readBytes(),
                    RomanceLanguagePackPolicy.manifestLanguage(language),
                    listOf(RomanceLanguagePackPolicy.manifestDataNames(language)),
                )
                RomanceSuggestionDictionary.open(
                    directory,
                    language,
                    manifest.files.getValue(RomanceLanguagePackPolicy.WORD_FILE).entries,
                    ArabicWordExclusionPolicyProvider.current(),
                )
            }.getOrNull()
        }

        /** Opens the bundled offline dictionary, copying verified APK assets to cache only for mmap access. */
        fun readBundledSuggestionDictionary(context: Context, language: Lang): RomanceSuggestionDictionary? {
            if (language !in RomanceLanguagePackPolicy.languages) return null
            return runCatching {
                val directory = File(context.cacheDir, "bundled-language-packs/${RomanceLanguagePackPolicy.packId(language)}")
                synchronized(installLock) {
                    val currentSignature = bundledDirectorySignature(directory, language)
                    val wasValidated = currentSignature != null && synchronized(validationLock) {
                        bundledDirectorySignatures[language] == currentSignature
                    }
                    if (!wasValidated) {
                        if (currentSignature == null) {
                            directory.deleteRecursively()
                            require(directory.mkdirs()) { "Could not prepare bundled $language dictionary" }
                            val assetPrefix = "${RomanceLanguagePackPolicy.assetDirectory(language)}/"
                            RomanceLanguagePackPolicy.entryNames(language).forEach { name ->
                                context.assets.open(assetPrefix + name).use { input ->
                                    FileOutputStream(File(directory, name)).use { output -> input.copyTo(output) }
                                }
                            }
                        }
                        validateDirectoryContents(directory, language)
                        val verifiedSignature = requireNotNull(bundledDirectorySignature(directory, language))
                        synchronized(validationLock) { bundledDirectorySignatures[language] = verifiedSignature }
                    }
                }
                val manifest = LanguagePackManifestPolicy.parse(
                    File(directory, RomanceLanguagePackPolicy.MANIFEST_FILE).readBytes(),
                    RomanceLanguagePackPolicy.manifestLanguage(language),
                    listOf(RomanceLanguagePackPolicy.manifestDataNames(language)),
                )
                RomanceSuggestionDictionary.open(
                    directory,
                    language,
                    manifest.files.getValue(RomanceLanguagePackPolicy.WORD_FILE).entries,
                    ArabicWordExclusionPolicyProvider.current(),
                )
            }.getOrNull()
        }

        private fun bundledDirectorySignature(directory: File, language: Lang): String? {
            val files = directory.listFiles()?.filter { it.isFile }.orEmpty()
            if (files.map { it.name }.toSet() != RomanceLanguagePackPolicy.entryNames(language)) return null
            val manifest = File(directory, RomanceLanguagePackPolicy.MANIFEST_FILE)
            val manifestHash = runCatching { sha256File(manifest) }.getOrNull() ?: return null
            return "${directory.absolutePath}:$manifestHash:${files.sortedBy { it.name }.joinToString(":") { "${it.name}:${it.length()}:${it.lastModified()}" }}"
        }

        fun updateInstalledPackIfNeeded(context: Context, language: Lang): Boolean {
            val manager = RomanceLanguagePackManager(context, language) {}
            return try {
                manager.updateInstalledPackIfNeeded()
            } finally {
                manager.close()
            }
        }

        internal fun installArchiveForTesting(context: Context, language: Lang, archive: File): Boolean {
            require(language in RomanceLanguagePackPolicy.languages)
            val directory = installDirectory(context, language)
            val parent = directory.parentFile ?: return false
            if (!parent.exists() && !parent.mkdirs()) return false
            val manifestBytes = runCatching {
                java.util.zip.ZipFile(archive).use { zip ->
                    zip.getInputStream(zip.getEntry(RomanceLanguagePackPolicy.MANIFEST_FILE)).use { it.readBytes() }
                }
            }.getOrNull() ?: return false
            val release = LanguagePackRelease(
                archiveSha256 = sha256File(archive),
                manifestSha256 = LanguagePackManifestPolicy.sha256(manifestBytes),
                archiveBytes = archive.length(),
            )
            val manager = RomanceLanguagePackManager(context, language) {}
            val staging = File(parent, "${RomanceLanguagePackPolicy.packId(language)}-pack-test-stage-${System.nanoTime()}")
            return try {
                if (sha256File(archive) != release.archiveSha256) return false
                manager.extractAndVerify(archive, staging, release)
                manager.atomicallyInstall(staging, parent)
                true
            } catch (_: Exception) {
                false
            } finally {
                staging.deleteRecursively()
                manager.close()
            }
        }

        private fun invalidateValidationCache(language: Lang) {
            synchronized(validationLock) { validatedDirectorySignatures.remove(language) }
        }
    }
}
