package com.zephyrgraphic.musenexus.ui.groupchat

enum class InjectionResult { SENT, FILLED_NO_BUTTON, NOT_FOUND, ERROR, UNKNOWN }

/**
 * Best-effort prompt injection into the Muse.ai chat page (F-07 / AF-02).
 *
 * HONEST LIMIT: Muse.ai chat DOM selectors are not verified against the
 * live site. The script therefore uses generic selectors (textarea /
 * contenteditable / send-like buttons) and always reports what actually
 * happened; when it cannot send, the broadcast flow falls back to
 * "needs manual tap" for that account instead of pretending success.
 */
object PromptInjector {

    /** JSON string escaping, hand-rolled so this object stays pure Kotlin
     *  (org.json on Android is a stub in local unit tests). All special chars
     *  are matched and emitted by code point - no fragile escape literals. */
    fun quoteJson(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append(34.toChar())
        for (c in value) {
            when (c.code) {
                34 -> { sb.append(92.toChar()); sb.append(34.toChar()) }
                92 -> { sb.append(92.toChar()); sb.append(92.toChar()) }
                10 -> { sb.append(92.toChar()); sb.append('n') }
                13 -> { sb.append(92.toChar()); sb.append('r') }
                9 -> { sb.append(92.toChar()); sb.append('t') }
                8 -> { sb.append(92.toChar()); sb.append('b') }
                12 -> { sb.append(92.toChar()); sb.append('f') }
                else -> if (c.code < 0x20) { sb.append(92.toChar()); sb.append('u'); sb.append("%04x".format(c.code)) } else sb.append(c)
            }
        }
        sb.append(34.toChar())
        return sb.toString()
    }


    fun buildScript(prompt: String): String {
        val quoted = quoteJson(prompt)
        return """
        (function(){try{
          var el=document.querySelector('textarea')||document.querySelector('[contenteditable="true"]');
          if(!el) return 'NOT_FOUND';
          el.focus();
          if(el.tagName==='TEXTAREA'||el.tagName==='INPUT'){
            var proto = el.tagName==='TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
            var setter=Object.getOwnPropertyDescriptor(proto,'value');
            if(setter&&setter.set){setter.set.call(el,$quoted)}else{el.value=$quoted}
          } else { document.execCommand('insertText',false,$quoted); }
          el.dispatchEvent(new Event('input',{bubbles:true}));
          el.dispatchEvent(new Event('change',{bubbles:true}));
          var btn=document.querySelector('button[aria-label*="Send" i],button[aria-label*="Kirim" i],button[type="submit"]');
          if(btn){ setTimeout(function(){btn.click()},300); return 'SENT'; }
          return 'FILLED_NO_BUTTON';
        }catch(e){ return 'ERROR:'+e.message }})()
        """.trimIndent()
    }

    fun parseResult(raw: String?): InjectionResult {
        if (raw.isNullOrBlank() || raw == "null") return InjectionResult.UNKNOWN
        return when (raw.trim().removeSurrounding("\"")) {
            "SENT" -> InjectionResult.SENT
            "FILLED_NO_BUTTON" -> InjectionResult.FILLED_NO_BUTTON
            "NOT_FOUND" -> InjectionResult.NOT_FOUND
            else -> if (raw.contains("ERROR")) InjectionResult.ERROR else InjectionResult.UNKNOWN
        }
    }
}
