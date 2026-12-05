package com.yaman.keyboard.ime

/** Keeps a clipboard snapshot recoverable for a fixed window after Delete all. */
internal class ClipboardDeleteUndoState(
    private val retentionMillis: Long = DEFAULT_RETENTION_MILLIS,
) {
    var snapshotJson: String? = null
        private set

    var expiresAtMillis: Long = 0L
        private set

    val isPending: Boolean
        get() = snapshotJson != null

    fun begin(snapshot: String, nowMillis: Long) {
        require(snapshot.isNotBlank())
        snapshotJson = snapshot
        expiresAtMillis = nowMillis + retentionMillis
    }

    fun restorePersisted(snapshot: String?, expiresAt: Long, nowMillis: Long): Boolean {
        if (snapshot.isNullOrBlank() || expiresAt <= nowMillis) {
            clear()
            return false
        }
        snapshotJson = snapshot
        expiresAtMillis = expiresAt
        return true
    }

    fun remainingMillis(nowMillis: Long): Long =
        if (isPending) (expiresAtMillis - nowMillis).coerceAtLeast(0L) else 0L

    fun expireIfNeeded(nowMillis: Long): Boolean {
        if (!isPending || nowMillis < expiresAtMillis) return false
        clear()
        return true
    }

    fun restore(nowMillis: Long): String? {
        if (expireIfNeeded(nowMillis)) return null
        val snapshot = snapshotJson ?: return null
        clear()
        return snapshot
    }

    fun clear() {
        snapshotJson = null
        expiresAtMillis = 0L
    }

    companion object {
        const val DEFAULT_RETENTION_MILLIS: Long = 60L * 60L * 1000L
    }
}
