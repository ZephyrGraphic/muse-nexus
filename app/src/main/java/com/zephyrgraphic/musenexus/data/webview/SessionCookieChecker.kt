package com.zephyrgraphic.musenexus.data.webview

/**
 * Pure login-detection logic (no Android dependencies, unit-testable).
 *
 * The exact Muse.ai session cookie name is NOT yet verified against a live
 * login, so detection is marker-based: a profile counts as logged in when
 * its muse.ai cookie string contains a session/auth marker. This is the
 * F-03 heuristic from the PRD/TDD; it will be tightened to the exact cookie
 * name after the first verified on-device login.
 */
object SessionCookieChecker {
    private val SESSION_MARKERS = listOf("session", "__Secure-", "auth")

    fun containsSessionMarker(cookies: String?): Boolean =
        containsSessionMarker(cookies, SESSION_MARKERS)

    fun containsSessionMarker(cookies: String?, markers: List<String>?): Boolean {
        if (cookies.isNullOrBlank()) return false
        val effective = markers?.filter { it.isNotBlank() }?.ifEmpty { SESSION_MARKERS }
            ?: SESSION_MARKERS
        // Cocokkan marker hanya pada NAMA cookie, bukan value: cookie seperti
        // "theme=author_dark" tidak boleh terbaca sebagai sesi login.
        val names = cookies.split(';').map { it.substringBefore('=').trim() }
        return effective.any { marker ->
            names.any { name -> name.contains(marker, ignoreCase = true) }
        }
    }
}
