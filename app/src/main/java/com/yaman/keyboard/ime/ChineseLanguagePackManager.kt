package com.yaman.keyboard.ime

import android.content.Context
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.zip.ZipInputStream

/** Downloads and verifies the optional Chinese vocabulary/Pinyin index before atomic install. */
internal class ChineseLanguagePackManager(
    context: Context,
    private val onStatusChanged: (ChineseLanguagePackStatus) -> Unit,
) {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "yaman-chinese-pack").apply {
            isDaemon = true
            priority = (Thread.NORM_PRIORITY - 1).coerceAtLeast(Thread.MIN_PRIORITY)
        }
    }

    @Volatile
    private var localStatus: ChineseLanguagePackStatus = if (isInstalled(appContext)) {
        ChineseLanguagePackStatus.INSTALLED
    } else if (LanguagePackDownloadStore.isActive(appContext, PACK_ID)) {
        ChineseLanguagePackStatus.DOWNLOADING
    } else if (LanguagePackDownloadStore.isFailed(appContext, PACK_ID)) {
        ChineseLanguagePackStatus.FAILED
    } else {
        ChineseLanguagePackStatus.NOT_DOWNLOADED
    }

    var status: ChineseLanguagePackStatus
        get() = when {
            localStatus == ChineseLanguagePackStatus.DOWNLOADING && LanguagePackDownloadStore.read(appContext, PACK_ID)?.stage == LanguagePackDownloadStage.COMPLETE -> ChineseLanguagePackStatus.INSTALLED
            localStatus == ChineseLanguagePackStatus.DOWNLOADING && LanguagePackDownloadStore.isFailed(appContext, PACK_ID) -> ChineseLanguagePackStatus.FAILED
            else -> localStatus
        }
        private set(value) { localStatus = value }

    @Synchronized
    fun download() {
        if (status == ChineseLanguagePackStatus.DOWNLOADING || status == ChineseLanguagePackStatus.DELETING) return
        if (isInstalled(appContext)) {
            publish(ChineseLanguagePackStatus.INSTALLED)
            return
        }
        publish(ChineseLanguagePackStatus.DOWNLOADING)
        if (!LanguagePackDownloadWorker.enqueue(appContext, PACK_ID)) publish(ChineseLanguagePackStatus.FAILED)
    }

    /** Called by the connected-network update worker; does not activate the language. */
    internal fun downloadForWorker(reporter: LanguagePackDownloadReporter) {
        downloadAndInstall(LanguagePackUpdateIndex.fetch(PACK_ID), reporter)
        publish(ChineseLanguagePackStatus.INSTALLED)
    }

    fun updateInstalledPackIfNeeded(): Boolean = synchronized(installLock) {
        if (status == ChineseLanguagePackStatus.DELETING || !isInstalled(appContext)) return@synchronized false
        val release = runCatching { LanguagePackUpdateIndex.fetch(PACK_ID) }.getOrNull() ?: return@synchronized false
        val manifestFile = File(installDirectory(appContext), ChineseLanguagePackPolicy.MANIFEST_FILE)
        val currentHash = runCatching { ChineseLanguagePackPolicy.sha256(manifestFile.readBytes()) }.getOrNull()
        if (!LanguagePackUpdateIndex.needsUpdate(currentHash, release)) return@synchronized false
        runCatching {
            downloadAndInstall(release)
            publish(ChineseLanguagePackStatus.INSTALLED)
            true
        }.getOrDefault(false)
    }

    /** Deletes only the local pack; callers must first deactivate Chinese. */
    @Synchronized
    fun deleteDownloadedPack(onComplete: (Boolean) -> Unit = {}): Boolean {
        if (status == ChineseLanguagePackStatus.DOWNLOADING || status == ChineseLanguagePackStatus.DELETING) return false
        publish(ChineseLanguagePackStatus.DELETING)
        executor.execute {
            val removed = synchronized(installLock) {
                val destination = installDirectory(appContext)
                val artifacts = destination.parentFile?.listFiles()
                    ?.filter { candidate ->
                        candidate.name.startsWith("chinese-pack-backup-") ||
                            candidate.name.startsWith("chinese-pack-staging-") ||
                            candidate.name.startsWith("chinese-pack-download")
                    }.orEmpty()
                val deleted = (listOf(destination) + artifacts).distinct().all { !it.exists() || it.deleteRecursively() }
                invalidateValidationCache()
                deleted
            }
            if (removed) LanguagePackDownloadStore.clear(appContext, PACK_ID)
            val nextStatus = when {
                removed -> ChineseLanguagePackStatus.NOT_DOWNLOADED
                isInstalled(appContext) -> ChineseLanguagePackStatus.INSTALLED
                else -> ChineseLanguagePackStatus.FAILED
            }
            runCatching { onComplete(removed) }
            publish(nextStatus)
        }
        return true
    }

    fun close() {
        if (status == ChineseLanguagePackStatus.DELETING) executor.shutdown() else executor.shutdownNow()
    }

    private fun publish(next: ChineseLanguagePackStatus) {
        KeyboardLanguageAvailability.invalidate()
        status = next
        onStatusChanged(next)
    }

    private fun downloadAndInstall(release: LanguagePackRelease, reporter: LanguagePackDownloadReporter = LanguagePackDownloadReporter.NONE) = synchronized(installLock) {
        val parent = installDirectory(appContext).parentFile ?: throw IOException("No private storage directory")
        if (!parent.exists() && !parent.mkdirs()) throw IOException("Could not create private storage directory")
        val archiveFile = File(parent, "chinese-pack-download.tmp")
        val staging = File(parent, "chinese-pack-staging-${System.nanoTime()}")
        try {
            val connection = (URL(ChineseLanguagePackPolicy.ARCHIVE_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("Accept", "application/zip")
                setRequestProperty("Cache-Control", "no-cache")
            }
            try {
                connection.connect()
                if (connection.responseCode !in 200..299) throw IOException("Chinese pack download failed")
                reporter.onStage(LanguagePackDownloadStage.DOWNLOADING)
                val expectedArchiveBytes = release.archiveBytes
                val contentLength = connection.contentLengthLong
                LanguagePackArchiveSizePolicy.validateDeclaration(
                    expectedArchiveBytes, contentLength, ChineseLanguagePackPolicy.MAX_ARCHIVE_BYTES, "Chinese",
                )
                var total = 0L
                connection.inputStream.use { input ->
                    FileOutputStream(archiveFile).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            LanguagePackArchiveSizePolicy.validateNotTooLong(total, expectedArchiveBytes, "Chinese")
                            reporter.onTransfer(total, expectedArchiveBytes)
                            if (total > ChineseLanguagePackPolicy.MAX_ARCHIVE_BYTES) throw IOException("Chinese pack is too large")
                            output.write(buffer, 0, count)
                        }
                    }
                }
                LanguagePackArchiveSizePolicy.validateDownloaded(total, expectedArchiveBytes, "Chinese")
            } finally {
                connection.disconnect()
            }
            reporter.onStage(LanguagePackDownloadStage.VERIFYING)
            if (ChineseLanguagePackPolicy.sha256(archiveFile.readBytes()) != release.archiveSha256) {
                throw IOException("Chinese pack archive checksum mismatch")
            }
            reporter.onStage(LanguagePackDownloadStage.EXTRACTING)
            extractAndVerify(archiveFile, staging, release)
            reporter.onStage(LanguagePackDownloadStage.INSTALLING)
            val destination = installDirectory(appContext)
            val backup = File(parent, "chinese-pack-backup-${System.nanoTime()}")
            var originalBackedUp = false
            var newPackInstalled = false
            try {
                if (destination.exists()) {
                    if (!destination.renameTo(backup)) throw IOException("Could not preserve existing Chinese pack")
                    originalBackedUp = true
                }
                if (!staging.renameTo(destination)) throw IOException("Could not install verified Chinese pack")
                invalidateValidationCache()
                if (!isInstalled(appContext)) throw IOException("Installed Chinese pack failed verification")
                newPackInstalled = true
                if (originalBackedUp) {
                    backup.deleteRecursively()
                    originalBackedUp = false
                }
                parent.listFiles()?.filter { it.isDirectory && it.name.startsWith("chinese-pack-backup-") }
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
        if (!staging.mkdirs()) throw IOException("Could not prepare Chinese pack installation")
        val seen = linkedSetOf<String>()
        var totalBytes = 0L
        ZipInputStream(BufferedInputStream(FileInputStream(archive))).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory || entry.name !in ENTRY_NAMES || !seen.add(entry.name)) {
                    throw IOException("Unexpected Chinese pack entry")
                }
                FileOutputStream(File(staging, entry.name)).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val count = zip.read(buffer)
                        if (count < 0) break
                        totalBytes += count
                        if (totalBytes > ChineseLanguagePackPolicy.MAX_UNCOMPRESSED_BYTES) {
                            throw IOException("Chinese pack expands beyond its limit")
                        }
                        output.write(buffer, 0, count)
                    }
                }
                zip.closeEntry()
            }
        }
        if (seen != ENTRY_NAMES) throw IOException("Chinese pack is incomplete")
        validateDirectory(staging, release.manifestSha256)
    }

    private fun validateDirectory(directory: File, expectedManifestSha256: String? = null): LanguagePackManifest {
        val manifestFile = File(directory, ChineseLanguagePackPolicy.MANIFEST_FILE)
        val manifestBytes = manifestFile.readBytes()
        if (expectedManifestSha256 != null && ChineseLanguagePackPolicy.sha256(manifestBytes) != expectedManifestSha256) {
            throw IOException("Chinese pack manifest checksum mismatch")
        }
        val manifest = LanguagePackManifestPolicy.parse(
            manifestBytes,
            ChineseLanguagePackPolicy.LANGUAGE_NAME,
            listOf(WORD_FILE_NAMES),
        )
        if (directory.listFiles()?.map { it.name }?.toSet() != ENTRY_NAMES) {
            throw IOException("Chinese pack has missing or unexpected files")
        }
        LanguagePackManifestPolicy.verifyWordFile(
            File(directory, ChineseLanguagePackPolicy.WORDS_FILE).readBytes(),
            manifest.files.getValue(ChineseLanguagePackPolicy.WORDS_FILE),
            Lang.ZH,
        )
        verifyPinyinFile(
            File(directory, ChineseLanguagePackPolicy.PINYIN_FILE).readBytes(),
            manifest.files.getValue(ChineseLanguagePackPolicy.PINYIN_FILE),
        )
        listOf(ChineseLanguagePackPolicy.NOTICE_FILE, ChineseLanguagePackPolicy.LICENSE_FILE).forEach { name ->
            val file = File(directory, name)
            if (!file.isFile || file.length() !in 1..ChineseLanguagePackPolicy.MAX_SUPPORT_FILE_BYTES) {
                throw IOException("Chinese pack notice or license is invalid")
            }
        }
        return manifest
    }

    companion object {
        private const val PACK_ID = "chinese"
        private const val MAX_PINYIN_FILE_BYTES = 6_000_000L
        private val WORD_FILE_NAMES = setOf(ChineseLanguagePackPolicy.WORDS_FILE, ChineseLanguagePackPolicy.PINYIN_FILE)
        private val ENTRY_NAMES = WORD_FILE_NAMES + setOf(
            ChineseLanguagePackPolicy.NOTICE_FILE,
            ChineseLanguagePackPolicy.LICENSE_FILE,
            ChineseLanguagePackPolicy.MANIFEST_FILE,
        )
        private val installLock = Any()
        private val validationLock = Any()
        @Volatile private var validatedDirectorySignature: String? = null

        internal fun verifyPinyinFile(
            bytes: ByteArray,
            spec: LanguagePackManifestFile,
            requireUniqueEntries: Boolean = true,
            includeWord: (String) -> Boolean = { true },
        ): List<ChinesePinyinRecord> {
            if (bytes.isEmpty() || bytes.size > MAX_PINYIN_FILE_BYTES) throw IOException("Invalid Chinese Pinyin-file size")
            if (spec.bytes != null && bytes.size.toLong() != spec.bytes) throw IOException("Chinese Pinyin-file size mismatch")
            if (ChineseLanguagePackPolicy.sha256(bytes) != spec.sha256) throw IOException("Chinese Pinyin-file checksum mismatch")
            if (bytes.last() != '\n'.code.toByte()) throw IOException("Chinese Pinyin file is missing its final line ending")
            val pinyinPattern = Regex("[A-Za-züÜvV:1-5'’ -]+")
            val seen = if (requireUniqueEntries) hashSetOf<String>() else null
            val records = ArrayList<ChinesePinyinRecord>(spec.entries)
            val lineCount = ByteArrayInputStream(bytes).bufferedReader(Charsets.UTF_8).useLines { lines ->
                var count = 0
                lines.forEach { line ->
                    if (seen != null && !seen.add(line)) throw IOException("Chinese Pinyin file contains duplicate entries")
                    val separator = line.indexOf('\t')
                    if (separator <= 0 || line.indexOf('\t', separator + 1) >= 0) {
                        throw IOException("Chinese Pinyin file contains an invalid entry")
                    }
                    val word = line.substring(0, separator)
                    val pinyin = line.substring(separator + 1)
                    if (!isLearnableSuggestionWord(word, Lang.ZH) || pinyin.isBlank() || !pinyinPattern.matches(pinyin)) {
                        throw IOException("Chinese Pinyin file contains an invalid entry")
                    }
                    if (includeWord(word)) records += ChinesePinyinRecord(word, pinyin)
                    count++
                }
                count
            }
            if (lineCount != spec.entries) throw IOException("Chinese Pinyin entry count mismatch")
            return records
        }

        fun readBundledPinyin(context: Context): List<ChinesePinyinRecord> = runCatching {
            val assetPrefix = "${ChineseLanguagePackPolicy.ASSET_DIRECTORY}/"
            fun readAsset(name: String) = context.assets.open(assetPrefix + name).use { it.readBytes() }
            val manifestBytes = readAsset(ChineseLanguagePackPolicy.MANIFEST_FILE)
            val manifest = LanguagePackManifestPolicy.parse(
                manifestBytes,
                ChineseLanguagePackPolicy.LANGUAGE_NAME,
                listOf(WORD_FILE_NAMES),
            )
            LanguagePackManifestPolicy.verifyWordFileContents(
                readAsset(ChineseLanguagePackPolicy.WORDS_FILE),
                manifest.files.getValue(ChineseLanguagePackPolicy.WORDS_FILE),
                Lang.ZH,
                requireUniqueEntries = false,
            )
            val localExclusions = ArabicWordExclusionPolicyProvider.current()
            val records = verifyPinyinFile(
                readAsset(ChineseLanguagePackPolicy.PINYIN_FILE),
                manifest.files.getValue(ChineseLanguagePackPolicy.PINYIN_FILE),
                requireUniqueEntries = false,
                includeWord = { word ->
                    !SharedSuggestionPolicy.containsBlockedWord(word) && !localExclusions.containsBlockedWord(word)
                },
            )
            val licenses = org.json.JSONObject(manifestBytes.toString(Charsets.UTF_8)).getJSONObject("licenses")
            val supportNames = setOf(ChineseLanguagePackPolicy.NOTICE_FILE, ChineseLanguagePackPolicy.LICENSE_FILE)
            require(licenses.length() == supportNames.size && supportNames.all(licenses::has))
            supportNames.forEach { name ->
                val bytes = readAsset(name)
                val spec = licenses.getJSONObject(name)
                require(bytes.size in 1..ChineseLanguagePackPolicy.MAX_SUPPORT_FILE_BYTES.toInt())
                require(bytes.size.toLong() == spec.getLong("bytes"))
                require(LanguagePackManifestPolicy.sha256(bytes) == spec.getString("sha256"))
            }
            records
        }.getOrDefault(emptyList())

        fun installDirectory(context: Context): File = File(context.filesDir, "language-packs/chinese")

        fun isInstalled(context: Context): Boolean {
            val directory = installDirectory(context)
            val manifest = File(directory, ChineseLanguagePackPolicy.MANIFEST_FILE)
            if (!directory.isDirectory || !manifest.isFile) return false
            val manifestHash = runCatching { ChineseLanguagePackPolicy.sha256(manifest.readBytes()) }.getOrNull() ?: return false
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
            val manifest = LanguagePackManifestPolicy.parse(
                File(directory, ChineseLanguagePackPolicy.MANIFEST_FILE).readBytes(),
                ChineseLanguagePackPolicy.LANGUAGE_NAME,
                listOf(WORD_FILE_NAMES),
            )
            require(directory.listFiles()?.map { it.name }?.toSet() == ENTRY_NAMES)
            LanguagePackManifestPolicy.verifyWordFile(
                File(directory, ChineseLanguagePackPolicy.WORDS_FILE).readBytes(),
                manifest.files.getValue(ChineseLanguagePackPolicy.WORDS_FILE),
                Lang.ZH,
            )
            verifyPinyinFile(
                File(directory, ChineseLanguagePackPolicy.PINYIN_FILE).readBytes(),
                manifest.files.getValue(ChineseLanguagePackPolicy.PINYIN_FILE),
            )
            listOf(ChineseLanguagePackPolicy.NOTICE_FILE, ChineseLanguagePackPolicy.LICENSE_FILE).forEach { name ->
                val file = File(directory, name)
                require(file.isFile && file.length() in 1..ChineseLanguagePackPolicy.MAX_SUPPORT_FILE_BYTES)
            }
        }

        fun readInstalledPinyin(context: Context): List<ChinesePinyinRecord> {
            if (!isInstalled(context)) return emptyList()
            return runCatching {
                File(installDirectory(context), ChineseLanguagePackPolicy.PINYIN_FILE)
                    .readLines(Charsets.UTF_8)
                    .mapNotNull { line ->
                        val fields = line.split('\t', limit = 2)
                        if (fields.size == 2 && !SharedSuggestionPolicy.containsBlockedWord(fields[0])) {
                            ChinesePinyinRecord(fields[0], fields[1])
                        } else null
                    }
            }.getOrDefault(emptyList())
        }

        private fun invalidateValidationCache() {
            synchronized(validationLock) { validatedDirectorySignature = null }
        }
    }
}
