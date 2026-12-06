package com.zephyrgraphic.musenexus.ui.groupchat

sealed class ExtractResult {
    data object Waiting : ExtractResult()
    data class Found(val text: String) : ExtractResult()
}

/**
 * Best-effort extraction of the latest assistant reply from the Muse.ai
 * chat page for RELAY mode.
 *
 * HONEST LIMIT: Muse.ai chat DOM selectors are NOT verified against the
 * live site. The script therefore uses generic heuristic selectors
 * (message containers, article, prose blocks, with a fallback to the
 * longest text block inside <main>) and returns 'WAITING' whenever no
 * reliable text is found or an error occurs. When polling times out,
 * BroadcastScreen falls back to manual paste for that agent.
 */
object ReplyExtractor {

    /**
     * Builds JS that returns `'OK:' + text` when a non-empty candidate reply
     * is found, or `'WAITING'` otherwise.
     */
    fun buildExtractScript(promptToIgnore: String = ""): String {
        val quotedIgnore = PromptInjector.quoteJson(promptToIgnore.trim())
        return """
        (function(){try{
          var ignore=$quotedIgnore;
          var inputEl=document.querySelector('textarea')||document.querySelector('[contenteditable="true"]');
          var inputVal=inputEl?((inputEl.value!==undefined?inputEl.value:inputEl.innerText)||'').trim():'';
          var isIgnored=function(t){
            if(!t) return true;
            if(ignore&&t===ignore) return true;
            if(inputVal&&t===inputVal) return true;
            return false;
          };
          var selectors=['[data-testid*="message" i]','[class*="message" i]','article','main [class*="prose" i]'];
          for(var s=0;s<selectors.length;s++){
            var nodes=document.querySelectorAll(selectors[s]);
            for(var i=nodes.length-1;i>=0;i--){
              var el=nodes[i];
              if(inputEl&&(el===inputEl||el.contains(inputEl))) continue;
              var txt=(el.innerText||'').trim();
              if(!isIgnored(txt)) return 'OK:'+txt;
            }
          }
          var mainEl=document.querySelector('main');
          if(mainEl){
            var blocks=mainEl.querySelectorAll('div,p,section,article');
            var best='';
            for(var j=0;j<blocks.length;j++){
              var b=blocks[j];
              if(inputEl&&(b===inputEl||b.contains(inputEl))) continue;
              var bt=(b.innerText||'').trim();
              if(!isIgnored(bt)&&bt.length>best.length) best=bt;
            }
            if(best) return 'OK:'+best;
          }
          return 'WAITING';
        }catch(e){return 'WAITING';}})()
        """.trimIndent()
    }

    /**
     * Parses the raw JSON-encoded string returned by WebView.evaluateJavascript.
     * Pure Kotlin (no org.json) so it runs in local JVM unit tests.
     */
    fun parseResult(raw: String?): ExtractResult {
        if (raw.isNullOrBlank() || raw.trim() == "null") return ExtractResult.Waiting
        val decoded = unquoteJson(raw)
        if (!decoded.startsWith("OK:")) return ExtractResult.Waiting
        val text = decoded.removePrefix("OK:").trim()
        return if (text.isEmpty()) ExtractResult.Waiting else ExtractResult.Found(text)
    }

    private fun unquoteJson(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.length < 2 || trimmed.first() != '"' || trimmed.last() != '"') {
            return trimmed
        }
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
                                sb.append(c)
                                i++
                            }
                        } else {
                            sb.append(c)
                            i++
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
