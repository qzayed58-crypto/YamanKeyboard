package com.yaman.keyboard.ime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent

class SpeechResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_RESULT) return
        val results = intent.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
        YamanIME.acceptSpeechResult(results?.firstOrNull())
    }

    companion object {
        const val ACTION_RESULT = "com.yaman.keyboard.SPEECH_RESULT"
    }
}
