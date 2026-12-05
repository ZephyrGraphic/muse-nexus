package com.zephyrgraphic.musenexus.data.webview

import android.webkit.CookieManager
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * Single access point for AndroidX WebKit MULTI_PROFILE isolation
 * (Advanced PRD AF-01, risk mitigation: if the ProfileStore API changes,
 * only this class changes).
 *
 * Verified API surface (androidx.webkit 1.12.0, developer.android.com):
 * - ProfileStore.getInstance().getOrCreateProfile(name: String): Profile
 * - WebViewCompat.setProfile(webView: WebView, profileName: String)
 * - Profile.getCookieManager(): CookieManager
 */
object ProfileManager {

    const val MUSE_URL = "https://muse.ai"

    // Heuristic session-cookie markers. The exact Muse.ai session cookie
    // name is NOT yet verified against a live login; login detection also
    // treats any non-empty cookie set for muse.ai after a page finish as a
    // weak signal only when one of these markers is present.
    private val SESSION_MARKERS = listOf("session", "__Secure-", "auth")

    fun isMultiProfileSupported(): Boolean =
        WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    /** Attach [profileId] to [webView]. Must be called before loadUrl. */
    fun attachProfile(webView: WebView, profileId: String) {
        if (!isMultiProfileSupported()) return
        ProfileStore.getInstance().getOrCreateProfile(profileId)
        WebViewCompat.setProfile(webView, profileId)
    }

    /** True when the profile that owns [profileId] holds a session-like cookie for muse.ai. */
    fun isLoggedIn(profileId: String): Boolean {
        val cookies: String? = if (isMultiProfileSupported()) {
            ProfileStore.getInstance().getProfile(profileId)?.cookieManager?.getCookie(MUSE_URL)
        } else {
            CookieManager.getInstance().getCookie(MUSE_URL)
        }
        if (cookies.isNullOrBlank()) return false
        return SESSION_MARKERS.any { marker -> cookies.contains(marker, ignoreCase = true) }
    }

    /**
     * Delete a profile's browsing data. Throws IllegalStateException when a
     * live WebView still uses the profile (PRD 5.1 business rule) - callers
     * must destroy the account's WebView first. Returns false when unsupported.
     */
    fun deleteProfile(profileId: String): Boolean {
        if (!isMultiProfileSupported()) return false
        return ProfileStore.getInstance().deleteProfile(profileId)
    }
}
