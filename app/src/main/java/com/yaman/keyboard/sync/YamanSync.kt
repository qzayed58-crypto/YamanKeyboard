package com.yaman.keyboard.sync

import android.content.Context
import androidx.work.*
import com.yaman.keyboard.ime.ArabicWordExclusionPolicyProvider
import com.yaman.keyboard.ime.ChinesePinyinLearningData
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** Allowlist only. Clipboard, credentials, tokens and translation API keys are deliberately excluded. */
internal object SyncPayloadPolicy {
    const val VERSION = 1
    val settingKeys = setOf("key_height", "key_gap", "font_size", "font_weight", "theme", "default_language",
        "enabled_keyboard_languages", "app_language", "learn_words", "seven_suggestions", "toolbar_order",
        "long_press_space_action", "long_press_enter_action", "long_press_backspace_action",
        "long_press_space_speed", "long_press_enter_speed", "long_press_backspace_speed",
        "translate_target", "recent_translate_targets", "recent_emojis", "quran_history",
        "suppressed_suggestions")
    val learningKeys = buildSet {
        listOf("en", "ar").forEach { lang ->
            add("learned_words_$lang"); add("learned_next_words_$lang"); add("learned_recent_next_words_$lang")
            add("learned_emoji_contexts_$lang")
        }
        add("learned_chinese_pinyin")
        add("arabic_dialect_profile"); add("favorite_arabic_dialect_phrases")
    }
    const val SHORTCUTS_KEY = "_letter_shortcuts_v1"
    val keys = settingKeys + learningKeys + SHORTCUTS_KEY

    fun capture(context: Context): JSONObject {
        ArabicWordExclusionPolicyProvider.ensureLoaded(context.applicationContext)
        val prefs = context.getSharedPreferences("yaman_prefs", Context.MODE_PRIVATE).all
        val output = JSONObject()
        keys.forEach { key -> prefs[key]?.let { value ->
            when (value) {
                is String -> output.put(key, value)
                is Boolean, is Int, is Long, is Float -> output.put(key, value)
                is Set<*> -> if (value.size <= 200 && value.all { it is String && it.length <= 512 }) output.put(key, JSONArray(value.filterIsInstance<String>().sorted()))
            }
        } }
        val shortcuts = context.getSharedPreferences("yaman_letter_shortcuts_local_v1", Context.MODE_PRIVATE).all
        val shortcutJson = JSONObject()
        shortcuts.toSortedMap().forEach { (key, value) -> if (value is String) shortcutJson.put(key, value) }
        output.put(SHORTCUTS_KEY, shortcutJson)
        return sanitize(output)
    }

    internal fun captureMap(values: Map<String, *>): JSONObject {
        val out = JSONObject()
        keys.forEach { key -> values[key]?.let { value -> when (value) {
            is String, is Boolean, is Int, is Long, is Float -> out.put(key, value)
            is Set<*> -> if (value.size <= 200 && value.all { it is String && it.length <= 512 }) out.put(key, JSONArray(value.filterIsInstance<String>().sorted()))
        } } }
        return sanitize(out)
    }

    /** Strip excluded terms from learning payloads without touching unrelated preferences. */
    internal fun sanitize(payload: JSONObject): JSONObject {
        val output = JSONObject(payload.toString())
        learningKeys.forEach { key ->
            if (!output.has(key)) return@forEach
            val safeValue = sanitizeLearningValue(output.opt(key))
            if (safeValue == null) output.remove(key) else output.put(key, safeValue)
        }
        return output
    }

    /** True when a fetched cloud snapshot contains excluded learning data; never implies deletion. */
    internal fun hasExcludedLearningData(payload: JSONObject): Boolean =
        !SyncMerge.equivalent(payload, sanitize(payload))

    private fun sanitizeLearningValue(value: Any?): Any? = when (value) {
        is JSONObject -> sanitizeLearningObject(value)
        is JSONArray -> sanitizeLearningArray(value)
        is String -> sanitizeLearningText(value)
        else -> value
    }

    private fun sanitizeLearningText(text: String): Any? {
        val trimmed = text.trim()
        if (trimmed.startsWith("{")) {
            runCatching { sanitizeLearningObject(JSONObject(trimmed)).toString() }.getOrNull()?.let { return it }
        }
        if (trimmed.startsWith("[")) {
            runCatching { sanitizeLearningArray(JSONArray(trimmed)).toString() }.getOrNull()?.let { return it }
        }
        return text.takeUnless { ArabicWordExclusionPolicyProvider.current().containsBlockedWord(it) }
    }

    private fun sanitizeLearningObject(source: JSONObject): JSONObject {
        val output = JSONObject()
        val keys = source.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (ArabicWordExclusionPolicyProvider.current().containsBlockedWord(key)) continue
            val safeValue = sanitizeLearningValue(source.opt(key)) ?: continue
            output.put(key, safeValue)
        }
        return output
    }

    private fun sanitizeLearningArray(source: JSONArray): JSONArray {
        val output = JSONArray()
        for (index in 0 until source.length()) {
            val safeValue = sanitizeLearningValue(source.opt(index)) ?: continue
            output.put(safeValue)
        }
        return output
    }

    fun install(context: Context, json: JSONObject) {
        ArabicWordExclusionPolicyProvider.ensureLoaded(context.applicationContext)
        val safeJson = sanitize(json)
        val editor = context.getSharedPreferences("yaman_prefs", Context.MODE_PRIVATE).edit()
        // A cloud snapshot is authoritative: absent allowlisted keys represent deletions. Leave all
        // unrelated/private preferences untouched.
        keys.filter { it != SHORTCUTS_KEY }.forEach { key -> if (!safeJson.has(key)) editor.remove(key) }
        keys.forEach { key ->
            if (!safeJson.has(key)) return@forEach
            when (key) {
                "learn_words", "seven_suggestions" -> editor.putBoolean(key, safeJson.optBoolean(key))
                "key_height", "key_gap", "font_size", "font_weight",
                "long_press_space_speed", "long_press_enter_speed", "long_press_backspace_speed" ->
                    if (safeJson.opt(key) is Number) editor.putInt(key, safeJson.getInt(key))
                "enabled_keyboard_languages", "toolbar_order", "recent_translate_targets", "suppressed_suggestions" -> {
                    val arr = safeJson.optJSONArray(key)
                    if (arr != null && arr.length() <= 200) editor.putStringSet(key, (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { x -> x.length <= 512 } }.toSet())
                    else if (safeJson.opt(key) is String) editor.putString(key, safeJson.getString(key))
                }
                else -> if (safeJson.opt(key) is String) editor.putString(key, safeJson.getString(key))
            }
        }
        check(editor.commit()) { "Could not persist restored sync data" }
        val src = safeJson.optJSONObject(SHORTCUTS_KEY) ?: JSONObject()
        val target = context.getSharedPreferences("yaman_letter_shortcuts_local_v1", Context.MODE_PRIVATE).edit().clear()
        val it = src.keys(); while (it.hasNext()) { val k = it.next(); if (src.opt(k) is String) target.putString(k, src.getString(k)) }
        check(target.commit()) { "Could not persist restored shortcuts" }
    }
}

/** Conservative merge helper: retain remote settings and surface competing local values. */
internal object SyncMerge {
    fun equivalent(a: JSONObject, b: JSONObject): Boolean = canonical(a) == canonical(b)
    private fun canonical(j: JSONObject): String {
        val keys = j.keys().asSequence().toList().sorted()
        return keys.joinToString(prefix="{", postfix="}") { k -> JSONObject.quote(k)+":"+canonicalValue(j.opt(k)) }
    }
    private fun canonicalValue(v: Any?): String = when(v) {
        is JSONObject -> canonical(v)
        is JSONArray -> (0 until v.length()).joinToString(prefix="[", postfix="]") { canonicalValue(v.opt(it)) }
        else -> JSONObject().put("v", v).toString().let { it.substring(5, it.length - 1) }
    }
    fun merge(local: JSONObject, remote: JSONObject): JSONObject {
        val safeLocal = SyncPayloadPolicy.sanitize(local)
        val safeRemote = SyncPayloadPolicy.sanitize(remote)
        val result = JSONObject(safeRemote.toString())
        val conflicts = JSONObject()
        SyncPayloadPolicy.settingKeys.forEach { key ->
            if (safeLocal.has(key) && safeRemote.has(key) && safeLocal.opt(key) != safeRemote.opt(key))
                conflicts.put(key, JSONObject().put("local", safeLocal.opt(key)).put("remote", safeRemote.opt(key)))
        }
        val localShortcuts = safeLocal.optJSONObject(SyncPayloadPolicy.SHORTCUTS_KEY)
        val remoteShortcuts = safeRemote.optJSONObject(SyncPayloadPolicy.SHORTCUTS_KEY)
        if (localShortcuts != null && remoteShortcuts != null && !equivalent(localShortcuts, remoteShortcuts))
            conflicts.put(SyncPayloadPolicy.SHORTCUTS_KEY, JSONObject().put("local", localShortcuts).put("remote", remoteShortcuts))
        SyncPayloadPolicy.learningKeys.forEach { key ->
            val l = safeLocal.optString(key, ""); val r = safeRemote.optString(key, "")
            if (l.isNotEmpty() && r.isNotEmpty()) {
                val left = runCatching { JSONObject(l) }.getOrNull(); val right = runCatching { JSONObject(r) }.getOrNull()
                if (left != null && right != null) {
                    val merged = if (key == "learned_chinese_pinyin") mergeChinesePinyinLearning(left, right) else mergeCounts(left, right)
                    result.put(key, merged.toString())
                }
            } else if (l.isNotEmpty()) result.put(key, l)
        }
        if (conflicts.length() > 0) result.put("_settings_conflict", conflicts)
        return result
    }
    private fun mergeCounts(local: JSONObject, remote: JSONObject): JSONObject {
        val out = JSONObject(remote.toString()); val keys = local.keys()
        while (keys.hasNext()) {
            val k = keys.next(); val a = local.opt(k); val b = remote.opt(k)
            when {
                a is Number && b is Number -> out.put(k, maxOf(a.toDouble(), b.toDouble()))
                a is JSONObject && b is JSONObject -> out.put(k, JSONObject().put("v", mergeCounts(a, b)).toString().let { it.substring(5, it.length - 1) })
                !remote.has(k) -> out.put(k, a)
            }
        }
        return out
    }
    private fun mergeStructuredCounts(local: JSONObject, remote: JSONObject): JSONObject {
        val out = JSONObject(remote.toString()); val keys = local.keys()
        while (keys.hasNext()) {
            val k = keys.next(); val a = local.opt(k); val b = remote.opt(k)
            when {
                a is Number && b is Number -> out.put(k, maxOf(a.toDouble(), b.toDouble()))
                a is JSONObject && b is JSONObject -> out.put(k, mergeStructuredCounts(a, b))
                !remote.has(k) -> out.put(k, a)
            }
        }
        return out
    }
    private fun mergeChinesePinyinLearning(local: JSONObject, remote: JSONObject): JSONObject {
        fun clearedAt(value: JSONObject): Long {
            val number = (value.opt("clearedAt") as? Number)?.toDouble() ?: return 0L
            return if (number.isFinite() && number >= 0 && number % 1.0 == 0.0) number.toLong() else 0L
        }
        val localClear = clearedAt(local)
        val remoteClear = clearedAt(remote)
        val combined = when {
            localClear > remoteClear -> JSONObject(local.toString())
            remoteClear > localClear -> JSONObject(remote.toString())
            else -> mergeStructuredCounts(local, remote)
        }
        val normalized = ChinesePinyinLearningData()
        normalized.load(combined.toString())
        return JSONObject(normalized.serialize())
    }

    /** Apply cloud values while retaining allowlisted edits made after the worker's snapshot. */
    fun preserveChangesSince(snapshot: JSONObject, current: JSONObject, cloud: JSONObject): JSONObject {
        val safeSnapshot = SyncPayloadPolicy.sanitize(snapshot)
        val safeCurrent = SyncPayloadPolicy.sanitize(current)
        val result = SyncPayloadPolicy.sanitize(cloud)
        (SyncPayloadPolicy.keys - SyncPayloadPolicy.SHORTCUTS_KEY).forEach { key ->
            if (safeSnapshot.has(key) != safeCurrent.has(key) || (safeSnapshot.has(key) && !equivalentValue(safeSnapshot.opt(key), safeCurrent.opt(key)))) {
                if (safeCurrent.has(key)) result.put(key, safeCurrent.opt(key)) else result.remove(key)
            }
        }
        val oldShortcuts = safeSnapshot.optJSONObject(SyncPayloadPolicy.SHORTCUTS_KEY) ?: JSONObject()
        val nowShortcuts = safeCurrent.optJSONObject(SyncPayloadPolicy.SHORTCUTS_KEY) ?: JSONObject()
        if (!equivalent(oldShortcuts, nowShortcuts)) result.put(SyncPayloadPolicy.SHORTCUTS_KEY, nowShortcuts)
        return SyncPayloadPolicy.sanitize(result)
    }
    private fun equivalentValue(a: Any?, b: Any?): Boolean = canonicalValue(a) == canonicalValue(b)
}

/** Called after local preference mutation. Restore integrations may register a listener for refresh. */
object YamanSync {
    const val UNAVAILABLE_STATUS = "المزامنة غير متاحة حالياً؛ تُنفذ مزامنة الإعدادات والتعلّم في الخلفية دون بيانات الحافظة أو المفاتيح السرية."
    private const val PREFS = "yaman_sync_state"
    internal const val CONFLICT_LOCAL = "conflict_local"
    internal const val CONFLICT_REMOTE = "conflict_remote"
    internal const val CONFLICT_UID = "conflict_uid"
    internal fun sameSessionOwner(expected: YamanSession, current: YamanSession?): Boolean =
        current != null && current.userId == expected.userId
    /** Testable ownership predicate; callers evaluate it while holding identityLock. */
    internal fun workerWriteAllowed(expected: YamanSession, current: YamanSession?, ownerUid: String?, uid: String): Boolean =
        current != null && current.userId == expected.userId && current.accessToken == expected.accessToken &&
            current.refreshToken == expected.refreshToken && expected.userId == uid && ownerUid == uid
    /** Process-wide gate for every sync-owned local snapshot/install/identity transition. */
    internal val identityLock = Any()
    @Volatile private var restoreListener: ((Context) -> Unit)? = null

    internal data class ManualSyncRequest(val userId: String, val workId: java.util.UUID)

    fun onRestoreApplied(listener: ((Context) -> Unit)?) { restoreListener = listener }
    internal fun notifyRestore(context: Context) { restoreListener?.invoke(context.applicationContext) }

    /** Atomically assign local personalization and install a new session; call off the UI thread. */
    fun installSessionSafely(context: Context, session: YamanSession): Boolean {
        val app = context.applicationContext
        val store = SessionStore(app)
        val installed = synchronized(identityLock) {
            if (store.read() != null) return@synchronized false
            // Switch before publishing the identity. Existing owner data is durably snapshotted first.
            switchLocalOwner(app, session.userId)
            if (!store.installIfAbsent(session)) return@synchronized false
            notifyRestore(app)
            true
        }
        if (installed) onSignedIn(app)
        return installed
    }

    /** Clear only the exact signed-in session while excluding sync snapshots and installs. */
    fun signOutSafely(context: Context, expectedSession: YamanSession): Boolean = synchronized(identityLock) {
        val app = context.applicationContext
        val store = SessionStore(app)
        // Access/refresh tokens rotate during background refresh. The user identity, not a
        // particular token generation, is the logout authority.
        if (!sameSessionOwner(expectedSession, store.read())) return@synchronized false
        signOut(app)
        if (!sameSessionOwner(expectedSession, store.read())) return@synchronized false
        store.clear()
        notifyRestore(app)
        true
    }

    fun onSignedIn(context: Context) {
        schedule(context)
        val app = context.applicationContext
        val session = SessionStore(app).read() ?: return
        val request = PeriodicWorkRequestBuilder<YamanSyncWorker>(15, TimeUnit.MINUTES)
            .setInputData(workDataOf("uid" to session.userId))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork("yaman-sync-periodic-${session.userId}", ExistingPeriodicWorkPolicy.KEEP, request)
    }
    fun schedule(context: Context) {
        val app = context.applicationContext
        val session = SessionStore(app).read() ?: return
        val request = OneTimeWorkRequestBuilder<YamanSyncWorker>()
            .setInputData(workDataOf("uid" to session.userId))
            // Preference listeners can fire for every learned keystroke. Debounce and replace
            // pending work rather than building an unbounded APPEND_OR_REPLACE chain; the worker
            // captures the latest local snapshot and still uses updated_at for conditional writes.
            .setInitialDelay(2, TimeUnit.SECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        WorkManager.getInstance(app).enqueueUniqueWork(workName(session.userId), ExistingWorkPolicy.REPLACE, request)
    }
    /** Queue an immediate authenticated server check after any already-running sync; never debounce it. */
    internal fun requestManualSync(context: Context): ManualSyncRequest? {
        val app = context.applicationContext
        val session = SessionStore(app).read() ?: return null
        val requestId = java.util.UUID.randomUUID()
        val request = OneTimeWorkRequestBuilder<YamanSyncWorker>()
            .setId(requestId)
            .setInputData(workDataOf("uid" to session.userId, "manual_work_id" to requestId.toString()))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(app)
            .enqueueUniqueWork(workName(session.userId), ExistingWorkPolicy.APPEND_OR_REPLACE, request)
            .result.get(10, TimeUnit.SECONDS)
        return ManualSyncRequest(session.userId, request.id)
    }
    internal fun manualSyncWasVerified(context: Context, request: ManualSyncRequest): Boolean =
        state(context.applicationContext).getString("manual_verified_work_${request.userId}", null) == request.workId.toString()
    fun onLocalDataChanged(context: Context) = schedule(context)
    fun signOut(context: Context) = synchronized(identityLock) {
        val app = context.applicationContext
        val signingOutUid = SessionStore(app).read()?.userId
        SessionStore(app).read()?.let {
            WorkManager.getInstance(app).cancelUniqueWork(workName(it.userId))
            WorkManager.getInstance(app).cancelUniqueWork("yaman-sync-periodic-${it.userId}")
        }
        // Local conflict material belongs to the signed-in identity; never expose it to another account.
        val state = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (signingOutUid != null) state.edit().putString("local_owner_uid", signingOutUid).apply()
        val conflictUid = state.getString(CONFLICT_UID, null)
        if (conflictUid != null) WorkManager.getInstance(app).cancelUniqueWork(workName(conflictUid))
        state.edit().remove(CONFLICT_LOCAL).remove(CONFLICT_REMOTE).remove(CONFLICT_UID).commit()
    }
    fun status(context: Context): String {
        val uid = SessionStore(context.applicationContext).read()?.userId ?: return "غير مسجل الدخول"
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (p.getString(CONFLICT_UID, null) == uid && p.contains(CONFLICT_LOCAL)) return "يوجد تعارض مزامنة يتطلب اختيار البيانات المحلية أو السحابية"
        return p.getString("status_$uid", "لم تبدأ المزامنة") ?: "لم تبدأ المزامنة"
    }
    fun hasPendingConflict(context: Context): Boolean {
        val uid = SessionStore(context.applicationContext).read()?.userId ?: return false
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return p.getString(CONFLICT_UID, null) == uid && p.contains(CONFLICT_LOCAL)
    }
    /** Explicit user choice: local uploads only against observed remote version; cloud applies locally. */
    fun resolveConflict(context: Context, preferCloud: Boolean) {
        val app = context.applicationContext
        val uid = SessionStore(app).read()?.userId ?: return
        val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (p.getString(CONFLICT_UID, null) != uid) return
        if (preferCloud) {
            val remote = p.getString(CONFLICT_REMOTE, null) ?: return
            val observedLocal = p.getString(CONFLICT_LOCAL, null) ?: return
            // Keep the conflict intact if local edits happened after it was presented.
            if (!SyncMerge.equivalent(SyncPayloadPolicy.capture(app), JSONObject(observedLocal))) return
            synchronized(identityLock) { if (SessionStore(app).read()?.userId != uid || p.getString(CONFLICT_UID, null) != uid) return; SyncPayloadPolicy.install(app, JSONObject(remote)) }
            notifyRestore(app)
        } else p.edit().putBoolean("prefer_local_$uid", true).apply()
        p.edit().remove(CONFLICT_LOCAL).remove(CONFLICT_REMOTE).remove(CONFLICT_UID).apply()
        schedule(app)
    }
    internal fun workName(uid: String) = "yaman-sync-$uid"
    internal fun state(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Switches the shared keyboard store to the active UID without discarding either account's data.
     * Snapshots contain only SyncPayloadPolicy's allowlisted personalization, never auth/private state.
     * Call from a background worker (or explicitly before publishing a new login to the UI).
     */
    internal fun switchLocalOwner(context: Context, uid: String): Boolean = synchronized(identityLock) {
            val state = state(context)
            var owner = state.getString("local_owner_uid", null)
            // Finish an interrupted switch from its durable incoming snapshot before starting
            // another one; never mistake partially installed incoming preferences for the owner.
            val pending = state.getString("switch_pending_uid", null)
            if (pending != null) {
                val pendingPayload = state.getString("snapshot_$pending", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
                    ?: JSONObject()
                SyncPayloadPolicy.install(context, pendingPayload)
                check(state.edit().putString("local_owner_uid", pending).remove("switch_pending_uid").remove("snapshot_$pending").commit())
                owner = pending
            }
            if (owner == uid) return@synchronized false
            // A null owner means this device has never assigned its pre-account preferences.
            // Adopt them for the first account rather than replacing them with an empty snapshot.
            if (owner == null) { check(state.edit().putString("local_owner_uid", uid).commit()); return@synchronized false }
            if (owner != null) {
                val outgoing = SyncPayloadPolicy.capture(context)
                check(state.edit().putString("snapshot_$owner", outgoing.toString()).commit())
            }
            val incoming = state.getString("snapshot_$uid", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
                ?: JSONObject()
            check(state.edit().putString("switch_pending_uid", uid).commit())
            SyncPayloadPolicy.install(context, incoming)
            // Keep the incoming snapshot until the pending marker is cleared. On any crash,
            // recovery can replay it rather than accepting partially-installed settings.
            check(state.edit().putString("local_owner_uid", uid).remove("switch_pending_uid").remove("snapshot_$uid").commit())
            return@synchronized true
    }
}

class YamanSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext
        val store = SessionStore(app)
        val initial = store.read() ?: return Result.success()
        val uid = inputData.getString("uid") ?: return Result.success()
        if (initial.userId != uid) return Result.success()
        val state = YamanSync.state(app)
        val switched = synchronized(YamanSync.identityLock) {
            if (!isCurrent(store, initial)) return Result.success()
            val owner = state.getString("local_owner_uid", null)
            when {
                owner == uid -> false
                owner == null -> {
                    // First use: preserve the existing device's local settings as this account's data.
                    check(state.edit().putString("local_owner_uid", uid).commit())
                    false
                }
                else -> YamanSync.switchLocalOwner(app, uid)
            }
        }
        if (switched) YamanSync.notifyRestore(app)
        var activeSession = initial
        if (YamanConfig.PROJECT_URL.isBlank() || YamanConfig.PUBLISHABLE_KEY.isBlank()) {
            writeOwnedState(store, activeSession, state, uid) { it.putString("status_$uid", "إعداد المزامنة غير مكتمل") }
            return Result.failure()
        }
        return try {
            writeOwnedState(store, activeSession, state, uid) { it.putString("status_$uid", "جاري المزامنة") }
            val refreshed = refreshIfNeeded(initial)
            if (!store.replaceIfUnchanged(initial, refreshed)) return Result.success()
            activeSession = refreshed
            val remote = fetch(refreshed)
            if (!isCurrent(store, refreshed)) return Result.success()
            val local = synchronized(YamanSync.identityLock) {
                if (!isCurrent(store, refreshed) || state.getString("local_owner_uid", null) != uid) return Result.success()
                SyncPayloadPolicy.capture(app)
            }
            if (remote == null) {
                try { insert(refreshed, SyncPayloadPolicy.sanitize(local)) }
                catch (e: HttpStatus) { if (e.code == 409) return Result.retry() else throw e }
                val inserted = fetch(refreshed)
                if (!isCurrent(store, refreshed)) return Result.success()
                if (inserted == null) return Result.retry()
                writeOwnedState(store, activeSession, state, uid) { it.putString("baseline_$uid", inserted.optString("updated_at"))
                    .putString("baseline_payload_$uid", SyncPayloadPolicy.sanitize(local).toString()).putString("status_$uid", "تم رفع بيانات هذا الحساب لأول مرة") }
                markManualSyncVerified(store, activeSession, state, uid)
                return Result.success()
            }
            if (remote.optInt("schema_version", -1) > SyncPayloadPolicy.VERSION) return Result.failure()
            val rawRemotePayload = remote.getJSONObject("payload")
            val remoteHasExcludedData = SyncPayloadPolicy.hasExcludedLearningData(rawRemotePayload)
            val remotePayload = SyncPayloadPolicy.sanitize(rawRemotePayload)
            val remoteVersion = remote.optString("updated_at")
            if (state.getBoolean("prefer_local_$uid", false)) {
                val expectedVersion = state.getString("conflict_version_$uid", null) ?: return Result.retry()
                val patched = patchIfVersion(refreshed, local, expectedVersion)
                if (!isCurrent(store, refreshed)) return Result.success()
                writeOwnedState(store, activeSession, state, uid) { it.remove("prefer_local_$uid").putString("baseline_$uid", patched.optString("updated_at"))
                    .putString("baseline_payload_$uid", patched.getJSONObject("payload").toString())
                    .putString("status_$uid", "تم حفظ الاختيار المحلي") }
                markManualSyncVerified(store, activeSession, state, uid)
                return Result.success()
            }
            val hasBaseline = state.getString("baseline_$uid", null) != null
            val baselineText = state.getString("baseline_payload_$uid", null)
            if (!hasBaseline || baselineText == null) {
                // Cloud is authoritative on an unowned device; never upload defaults over existing cloud data.
                if (!SyncMerge.equivalent(local, SyncPayloadPolicy.capture(app))) return Result.retry()
                synchronized(YamanSync.identityLock) { if (!isCurrent(store, refreshed) || state.getString("local_owner_uid", null) != uid) return Result.success(); val now = SyncPayloadPolicy.capture(app); SyncPayloadPolicy.install(app, SyncMerge.preserveChangesSince(local, now, remotePayload)) }
                YamanSync.notifyRestore(app)
                writeOwnedState(store, activeSession, state, uid) { it.putString("baseline_$uid", remoteVersion)
                    .putString("baseline_payload_$uid", remotePayload.toString()).putString("status_$uid", if (remoteHasExcludedData)
                        "استُعيدت البيانات المسموحة؛ توجد بيانات تعلّم قديمة في السحابة لم تُحذف ولم تُستورد" else "تمت استعادة بيانات التخصيص") }
                markManualSyncVerified(store, activeSession, state, uid)
                return Result.success()
            }
            val baseline = JSONObject(baselineText)
            when {
                SyncMerge.equivalent(local, remotePayload) -> Unit
                SyncMerge.equivalent(local, baseline) -> {
                    if (!SyncMerge.equivalent(local, SyncPayloadPolicy.capture(app))) return Result.retry()
                    synchronized(YamanSync.identityLock) { if (!isCurrent(store, refreshed) || state.getString("local_owner_uid", null) != uid) return Result.success(); val now = SyncPayloadPolicy.capture(app); SyncPayloadPolicy.install(app, SyncMerge.preserveChangesSince(local, now, remotePayload)) }; YamanSync.notifyRestore(app)
                }
                SyncMerge.equivalent(remotePayload, baseline) -> {
                    val updated = patchIfVersion(refreshed, local, remoteVersion)
                    if (!isCurrent(store, refreshed)) return Result.success()
                    writeOwnedState(store, activeSession, state, uid) { it.putString("baseline_$uid", updated.optString("updated_at")).putString("baseline_payload_$uid", updated.getJSONObject("payload").toString()) }
                    markManualSyncVerified(store, activeSession, state, uid)
                    return Result.success()
                }
                else -> {
                    val merged = SyncMerge.merge(local, remotePayload)
                    val conflicts = merged.optJSONObject("_settings_conflict")
                    if (conflicts != null && conflicts.length() > 0) {
                        writeOwnedState(store, activeSession, state, uid) { it.putString(YamanSync.CONFLICT_LOCAL, local.toString()).putString(YamanSync.CONFLICT_REMOTE, remotePayload.toString())
                            .putString(YamanSync.CONFLICT_UID, uid).putString("conflict_version_$uid", remoteVersion) }
                        markManualSyncVerified(store, activeSession, state, uid)
                        return Result.success()
                    }
                    patchIfVersion(refreshed, merged, remoteVersion)
                    if (!isCurrent(store, refreshed)) return Result.success()
                    if (!SyncMerge.equivalent(local, SyncPayloadPolicy.capture(app))) return Result.retry()
                    synchronized(YamanSync.identityLock) { if (!isCurrent(store, refreshed) || state.getString("local_owner_uid", null) != uid) return Result.success(); val now = SyncPayloadPolicy.capture(app); SyncPayloadPolicy.install(app, SyncMerge.preserveChangesSince(local, now, merged)) }; YamanSync.notifyRestore(app)
                    val updated = fetch(refreshed) ?: return Result.retry()
                    if (!isCurrent(store, refreshed)) return Result.success()
                    writeOwnedState(store, activeSession, state, uid) { it.putString("baseline_$uid", updated.optString("updated_at")).putString("baseline_payload_$uid", merged.toString()) }
                    markManualSyncVerified(store, activeSession, state, uid)
                    return Result.success()
                }
            }
            writeOwnedState(store, activeSession, state, uid) { it.putString("baseline_$uid", remoteVersion)
                .putString("baseline_payload_$uid", remotePayload.toString()).putString("status_$uid", if (remoteHasExcludedData)
                    "توقفت الكتابة لحماية بيانات تعلّم قديمة في السحابة؛ لم تُحذف ولم تُستورد" else "متزامن") }
            markManualSyncVerified(store, activeSession, state, uid)
            Result.success()
        } catch (_: BlockedRemoteLearningData) {
            writeOwnedState(store, activeSession, state, uid) { it.putString("status_$uid", "توقفت الكتابة لحماية بيانات تعلّم قديمة في السحابة؛ لم تُحذف ولم تُستورد") }
            Result.success()
        } catch (_: AuthExpired) {
            writeOwnedState(store, activeSession, state, uid) { it.putString("status_$uid", "انتهت الجلسة؛ أعد تسجيل الدخول") }; Result.failure()
        } catch (_: IdentityChanged) { Result.success() }
        catch (_: Throwable) {
            writeOwnedState(store, activeSession, state, uid) { it.putString("status_$uid", "تعذرت المزامنة مؤقتاً؛ ستُعاد المحاولة") }; Result.retry()
        }
    }

    private fun isCurrent(store: SessionStore, expected: YamanSession): Boolean = store.read()?.let {
        it.userId == expected.userId && it.accessToken == expected.accessToken && it.refreshToken == expected.refreshToken
    } == true
    private fun markManualSyncVerified(store: SessionStore, expected: YamanSession, state: android.content.SharedPreferences, uid: String) {
        val workId = inputData.getString("manual_work_id") ?: return
        writeOwnedState(store, expected, state, uid) { it.putString("manual_verified_work_$uid", workId) }
    }
    private inline fun writeOwnedState(store: SessionStore, expected: YamanSession, state: android.content.SharedPreferences, uid: String, edit: (android.content.SharedPreferences.Editor) -> Unit) {
        synchronized(YamanSync.identityLock) {
            val current = store.read()
            if (!YamanSync.workerWriteAllowed(expected, current, state.getString("local_owner_uid", null), uid)) return
            val editor = state.edit()
            edit(editor)
            editor.apply()
        }
    }
    private fun refreshIfNeeded(s: YamanSession): YamanSession {
        if (s.refreshToken.isBlank()) throw AuthExpired()
        val c = connection("/auth/v1/token?grant_type=refresh_token", null, "POST")
        return try {
            c.doOutput = true; c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(JSONObject().put("refresh_token", s.refreshToken).toString().toByteArray()) }
            val code = c.responseCode; val body = response(c)
            if (code !in 200..299) throw AuthExpired()
            val j = JSONObject(body); val uid = j.optJSONObject("user")?.optString("id") ?: s.userId
            if (uid != s.userId) throw IdentityChanged()
            YamanSession(uid, j.getString("access_token"), j.optString("refresh_token", s.refreshToken), s.email)
        } finally { c.disconnect() }
    }
    private fun fetch(s: YamanSession): JSONObject? {
        val path = "/rest/v1/yaman_keyboard_sync?user_id=eq.${enc(s.userId)}&select=user_id,schema_version,payload,updated_at"
        val c = connection(path, s, "GET")
        return try {
            val code = c.responseCode; val body = response(c)
            if (code !in 200..299) throw HttpStatus(code)
            val a = org.json.JSONArray(body); if (a.length() == 0) null else a.getJSONObject(0)
        } finally { c.disconnect() }
    }
    private fun insert(s: YamanSession, payload: JSONObject) {
        val c = connection("/rest/v1/yaman_keyboard_sync", s, "POST"); c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("Prefer", "return=minimal")
        try {
            c.outputStream.use { it.write(JSONObject().put("user_id", s.userId).put("schema_version", SyncPayloadPolicy.VERSION)
                .put("payload", SyncPayloadPolicy.sanitize(payload)).toString().toByteArray()) }
            if (c.responseCode !in 200..299) throw HttpStatus(c.responseCode)
        } finally { c.disconnect() }
    }
    private fun patchIfVersion(session: YamanSession, payload: JSONObject, version: String): JSONObject {
        val current = fetch(session) ?: throw HttpStatus(409)
        if (SyncPayloadPolicy.hasExcludedLearningData(current.optJSONObject("payload") ?: JSONObject()))
            throw BlockedRemoteLearningData()
        val path = "/rest/v1/yaman_keyboard_sync?user_id=eq.${enc(session.userId)}&updated_at=eq.${enc(version)}"
        val conn = connection(path, session, "PATCH")
        try {
            conn.doOutput = true; conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Prefer", "return=representation")
            conn.outputStream.use { it.write(JSONObject().put("schema_version", SyncPayloadPolicy.VERSION)
                .put("payload", SyncPayloadPolicy.sanitize(payload)).toString().toByteArray()) }
            val code = conn.responseCode; val body = response(conn)
            if (code !in 200..299) throw HttpStatus(code)
            if (body.isBlank() || runCatching { JSONArray(body).length() == 0 }.getOrDefault(true))
                throw HttpStatus(409) // Remote version changed; never retry as an unconditional write.
            return JSONArray(body).getJSONObject(0)
        } finally { conn.disconnect() }
    }

    private fun connection(path: String, s: YamanSession?, method: String): HttpURLConnection =
        (URL(YamanConfig.PROJECT_URL.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method; connectTimeout = 15000; readTimeout = 20000
            setRequestProperty("apikey", YamanConfig.PUBLISHABLE_KEY)
            if (s != null) setRequestProperty("Authorization", "Bearer ${s.accessToken}")
        }
    private fun response(c: HttpURLConnection): String = (if (c.responseCode in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private class AuthExpired : Exception()
    private class IdentityChanged : Exception()
    private class BlockedRemoteLearningData : Exception()
    private class HttpStatus(val code: Int) : Exception("HTTP $code")
}
