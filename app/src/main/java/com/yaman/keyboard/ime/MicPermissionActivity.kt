package com.yaman.keyboard.ime

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.core.content.ContextCompat

/** A transparent bridge for Android's one-time runtime microphone permission prompt. */
class MicPermissionActivity : Activity() {
    private var delivered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            deliver(true)
        } else {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MICROPHONE)
        }
    }

    @Deprecated("Deprecated in Android API, retained for minSdk 24 permission results")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MICROPHONE) {
            deliver(grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED)
        }
    }

    override fun onDestroy() {
        if (!delivered && isFinishing) deliver(false)
        super.onDestroy()
    }

    private fun deliver(granted: Boolean) {
        if (delivered) return
        delivered = true
        val purpose = intent.getStringExtra(EXTRA_PURPOSE) ?: PURPOSE_DICTATION
        YamanIME.onMicPermissionResult(granted, purpose)
        finish()
    }

    companion object {
        private const val REQUEST_MICROPHONE = 7401
        const val EXTRA_PURPOSE = "mic_permission_purpose"
        const val PURPOSE_DICTATION = "dictation"
        const val PURPOSE_SPACE_DICTATION = "space_long_press"
    }
}
