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
import androidx.appcompat.app.AlertDialog
import com.yaman.keyboard.ime.CommunitySuggestions
import com.yaman.keyboard.ime.KeyboardPreferences
import com.google.android.material.button.MaterialButton

class MainActivity : AppCompatActivity() {
    private val imm get() = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
    private lateinit var updateStatus: TextView
    private lateinit var installButton: MaterialButton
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
        showCommunityDisclosureIfNeeded()
        updateStatus = findViewById(R.id.updateStatus)
        installButton = findViewById(R.id.btnInstallUpdate)
        installButton.setOnClickListener { UpdateWorker.install(this, null) }
        UpdateWorker.enqueue(this)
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
    }

    private fun showCommunityDisclosureIfNeeded() {
        val prefs = getSharedPreferences(KeyboardPreferences.FILE, MODE_PRIVATE)
        if (prefs.getBoolean("community_notice_shown", false)) {
            if (prefs.getBoolean("community_sharing", true)) CommunitySuggestions.enable(this)
            return
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("اقتراحات المجتمع")
            .setMessage("لتحسين الاقتراحات، قد ترسل اللوحة cue قصيرًا لطلب اقتراحات المجتمع. وقد تُرسل كلمة أو كلمتان مكتملتان مع الكلمة التالية كعدّادات مجمّعة، وكذلك ارتباط كلمة أو بادئة مكتوبة بالإيموجي الذي تختاره أو بالإيموجي التالي. يرسل التطبيق رمز الإيموجي المختار من لوحة المفاتيح فقط، ولا يرسل الجملة أو سجل الكتابة أو معرّف مستخدم أو جهاز. تشمل المشاركة كلمات عربية وكلمات إنجليزية شائعة مكتوبة بأحرف صغيرة؛ وتُستبعد كلمات المرور والحقول الحساسة والبريد والأرقام العادية والرموز الأخرى غير الإيموجي المختار. يبقى التعلم الشخصي على جهازك. في التثبيت الجديد تكون المشاركة مفعّلة تلقائيًا بعد ظهور هذا الإشعار؛ وإذا كانت قد أوقفت مسبقًا فتبقى متوقفة. يمكنك إيقافها الآن أو لاحقًا من إعدادات لوحة المفاتيح. عند الإيقاف تُحذف العناصر غير المرسلة وتتوقف الاقتراحات المشتركة، أما العدّادات التي دُمجت سابقًا فتبقى ضمن المجموع.")
            .setPositiveButton("حسنًا") { _, _ -> }
            .setNegativeButton("إيقاف المشاركة") { _, _ ->
                prefs.edit().putBoolean("community_sharing", false).putBoolean("community_notice_shown", true).apply()
                CommunitySuggestions.clear(this)
            }
            .setCancelable(false)
            .create()
        dialog.setOnShowListener {
            // The notice is now visible; discard any pre-notice queue before default-on sharing.
            CommunitySuggestions.clear(this)
            prefs.edit().putBoolean("community_notice_shown", true).apply()
            if (prefs.getBoolean("community_sharing", true)) CommunitySuggestions.enable(this)
        }
        dialog.show()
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
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val default = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith("$packageName/") == true
        findViewById<TextView>(R.id.statusEnabled).setText(if (enabled) R.string.status_enabled else R.string.status_not_enabled)
        findViewById<TextView>(R.id.statusDefault).setText(if (default) R.string.status_default else R.string.status_not_default)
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
