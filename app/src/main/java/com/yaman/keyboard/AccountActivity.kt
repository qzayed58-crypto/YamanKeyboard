package com.yaman.keyboard

import android.app.AlertDialog
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.yaman.keyboard.sync.SessionStore
import com.yaman.keyboard.sync.YamanConfig
import com.yaman.keyboard.sync.YamanSession
import com.yaman.keyboard.sync.YamanSync
import java.net.UnknownHostException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class AccountActivity : AppCompatActivity() {
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var email: EditText
    private lateinit var password: EditText
    private lateinit var status: TextView
    private lateinit var submit: Button
    private lateinit var mode: Button
    private lateinit var syncStatus: TextView
    private lateinit var conflictPanel: LinearLayout
    private lateinit var refreshSync: Button
    @Volatile private var registering = false
    @Volatile private var busy = false
    @Volatile private var loadingSession = true
    private var manualSyncProgressStartedAt = 0L
    private var manualSyncDisplayActive = false

    private data class SyncStatusSnapshot(
        val userId: String,
        val status: String,
        val conflict: Boolean,
        val activeWorkId: java.util.UUID?,
        val stillCurrent: Boolean,
    )

    private fun onUi(block: () -> Unit) {
        if (!isFinishing && !isDestroyed) runOnUiThread { if (!isFinishing && !isDestroyed) block() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 32, 32, 32) }
        val root = ScrollView(this).apply { isFillViewport = true; addView(content) }
        content.addView(TextView(this).apply { text = "حساب Yaman"; textSize = 24f })
        content.addView(TextView(this).apply { text = "سجّل الدخول لمزامنة إعداداتك. لا تتم مزامنة الحافظة أو كلمات المرور." })
        email = EditText(this).apply { hint = "البريد الإلكتروني"; inputType = 33; setSaveEnabled(false); autofillOff() }
        password = EditText(this).apply { hint = "كلمة المرور"; inputType = 129; imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING; setSaveEnabled(false); autofillOff() }
        status = TextView(this).apply { text = "جارٍ التحقق من حالة الحساب…" }
        mode = Button(this).apply {
            text = "إنشاء حساب"
            setOnClickListener {
                registering = !registering
                text = if (registering) "لدي حساب — تسجيل الدخول" else "إنشاء حساب"
                submit.text = if (registering) "إنشاء حساب" else "تسجيل الدخول"
            }
        }
        submit = Button(this).apply { text = "تسجيل الدخول"; isEnabled = false; setOnClickListener { authenticate() } }
        mode.isEnabled = false
        syncStatus = TextView(this)
        refreshSync = Button(this).apply { text = "مزامنة الآن"; setOnClickListener { startManualSync() } }
        conflictPanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        conflictPanel.addView(TextView(this).apply { text = "تعارض: راجع اختيارك. حفظ نسخة هذا الهاتف سيرفع إعداداته ويستبدل النسخة السحابية؛ حفظ نسخة السحابة سيستبدل إعدادات هذا الهاتف." })
        conflictPanel.addView(Button(this).apply { text = "حفظ نسخة هذا الهاتف"; setOnClickListener { confirmConflict(false) } })
        conflictPanel.addView(Button(this).apply { text = "حفظ نسخة السحابة على هذا الهاتف"; setOnClickListener { confirmConflict(true) } })
        content.addView(email); content.addView(password); content.addView(mode); content.addView(submit)
        content.addView(status); content.addView(syncStatus); content.addView(refreshSync); content.addView(conflictPanel)
        setContentView(root)
        executor.execute {
            val read = runCatching { SessionStore(applicationContext).read() }
            val current = read.getOrNull()
            onUi {
                if (read.isFailure) {
                    status.text = "تعذر التحقق من حالة الحساب؛ أعد فتح الصفحة للمحاولة مجدداً."
                } else {
                    loadingSession = false
                    if (current != null) showSession(current)
                    else { submit.isEnabled = true; mode.isEnabled = true; status.text = "" }
                }
            }
        }
    }

    private fun EditText.autofillOff() { if (android.os.Build.VERSION.SDK_INT >= 26) importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO }

    private fun showSession(current: YamanSession) {
        status.text = "تم تسجيل الدخول: ${current.email}"
        submit.visibility = View.GONE; mode.visibility = View.GONE; email.visibility = View.GONE; password.visibility = View.GONE
        syncStatus.text = "حالة المزامنة: جارٍ التحقق…"
        refreshSync.visibility = View.VISIBLE
        (status.parent as LinearLayout).addView(Button(this).apply {
            text = "تسجيل الخروج"
            setOnClickListener {
                if (busy) return@setOnClickListener
                setBusy(true, "جارٍ تسجيل الخروج…")
                executor.execute {
                    val result = runCatching {
                        val latest = SessionStore(applicationContext).read()
                            ?: throw IllegalStateException("تعذر تسجيل الخروج بأمان؛ لم يتم تغيير الجلسة.")
                        if (latest.userId != current.userId) {
                            throw IllegalStateException("تغيّر الحساب؛ لم يتم تسجيل الخروج.")
                        }
                        if (!YamanSync.signOutSafely(applicationContext, latest)) {
                            throw IllegalStateException("تعذر تسجيل الخروج بأمان؛ لم يتم تغيير الجلسة.")
                        }
                    }
                    onUi {
                        setBusy(false, "")
                        result.onSuccess { finish() }.onFailure { status.text = it.message ?: "تعذر تسجيل الخروج بأمان؛ لم يتم تغيير الجلسة." }
                    }
                }
            }
        })
        refreshSyncStatus()
    }

    private fun authenticate() {
        if (busy || loadingSession) return
        val mail = email.text.toString().trim()
        val pass = password.text.toString()
        val signup = registering
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(mail).matches() || pass.isBlank()) {
            status.text = "أدخل بريداً إلكترونياً صحيحاً وكلمة مرور."; return
        }
        if (YamanConfig.PUBLISHABLE_KEY.isBlank() || YamanConfig.PROJECT_URL.isBlank()) {
            status.text = "إعداد الاتصال غير مكتمل."; return
        }
        setBusy(true, "جارٍ الاتصال…")
        executor.execute {
            val result = runCatching { SupabaseAuthClient(YamanConfig.PROJECT_URL, YamanConfig.PUBLISHABLE_KEY).authenticate(mail, pass, signup) }
            onUi {
                password.text?.clear()
                setBusy(false, "")
                result.onSuccess { session ->
                    setBusy(true, "جارٍ إعداد الحساب بأمان…")
                    executor.execute {
                        val installed = runCatching {
                            if (SessionStore(applicationContext).read() != null) false
                            else YamanSync.installSessionSafely(applicationContext, session)
                        }
                        onUi {
                            setBusy(false, "")
                            if (installed.getOrDefault(false)) finish()
                            else status.text = installed.exceptionOrNull()?.let(::displayError) ?: "تغيّرت جلسة الحساب أثناء الطلب؛ لم يتم استبدالها."
                        }
                    }
                }.onFailure { status.text = displayError(it) }
            }
        }
    }

    private fun setBusy(value: Boolean, message: String) { busy = value; submit.isEnabled = !value; mode.isEnabled = !value; status.text = message }

    private fun refreshSyncStatus() {
        if (busy) return
        busy = true
        refreshSync.isEnabled = false
        val context = applicationContext
        executor.execute {
            val snapshot = runCatching {
                val store = SessionStore(context)
                val current = store.read() ?: return@runCatching null
                val active = WorkManager.getInstance(context)
                    .getWorkInfosForUniqueWork(YamanSync.workName(current.userId))
                    .get(10, TimeUnit.SECONDS)
                    .lastOrNull { !it.state.isFinished }
                val storedStatus = YamanSync.status(context)
                val displayStatus = when {
                    active != null && active.runAttemptCount > 0 && storedStatus != "جاري المزامنة" -> storedStatus
                    active != null -> "جاري المزامنة"
                    storedStatus == "جاري المزامنة" -> "لم تكتمل المزامنة؛ اضغط «مزامنة الآن» لإعادة المحاولة."
                    else -> storedStatus
                }
                SyncStatusSnapshot(
                    userId = current.userId,
                    status = displayStatus,
                    conflict = YamanSync.hasPendingConflict(context),
                    activeWorkId = active?.id,
                    stillCurrent = store.read()?.userId == current.userId,
                )
            }.getOrNull()
            onUi {
                busy = false
                refreshSync.isEnabled = true
                if (snapshot == null) {
                    syncStatus.text = "حالة المزامنة غير متاحة؛ حاول مجددًا."
                } else if (snapshot.stillCurrent) {
                    syncStatus.text = "حالة المزامنة: ${snapshot.status}"
                    conflictPanel.visibility = if (snapshot.conflict) View.VISIBLE else View.GONE
                    snapshot.activeWorkId?.let { workId ->
                        observeSyncWork(YamanSync.ManualSyncRequest(snapshot.userId, workId), manual = false)
                    }
                }
            }
        }
    }

    private fun startManualSync() {
        if (busy) return
        busy = true
        refreshSync.isEnabled = false
        manualSyncProgressStartedAt = SystemClock.elapsedRealtime()
        manualSyncDisplayActive = true
        syncStatus.text = "حالة المزامنة: جاري المزامنة…"
        val context = applicationContext
        executor.execute {
            val request = runCatching { YamanSync.requestManualSync(context) }
            onUi {
                val queued = request.getOrNull()
                if (request.isFailure) {
                    showManualSyncResultAfterProgress {
                        busy = false
                        refreshSync.isEnabled = true
                        syncStatus.text = "تعذر بدء المزامنة؛ لم يبدأ طلب جديد."
                    }
                } else if (queued == null) {
                    showManualSyncResultAfterProgress {
                        busy = false
                        refreshSync.isEnabled = true
                        syncStatus.text = "حالة المزامنة: غير مسجل الدخول"
                    }
                } else {
                    observeSyncWork(queued, manual = true)
                }
            }
        }
    }

    /** Keep progress on screen for at least one visible interval; the network/worker starts immediately. */
    private fun showManualSyncResultAfterProgress(showResult: () -> Unit) {
        val remaining = (MANUAL_SYNC_PROGRESS_MIN_MS - (SystemClock.elapsedRealtime() - manualSyncProgressStartedAt))
            .coerceAtLeast(0L)
        val publish = Runnable {
            if (!isFinishing && !isDestroyed) {
                showResult()
                manualSyncDisplayActive = false
            }
        }
        if (remaining == 0L) publish.run()
        else syncStatus.postDelayed(publish, remaining)
    }

    private fun observeSyncWork(request: YamanSync.ManualSyncRequest, manual: Boolean) {
        val workInfo = WorkManager.getInstance(applicationContext).getWorkInfoByIdLiveData(request.workId)
        lateinit var observer: androidx.lifecycle.Observer<WorkInfo>
        observer = androidx.lifecycle.Observer { info ->
            if (!info.state.isFinished) {
                if (manual) {
                    syncStatus.text = "حالة المزامنة: جاري المزامنة…"
                } else if (!manualSyncDisplayActive) {
                    syncStatus.text = "حالة المزامنة: ${YamanSync.status(applicationContext)}"
                }
                return@Observer
            }
            workInfo.removeObserver(observer)
            if (!manual && manualSyncDisplayActive) return@Observer
            val publishResult = {
                val current = SessionStore(applicationContext).read()
                val stored = YamanSync.status(applicationContext)
                val manualVerified = manual && YamanSync.manualSyncWasVerified(applicationContext, request)
                val conflict = YamanSync.hasPendingConflict(applicationContext)
                val finalStatus = when {
                    current?.userId != request.userId -> "تغيّر الحساب؛ لم تُثبت نتيجة هذا الطلب."
                    info.state == WorkInfo.State.SUCCEEDED && manual && !manualVerified -> "انتهى الطلب دون إثبات فحص ناجح للخادم؛ لم نعرض نجاحاً."
                    info.state == WorkInfo.State.SUCCEEDED && conflict -> "اكتمل فحص الخادم؛ يوجد تعارض مزامنة يتطلب اختيارك."
                    info.state == WorkInfo.State.SUCCEEDED && stored != "جاري المزامنة" -> stored
                    info.state == WorkInfo.State.SUCCEEDED -> "لم تُثبت نتيجة المزامنة؛ أعد المحاولة."
                    info.state == WorkInfo.State.FAILED && manual && stored !in setOf("إعداد المزامنة غير مكتمل", "انتهت الجلسة؛ أعد تسجيل الدخول") && !stored.startsWith("تعذرت المزامنة") -> "تعذرت المزامنة؛ لم يؤكد الخادم نجاحها."
                    info.state == WorkInfo.State.FAILED && stored != "جاري المزامنة" -> stored
                    info.state == WorkInfo.State.FAILED -> "تعذرت المزامنة؛ لم يؤكد الخادم نجاحها."
                    else -> "أُلغي طلب المزامنة قبل اكتماله."
                }
                syncStatus.text = "حالة المزامنة: $finalStatus"
                conflictPanel.visibility = if (YamanSync.hasPendingConflict(applicationContext)) View.VISIBLE else View.GONE
                if (manual) {
                    busy = false
                    refreshSync.isEnabled = true
                }
            }
            if (manual) showManualSyncResultAfterProgress(publishResult) else publishResult()
        }
        workInfo.observe(this, observer)
    }

    private fun confirmConflict(preferCloud: Boolean) {
        if (busy) return
        busy = true
        executor.execute {
            val hasConflict = runCatching { YamanSync.hasPendingConflict(applicationContext) }.getOrDefault(false)
            onUi {
                busy = false
                if (!hasConflict) { conflictPanel.visibility = View.GONE; return@onUi }
                val warning = if (preferCloud) "سيتم استبدال إعدادات هذا الهاتف بالنسخة السحابية." else "سيتم حفظ نسخة هذا الهاتف في السحابة واستبدال النسخة السحابية الحالية."
                AlertDialog.Builder(this).setTitle("تأكيد حل التعارض").setMessage("$warning لا يمكن التراجع عن النسخة التي ستُستبدل.")
                    .setNegativeButton("إلغاء", null).setPositiveButton("تأكيد") { _, _ -> resolveConflict(preferCloud) }.show()
            }
        }
    }

    private fun resolveConflict(preferCloud: Boolean) {
        if (busy) return
        busy = true
        executor.execute {
            val ok = runCatching {
                val store = SessionStore(applicationContext)
                val expected = store.read() ?: return@runCatching false
                if (!YamanSync.hasPendingConflict(applicationContext)) return@runCatching false
                YamanSync.resolveConflict(applicationContext, preferCloud)
                store.read()?.let { it.userId == expected.userId && it.accessToken == expected.accessToken } == true
            }.getOrDefault(false)
            onUi {
                busy = false
                status.text = if (ok) "تم تسجيل اختيارك؛ يجري تحديث المزامنة." else "تغيرت الجلسة أو لم يعد التعارض متاحاً."
                if (ok) refreshSyncStatus()
            }
        }
    }

    private fun displayError(error: Throwable): String = when (error) {
        is UnknownHostException -> "لا يوجد اتصال بالإنترنت. تحقق من الشبكة وحاول مجدداً."
        else -> error.message?.takeIf { it.startsWith("تعذر") || it.startsWith("البريد") || it.startsWith("كلمة") } ?: "تعذر إتمام الطلب. تحقق من اتصالك وحاول لاحقاً."
    }

    override fun onDestroy() { if (::password.isInitialized) password.text?.clear(); executor.shutdownNow(); super.onDestroy() }

    companion object { private const val MANUAL_SYNC_PROGRESS_MIN_MS = 900L }
}
