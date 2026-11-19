package com.yaman.keyboard.translate

import android.content.Context
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions

/** On-device text translation. Translation models are downloaded only when required and on Wi-Fi. */
class LocalTranslationEngine(context: Context) {
    private val identifier = LanguageIdentification.getClient()
    private var translator: Translator? = null
    private var currentPair: String? = null
    private var generation = 0

    fun translate(
        text: String,
        targetTag: String,
        onStatus: (String) -> Unit,
        onComplete: (translated: String?, error: String?) -> Unit,
    ) {
        val request = ++generation
        val target = TranslateLanguage.fromLanguageTag(targetTag)
        if (target == null) {
            onComplete(null, "unsupported_target")
            return
        }
        onStatus("detecting")
        identifier.identifyLanguage(text)
            .addOnSuccessListener { sourceTag ->
                if (request != generation) return@addOnSuccessListener
                val source = if (sourceTag == "und") null else TranslateLanguage.fromLanguageTag(sourceTag)
                if (source == null) {
                    onComplete(null, "unknown_source")
                    return@addOnSuccessListener
                }
                if (source == target) {
                    onComplete(text, null)
                    return@addOnSuccessListener
                }

                val pair = "$source>$target"
                if (currentPair != pair) {
                    translator?.close()
                    translator = Translation.getClient(
                        TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(target).build(),
                    )
                    currentPair = pair
                }
                val activeTranslator = translator ?: run {
                    onComplete(null, "translator_unavailable")
                    return@addOnSuccessListener
                }
                onStatus("downloading")
                activeTranslator.downloadModelIfNeeded(DownloadConditions.Builder().requireWifi().build())
                    .addOnSuccessListener {
                        if (request != generation) return@addOnSuccessListener
                        onStatus("translating")
                        activeTranslator.translate(text)
                            .addOnSuccessListener { result ->
                                if (request == generation) onComplete(result, null)
                            }
                            .addOnFailureListener {
                                if (request == generation) onComplete(null, "translation_failed")
                            }
                    }
                    .addOnFailureListener {
                        if (request == generation) onComplete(null, "model_download_failed")
                    }
            }
            .addOnFailureListener {
                if (request == generation) onComplete(null, "language_detection_failed")
            }
    }

    fun cancel() { generation++ }

    fun close() {
        cancel()
        translator?.close()
        translator = null
        currentPair = null
        identifier.close()
    }

    companion object {
        fun isSupported(targetTag: String): Boolean = TranslateLanguage.fromLanguageTag(targetTag) != null
    }
}
