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
    fun send(question: String, fromAddress: Boolean, round: Int, verifying: Boolean): String =
        "($SEND_FUNCTION)(${jsString(question)}, $fromAddress, $round, $verifying)"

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

    /** Hides everything around the conversation so the keyboard's frame shows the answer. */
    fun focusAnswer(): String = "($FOCUS_FUNCTION)()"

    private val COMPOSERS = """
[
    '[data-test-id="prompt-input"][contenteditable="true"]',
    '#prompt-textarea',
    'textarea#mobile-composer-prompt',
    'textarea[name="prompt"]',
    'rich-textarea [contenteditable="true"][role="textbox"]',
    'rich-textarea .ql-editor[contenteditable="true"]',
    'textarea[name="prompt-textarea"]',
    'div[contenteditable="true"][role="textbox"]'
  ]
""".trim()

    // Puts back everything focusAnswer changed, so the box can be typed into again.
    private val RESTORE = """
  clearInterval(window.__yamanFocus);
  (window.__yamanStyled || []).forEach(function (entry) {
    var el = entry[0], name = entry[1], old = el['__yaman_' + name];
    if (!old) return;
    if (old[0]) el.style.setProperty(name, old[0], old[1]); else el.style.removeProperty(name);
    delete el['__yaman_' + name];
  });
  window.__yamanStyled = [];
""".trim()

    // Styles are set one property at a time: these pages refuse injected style sheets.
    private val FOCUS_FUNCTION = """
function () {
  var composers = $COMPOSERS;
  var set = function (el, name, value) {
    var key = '__yaman_' + name;
    if (!el[key]) {
      el[key] = [el.style.getPropertyValue(name), el.style.getPropertyPriority(name)];
      window.__yamanStyled.push([el, name]);
    }
    el.style.setProperty(name, value, 'important');
  };
  var hide = function (el) { set(el, 'display', 'none'); };
  // Something the user has to answer: a modal prompt or a visible embedded check.
  var needed = function (el) {
    var asks = '[aria-modal="true"], [role="alertdialog"], [role="dialog"], dialog[open], iframe';
    var found = [].slice.call(el.querySelectorAll(asks));
    if (el.matches(asks)) found.push(el);
    return found.some(function (ask) {
      if (ask.getClientRects().length === 0) return false;
      var box = ask.getBoundingClientRect();
      if (ask.tagName === 'IFRAME') return box.width > 100 && box.height > 40;
      return ask.getAttribute('aria-modal') === 'true' || ask.getAttribute('role') === 'alertdialog' ||
        box.height > window.innerHeight / 2;
    });
  };
  var apply = function () {
    var turn = document.querySelector(
      '[data-user-message-bubble], [data-user-message-copy], [data-message-author-role="user"]');
    var talk = document.querySelector('[data-test-id="chat-history-container"], chat-window-content, infinite-scroller') ||
      (turn && turn.closest('main'));
    if (!talk) return; // A page that isn't recognised is left as it is.
    // Everything beside the conversation goes: the page's box, bars and adverts, however it lays them out.
    for (var node = talk; node && node !== document.body; node = node.parentElement) {
      var beside = node.parentElement ? node.parentElement.children : [];
      for (var i = 0; i < beside.length; i++) {
        var other = beside[i];
        if (other !== node && !/^(SCRIPT|STYLE|LINK|TEMPLATE|NOSCRIPT)$/.test(other.tagName) && !needed(other)) hide(other);
      }
    }
    var box = null;
    for (var c = 0; !box && c < composers.length; c++) box = document.querySelector(composers[c]);
    if (box && !talk.contains(box)) {
      while (box.parentElement && box.parentElement !== document.body && !box.parentElement.contains(talk)) {
        box = box.parentElement;
      }
      hide(box);
    }
    var inside = talk.querySelectorAll('*');
    for (var j = 0; j < inside.length; j++) {
      var item = inside[j];
      var position = window.getComputedStyle(item).position;
      if (position !== 'fixed' && position !== 'sticky') continue;
      var rect = item.getBoundingClientRect();
      if (position === 'fixed') {
        if (rect.height > 0 && rect.height <= 160 && rect.top >= 0 && rect.top <= 12 && !needed(item)) hide(item);
      } else if (rect.height <= 60 && /mistakes|أخطاء|يخطئ/.test(item.textContent)) {
        hide(item);
      }
    }
    // Takes back the room that was kept for the hidden top bar.
    for (var up = talk; up && up !== document.documentElement; up = up.parentElement) {
      var style = window.getComputedStyle(up);
      if (parseFloat(style.marginTop) > 20) set(up, 'margin-top', '0px');
      if (parseFloat(style.paddingTop) > 20) set(up, 'padding-top', '0px');
    }
  };
  window.__yamanStyled = window.__yamanStyled || [];
  clearInterval(window.__yamanFocus);
  apply();
  var runs = 0;
  window.__yamanFocus = setInterval(function () {
    apply();
    runs++;
    // Once or twice only, so reading further down is not interrupted: show the newest question.
    if (runs === 1 || runs === 3) {
      var turns = document.querySelectorAll('user-query, [data-message-author-role="user"], [data-user-message-bubble]');
      var last = turns[turns.length - 1];
      if (last && last.scrollIntoView) last.scrollIntoView({ block: 'start' });
    }
    if (runs >= 90) clearInterval(window.__yamanFocus);
  }, 1000);
  return 'focused';
}
""".trim()

    // Returns: wait, blocked, filled, clicked, sent, or (when verifying) pending.
    private val SEND_FUNCTION = """
function (question, fromAddress, round, verifying) {
  $RESTORE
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
  var composer = first($COMPOSERS, shown);
  if (verifying) return (!composer || !read(composer)) ? 'sent' : 'pending';
  if (!composer) return 'wait';
  if (fromAddress) {
    // Give the page time to send the question it was given by itself.
    window.__yamanBoxSeen = window.__yamanBoxSeen || Date.now();
    if (Date.now() - window.__yamanBoxSeen < 5000) return 'wait';
  }
  if (read(composer) !== wanted || composer.__yamanRound !== round) {
    // Typed through the page's own events, even over a box it pre-filled, so the click sends it.
    composer.__yamanRound = round;
    composer.focus();
    if (composer.tagName === 'TEXTAREA') {
      var setValue = Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value').set;
      setValue.call(composer, '');
      composer.dispatchEvent(new Event('input', { bubbles: true }));
      setValue.call(composer, question);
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

internal enum class SmartAssistantNext { FILL, VERIFY, RETRY, SENT, PRESS_SEND, UNAVAILABLE }

/**
 * Decides what follows each script step. A send that works empties the box at once, so the click is
 * repeated only when the box still holds the question after the verification time.
 */
internal object SmartAssistantSendPolicy {
    const val POLL_MILLIS = 500L
    const val MAX_FILL_ATTEMPTS = 40
    const val MAX_VERIFY_ATTEMPTS = 6
    const val MAX_ROUNDS = 3

    fun next(result: String, attempt: Int, verifying: Boolean, round: Int = 1): SmartAssistantNext = when {
        result == "sent" -> SmartAssistantNext.SENT
        result == "clicked" -> SmartAssistantNext.VERIFY
        verifying && attempt < MAX_VERIFY_ATTEMPTS -> SmartAssistantNext.VERIFY
        verifying -> if (round < MAX_ROUNDS) SmartAssistantNext.RETRY else SmartAssistantNext.PRESS_SEND
        attempt < MAX_FILL_ATTEMPTS -> SmartAssistantNext.FILL
        result == "filled" -> SmartAssistantNext.PRESS_SEND
        else -> SmartAssistantNext.UNAVAILABLE
    }
}
