package com.phlox.tvwebbrowser.remote

import org.json.JSONObject

/**
 * Generates Chromium 116-compatible JavaScript to inject text typed on a phone remote
 * directly into the currently focused element inside the TV web page.
 * Traverses both same-origin iframes and open Shadow DOM roots, and supports React/Vue controlled inputs.
 */
object RemoteTextInjector {
    fun buildInjectScript(text: String, submit: Boolean, append: Boolean = false): String {
        val textJson = JSONObject.quote(text)
        val submitFlag = if (submit) "true" else "false"
        val appendFlag = if (append) "true" else "false"
        return """
            (function() {
              try {
                var text = $textJson;
                var submit = $submitFlag;
                var append = $appendFlag;
                function deepActiveElement(root) {
                  var el = root && root.activeElement;
                  var guard = 0;
                  while (el && guard++ < 16) {
                    if (el.shadowRoot && el.shadowRoot.activeElement) {
                      el = el.shadowRoot.activeElement;
                      continue;
                    }
                    if (el.tagName === 'IFRAME') {
                      try {
                        var innerDoc = el.contentDocument || (el.contentWindow && el.contentWindow.document);
                        if (innerDoc && innerDoc.activeElement) {
                          el = innerDoc.activeElement;
                          continue;
                        }
                      } catch (e) { break; }
                    }
                    break;
                  }
                  return el;
                }
                var el = deepActiveElement(document);
                if (!el || el === document.body || el === document.documentElement) {
                  return 'no_focus';
                }
                var tag = (el.tagName || '').toUpperCase();
                if (tag === 'INPUT' || tag === 'TEXTAREA') {
                  var proto = tag === 'TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
                  var setter = Object.getOwnPropertyDescriptor(proto, 'value');
                  var nextVal = append ? ((el.value || '') + text) : text;
                  if (setter && setter.set) {
                    setter.set.call(el, nextVal);
                  } else {
                    el.value = nextVal;
                  }
                  el.dispatchEvent(new Event('input', { bubbles: true, composed: true }));
                  el.dispatchEvent(new Event('change', { bubbles: true, composed: true }));
                  if (submit) {
                    var down = new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, composed: true, cancelable: true });
                    var press = new KeyboardEvent('keypress', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, composed: true, cancelable: true });
                    var up = new KeyboardEvent('keyup', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, composed: true, cancelable: true });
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
                  if (!append) {
                    try { document.execCommand('selectAll', false, null); } catch (e) {}
                  }
                  if (text) {
                    document.execCommand('insertText', false, text);
                  } else if (!append) {
                    document.execCommand('delete', false, null);
                  }
                  if (submit) {
                    el.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, composed: true }));
                    el.dispatchEvent(new KeyboardEvent('keyup', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, composed: true }));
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
