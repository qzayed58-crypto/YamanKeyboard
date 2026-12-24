package com.yaman.keyboard

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.yaman.keyboard.ime.CommunitySuggestions
import com.google.android.material.button.MaterialButton

class MainActivity : AppCompatActivity() {
    private val imm get() = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
    private lateinit var updateStatus: TextView
    private lateinit var installButton: MaterialButton
    companion object { const val EXTRA_SKIP_UPDATE_CHECK_FOR_IME_TEST = "com.yaman.keyboard.extra.SKIP_UPDATE_CHECK_FOR_IME_TEST" }
    private val statusHandler = Handler(Looper.getMainLooper())
    private val statusRefresh = object : Runnable {
        override fun run() {
            if (!isFinishing) {
                renderUpdateStatus(UpdateWorker.status(this@MainActivity))
                statusHandler.postDelayed(this, 1000)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        CommunitySuggestions.disable(this)
        updateStatus = findViewById(R.id.updateStatus)
        installButton = findViewById(R.id.btnInstallUpdate)
        installButton.setOnClickListener { UpdateWorker.install(this, null) }
        val isDebuggable = (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!isDebuggable || !intent.getBooleanExtra(EXTRA_SKIP_UPDATE_CHECK_FOR_IME_TEST, false)) {
            UpdateWorker.enqueue(this)
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 731)
        }
        findViewById<MaterialButton>(R.id.btnCheckUpdates).setOnClickListener {
            UpdateWorker.checkNow(this)
            renderUpdateStatus("checking")
        }
        handleInstallIntent(intent)
        findViewById<MaterialButton>(R.id.btnEnable).setOnClickListener { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        findViewById<MaterialButton>(R.id.btnSelect).setOnClickListener { imm.showInputMethodPicker() }
        // الإعدادات شاشة كاملة داخل التطبيق أيضاً، بنفس إعدادات اللوحة.
        findViewById<MaterialButton>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleInstallIntent(intent)
    }
    private fun handleInstallIntent(intent: Intent?) {
        if (intent?.action == UpdateWorker.ACTION_INSTALL) {
            UpdateWorker.install(this, intent.getStringExtra(UpdateWorker.EXTRA_APK))
            intent.action = null
        }
    }
    override fun onResume() {
        super.onResume()
        statusHandler.removeCallbacks(statusRefresh)
        statusHandler.post(statusRefresh)
        UpdateWorker.resumeInstallAfterSettings(this)
        // حالة حقيقية من النظام عند فتح الشاشة والعودة إليها:
        // المفعّل يُظلَّل زره ويُعطَّل فلا يُنقر لأنه تم، وغير المفعّل
        // يظهر من جديد قابلاً للنقر للذهاب لتفعيله، وكذلك اختيار الكيبورد.
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val default = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith("$packageName/") == true
        findViewById<TextView>(R.id.statusEnabled).setText(if (enabled) R.string.status_enabled else R.string.status_not_enabled)
        findViewById<TextView>(R.id.statusDefault).setText(if (default) R.string.status_default else R.string.status_not_default)
        findViewById<MaterialButton>(R.id.btnEnable).apply {
            isEnabled = !enabled
            alpha = if (enabled) 0.55f else 1f
        }
        findViewById<MaterialButton>(R.id.btnSelect).apply {
            isEnabled = !default
            alpha = if (default) 0.55f else 1f
        }
        renderUpdateStatus(UpdateWorker.status(this))
    }
    override fun onPause() {
        statusHandler.removeCallbacks(statusRefresh)
        super.onPause()
    }

    private fun renderUpdateStatus(status: String) {
        val text = when {
            status == "idle" -> getString(R.string.update_idle)
            status == "checking" || status == "background_checking" -> getString(R.string.update_checking)
            status == "current" -> getString(R.string.update_current)
            status.startsWith("available:") -> getString(R.string.update_available, status.substringAfter(':'))
            status == "installing" -> getString(R.string.update_installing)
            status.startsWith("error:") -> getString(R.string.update_error, status.substringAfter(':'))
            else -> getString(R.string.update_idle)
        }
        updateStatus.text = text
        installButton.visibility = if (status.startsWith("available:")) View.VISIBLE else View.GONE
    }
}
