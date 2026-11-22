package com.yaman.keyboard.sync

import android.content.Context
import android.graphics.Rect
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.yaman.keyboard.MainActivity
import com.yaman.keyboard.R
import com.yaman.keyboard.SupabaseAuthClient
import com.yaman.keyboard.ime.KeyboardPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.FileInputStream
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Exercises the on-screen Yaman IME while a fresh-login cloud restore is actually running. */
@RunWith(AndroidJUnit4::class)
class ImeSyncResponsivenessInstrumentedTest {
    @Test(timeout = 120_000L)
    fun realImeAcceptsTypedKeysDuringSameAccountRestore() {
        val args = InstrumentationRegistry.getArguments()
        val email = args.getString("crossDeviceEmail")
        val password = args.getString("crossDevicePassword")
        assumeTrue("Provide the disposable cross-device fixture credentials", !email.isNullOrBlank() && !password.isNullOrBlank())
        assumeTrue("Pass -e includeImeSyncResponsiveness true to run the real-IME test",
            args.getString("includeImeSyncResponsiveness") == "true")
        assumeTrue("Destructive restore test must run on an emulator",
            android.os.Build.MODEL.contains("Android SDK", ignoreCase = true) ||
                android.os.Build.FINGERPRINT.contains("generic", ignoreCase = true) ||
                android.os.Build.PRODUCT.contains("sdk", ignoreCase = true))

        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext.applicationContext
        val store = SessionStore(context)
        val prefs = context.getSharedPreferences("yaman_prefs", Context.MODE_PRIVATE)
        val shortcuts = context.getSharedPreferences("yaman_letter_shortcuts_local_v1", Context.MODE_PRIVATE)
        val syncState = context.getSharedPreferences("yaman_sync_state", Context.MODE_PRIVATE)
        val component = "${context.packageName}/.ime.YamanIME"
        val priorDefaultIme = shell("settings get secure default_input_method").trim()
        val priorImeList = shell("ime list -s").lineSequence().map(String::trim).filter(String::isNotEmpty).toSet()
        val imeWasEnabled = component in priorImeList
        val fieldRef = AtomicReference<EditText>()
        val fieldPointRef = AtomicReference<Pair<Float, Float>?>(null)
        var scenario: ActivityScenario<MainActivity>? = null
        var signedIn: YamanSession? = null
        val latencies = mutableListOf<Long>()
        var tapsDuringRunningRestore = 0

        try {
            store.read()?.let { check(YamanSync.signOutSafely(context, it)) { "Could not safely clear the prior test session" } }
            store.clear()
            check(prefs.edit().clear().commit())
            check(shortcuts.edit().clear().commit())
            check(syncState.edit().clear().commit())
            cancelUnrelatedUpdateWork(context)

            shell("ime enable $component")
            shell("ime set $component")
            assertEquals("Yaman must become the active system input method", component,
                Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD))

            val hostIntent = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_SKIP_UPDATE_CHECK_FOR_IME_TEST, true)
            scenario = ActivityScenario.launch(hostIntent)
            scenario.onActivity { activity ->
                activity.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                val editor = activity.findViewById<EditText>(R.id.testField)
                checkNotNull(editor) { "Could not locate the MainActivity IME test field" }
                editor.setSingleLine(true)
                editor.setInputType(android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
                editor.imeOptions = EditorInfo.IME_ACTION_NONE
                check(editor.requestFocus()) { "Could not focus the MainActivity IME test field" }
                val inputManager = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                editor.post {
                    val accepted = inputManager.showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT)
                    Log.i(TAG, "test host requested software keyboard; accepted=$accepted, windowFocused=${activity.hasWindowFocus()}")
                }
                fieldRef.set(editor)
                val location = IntArray(2)
                editor.getLocationOnScreen(location)
                check(editor.width > 0 && editor.height > 0) { "Built-in keyboard test field is not laid out" }
                fieldPointRef.set(location[0] + editor.width / 2f to location[1] + editor.height / 2f)
            }
            val fieldPoint = checkNotNull(fieldPointRef.get()) { "Could not locate the on-screen test field" }
            instrumentation.waitForIdleSync()
            injectTouch(fieldPoint.first, fieldPoint.second)
            val realMetrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            val display = context.getSystemService(WindowManager::class.java).defaultDisplay
            display.getRealMetrics(realMetrics)
            val initialBounds = awaitImeWindowBounds(fieldRef.get(), realMetrics.widthPixels, realMetrics.heightPixels,
                context.resources.displayMetrics.density)
            val initialPrefs = KeyboardPreferences.read(context)
            val initialTapPoint = englishQKeyPoint(initialBounds, realMetrics.widthPixels,
                context.resources.displayMetrics.density, initialPrefs.keyHeight, initialPrefs.keyGap)
            val warmupLatency = tapAndAwaitAppend(
                fieldRef.get(), initialTapPoint.first, initialTapPoint.second,
                expectedLength = 1, timeoutMillis = 10_000L,
            )
            Log.i(TAG, "cold-start warm-up key inserted in ${warmupLatency}ms; restore samples are measured separately")
            scenario.onActivity { fieldRef.get().text.clear() }
            instrumentation.waitForIdleSync()

            // Clear all account-bound local state, then perform a normal password login and install
            // the resulting encrypted session through the same production transition/sync path.
            val session = SupabaseAuthClient(YamanConfig.PROJECT_URL, YamanConfig.PUBLISHABLE_KEY)
                .authenticate(email!!, password!!, signup = false)
            check(YamanSync.installSessionSafely(context, session)) { "Could not install the disposable account session" }
            signedIn = session
            awaitWorkRunning(context, session.userId)

            val restoreDeadline = SystemClock.elapsedRealtime() + 75_000L
            var tapNumber = 0
            while (SystemClock.elapsedRealtime() < restoreDeadline && tapNumber < 32) {
                val before = currentWorkState(context, session.userId)
                val currentLength = textSnapshot(fieldRef.get()).length
                val currentBounds = awaitImeWindowBounds(fieldRef.get(), realMetrics.widthPixels, realMetrics.heightPixels,
                    context.resources.displayMetrics.density)
                val currentPrefs = KeyboardPreferences.read(context)
                val tapPoint = englishQKeyPoint(currentBounds, realMetrics.widthPixels,
                    context.resources.displayMetrics.density, currentPrefs.keyHeight, currentPrefs.keyGap)
                val latency = tapAndAwaitAppend(fieldRef.get(), tapPoint.first, tapPoint.second, currentLength + 1)
                latencies += latency
                val after = currentWorkState(context, session.userId)
                if (before == WorkInfo.State.RUNNING || after == WorkInfo.State.RUNNING) tapsDuringRunningRestore++
                tapNumber++
                val restored = profileRestored(prefs, shortcuts)
                if (restored && tapNumber >= 12 && tapsDuringRunningRestore >= 12) break
                SystemClock.sleep(15)
            }

            assertTrue("Cloud profile did not restore during real-IME typing", profileRestored(prefs, shortcuts))
            assertTrue("Expected at least 12 physical-screen IME taps while the restore worker was RUNNING, got $tapsDuringRunningRestore",
                tapsDuringRunningRestore >= 12)
            assertTrue("Expected at least 12 real key taps spanning the restore, got $tapNumber", tapNumber >= 12)
            assertTrue("At least 12 restore key-response samples are required", latencies.size >= 12)
            val sorted = latencies.sorted()
            val p95 = sorted[((sorted.size * 95 + 99) / 100 - 1).coerceAtLeast(0)]
            val max = sorted.last()
            assertTrue("Real IME p95 key-to-text latency exceeded 500ms: ${p95}ms; samples=$latencies", p95 < 500)
            assertTrue("Real IME maximum key-to-text latency exceeded 750ms: ${max}ms; samples=$latencies", max < 750)
            Log.i(TAG, "restore=${session.userId}; real IME taps=$tapNumber, during RUNNING=$tapsDuringRunningRestore, p95=${p95}ms, max=${max}ms, samples=$latencies")
        } finally {
            signedIn?.let { runCatching { YamanSync.signOutSafely(context, it) } }
            runCatching { store.clear() }
            runCatching { prefs.edit().clear().commit() }
            runCatching { shortcuts.edit().clear().commit() }
            runCatching { syncState.edit().clear().commit() }
            runCatching { scenario?.close() }
            if (priorDefaultIme.isNotBlank() && priorDefaultIme != "null") runCatching { shell("ime set $priorDefaultIme") }
            if (!imeWasEnabled) runCatching { shell("ime disable $component") }
        }
    }

    private fun cancelUnrelatedUpdateWork(context: Context) {
        val work = WorkManager.getInstance(context)
        work.cancelAllWorkByTag("com.yaman.keyboard.UpdateWorker")
        work.cancelUniqueWork("yaman_update_check")
        work.cancelUniqueWork("yaman_periodic_update")
        val deadline = SystemClock.elapsedRealtime() + 10_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            val tagged = work.getWorkInfosByTag("com.yaman.keyboard.UpdateWorker").get(5, TimeUnit.SECONDS)
            val check = work.getWorkInfosForUniqueWork("yaman_update_check").get(5, TimeUnit.SECONDS)
            val periodic = work.getWorkInfosForUniqueWork("yaman_periodic_update").get(5, TimeUnit.SECONDS)
            if ((tagged + check + periodic).all { it.state.isFinished }) return
            SystemClock.sleep(100)
        }
        throw AssertionError("Unrelated APK-update work did not stop before the IME test")
    }

    private fun currentWorkState(context: Context, uid: String): WorkInfo.State? =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(YamanSync.workName(uid))
            .get(5, TimeUnit.SECONDS).firstOrNull { !it.state.isFinished }?.state
            ?: WorkManager.getInstance(context).getWorkInfosForUniqueWork(YamanSync.workName(uid))
                .get(5, TimeUnit.SECONDS).lastOrNull()?.state

    private fun awaitWorkRunning(context: Context, uid: String) {
        val deadline = SystemClock.elapsedRealtime() + 30_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            if (currentWorkState(context, uid) == WorkInfo.State.RUNNING) return
            SystemClock.sleep(100)
        }
        throw AssertionError("Sync restore worker never entered RUNNING state")
    }

    private fun awaitImeWindowBounds(field: EditText, screenWidth: Int, screenHeight: Int, density: Float): Rect {
        val navBarId = field.resources.getIdentifier("navigation_bar_height", "dimen", "android")
        val navBarHeight = if (navBarId != 0) field.resources.getDimensionPixelSize(navBarId) else 0
        val keyboardBottom = screenHeight - navBarHeight
        val minKeyboardHeight = (160f * density).toInt()
        val deadline = SystemClock.elapsedRealtime() + 15_000L
        var lastVisibleFrame = Rect()
        while (SystemClock.elapsedRealtime() < deadline) {
            lastVisibleFrame = visibleDisplayFrame(field)
            if (field.hasFocus() && lastVisibleFrame.width() >= screenWidth / 2 &&
                lastVisibleFrame.bottom <= keyboardBottom - minKeyboardHeight) {
                val bounds = Rect(0, lastVisibleFrame.bottom, screenWidth, keyboardBottom)
                if (!bounds.isEmpty) return bounds
            }
            SystemClock.sleep(100)
        }
        throw AssertionError("Android did not resize the focused editor for Yaman IME; " +
            "lastVisibleFrame=$lastVisibleFrame, screen=${screenWidth}x$screenHeight, navBar=$navBarHeight")
    }

    private fun visibleDisplayFrame(field: EditText): Rect {
        return Rect().also(field::getWindowVisibleDisplayFrame)
    }

    private fun englishQKeyPoint(
        imeBounds: Rect,
        screenWidth: Int,
        density: Float,
        keyHeight: Int,
        keyGap: Int,
    ): Pair<Float, Float> {
        val dp = { value: Float -> value * density }
        val pad = dp(4f)
        val gap = dp(6f)
        val keyWidth = (screenWidth - 2f * pad - 9f * gap) / 10f
        val x = imeBounds.left + pad + keyWidth / 2f
        // Root top rows: 30dp suggestions, 50dp toolbar, number row, gap, then q-row center.
        val y = imeBounds.top + dp(30f + 50f + keyHeight + keyGap + keyHeight / 2f)
        check(x >= imeBounds.left && x < imeBounds.right && y >= imeBounds.top && y < imeBounds.bottom) {
            "Calculated q-key point lies outside the visible IME window: (${x.toInt()},${y.toInt()}) in $imeBounds"
        }
        return x to y
    }

    private fun tapAndAwaitAppend(
        field: EditText,
        x: Float,
        y: Float,
        expectedLength: Int,
        timeoutMillis: Long = 1_000L,
    ): Long {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val started = SystemClock.elapsedRealtime()
        val task = FutureTask {
            val downTime = SystemClock.uptimeMillis()
            val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
            val up = MotionEvent.obtain(downTime, downTime + 30, MotionEvent.ACTION_UP, x, y, 0)
            down.source = InputDevice.SOURCE_TOUCHSCREEN
            up.source = InputDevice.SOURCE_TOUCHSCREEN
            try {
                check(instrumentation.uiAutomation.injectInputEvent(down, false)) { "Android rejected IME touch-down" }
                SystemClock.sleep(30)
                check(instrumentation.uiAutomation.injectInputEvent(up, false)) { "Android rejected IME touch-up" }
            } finally {
                down.recycle()
                up.recycle()
            }
            true
        }
        Thread(task, "yaman-ime-touch-probe").apply { isDaemon = true; start() }
        try {
            task.get(timeoutMillis, TimeUnit.MILLISECONDS)
        } catch (error: Exception) {
            throw AssertionError("Actual Yaman key touch dispatch did not complete within ${timeoutMillis}ms", error)
        }
        val deadline = started + timeoutMillis
        while (SystemClock.elapsedRealtime() < deadline) {
            val value = textSnapshot(field, timeoutMillis)
            if (value.length == expectedLength) return SystemClock.elapsedRealtime() - started
            check(value.length < expectedLength) { "Unexpected text length after physical IME tap: $value" }
            SystemClock.sleep(5)
        }
        throw AssertionError("Actual Yaman key tap did not insert text by ${timeoutMillis}ms")
    }

    private fun injectTouch(x: Float, y: Float) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(downTime, downTime + 30, MotionEvent.ACTION_UP, x, y, 0)
        down.source = InputDevice.SOURCE_TOUCHSCREEN
        up.source = InputDevice.SOURCE_TOUCHSCREEN
        try {
            check(instrumentation.uiAutomation.injectInputEvent(down, true)) { "Android rejected editor touch-down" }
            SystemClock.sleep(30)
            check(instrumentation.uiAutomation.injectInputEvent(up, true)) { "Android rejected editor touch-up" }
        } finally {
            down.recycle()
            up.recycle()
        }
    }

    private fun textSnapshot(field: EditText, timeoutMillis: Long = 1_000L): String {
        val value = AtomicReference("")
        val task = FutureTask { InstrumentationRegistry.getInstrumentation().runOnMainSync { value.set(field.text.toString()) } }
        Thread(task, "yaman-ime-text-probe").apply { isDaemon = true; start() }
        task.get(timeoutMillis, TimeUnit.MILLISECONDS)
        return value.get()
    }

    private fun profileRestored(prefs: android.content.SharedPreferences, shortcuts: android.content.SharedPreferences): Boolean =
        prefs.getInt("key_height", -1) == 67 && prefs.getInt("font_size", -1) == 23 &&
            !prefs.getBoolean("learn_words", true) &&
            prefs.getString("learned_words_en", "").orEmpty().contains("cross-device-fixture-word") &&
            prefs.getString("learned_next_words_en", "").orEmpty().contains("cross-device-fixture-next") &&
            shortcuts.getString("shortcut_cross-device-fixture", null) == "expanded-cross-device-fixture"

    private fun shell(command: String): String {
        val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return FileInputStream(descriptor.fileDescriptor).bufferedReader().use { it.readText() }.also { descriptor.close() }
    }

    companion object { private const val TAG = "YamanImeResponsive" }
}
