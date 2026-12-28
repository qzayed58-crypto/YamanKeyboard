package com.yaman.keyboard.ime

import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * المساعد الذكي: موقع المساعد نفسه داخل إطار لوحة المفاتيح، بلا مفاتيح API.
 * يعمل واحد فقط منهما، ويختاره المستخدم من الإعدادات.
 */
internal enum class SmartAssistant(val id: String, val title: String, private val host: String) {
    GEMINI("gemini", "Gemini", "gemini.google.com"),
    CHATGPT("chatgpt", "ChatGPT", "chatgpt.com");

    /** ChatGPT reads the question from its address, so its box is filled even if the script cannot type. */
    val fillsFromAddress: Boolean get() = this == CHATGPT

    fun pageUrl(question: String): String = when (this) {
        GEMINI -> "https://gemini.google.com/app"
        CHATGPT -> "https://chatgpt.com/?q=${encode(question)}"
    }

    fun owns(url: String?): Boolean = url != null && runCatching { URI(url.substringBefore('?')).host }.getOrNull() == host

    companion object {
        const val PREFERENCE_KEY = "smart_assistant"

        fun fromStored(value: String?): SmartAssistant = values().firstOrNull { it.id == value } ?: GEMINI

        /** Google's own Gemini answers, used when the Gemini site does not accept the question in-app. */
        fun geminiFallbackUrl(question: String): String = "https://www.google.com/search?udm=50&q=${encode(question)}"

        private fun encode(value: String) = URLEncoder.encode(value, StandardCharsets.UTF_8.name())
    }
}

/** Types the question into the assistant page and presses its send button, one step per call. */
internal object SmartAssistantScript {
    /** [fromAddress] marks a new page that was given the question in its address and may send it itself. */
    fun send(question: String, fromAddress: Boolean, verifying: Boolean): String =
        "($SEND_FUNCTION)(${jsString(question)}, $fromAddress, $verifying)"

    fun jsString(value: String): String = buildString {
        append('"')
        value.forEach { char ->
            when {
                char == '"' || char == '\\' -> append('\\').append(char)
                char < ' ' || char == '<' || char == '\u2028' || char == '\u2029' ->
                    append("\\u").append(char.code.toString(16).padStart(4, '0'))
                else -> append(char)
            }
        }
        append('"')
    }

    // Returns: wait, blocked, filled, clicked, sent, or (when verifying) pending.
    private val SEND_FUNCTION = """
function (question, fromAddress, verifying) {
  var norm = function (s) { return (s || '').replace(/[\u200e\u200f]/g, '').replace(/\s+/g, ' ').trim(); };
  var shown = function (el) { return el.getClientRects().length > 0; };
  var first = function (selectors, ok) {
    for (var i = 0; i < selectors.length; i++) {
      var found = document.querySelectorAll(selectors[i]);
      for (var j = 0; j < found.length; j++) if (ok(found[j])) return found[j];
    }
    return null;
  };
  var read = function (el) { return norm(el.tagName === 'TEXTAREA' ? el.value : (el.innerText || el.textContent)); };
  var wanted = norm(question);
  if (fromAddress) {
    // A conversation address or the question already shown means the page sent it: never send twice.
    if (/^\/u?c\//.test(window.location.pathname)) return 'sent';
    var turns = document.querySelectorAll(
      '[data-message-author-role="user"], [data-user-message-bubble], [data-user-message-copy]');
    for (var k = 0; k < turns.length; k++) if (norm(turns[k].innerText || turns[k].textContent) === wanted) return 'sent';
  }
  var composer = first([
    '[data-test-id="prompt-input"][contenteditable="true"]',
    '#prompt-textarea',
    'textarea#mobile-composer-prompt',
    'textarea[name="prompt"]',
    'rich-textarea [contenteditable="true"][role="textbox"]',
    'rich-textarea .ql-editor[contenteditable="true"]',
    'textarea[name="prompt-textarea"]',
    'div[contenteditable="true"][role="textbox"]'
  ], shown);
  if (verifying) return (!composer || !read(composer)) ? 'sent' : 'pending';
  if (!composer) return 'wait';
  if (read(composer) !== wanted) {
    if (fromAddress && !read(composer)) {
      // Give the page time to send the question it was given before typing it again.
      window.__yamanBoxSeen = window.__yamanBoxSeen || Date.now();
      if (Date.now() - window.__yamanBoxSeen < 6000) return 'wait';
    }
    composer.focus();
    if (composer.tagName === 'TEXTAREA') {
      Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value').set.call(composer, question);
    } else {
      var range = document.createRange();
      range.selectNodeContents(composer);
      var selection = window.getSelection();
      selection.removeAllRanges();
      selection.addRange(range);
      if (!(document.execCommand && document.execCommand('insertText', false, question)) || read(composer) !== wanted) {
        composer.textContent = question;
      }
    }
    composer.dispatchEvent(new Event('input', { bubbles: true }));
    return read(composer) === wanted ? 'filled' : 'blocked';
  }
  var button = first([
    'button[data-testid="send-button"]',
    '#composer-submit-button',
    'button[data-test-id="send-button"]',
    '[data-test-id="send-button-container"] button',
    'button.send-button',
    'button[aria-label*="Send"]',
    'button[aria-label*="إرسال"]'
  ], function (el) {
    var name = (el.getAttribute('aria-label') || '') + ' ' + el.className;
    return shown(el) && !el.disabled && el.getAttribute('aria-disabled') !== 'true' &&
      !/stop|feedback|إيقاف|ملاحظات/i.test(name);
  });
  if (!button) return 'filled';
  button.click();
  return 'clicked';
}
""".trim()
}

internal enum class SmartAssistantNext { FILL, VERIFY, SENT, PRESS_SEND, UNAVAILABLE }

/** Decides what follows each script step; a click is verified and never repeated. */
internal object SmartAssistantSendPolicy {
    const val POLL_MILLIS = 500L
    const val MAX_FILL_ATTEMPTS = 40
    const val MAX_VERIFY_ATTEMPTS = 8

    fun next(result: String, attempt: Int, verifying: Boolean): SmartAssistantNext = when {
        result == "sent" -> SmartAssistantNext.SENT
        result == "clicked" -> SmartAssistantNext.VERIFY
        verifying -> if (attempt >= MAX_VERIFY_ATTEMPTS) SmartAssistantNext.PRESS_SEND else SmartAssistantNext.VERIFY
        attempt < MAX_FILL_ATTEMPTS -> SmartAssistantNext.FILL
        result == "filled" -> SmartAssistantNext.PRESS_SEND
        else -> SmartAssistantNext.UNAVAILABLE
    }
}
