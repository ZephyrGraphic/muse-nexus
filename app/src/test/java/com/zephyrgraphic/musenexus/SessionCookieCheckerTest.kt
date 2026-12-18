package com.zephyrgraphic.musenexus

import com.zephyrgraphic.musenexus.data.webview.EmailDetector
import com.zephyrgraphic.musenexus.data.webview.SessionCookieChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionCookieCheckerTest {
    @Test
    fun sessionMarkerDetected() {
        assertTrue(SessionCookieChecker.containsSessionMarker("session_token=abc; theme=dark"))
        assertTrue(SessionCookieChecker.containsSessionMarker("__Secure-next-auth.session-token=xyz"))
    }

    @Test
    fun noMarkerMeansLoggedOut() {
        assertFalse(SessionCookieChecker.containsSessionMarker("theme=dark; lang=id"))
        assertFalse(SessionCookieChecker.containsSessionMarker(""))
        assertFalse(SessionCookieChecker.containsSessionMarker(null))
    }

    @Test
    fun markerInValueOnlyMeansLoggedOut() {
        // Marker hanya dicocokkan pada nama cookie, bukan value.
        assertFalse(SessionCookieChecker.containsSessionMarker("theme=author_dark; pref=session"))
        assertTrue(SessionCookieChecker.containsSessionMarker("theme=dark; session_token=abc"))
    }

    @Test
    fun emailResultUnwrapped() {
        assertEquals("user@example.com", EmailDetector.parseResult("\"user@example.com\""))
        assertNull(EmailDetector.parseResult("\"\""))
        assertNull(EmailDetector.parseResult("null"))
        assertNull(EmailDetector.parseResult(null))
    }
}
