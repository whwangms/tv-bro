package com.phlox.tvwebbrowser.remote

import org.json.JSONObject

/**
 * Generates Chromium 116-compatible JavaScript to inject text typed on a phone remote
 * directly into the currently focused element inside the TV web page (including same-origin iframes
 * and React/Vue controlled inputs).
 */
object RemoteTextInjector {
    fun buildInjectScript(text: String, submit: Boolean): String {
        val textJson = JSONObject.quote(text)
        val submitFlag = if (submit) "true" else "false"
        return """
            (function() {
              try {
                var text = $textJson;
                var submit = $submitFlag;
                var el = document.activeElement;
                while (el && el.tagName === 'IFRAME') {
                  try {
                    var innerDoc = el.contentDocument || (el.contentWindow && el.contentWindow.document);
                    if (!innerDoc || !innerDoc.activeElement) break;
                    el = innerDoc.activeElement;
                  } catch (e) { break; }
                }
                if (!el || el === document.body || el === document.documentElement) {
                  return 'no_focus';
                }
                var tag = (el.tagName || '').toUpperCase();
                if (tag === 'INPUT' || tag === 'TEXTAREA') {
                  var proto = tag === 'TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
                  var setter = Object.getOwnPropertyDescriptor(proto, 'value');
                  var nextVal = text;
                  if (setter && setter.set) {
                    setter.set.call(el, nextVal);
                  } else {
                    el.value = nextVal;
                  }
                  el.dispatchEvent(new Event('input', { bubbles: true }));
                  el.dispatchEvent(new Event('change', { bubbles: true }));
                  if (submit) {
                    var down = new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true });
                    var press = new KeyboardEvent('keypress', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true });
                    var up = new KeyboardEvent('keyup', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true });
                    el.dispatchEvent(down);
                    el.dispatchEvent(press);
                    el.dispatchEvent(up);
                    if (el.form && (!down.defaultPrevented)) {
                      if (typeof el.form.requestSubmit === 'function') {
                        el.form.requestSubmit();
                      } else {
                        el.form.submit();
                      }
                    }
                  }
                  return 'ok';
                }
                if (el.isContentEditable) {
                  el.focus();
                  if (text) {
                    document.execCommand('insertText', false, text);
                  }
                  if (submit) {
                    el.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
                    el.dispatchEvent(new KeyboardEvent('keyup', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
                  }
                  return 'ok';
                }
                return 'not_editable';
              } catch (err) {
                return 'error:' + err;
              }
            })();
        """.trimIndent()
    }
}
