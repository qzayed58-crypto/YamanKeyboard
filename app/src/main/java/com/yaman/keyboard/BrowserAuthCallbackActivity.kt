package com.yaman.keyboard

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.yaman.keyboard.sync.SessionStore
import com.yaman.keyboard.sync.YamanSession
import com.yaman.keyboard.sync.YamanSync
import java.net.UnknownHostException
import java.lang.ref.WeakReference
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Receives the exact yaman://auth/callback URI; the URI (which contains a secret payload) is never forwarded. */
class BrowserAuthCallbackActivity : AppCompatActivity() {
    private val executor = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(1))
    private lateinit var message: TextView
    private var holder: CallbackHolder? = null
    private var handled = false

    private class CallbackHolder(@Volatile var session: YamanAuthSession? = null, @Volatile var finished: Boolean = false,
                                 @Volatile var processing: Boolean = false, @Volatile var activity: WeakReference<BrowserAuthCallbackActivity>? = null)
    private data class YamanAuthSession(val userId: String, val accessToken: String, val refreshToken: String, val email: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        message = TextView(this).apply { text = "جارٍ التحقق من تسجيل الدخول…"; textSize = 18f; setPadding(40, 48, 40, 48) }
        setContentView(message)
        holder = lastCustomNonConfigurationInstance as? CallbackHolder
        holder?.activity = WeakReference(this)
        if (holder?.finished == true) { finish(); return }
        if (holder?.session != null) { presentConfirmation(); return }
        if (holder?.processing == true) { message.text = "جارٍ التحقق من تسجيل الدخول…"; return }
        // A new process cannot safely recover the consumed in-memory credentials. Fail closed rather
        // than saving a token in a Bundle, intent, saved state, or persistent storage pre-consent.
        if (savedInstanceState != null) { reject("انتهت محاولة تسجيل الدخول؛ ابدأها من جديد."); return }
        holder = CallbackHolder(processing = true).also { it.activity = WeakReference(this) }
        val callback = Intent(intent.action).apply { data = intent.data }
        try { executor.execute {
            val result = runCatching { BrowserYamanAuth.acceptCallback(applicationContext, callback) }
            val authenticated = result.getOrNull()
            val currentHolder = holder
            if (authenticated != null) currentHolder?.session = YamanAuthSession(authenticated.userId, authenticated.accessToken, authenticated.refreshToken, authenticated.email)
            currentHolder?.processing = false
            currentHolder?.activity?.get()?.runOnUiThread {
                val active = currentHolder.activity?.get() ?: return@runOnUiThread
                if (active.isFinishing || active.isDestroyed) return@runOnUiThread
                if (authenticated == null) {
                    val error = result.exceptionOrNull()
                    active.reject(when (error) {
                        is UnknownHostException -> "لا يوجد اتصال بالإنترنت. تحقق من الشبكة ثم ابدأ تسجيل الدخول مجدداً."
                        else -> "تعذر التحقق من تسجيل الدخول أو انتهت صلاحيته. ابدأ المحاولة من جديد."
                    })
                } else {
                    active.presentConfirmation()
                }
            }
        } } catch (_: java.util.concurrent.RejectedExecutionException) {
            reject("تعذر معالجة تسجيل الدخول الآن. ابدأ المحاولة من جديد.")
        }
    }

    override fun onRetainCustomNonConfigurationInstance(): Any? = holder

    override fun onDestroy() {
        if (isChangingConfigurations) holder?.activity = null else executor.shutdownNow()
        super.onDestroy()
    }

    private fun presentConfirmation() {
        val pending = holder?.session ?: return reject("انتهت محاولة تسجيل الدخول؛ ابدأها من جديد.")
        if (handled) return
        handled = true
        AlertDialog.Builder(this)
            .setTitle("تأكيد حساب Yaman")
            .setMessage("تم التحقق من البريد التالي:\n${pending.email}\n\nهل تريد حفظ جلسة هذا الحساب على هذا الجهاز ومزامنة إعداداته؟")
            .setCancelable(false)
            .setPositiveButton("تأكيد ومتابعة") { _, _ -> persistAfterConfirmation(pending) }
            .setNegativeButton("إلغاء") { _, _ -> BrowserYamanAuth.cancel(this); holder?.session = null; holder?.finished = true; finish() }
            .show()
    }

    private fun persistAfterConfirmation(pending: YamanAuthSession) {
        val store = SessionStore(applicationContext)
        // Until local data can be safely partitioned, do not show another owner's data under this account.
        val owner = YamanSync.state(applicationContext).getString("local_owner_uid", null)
        if (owner != null && owner != pending.userId) {
            BrowserYamanAuth.cancel(this); holder?.session = null; holder?.finished = true
            message.text = "توجد بيانات محلية لحساب آخر على هذا الجهاز؛ لا يمكن تبديل الحساب بأمان حالياً."
            return
        }
        try {
            if (!store.installIfAbsent(YamanSession(pending.userId, pending.accessToken, pending.refreshToken, pending.email))) {
                holder?.session = null; holder?.finished = true
                message.text = "تم تسجيل حساب آخر أثناء المحاولة؛ لم يتم استبدال الجلسة."
                return
            }
        } catch (_: Exception) {
            // Retain credentials only in this Activity's memory so the user can retry confirmation.
            handled = false
            AlertDialog.Builder(this).setTitle("تعذر حفظ الجلسة")
                .setMessage("لم تُحفظ بيانات الدخول. حاول مجدداً أو ألغِ تسجيل الدخول.")
                .setPositiveButton("حاول مجدداً") { _, _ -> presentConfirmation() }
                .setNegativeButton("إلغاء") { _, _ -> BrowserYamanAuth.cancel(this); holder?.session = null; holder?.finished = true; finish() }
                .show()
            return
        }
        holder?.session = null; holder?.finished = true
        runCatching { YamanSync.onSignedIn(applicationContext) }
        message.text = "تم تسجيل الدخول وحفظ الجلسة بأمان."
        message.postDelayed({ if (!isFinishing) finish() }, 900)
    }

    private fun reject(text: String) {
        BrowserYamanAuth.cancel(this)
        message.text = text
        message.postDelayed({ if (!isFinishing) finish() }, 1800)
    }

}
