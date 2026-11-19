package com.yaman.keyboard

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton

class MainActivity : AppCompatActivity() {

    private val imm get() = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        findViewById<MaterialButton>(R.id.btnEnable).setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        findViewById<MaterialButton>(R.id.btnSelect).setOnClickListener {
            imm.showInputMethodPicker()
        }
    }

    override fun onResume() {
        super.onResume()
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val default = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.startsWith("$packageName/") == true
        findViewById<TextView>(R.id.statusEnabled).setText(
            if (enabled) R.string.status_enabled else R.string.status_not_enabled)
        findViewById<TextView>(R.id.statusDefault).setText(
            if (default) R.string.status_default else R.string.status_not_default)
    }
}
