package com.zephyrgraphic.musenexus.engine

import com.zephyrgraphic.musenexus.data.webview.CalibrationConfig
import com.zephyrgraphic.musenexus.ui.groupchat.PromptInjector

/**
 * Pure-Kotlin JavaScript builders & result parsers for the v2.0 JS Bridge
 * (network/SSE hook, MutationObserver, SPA navigation hook, calibrated prompt
 * injection, and Live Calibration Inspector probe).
 */
object MuseJsScripts {

    enum class SendStatus { SENT, SENT_ENTER, FILLED_NO_BUTTON, NOT_FOUND, ERROR, UNKNOWN }

    data class DomExtractState(
        val text: String,
        val isStreaming: Boolean,
        val messageCount: Int,
        val hasRateLimit: Boolean
    )

    data class InspectorProbeData(
        val pageUrl: String,
        val inputs: List<String>,
        val buttons: List<String>,
        val messages: List<String>,
        val networkUrls: List<String>
    )

    private const val SEP_FIELD = "|||MN_F|||"
    private const val SEP_ITEM = "|||MN_I|||"

    fun buildConfigUpdateScript(config: CalibrationConfig): String {
        val c = config.normalized()
        return """
        (function(){
          window.__museNexusCfg = {
            inputSel: ${PromptInjector.quoteJson(c.inputSelector)},
            sendSel: ${PromptInjector.quoteJson(c.sendButtonSelector)},
            stopSel: ${PromptInjector.quoteJson(c.stopButtonSelector)},
            msgSel: ${PromptInjector.quoteJson(c.messageSelector)},
            streamPat: ${PromptInjector.quoteJson(c.streamUrlPattern)},
            rateWords: ${PromptInjector.quoteJson(c.rateLimitKeywords.joinToString("|"))}
          };
          return 'OK';
        })();
        """.trimIndent()
    }

    /**
     * Idempotent bootstrap injected on every page load.
     * Hooks fetch, EventSource, History API (SPA threadUrl capture), and
     * MutationObserver to push live signals to Android @JavascriptInterface MuseBridge.
     */
    fun buildBridgeBootstrapScript(accountId: String, config: CalibrationConfig): String {
        val qId = PromptInjector.quoteJson(accountId)
        val cfgScript = buildConfigUpdateScript(config)
        return """
        $cfgScript
        (function(){
          var accId = $qId;
          window.__museNexusAccountId = accId;
          if (!window.__museNexusNetLog) window.__museNexusNetLog = [];
          function logNet(u){
            try {
              var s = String(u || '');
              if (!s) return;
              window.__museNexusNetLog.push(s.slice(0, 180));
              if (window.__museNexusNetLog.length > 20) window.__museNexusNetLog.shift();
            } catch(e){}
          }
          function matchStream(u){
            try {
              var pat = (window.__museNexusCfg && window.__museNexusCfg.streamPat) || '(chat|stream|api)';
              return new RegExp(pat, 'i').test(String(u || ''));
            } catch(e){ return false; }
          }
          function bridge(){ return window.MuseBridge || null; }

          function collectReplyState(){
            var cfg = window.__museNexusCfg || {};
            var inputEl = null;
            try { inputEl = document.querySelector(cfg.inputSel || 'textarea'); } catch(e){}
            var stopEl = null;
            try { stopEl = cfg.stopSel ? document.querySelector(cfg.stopSel) : null; } catch(e){}
            var isStreaming = !!(stopEl && stopEl.offsetParent !== null);
            var nodes = [];
            try { nodes = document.querySelectorAll(cfg.msgSel || 'article'); } catch(e){}
            var latest = '';
            var count = 0;
            for (var i = 0; i < nodes.length; i++){
              var el = nodes[i];
              if (inputEl && (el === inputEl || el.contains(inputEl))) continue;
              var t = (el.innerText || '').trim();
              if (t) { count++; latest = t; }
            }
            if (!latest) {
              var mainEl = document.querySelector('main');
              if (mainEl) {
                var blocks = mainEl.querySelectorAll('div,p,section,article');
                for (var j = blocks.length - 1; j >= 0; j--) {
                  var b = blocks[j];
                  if (inputEl && (b === inputEl || b.contains(inputEl))) continue;
                  var bt = (b.innerText || '').trim();
                  if (bt && bt.length > 12) { latest = bt; count = Math.max(count, 1); break; }
                }
              }
            }
            var bodyLower = ((document.body && document.body.innerText) || '').slice(-1500).toLowerCase();
            var words = ((cfg.rateWords || '')).split('|').filter(Boolean);
            var hasRate = false;
            for (var w = 0; w < words.length; w++) {
              if (bodyLower.indexOf(words[w].toLowerCase()) !== -1) { hasRate = true; break; }
            }
            return { text: latest, isStreaming: isStreaming, count: count, hasRate: hasRate };
          }
          window.__museNexusCollect = collectReplyState;

          if (window.__museNexusV2Installed) return 'ALREADY_INSTALLED';
          window.__museNexusV2Installed = true;

          // 1. Hook window.fetch
          if (typeof window.fetch === 'function') {
            var origFetch = window.fetch;
            window.fetch = function(input, init){
              var url = typeof input === 'string' ? input : (input && input.url) || '';
              logNet('FETCH ' + url);
              var isStreamTarget = matchStream(url);
              if (isStreamTarget && bridge()) {
                try { bridge().onStreamSignal(window.__museNexusAccountId, 'FETCH_START', url, 0); } catch(e){}
              }
              return origFetch.apply(this, arguments).then(function(resp){
                try {
                  if (resp && resp.status === 429 && bridge()) {
                    bridge().onRateLimit(window.__museNexusAccountId, 'HTTP 429: ' + url);
                  }
                  if (isStreamTarget && bridge()) {
                    var ct = (resp && resp.headers && resp.headers.get('content-type')) || '';
                    bridge().onStreamSignal(window.__museNexusAccountId, ct.indexOf('event-stream') !== -1 ? 'SSE_FETCH' : 'FETCH_RESP', url, resp ? resp.status : 0);
                  }
                } catch(e){}
                return resp;
              });
            };
          }

          // 2. Hook EventSource (SSE)
          if (typeof window.EventSource === 'function') {
            var OrigES = window.EventSource;
            window.EventSource = function(url, cfg){
              logNet('SSE ' + url);
              var es = new OrigES(url, cfg);
              try {
                es.addEventListener('message', function(){
                  if (bridge()) bridge().onStreamSignal(window.__museNexusAccountId, 'SSE_MSG', String(url), 200);
                });
              } catch(e){}
              return es;
            };
            window.EventSource.prototype = OrigES.prototype;
          }

          // 3. Hook SPA navigation (History API) to capture dedicated Muse threadUrl
          function notifyUrl(){
            try {
              if (bridge()) bridge().onUrlChanged(window.__museNexusAccountId, window.location.href);
            } catch(e){}
          }
          var origPush = history.pushState;
          history.pushState = function(){
            var r = origPush.apply(this, arguments);
            notifyUrl();
            return r;
          };
          var origReplace = history.replaceState;
          history.replaceState = function(){
            var r = origReplace.apply(this, arguments);
            notifyUrl();
            return r;
          };
          window.addEventListener('popstate', notifyUrl);

          // 4. Debounced MutationObserver for real-time assistant text & streaming detection
          var lastPushed = '';
          var lastStream = false;
          var timer = null;
          function pushDom(){
            try {
              var st = collectReplyState();
              var sig = st.count + ':' + (st.isStreaming ? 1 : 0) + ':' + (st.hasRate ? 1 : 0) + ':' + st.text.length + ':' + st.text.slice(-40);
              if (sig !== lastPushed || st.isStreaming !== lastStream) {
                lastPushed = sig;
                lastStream = st.isStreaming;
                if (bridge()) {
                  bridge().onDomReply(window.__museNexusAccountId, st.text.slice(0, 24000), st.isStreaming, st.hasRate, st.count);
                }
              }
            } catch(e){}
          }
          try {
            var obs = new MutationObserver(function(){
              if (timer) clearTimeout(timer);
              timer = setTimeout(pushDom, 220);
            });
            if (document.body) {
              obs.observe(document.body, { childList: true, subtree: true, characterData: true });
            }
          } catch(e){}
          return 'INSTALLED';
        })();
        """.trimIndent()
    }

    /** Sends [prompt] using the calibrated input + send selectors (with Enter fallback). */
    fun buildSendPromptScript(prompt: String, config: CalibrationConfig): String {
        val c = config.normalized()
        val quotedPrompt = PromptInjector.quoteJson(prompt)
        val quotedInput = PromptInjector.quoteJson(c.inputSelector)
        val quotedSend = PromptInjector.quoteJson(c.sendButtonSelector)
        return """
        (function(){try{
          var el = document.querySelector($quotedInput);
          if (!el) return 'NOT_FOUND';
          el.focus();
          if (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') {
            var proto = el.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
            var desc = Object.getOwnPropertyDescriptor(proto, 'value');
            if (desc && desc.set) { desc.set.call(el, $quotedPrompt); } else { el.value = $quotedPrompt; }
          } else {
            el.innerText = '';
            if (!document.execCommand('insertText', false, $quotedPrompt)) {
              el.textContent = $quotedPrompt;
            }
          }
          el.dispatchEvent(new Event('input', { bubbles: true }));
          el.dispatchEvent(new Event('change', { bubbles: true }));
          var btn = document.querySelector($quotedSend);
          if (btn && !btn.disabled) {
            setTimeout(function(){ btn.click(); }, 250);
            return 'SENT';
          }
          var enterEvt = new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true });
          el.dispatchEvent(enterEvt);
          if (btn) {
            setTimeout(function(){ if (!btn.disabled) btn.click(); }, 350);
            return 'SENT';
          }
          return 'SENT_ENTER';
        }catch(e){ return 'ERROR:' + e.message; }})();
        """.trimIndent()
    }

    fun parseSendStatus(raw: String?): SendStatus {
        if (raw.isNullOrBlank() || raw.trim() == "null") return SendStatus.UNKNOWN
        val clean = unquoteJsString(raw)
        return when {
            clean == "SENT" -> SendStatus.SENT
            clean == "SENT_ENTER" -> SendStatus.SENT_ENTER
            clean == "FILLED_NO_BUTTON" -> SendStatus.FILLED_NO_BUTTON
            clean == "NOT_FOUND" -> SendStatus.NOT_FOUND
            clean.startsWith("ERROR") -> SendStatus.ERROR
            else -> SendStatus.UNKNOWN
        }
    }

    fun buildExtractStateScript(config: CalibrationConfig): String {
        val cfgScript = buildConfigUpdateScript(config)
        val qSep = PromptInjector.quoteJson(SEP_FIELD)
        return """
        $cfgScript
        (function(){try{
          var st = window.__museNexusCollect ? window.__museNexusCollect() : { text:'', isStreaming:false, count:0, hasRate:false };
          return (st.isStreaming ? '1' : '0') + $qSep + String(st.count || 0) + $qSep + (st.hasRate ? '1' : '0') + $qSep + String(st.text || '').slice(0, 24000);
        }catch(e){ return ''; }})();
        """.trimIndent()
    }

    fun parseExtractState(raw: String?): DomExtractState? {
        if (raw.isNullOrBlank() || raw.trim() == "null") return null
        val decoded = unquoteJsString(raw)
        if (decoded.isEmpty()) return null
        val parts = decoded.split(SEP_FIELD, limit = 4)
        if (parts.size < 4) return null
        return DomExtractState(
            isStreaming = parts[0] == "1",
            messageCount = parts[1].toIntOrNull() ?: 0,
            hasRateLimit = parts[2] == "1",
            text = parts[3].trim()
        )
    }

    /** Captures live candidate selectors & recent network URLs for the Calibration Inspector. */
    fun buildInspectorProbeScript(): String {
        val qF = PromptInjector.quoteJson(SEP_FIELD)
        val qI = PromptInjector.quoteJson(SEP_ITEM)
        return """
        (function(){try{
          function describe(el){
            var tag = (el.tagName || '').toLowerCase();
            var id = el.id ? '#' + el.id : '';
            var tid = el.getAttribute && el.getAttribute('data-testid') ? '[data-testid="' + el.getAttribute('data-testid') + '"]' : '';
            var aria = el.getAttribute && el.getAttribute('aria-label') ? '[aria-label="' + el.getAttribute('aria-label').slice(0, 32) + '"]' : '';
            var role = el.getAttribute && el.getAttribute('role') ? '[role="' + el.getAttribute('role') + '"]' : '';
            var cls = (typeof el.className === 'string' && el.className.trim()) ? '.' + el.className.trim().split(/\s+/).slice(0, 2).join('.') : '';
            return (tag + id + tid + aria + role + cls).slice(0, 90);
          }
          function collect(sel, max){
            var out = [];
            var seen = {};
            var list = document.querySelectorAll(sel);
            for (var i = 0; i < list.length && out.length < max; i++){
              var d = describe(list[i]);
              if (d && !seen[d]) { seen[d] = true; out.push(d); }
            }
            return out;
          }
          var inputs = collect('textarea, input[type="text"], [contenteditable="true"], [role="textbox"]', 8);
          var buttons = collect('button, [role="button"]', 12);
          var msgs = collect('[data-testid*="message" i], [class*="message" i], article, main [class*="prose" i]', 8);
          var net = (window.__museNexusNetLog || []).slice(-15);
          return window.location.href + $qF + inputs.join($qI) + $qF + buttons.join($qI) + $qF + msgs.join($qI) + $qF + net.join($qI);
        }catch(e){ return ''; }})();
        """.trimIndent()
    }

    fun parseInspectorProbe(raw: String?): InspectorProbeData? {
        if (raw.isNullOrBlank() || raw.trim() == "null") return null
        val decoded = unquoteJsString(raw)
        if (decoded.isEmpty()) return null
        val parts = decoded.split(SEP_FIELD)
        if (parts.size < 5) return null
        fun splitItems(s: String): List<String> =
            if (s.isBlank()) emptyList() else s.split(SEP_ITEM).map { it.trim() }.filter { it.isNotEmpty() }
        return InspectorProbeData(
            pageUrl = parts[0],
            inputs = splitItems(parts[1]),
            buttons = splitItems(parts[2]),
            messages = splitItems(parts[3]),
            networkUrls = splitItems(parts[4])
        )
    }

    internal fun unquoteJsString(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.length < 2 || trimmed.first() != '"' || trimmed.last() != '"') return trimmed
        val inner = trimmed.substring(1, trimmed.length - 1)
        val sb = StringBuilder(inner.length)
        var i = 0
        while (i < inner.length) {
            val c = inner[i]
            if (c == '\\' && i + 1 < inner.length) {
                when (val next = inner[i + 1]) {
                    '"' -> { sb.append('"'); i += 2 }
                    '\\' -> { sb.append('\\'); i += 2 }
                    '/' -> { sb.append('/'); i += 2 }
                    'n' -> { sb.append('\n'); i += 2 }
                    'r' -> { sb.append('\r'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    'b' -> { sb.append('\b'); i += 2 }
                    'f' -> { sb.append('\u000C'); i += 2 }
                    'u' -> {
                        if (i + 5 < inner.length) {
                            val code = inner.substring(i + 2, i + 6).toIntOrNull(16)
                            if (code != null) {
                                sb.append(code.toChar())
                                i += 6
                            } else {
                                sb.append(c); i++
                            }
                        } else {
                            sb.append(c); i++
                        }
                    }
                    else -> { sb.append(next); i += 2 }
                }
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }
}
