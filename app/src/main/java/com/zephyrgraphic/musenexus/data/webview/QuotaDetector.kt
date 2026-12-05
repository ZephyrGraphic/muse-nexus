package com.zephyrgraphic.musenexus.data.webview

/**
 * F-08 / AF-04 quota sync, best-effort: reads the visible page text and
 * looks for usage/quota lines (e.g. "Sisa 12 pesan", "45% of your limit",
 * "23 / 50 messages").
 *
 * HONEST LIMIT: Muse.ai does not document where (or whether) it renders
 * quota text, so this is a heuristic over visible text. When nothing
 * matches, the dashboard simply shows no quota - never a fabricated number.
 */
object QuotaDetector {

    const val SCRIPT = "(function(){try{return (document.body&&document.body.innerText||'').slice(0,6000)}catch(e){return ''}})()"

    private val keywords = listOf(
        "sisa", "tersisa", "remaining", "kuota", "quota", "limit",
        "penggunaan", "usage", "pesan", "messages", "message limit"
    )

    private val numberPattern = Regex("""\d+([.,]\d+)?\s*(%|/\s*\d+)?""")

    /** Extract one concise quota line from raw page [text], or null. */
    fun parseQuota(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val lines = text.split('\n', '\r')
            .map { it.trim() }
            .filter { it.length in 4..120 }
        return lines.firstOrNull { line ->
            val lower = line.lowercase()
            keywords.any { it in lower } && numberPattern.containsMatchIn(line)
        }
    }

    /** evaluateJavascript returns a JSON-quoted string; unwrap it to plain text. */
    fun parseResult(raw: String?): String? {
        if (raw.isNullOrBlank() || raw == "null") return null
        val unquoted = raw.trim().removeSurrounding("\"")
            .replace("\\n", "\n")
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
        return parseQuota(unquoted)
    }
}
