package com.yaman.keyboard.sync

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.yaman.keyboard.AccountActivity
import com.yaman.keyboard.SupabaseAuthClient
import com.yaman.keyboard.translate.TranslationApiKeyStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Destructive-to-test-data integration test. Opt-in only; run on a disposable API 28 emulator. */
@RunWith(AndroidJUnit4::class)
class AccountSyncEndToEndInstrumentedTest {
    @Test(timeout = 180_000L)
    fun createCrossDeviceFixture() {
        val args = InstrumentationRegistry.getArguments()
        val email = args.getString("crossDeviceEmail")
        val password = args.getString("crossDevicePassword")
        assumeTrue("Provide disposable cross-device fixture credentials", !email.isNullOrBlank() && !password.isNullOrBlank())
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("yaman_prefs", Context.MODE_PRIVATE)
        val shortcuts = context.getSharedPreferences("yaman_letter_shortcuts_local_v1", Context.MODE_PRIVATE)
        val testKeyStore = TranslationApiKeyStore(context)
        val selectedKeyBefore = testKeyStore.summaries().firstOrNull { it.selected }?.id
        val testKeyId = testKeyStore.addVerifiedKey("PRIVATE-API-cross-device-fixture")
        val store = SessionStore(context)
        runCatching { store.read()?.let { YamanSync.signOutSafely(context, it) } }
        runCatching { store.clear() }
        runCatching { prefs.edit().clear().commit() }
        runCatching { shortcuts.edit().clear().commit() }
        runCatching { context.getSharedPreferences("yaman_sync_state", Context.MODE_PRIVATE).edit().clear().commit() }
        launchAccount()
        val session = awaitWithHeartbeat("cross-device source signup and upload") {
            signUp(email!!, password!!)
            val signedIn = await("cross-device source session", 30_000) { store.read()?.takeIf { it.email == email } }
            seedProfile(prefs, shortcuts, height = 67, marker = "cross-device-fixture")
            YamanSync.onLocalDataChanged(context)
            await("cross-device source profile upload", 75_000) {
                remotePayload(signedIn)?.takeIf { it.optInt("key_height", -1) == 67 }
            }
            signedIn
        }
        assertProfile(await("cross-device final payload", 30_000) { remotePayload(session) }, "cross-device-fixture", 67)
        assertExcluded(remotePayload(session)!!)
        testKeyStore.delete(testKeyId)
        selectedKeyBefore?.let(testKeyStore::select)
        Log.i(TAG, "Disposable cross-device fixture UUID=${session.userId}")
    }

    @Test(timeout = 180_000L)
    fun restoreCrossDeviceFixture() {
        val args = InstrumentationRegistry.getArguments()
        val email = args.getString("crossDeviceEmail")
        val password = args.getString("crossDevicePassword")
        assumeTrue("Provide disposable cross-device fixture credentials", !email.isNullOrBlank() && !password.isNullOrBlank())
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("yaman_prefs", Context.MODE_PRIVATE)
        val shortcuts = context.getSharedPreferences("yaman_letter_shortcuts_local_v1", Context.MODE_PRIVATE)
        val syncState = context.getSharedPreferences("yaman_sync_state", Context.MODE_PRIVATE)
        val testKeyStore = TranslationApiKeyStore(context)
        val selectedKeyBefore = testKeyStore.summaries().firstOrNull { it.selected }?.id
        val testKeyId = testKeyStore.addVerifiedKey("PRIVATE-API-independent-device")
        val store = SessionStore(context)
        runCatching { store.read()?.let { YamanSync.signOutSafely(context, it) } }
        runCatching { store.clear() }
        prefs.edit().clear().commit()
        prefs.edit().putString("clipboard_history", "[{\"text\":\"PRIVATE-receiving-device\"}]").commit()
        shortcuts.edit().clear().commit()
        syncState.edit().clear().commit()
        launchAccount()
        val session = awaitWithHeartbeat("independent-device login and automatic restore") {
            logIn(email!!, password!!)
            val signedIn = await("independent-device session", 30_000) { store.read()?.takeIf { it.email == email } }
            awaitTrue("automatic restore from another device", 75_000) {
                profileRestored(prefs, shortcuts, "cross-device-fixture", 67)
            }
            signedIn
        }
        assertEquals("Cross-device login must resolve to the source identity", email, session.email)
        assertEquals("Clipboard history must remain local on the receiving device", "[{\"text\":\"PRIVATE-receiving-device\"}]", prefs.getString("clipboard_history", null))
        assertEquals("Translation API keys must remain local on the receiving device", "PRIVATE-API-independent-device", testKeyStore.selectedKey())
        assertTrue("Restored payload must not contain clipboard or credentials", !SyncPayloadPolicy.capture(context).toString().contains("PRIVATE-") &&
            !SyncPayloadPolicy.capture(context).has("access_token") && !SyncPayloadPolicy.capture(context).has("password"))
        heartbeatTwice()
        testKeyStore.delete(testKeyId)
        selectedKeyBefore?.let(testKeyStore::select)
        Log.i(TAG, "Independent-device restore verified for UUID=${session.userId}")
    }

    @Test(timeout = 180_000L)
    fun manualSyncExistingAccountNoCloudMutation() {
        val args = InstrumentationRegistry.getArguments()
        val email = args.getString("liveAccountEmail")
        val password = args.getString("liveAccountPassword")
        assumeTrue("Provide the existing account credentials through instrumentation arguments",
            !email.isNullOrBlank() && !password.isNullOrBlank())
        assumeTrue("This focused test requires an Android emulator",
            android.os.Build.MODEL.contains("Android SDK", ignoreCase = true) ||
                android.os.Build.FINGERPRINT.contains("generic", ignoreCase = true) ||
                android.os.Build.PRODUCT.contains("sdk", ignoreCase = true))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SessionStore(context)
        val prefs = context.getSharedPreferences("yaman_prefs", Context.MODE_PRIVATE)
        val shortcuts = context.getSharedPreferences("yaman_letter_shortcuts_local_v1", Context.MODE_PRIVATE)
        val syncState = YamanSync.state(context)
        assertNull("Run only on a fresh disposable emulator; an existing session must not be replaced", store.read())
        assertTrue("Run only on a fresh disposable app install", prefs.all.isEmpty() && shortcuts.all.isEmpty() && syncState.all.isEmpty())

        var authenticated: YamanSession? = null
        var beforeRecord: JSONObject? = null
        try {
            // Authenticate first, then read the account's existing row before installing a session
            // or scheduling any worker. Missing rows abort before any sync request can be queued.
            val session = SupabaseAuthClient(YamanConfig.PROJECT_URL, YamanConfig.PUBLISHABLE_KEY)
                .authenticate(email!!, password!!, signup = false)
            authenticated = session
            assertEquals(email, session.email)
            val before = remoteSyncRecord(session)
                ?: throw AssertionError("No existing sync row for this account; stopped before installing a session or scheduling sync.")
            beforeRecord = before
            assertEquals("The row must belong to the authenticated account", session.userId, before.optString("user_id"))
            assertTrue("Unsupported cloud schema; aborting before session installation", before.optInt("schema_version", -1) <= SyncPayloadPolicy.VERSION)

            val cloudPayload = before.getJSONObject("payload")
            SyncPayloadPolicy.install(context, cloudPayload)
            val localPayload = SyncPayloadPolicy.capture(context)
            assertTrue("Restored local snapshot does not exactly match the cloud row; aborting before session installation",
                SyncMerge.equivalent(localPayload, cloudPayload))

            val manualKey = "manual_verified_work_${session.userId}"
            assertNull("Fresh app must not contain an earlier manual-sync proof", syncState.getString(manualKey, null))
            check(syncState.edit()
                .putString("local_owner_uid", session.userId)
                .putString("baseline_${session.userId}", before.optString("updated_at"))
                .putString("baseline_payload_${session.userId}", cloudPayload.toString())
                .putString("status_${session.userId}", "متزامن")
                .commit()) { "Could not seed the disposable emulator's local sync baseline" }

            // The worker's no-change branch is now guaranteed: local payload == cloud payload == baseline.
            check(YamanSync.installSessionSafely(context, session)) { "Could not install the authenticated session on the disposable emulator" }

            var progressText = ""
            var completionText = ""
            var manualTapAt = 0L
            var finalObservedAt = 0L
            val intent = Intent(context, AccountActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ActivityScenario.launch<AccountActivity>(intent).use { scenario ->
                awaitTrue("account sync controls ready", 20_000) {
                    var ready = false
                    scenario.onActivity { activity ->
                        val button = findViews(activity.window.decorView, Button::class.java).firstOrNull { it.text.toString() == "مزامنة الآن" }
                        val statusView = findViews(activity.window.decorView, android.widget.TextView::class.java)
                            .firstOrNull { it.text.toString().startsWith("حالة المزامنة:") }
                        ready = button?.isShown == true && button.isEnabled && statusView != null &&
                            !statusView.text.toString().contains("جارٍ التحقق")
                    }
                    ready
                }
                scenario.onActivity { activity ->
                    val button = findViews(activity.window.decorView, Button::class.java)
                        .firstOrNull { it.text.toString() == "مزامنة الآن" } ?: error("Manual sync button not found")
                    manualTapAt = SystemClock.elapsedRealtime()
                    button.performClick()
                    val statusView = findViews(activity.window.decorView, android.widget.TextView::class.java)
                        .first { it.text.toString().startsWith("حالة المزامنة:") }
                    progressText = statusView.text.toString()
                    assertTrue("Manual progress label must be attached to a visible UI element", statusView.isShown)
                }
                assertEquals("Manual sync must immediately show progress even when the row is already current",
                    "حالة المزامنة: جاري المزامنة…", progressText)
                awaitTrue("manual sync result shown in the account UI", 90_000) {
                    scenario.onActivity { activity ->
                        completionText = findViews(activity.window.decorView, android.widget.TextView::class.java)
                            .firstOrNull { it.text.toString().startsWith("حالة المزامنة:") }?.text?.toString().orEmpty()
                        if (completionText == "حالة المزامنة: متزامن") finalObservedAt = SystemClock.elapsedRealtime()
                    }
                    completionText == "حالة المزامنة: متزامن"
                }
            }
            assertTrue("The visible progress label must remain until it has had time to render",
                finalObservedAt - manualTapAt >= 850L)

            val verifiedWorkId = syncState.getString(manualKey, null)
                ?: throw AssertionError("Manual sync did not record proof for its exact worker ID")
            val workId = UUID.fromString(verifiedWorkId)
            val workInfo = WorkManager.getInstance(context).getWorkInfoById(workId).get(10, TimeUnit.SECONDS)
                ?: throw AssertionError("The verified manual WorkManager request was not found")
            assertEquals("The verified manual worker must finish successfully", WorkInfo.State.SUCCEEDED, workInfo.state)
            assertTrue("The UI's manual request must be the exact worker verified against the server",
                YamanSync.manualSyncWasVerified(context, YamanSync.ManualSyncRequest(session.userId, workId)))

            val currentSession = store.read() ?: throw AssertionError("Session unexpectedly disappeared before final row verification")
            val after = remoteSyncRecord(currentSession)
                ?: throw AssertionError("Existing sync row disappeared after manual sync")
            assertEquals("Manual no-change sync must not change updated_at", before.optString("updated_at"), after.optString("updated_at"))
            assertEquals("Manual no-change sync must not change schema_version", before.optInt("schema_version"), after.optInt("schema_version"))
            assertTrue("Manual no-change sync must preserve the cloud payload", SyncMerge.equivalent(cloudPayload, after.getJSONObject("payload")))
        } finally {
            runCatching { store.read()?.let { YamanSync.signOutSafely(context, it) } }
            val snapshot = beforeRecord
            val session = authenticated
            if (snapshot != null && session != null) {
                awaitTrue("local sync work settled before final cloud verification", 30_000) {
                    WorkManager.getInstance(context).getWorkInfosForUniqueWork(YamanSync.workName(session.userId))
                        .get(10, TimeUnit.SECONDS).all { it.state.isFinished }
                }
                val after = remoteSyncRecord(session)
                    ?: throw AssertionError("Existing sync row disappeared during final no-write verification")
                assertEquals("Cloud updated_at changed during the test", snapshot.optString("updated_at"), after.optString("updated_at"))
                assertEquals("Cloud schema_version changed during the test", snapshot.optInt("schema_version"), after.optInt("schema_version"))
                assertTrue("Cloud payload changed during the test", SyncMerge.equivalent(snapshot.getJSONObject("payload"), after.getJSONObject("payload")))
            }
        }
    }

    @Test(timeout = 300_000L)
    fun signupLoginSyncRestoreAndSwitchAccounts() {
        assumeTrue("Opt-in only: pass -e includeAccountSyncE2E true to am instrument",
            InstrumentationRegistry.getArguments().getString("includeAccountSyncE2E") == "true")
        assumeTrue("Destructive account-sync integration test must run on an emulator",
            android.os.Build.MODEL.contains("Android SDK", ignoreCase = true) ||
                android.os.Build.FINGERPRINT.contains("generic", ignoreCase = true) ||
                android.os.Build.PRODUCT.contains("sdk", ignoreCase = true))
        val context = ApplicationProvider.getApplicationContext<Context>()
        val suffix = UUID.randomUUID().toString().replace("-", "").take(16)
        val password = "Yaman-test-${UUID.randomUUID()}-Aa9!"
        val emailA = "yaman-e2e-a-$suffix@example.com"
        val emailB = "yaman-e2e-b-$suffix@example.com"
        val store = SessionStore(context)
        val prefs = context.getSharedPreferences("yaman_prefs", Context.MODE_PRIVATE)
        val localShortcuts = context.getSharedPreferences("yaman_letter_shortcuts_local_v1", Context.MODE_PRIVATE)
        val syncState = context.getSharedPreferences("yaman_sync_state", Context.MODE_PRIVATE)
        val users = mutableListOf<String>()
        try {
            // This test is opt-in and emulator-only; reset only this app's disposable test state.
            runCatching { store.read()?.let { YamanSync.signOutSafely(context, it) } }
            runCatching { store.clear() }
            runCatching { prefs.edit().clear().commit() }
            runCatching { localShortcuts.edit().clear().commit() }
            runCatching { syncState.edit().clear().commit() }
            Log.i(TAG, "Disposable test accounts: $emailA, $emailB")
            launchAccount()
            val sessionA = awaitWithHeartbeat("signup and automatic initial upload A") {
                signUp(emailA, password)
                val session = await("signup A session", 30_000) { store.read()?.takeIf { it.email == emailA } }
                users += session.userId
                Log.i(TAG, "Disposable account UUID A=${session.userId}")
                await("automatic signup upload A", 75_000) { remotePayload(session) }
                session
            }
            assertRapidChangesAreCoalesced(context, prefs, sessionA.userId)
            seedProfile(prefs, localShortcuts, height = 57, marker = "account-A")
            val keyStore = TranslationApiKeyStore(context)
            val previousKeyId = keyStore.summaries().firstOrNull { it.selected }?.id
            val accountAKeyId = keyStore.addVerifiedKey("PRIVATE-API-account-A")
            YamanSync.onLocalDataChanged(context)
            val cloudA = awaitWithHeartbeat("automatic settings update A") {
                await("background PATCH A", 75_000) { remotePayload(sessionA)?.takeIf { it.optInt("key_height", -1) == 57 } }
            }
            assertProfile(cloudA, "account-A", 57)
            assertExcluded(cloudA)
            keyStore.delete(accountAKeyId)
            previousKeyId?.let(keyStore::select)
            heartbeatTwice()
            closeAccountAndSignOut(context)

            // Same-device identity switch: the incoming account must not inherit A's local profile.
            launchAccount()
            val sessionB = awaitWithHeartbeat("signup and automatic initial upload B") {
                signUp(emailB, password)
                val session = await("signup B session", 30_000) { store.read()?.takeIf { it.email == emailB } }
                users += session.userId
                Log.i(TAG, "Disposable account UUID B=${session.userId}")
                await("automatic signup upload B", 75_000) { remotePayload(session) }
                session
            }
            assertNotEquals("Signup must create a separate identity", sessionA.userId, sessionB.userId)
            assertNotEquals("B must not inherit A's local personalization", 57, prefs.getInt("key_height", -1))
            assertRapidChangesAreCoalesced(context, prefs, sessionB.userId)
            seedProfile(prefs, localShortcuts, height = 83, marker = "account-B")
            val previousKeyIdB = keyStore.summaries().firstOrNull { it.selected }?.id
            val accountBKeyId = keyStore.addVerifiedKey("PRIVATE-API-account-B")
            YamanSync.onLocalDataChanged(context)
            val cloudB = awaitWithHeartbeat("automatic settings update B") {
                await("background PATCH B", 75_000) { remotePayload(sessionB)?.takeIf { it.optInt("key_height", -1) == 83 } }
            }
            assertProfile(cloudB, "account-B", 83)
            assertExcluded(cloudB)
            val beforeManual = checkNotNull(remoteSyncRecord(checkNotNull(store.read())))
            assertTrue("Manual-sync fixture must match the current cloud payload",
                SyncMerge.equivalent(SyncPayloadPolicy.capture(context), beforeManual.getJSONObject("payload")))
            val manualRequest = checkNotNull(YamanSync.requestManualSync(context))
            val manualWork = await("manual no-change sync completion", 90_000) {
                WorkManager.getInstance(context).getWorkInfoById(manualRequest.workId).get(5, TimeUnit.SECONDS)
                    ?.takeIf { it.state.isFinished }
            }
            assertEquals(WorkInfo.State.SUCCEEDED, manualWork.state)
            assertTrue("The manual request must be confirmed by this exact worker ID", YamanSync.manualSyncWasVerified(context, manualRequest))
            assertEquals("متزامن", YamanSync.status(context))
            val afterManual = checkNotNull(remoteSyncRecord(checkNotNull(store.read())))
            assertEquals("No-change manual sync must not write to the cloud", beforeManual.optString("updated_at"), afterManual.optString("updated_at"))
            assertTrue(SyncMerge.equivalent(beforeManual.getJSONObject("payload"), afterManual.getJSONObject("payload")))
            keyStore.delete(accountBKeyId)
            previousKeyIdB?.let(keyStore::select)
            assertNotNull("B should read its own row", remotePayload(sessionB))
            assertNull("RLS must hide A's row from B", remotePayload(sessionB, sessionA.userId))
            heartbeatTwice()
            closeAccountAndSignOut(context)

            // Fresh-device profile: discard local account data/state before restoring A from cloud.
            localShortcuts.edit().clear().commit()
            prefs.edit().clear().commit()
            syncState.edit().clear().commit()
            store.clear()
            launchAccount()
            val reloginA = awaitWithHeartbeat("login and automatic restore A") {
                logIn(emailA, password)
                val session = await("login A session", 30_000) { store.read()?.takeIf { it.email == emailA } }
                assertEquals(sessionA.userId, session.userId)
                awaitTrue("cloud restore A", 75_000) { profileRestored(prefs, localShortcuts, "account-A", 57) }
                session
            }
            heartbeatTwice()

            // Another same-device switch restores B's independent snapshot.
            closeAccountAndSignOut(context)
            launchAccount()
            val reloginB = awaitWithHeartbeat("login and automatic restore B") {
                logIn(emailB, password)
                val session = await("login B session", 30_000) { store.read()?.takeIf { it.email == emailB } }
                assertEquals(sessionB.userId, session.userId)
                awaitTrue("same-device switch restore B", 75_000) { profileRestored(prefs, localShortcuts, "account-B", 83) }
                session
            }
            heartbeatTwice()
        } finally {
            runCatching { store.read()?.let { YamanSync.signOutSafely(context, it) } }
            runCatching { store.clear() }
            runCatching { prefs.edit().clear().commit() }
            runCatching { localShortcuts.edit().clear().commit() }
            runCatching { context.getSharedPreferences("yaman_sync_state", Context.MODE_PRIVATE).edit().clear().commit() }
            // UUIDs only: never emit passwords, access tokens, or refresh tokens.
            Log.i(TAG, "Disposable Supabase auth UUIDs to remove: ${users.joinToString(",")}")
        }
    }

    private fun seedProfile(prefs: android.content.SharedPreferences, shortcuts: android.content.SharedPreferences, height: Int, marker: String) {
        prefs.edit()
            .putInt("key_height", height)
            .putInt("font_size", if (height == 57) 19 else 23)
            .putBoolean("learn_words", height == 57)
            .putString("learned_words_en", "{\"${marker}-word\":4}")
            .putString("learned_next_words_en", "{\"${marker}-context\":{\"${marker}-next\":3}}")
            .putString("clipboard_history", "[{\"text\":\"PRIVATE-$marker\"}]")
            .putString("access_token", "NEVER-SYNC-$marker")
            .commit()
        shortcuts.edit().clear().putString("shortcut_$marker", "expanded-$marker").commit()
    }

    private fun assertRapidChangesAreCoalesced(context: Context, prefs: android.content.SharedPreferences, uid: String) {
        repeat(8) { index ->
            prefs.edit().putInt("key_height", 40 + index).commit()
            YamanSync.onLocalDataChanged(context)
        }
        val active = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(YamanSync.workName(uid)).get(10, TimeUnit.SECONDS)
            .count { !it.state.isFinished }
        assertTrue("Rapid preference edits must coalesce to at most one active sync work item, found $active", active <= 1)
    }

    private fun assertProfile(payload: JSONObject, marker: String, height: Int) {
        assertEquals(height, payload.optInt("key_height", -1))
        assertEquals(if (height == 57) 19 else 23, payload.optInt("font_size", -1))
        assertEquals(height == 57, payload.optBoolean("learn_words", false))
        assertTrue("Learning data should be uploaded", payload.optString("learned_words_en").contains("${marker}-word"))
        assertTrue("Next-word learning data should be uploaded", payload.optString("learned_next_words_en").contains("${marker}-next"))
        assertEquals("expanded-$marker", payload.optJSONObject("_letter_shortcuts_v1")?.optString("shortcut_$marker"))
    }

    private fun assertExcluded(payload: JSONObject) {
        assertTrue("clipboard/private preference leaked", !payload.toString().contains("PRIVATE-"))
        assertTrue("token preference leaked", !payload.toString().contains("NEVER-SYNC-"))
        assertTrue("password/token-like field leaked", !payload.has("access_token") && !payload.has("refresh_token") && !payload.has("password"))
    }

    private fun profileRestored(prefs: android.content.SharedPreferences, shortcuts: android.content.SharedPreferences, marker: String, height: Int): Boolean =
        prefs.getInt("key_height", -1) == height && prefs.getInt("font_size", -1) == (if (height == 57) 19 else 23) &&
            prefs.getBoolean("learn_words", false) == (height == 57) &&
            prefs.getString("learned_words_en", "").orEmpty().contains("${marker}-word") &&
            prefs.getString("learned_next_words_en", "").orEmpty().contains("${marker}-next") &&
            shortcuts.getString("shortcut_$marker", null) == "expanded-$marker"

    private fun launchAccount() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent(context, AccountActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        ActivityScenario.launch<AccountActivity>(intent).use { it.onActivity { activity -> check(activity.window.decorView != null) } }
    }

    private fun signUp(email: String, password: String) = submit(email, password, true)
    private fun logIn(email: String, password: String) = submit(email, password, false)

    private fun submit(email: String, password: String, signup: Boolean) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent(context, AccountActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val scenario = ActivityScenario.launch<AccountActivity>(intent)
        try {
            awaitTrue("account form ready", 15_000) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = findViews(activity.window.decorView, Button::class.java)
                        .any { it.text.toString() == "إنشاء حساب" && it.isEnabled }
                }
                ready
            }
            scenario.onActivity { activity ->
                val fields = findViews(activity.window.decorView, EditText::class.java)
                val mailField = fields.firstOrNull { it.hint?.toString() == "البريد الإلكتروني" } ?: fields.getOrNull(0) ?: error("Account email input not found")
                val passField = fields.firstOrNull { it.hint?.toString() == "كلمة المرور" } ?: fields.getOrNull(1) ?: error("Account password input not found")
                val buttons = findViews(activity.window.decorView, Button::class.java)
                val mode = buttons.firstOrNull { it.text.toString() == "إنشاء حساب" } ?: error("Signup mode toggle not found")
                if (signup) {
                    mode.performClick()
                    check(mode.text.toString() == "لدي حساب — تسجيل الدخول") { "Signup mode toggle did not change to login mode" }
                }
                mailField.setText(email)
                passField.setText(password)
                val currentButtons = findViews(activity.window.decorView, Button::class.java)
                val submit = currentButtons.firstOrNull { it.text.toString() == if (signup) "إنشاء حساب" else "تسجيل الدخول" }
                    ?: error("Account submit button not found in requested mode")
                submit.performClick()
            }
            // Do not retain/use ActivityScenario after the successful auth finish; wait on durable auth state.
            await("authentication session", 30_000) { SessionStore(context).read()?.takeIf { it.email == email } }
        } finally {
            runCatching { scenario.close() } // Activity may already have finished after successful login/signup.
        }
    }

    private fun heartbeatTwice() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent(context, AccountActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<AccountActivity>(intent).use { scenario ->
            repeat(2) {
                val started = SystemClock.elapsedRealtime()
                scenario.onActivity { activity -> check(activity.window.decorView.isShown) { "Account UI heartbeat view not shown" } }
                assertTrue("Main-thread UI heartbeat exceeded responsiveness bound", SystemClock.elapsedRealtime() - started < 2_000)
            }
        }
    }

    /** Probe the target app's main thread while actual background sync/restore is in flight. */
    private fun <T> awaitWithHeartbeat(label: String, action: () -> T): T {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val stopped = java.util.concurrent.atomic.AtomicBoolean(false)
        val beats = java.util.concurrent.atomic.AtomicInteger(0)
        val maxLatencyMs = java.util.concurrent.atomic.AtomicLong(0)
        val monitor = Thread {
            while (!stopped.get()) {
                val started = SystemClock.elapsedRealtime()
                instrumentation.runOnMainSync { beats.incrementAndGet() }
                val latency = SystemClock.elapsedRealtime() - started
                maxLatencyMs.accumulateAndGet(latency) { a, b -> maxOf(a, b) }
                SystemClock.sleep(100)
            }
        }.apply { name = "yaman-sync-ui-heartbeat"; isDaemon = true }
        monitor.start()
        val result: T
        try {
            result = action()
        } finally {
            stopped.set(true)
            monitor.join(3_000)
        }
        assertTrue("$label: expected two UI heartbeats during background work, observed ${beats.get()}", beats.get() >= 2)
        assertTrue("$label: main-thread heartbeat exceeded the 5-second stall limit (${maxLatencyMs.get()}ms)", maxLatencyMs.get() < 5_000)
        Log.i(TAG, "$label: UI heartbeats=${beats.get()}, max latency=${maxLatencyMs.get()}ms")
        return result
    }

    private fun closeAccountAndSignOut(context: Context) {
        val session = SessionStore(context).read() ?: error("Expected signed-in session")
        check(YamanSync.signOutSafely(context, session)) { "Safe sign-out failed" }
        SessionStore(context).clear()
    }

    private fun remotePayload(session: YamanSession, requestedUid: String = session.userId): JSONObject? {
        return remoteSyncRecord(session, requestedUid)?.getJSONObject("payload")
    }

    private fun remoteSyncRecord(session: YamanSession, requestedUid: String = session.userId): JSONObject? {
        val url = java.net.URL(YamanConfig.PROJECT_URL.trimEnd('/') + "/rest/v1/yaman_keyboard_sync?user_id=eq." +
            java.net.URLEncoder.encode(requestedUid, "UTF-8") + "&select=user_id,schema_version,payload,updated_at")
        val connection = url.openConnection() as java.net.HttpURLConnection
        return try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("apikey", YamanConfig.PUBLISHABLE_KEY)
            connection.setRequestProperty("Authorization", "Bearer ${session.accessToken}")
            if (connection.responseCode !in 200..299) error("Sync read failed with HTTP ${connection.responseCode}")
            val array = org.json.JSONArray(connection.inputStream.bufferedReader().use { it.readText() })
            if (array.length() == 0) null else array.getJSONObject(0)
        } finally { connection.disconnect() }
    }

    private fun <T : View> findViews(root: View, type: Class<T>): List<T> {
        val result = mutableListOf<T>()
        fun visit(view: View) {
            if (type.isInstance(view)) result += type.cast(view)
            if (view is android.view.ViewGroup) for (i in 0 until view.childCount) visit(view.getChildAt(i))
        }
        visit(root)
        return result
    }

    /** Generic await intentionally accepts any non-null result; use awaitTrue for Boolean assertions. */
    private fun <T : Any> await(label: String, timeoutMs: Long, probe: () -> T?): T {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        var lastError: Throwable? = null
        while (SystemClock.elapsedRealtime() < deadline) {
            try { probe()?.let { return it } } catch (error: Throwable) { lastError = error }
            SystemClock.sleep(250)
        }
        throw AssertionError("Timed out waiting for $label", lastError)
    }

    private fun awaitTrue(label: String, timeoutMs: Long, predicate: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        var lastError: Throwable? = null
        while (SystemClock.elapsedRealtime() < deadline) {
            try { if (predicate()) return } catch (error: Throwable) { lastError = error }
            SystemClock.sleep(250)
        }
        throw AssertionError("Timed out waiting for true predicate: $label", lastError)
    }

    companion object { private const val TAG = "YamanSyncE2E" }
}
