package com.yaman.keyboard.ime

import android.os.Handler
import android.view.inputmethod.InputConnection

/**
 * Sends one suggestion N times, each copy as its own message: type the copy, press the host's
 * Enter/Send, wait until the field has emptied, then continue with the next copy.
 * Stops (without sending more) if the host never clears the field, so a field where Enter only
 * inserts a newline is not flooded.
 */
internal class RepeatedSuggestionSender(
    private val handler: Handler,
    private val host: Host,
) {
    interface Host {
        fun inputConnection(): InputConnection?

        /** Types copy [index] (0-based) into the host field. Returns false if it could not. */
        fun commitCopy(index: Int, text: String): Boolean

        /** Presses the keyboard's Enter/Send for the current host field. */
        fun pressEnter()

        fun onFinished(done: Int, total: Int, failed: Boolean, stoppedByUser: Boolean)
    }

    private var text = ""
    private var total = 0
    private var done = 0
    private var waitedMs = 0L
    private var lengthAfterCommit = -1

    var isRunning = false
        private set

    private val sendNext = Runnable { sendNextCopy() }
    private val awaitSent = Runnable { checkSent() }

    private fun sendNextCopy() {
        if (!isRunning) return
        val ic = host.inputConnection() ?: return finish(failed = true)
        if (!host.commitCopy(done, text)) return finish(failed = true)
        lengthAfterCommit = fieldLength(ic)
        // Nothing reached the field (blocked word, sensitive field, selection): do not press Enter.
        if (lengthAfterCommit == 0) return finish(failed = true)
        host.pressEnter()
        waitedMs = 0
        handler.postDelayed(awaitSent, GAP_MS)
    }

    private fun checkSent() {
        if (!isRunning) return
        val ic = host.inputConnection() ?: return finish(failed = true)
        if (SuggestionRepeatPolicy.isMessageSent(lengthAfterCommit, fieldLength(ic))) {
            done++
            if (done >= total) finish(failed = false) else handler.post(sendNext)
        } else {
            waitedMs += POLL_MS
            if (waitedMs >= CLEAR_TIMEOUT_MS) finish(failed = true) else handler.postDelayed(awaitSent, POLL_MS)
        }
    }

    /** Returns false when there is nothing to send. */
    fun start(suggestion: String, count: Int): Boolean {
        cancel()
        val message = SuggestionRepeatPolicy.separateMessageText(suggestion)
        if (message.isEmpty()) return false
        text = message
        total = SuggestionRepeatPolicy.normalizeCount(count)
        done = 0
        isRunning = true
        handler.post(sendNext)
        return true
    }

    /** Stops without a callback (keyboard closed, field changed). */
    fun cancel() {
        isRunning = false
        handler.removeCallbacks(sendNext)
        handler.removeCallbacks(awaitSent)
    }

    /** Stops because the user touched a key, and reports how far it got. */
    fun stopByUser() {
        if (!isRunning) return
        finish(failed = false, stoppedByUser = true)
    }

    private fun finish(failed: Boolean, stoppedByUser: Boolean = false) {
        val sent = done
        cancel()
        host.onFinished(sent, total, failed, stoppedByUser)
    }

    private fun fieldLength(ic: InputConnection): Int {
        val before = ic.getTextBeforeCursor(MAX_READ, 0) ?: return -1
        val after = ic.getTextAfterCursor(MAX_READ, 0) ?: return -1
        return before.length + after.length
    }

    private companion object {
        const val GAP_MS = 350L
        const val POLL_MS = 60L
        const val CLEAR_TIMEOUT_MS = 2500L
        const val MAX_READ = 20000
    }
}
