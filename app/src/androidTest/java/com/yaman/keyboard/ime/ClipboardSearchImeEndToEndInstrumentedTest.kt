package com.yaman.keyboard.ime

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Instrumentation
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.InputDevice
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.FileInputStream
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Exercises clipboard search and paste through the system-bound Yaman IME on an Android emulator. */
@RunWith(AndroidJUnit4::class)
class ClipboardSearchImeEndToEndInstrumentedTest {
    @Test(timeout = 120_000L)
    fun tappingSearchResultInsertsIntoHostAndKeepsRealImeVisible() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext.applicationContext
        val preferences = context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
        val preferenceKeys = listOf("app_language", "default_language", "toolbar_order")
        val previousValues = preferenceKeys.associateWith { preferences.getString(it, null) }
        val previousPresence = preferenceKeys.associateWith(preferences::contains)
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val component = "${context.packageName}/.ime.YamanIME"
        val previousDefaultIme = shell(instrumentation, "settings get secure default_input_method").trim()
        val enabledImeList = shell(instrumentation, "ime list -s").lineSequence()
            .map(String::trim).filter(String::isNotEmpty).toSet()
        val imeWasEnabled = component in enabledImeList
        val marker = "CLIPBOARD-SEARCH-E2E-${SystemClock.elapsedRealtimeNanos()}"
        val fieldReference = AtomicReference<EditText>()
        var scenario: ActivityScenario<GoogleSearchTestHostActivity>? = null

        try {
            preferences.edit()
                .putString("app_language", "en")
                .putString("default_language", "en")
                .putString("toolbar_order", KeyboardPreferences.DEFAULT_TOOLBAR.joinToString(","))
                .commit()
            clipboard.setPrimaryClip(ClipData.newPlainText("clipboard search test", marker))
            shell(instrumentation, "ime enable $component")
            val imeSelectionOutput = shell(instrumentation, "ime set $component")
            var activeIme = ""
            val imeSelectionDeadline = SystemClock.elapsedRealtime() + 5_000L
            while (SystemClock.elapsedRealtime() < imeSelectionDeadline) {
                activeIme = shell(instrumentation, "settings get secure default_input_method").trim()
                if (activeIme == component) break
                SystemClock.sleep(100)
            }
            assertEquals(
                "YamanIME must be active for this end-to-end test; ime set output=$imeSelectionOutput",
                component,
                activeIme,
            )

            scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
            scenario.onActivity { activity ->
                activity.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                val field = EditText(activity).apply {
                    setSingleLine(true)
                    inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                    imeOptions = EditorInfo.IME_ACTION_NONE
                    contentDescription = "Clipboard paste end-to-end host field"
                }
                activity.setContentView(field)
                check(field.requestFocus()) { "Could not focus the host EditText" }
                fieldReference.set(field)
                val inputManager = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                field.post { inputManager.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT) }
            }

            val hostField = checkNotNull(fieldReference.get())
            instrumentation.waitForIdleSync()
            val metrics = realDisplayMetrics(context)
            val initialImeBounds = awaitImeWindowBounds(hostField, metrics.widthPixels, metrics.heightPixels, context.resources.displayMetrics.density)
            assertTrue("The real Yaman IME should occupy the bottom of the screen", initialImeBounds.height() > dp(160, context))

            val automation = instrumentation.uiAutomation
            val serviceInfo = automation.serviceInfo
            serviceInfo.flags = serviceInfo.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            automation.setServiceInfo(serviceInfo)

            val clipboardButton = awaitNode(automation, "Clipboard toolbar button") {
                it.contentDescription?.toString() == "Clipboard" && it.isClickable
            }
            tapNode(instrumentation, clipboardButton)
            instrumentation.waitForIdleSync()

            val searchField = awaitNode(automation, "clipboard search field") {
                it.className?.toString() == EditText::class.java.name &&
                    it.hintText?.toString()?.contains("Search copied text") == true
            }
            tapNode(instrumentation, searchField)
            instrumentation.waitForIdleSync()
            val queryArguments = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, marker)
            }
            assertTrue("The real clipboard search field should accept the test query", searchField.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, queryArguments))
            instrumentation.waitForIdleSync()

            val resultRow = awaitNode(automation, "search result row") {
                it.contentDescription?.toString() == "Paste copied text" && it.isClickable
            }
            val resultBounds = Rect().also(resultRow::getBoundsInScreen)
            assertTrue("The matching result must be visible and tappable: $resultBounds", !resultBounds.isEmpty)
            tapAt(instrumentation, resultBounds.centerX().toFloat(), resultBounds.centerY().toFloat())
            instrumentation.waitForIdleSync()

            awaitHostText(instrumentation, hostField, marker)
            val finalImeBounds = awaitImeWindowBounds(hostField, metrics.widthPixels, metrics.heightPixels, context.resources.displayMetrics.density)
            assertTrue("The system IME window should still be visible after selecting the search result", finalImeBounds.height() > dp(160, context))
        } finally {
            runCatching { scenario?.close() }
            runCatching { clipboard.clearPrimaryClip() }
            preferences.edit().apply {
                preferenceKeys.forEach { key ->
                    if (previousPresence[key] == true) putString(key, previousValues[key]) else remove(key)
                }
            }.commit()
            if (previousDefaultIme.isNotBlank() && previousDefaultIme != "null" && previousDefaultIme != component) {
                runCatching { shell(instrumentation, "ime set $previousDefaultIme") }
            }
            if (!imeWasEnabled) runCatching { shell(instrumentation, "ime disable $component") }
        }
    }

    private fun awaitNode(
        automation: android.app.UiAutomation,
        description: String,
        timeoutMillis: Long = 15_000L,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ): AccessibilityNodeInfo {
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        while (SystemClock.elapsedRealtime() < deadline) {
            val roots = mutableListOf<AccessibilityNodeInfo>()
            runCatching { automation.rootInActiveWindow }.getOrNull()?.let(roots::add)
            runCatching { automation.windows }.getOrDefault(emptyList<AccessibilityWindowInfo>()).forEach { window ->
                runCatching { window.root }.getOrNull()?.let(roots::add)
            }
            roots.forEach { root ->
                findNode(root, predicate)?.let { return it }
            }
            SystemClock.sleep(100)
        }
        throw AssertionError("Timed out waiting for $description in the host or IME accessibility windows")
    }

    private fun findNode(root: AccessibilityNodeInfo, predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (runCatching { predicate(root) }.getOrDefault(false)) return root
        for (index in 0 until root.childCount) {
            val child = runCatching { root.getChild(index) }.getOrNull() ?: continue
            findNode(child, predicate)?.let { return it }
        }
        return null
    }

    private fun tapNode(instrumentation: Instrumentation, node: AccessibilityNodeInfo) {
        val bounds = Rect().also(node::getBoundsInScreen)
        assertTrue("Expected a non-empty screen bound for ${node.contentDescription}", !bounds.isEmpty)
        tapAt(instrumentation, bounds.centerX().toFloat(), bounds.centerY().toFloat())
    }

    private fun tapAt(instrumentation: Instrumentation, x: Float, y: Float) {
        val task = FutureTask<Unit> {
            val downTime = SystemClock.uptimeMillis()
            val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
            val up = MotionEvent.obtain(downTime, downTime + 30, MotionEvent.ACTION_UP, x, y, 0)
            down.source = InputDevice.SOURCE_TOUCHSCREEN
            up.source = InputDevice.SOURCE_TOUCHSCREEN
            try {
                check(instrumentation.uiAutomation.injectInputEvent(down, false)) { "Android rejected touch-down at ($x, $y)" }
                SystemClock.sleep(30)
                check(instrumentation.uiAutomation.injectInputEvent(up, false)) { "Android rejected touch-up at ($x, $y)" }
            } finally {
                down.recycle()
                up.recycle()
            }
        }
        Thread(task, "clipboard-ime-touch").apply { isDaemon = true; start() }
        task.get(5, TimeUnit.SECONDS)
    }

    private fun awaitHostText(instrumentation: Instrumentation, field: EditText, expected: String) {
        val deadline = SystemClock.elapsedRealtime() + 10_000L
        var actual = ""
        while (SystemClock.elapsedRealtime() < deadline) {
            val snapshot = AtomicReference("")
            instrumentation.runOnMainSync { snapshot.set(field.text?.toString().orEmpty()) }
            actual = snapshot.get()
            if (actual == expected) return
            SystemClock.sleep(50)
        }
        assertEquals("Tapping the clipboard search result must commit its text into the real host editor", expected, actual)
    }

    private fun awaitImeWindowBounds(field: EditText, screenWidth: Int, screenHeight: Int, density: Float): Rect {
        val navBarId = field.resources.getIdentifier("navigation_bar_height", "dimen", "android")
        val navBarHeight = if (navBarId != 0) field.resources.getDimensionPixelSize(navBarId) else 0
        val keyboardBottom = screenHeight - navBarHeight
        val minimumHeight = (160f * density).toInt()
        val deadline = SystemClock.elapsedRealtime() + 15_000L
        var lastVisibleFrame = Rect()
        while (SystemClock.elapsedRealtime() < deadline) {
            val frame = Rect()
            InstrumentationRegistry.getInstrumentation().runOnMainSync { field.getWindowVisibleDisplayFrame(frame) }
            lastVisibleFrame = frame
            if (frame.width() >= screenWidth / 2 && frame.bottom <= keyboardBottom - minimumHeight) {
                return Rect(0, frame.bottom, screenWidth, keyboardBottom)
            }
            SystemClock.sleep(100)
        }
        throw AssertionError("Yaman IME window is not visible; frame=$lastVisibleFrame screen=${screenWidth}x$screenHeight")
    }

    private fun realDisplayMetrics(context: Context): DisplayMetrics = DisplayMetrics().also { metrics ->
        @Suppress("DEPRECATION")
        context.getSystemService(WindowManager::class.java).defaultDisplay.getRealMetrics(metrics)
    }

    private fun dp(value: Int, context: Context): Int = (value * context.resources.displayMetrics.density + 0.5f).toInt()

    private fun shell(instrumentation: Instrumentation, command: String): String {
        val descriptor = instrumentation.uiAutomation.executeShellCommand(command)
        return FileInputStream(descriptor.fileDescriptor).bufferedReader().use { it.readText() }.also { descriptor.close() }
    }
}
