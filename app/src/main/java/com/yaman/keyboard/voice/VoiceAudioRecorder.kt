package com.yaman.keyboard.voice

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File
import java.util.UUID

/** Records to an app-cache M4A file; the caller explicitly uploads or deletes the completed file. */
internal class VoiceAudioRecorder(
    context: Context,
    private val maxAudioBytes: Long,
) {
    private val appContext = context.applicationContext
    private var recorder: MediaRecorder? = null
    private var file: File? = null

    fun start(onLimitReached: () -> Unit) {
        check(recorder == null) { "Recorder already started" }
        require(maxAudioBytes > 0L)
        val output = File(appContext.cacheDir, "yaman-voice-${UUID.randomUUID()}.m4a")
        val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(appContext)
        else @Suppress("DEPRECATION") MediaRecorder()
        try {
            mediaRecorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(SAMPLE_RATE_HZ)
                setAudioEncodingBitRate(BIT_RATE_BPS)
                setAudioChannels(1)
                setMaxDuration(MAX_DURATION_MS)
                setMaxFileSize(maxAudioBytes)
                setOutputFile(output.absolutePath)
                setOnInfoListener { _, what, _ ->
                    if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED ||
                        what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED
                    ) onLimitReached()
                }
                prepare()
                start()
            }
            recorder = mediaRecorder
            file = output
        } catch (error: Throwable) {
            runCatching { mediaRecorder.release() }
            output.delete()
            throw error
        }
    }

    fun stop(): File? {
        val active = recorder ?: return null
        recorder = null
        return try {
            active.stop()
            file?.takeIf { it.isFile && it.length() > 0L && it.length() <= maxAudioBytes }
        } catch (_: RuntimeException) {
            null
        } finally {
            runCatching { active.reset() }
            runCatching { active.release() }
            file?.takeIf { it.length() <= 0L || it.length() > maxAudioBytes }?.delete()
            file = null
        }
    }

    fun cancel() {
        val active = recorder
        recorder = null
        if (active != null) {
            runCatching { active.stop() }
            runCatching { active.reset() }
            runCatching { active.release() }
        }
        file?.delete()
        file = null
    }

    private companion object {
        const val MAX_DURATION_MS = 60 * 60 * 1000
        const val SAMPLE_RATE_HZ = 16_000
        const val BIT_RATE_BPS = 24_000
    }
}
