package com.zephyrgraphic.musenexus.data.webview

/**
 * Best-effort email detection from a loaded Muse.ai page (feature parity
 * with the reference project: automatic email detection after login).
 *
 * Heuristic only: the script returns the first email-shaped string in the
 * page text. It is NOT verified against the live Muse.ai DOM, so a miss
 * simply leaves the account email empty - it never blocks login detection.
 */
object EmailDetector {
    const val SCRIPT =
        "(function(){var m=document.documentElement.innerText.match(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}/);return m?m[0]:''})()"

    /** evaluateJavascript returns a JSON-quoted string; unwrap it. */
    fun parseResult(raw: String?): String? {
        if (raw.isNullOrBlank() || raw == "null") return null
        val unquoted = raw.trim().removeSurrounding("\"")
            .replace("\\u0040", "@").replace("\\/", "/")
        return unquoted.takeIf { it.contains("@") && it.contains(".") }
    }
}
