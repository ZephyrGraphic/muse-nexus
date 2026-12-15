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

    fun isMultiProfileSupported(): Boolean =
        WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    /** Attach [profileId] to [webView]. Must be called before loadUrl. */
    fun attachProfile(webView: WebView, profileId: String) {
        if (!isMultiProfileSupported()) return
        ProfileStore.getInstance().getOrCreateProfile(profileId)
        WebViewCompat.setProfile(webView, profileId)
    }

    /** True when the profile that owns [profileId] holds a session-like cookie for [baseUrl]. */
    fun isLoggedIn(
        profileId: String,
        baseUrl: String = MUSE_URL,
        customMarkers: List<String>? = null
    ): Boolean {
        val cookies = cookiesFor(profileId, baseUrl)
        return SessionCookieChecker.containsSessionMarker(cookies, customMarkers)
    }

    /** Privacy-safe cookie names only (no values) for Live Calibration Inspector. */
    fun cookieNamesFor(profileId: String, url: String = MUSE_URL): List<String> =
        CalibrationConfig.extractCookieNames(cookiesFor(profileId, url))

    /** Raw Cookie header for [url] from this profile's own cookie store (used for downloads). */
    fun cookiesFor(profileId: String, url: String): String? {
        return if (isMultiProfileSupported()) {
            ProfileStore.getInstance().getProfile(profileId)?.cookieManager?.getCookie(url)
        } else {
            CookieManager.getInstance().getCookie(url)
        }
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
