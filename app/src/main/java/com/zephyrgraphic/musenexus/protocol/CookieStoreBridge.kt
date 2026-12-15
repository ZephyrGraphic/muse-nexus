package com.zephyrgraphic.musenexus.protocol

import android.webkit.CookieManager
import androidx.webkit.ProfileStore
import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.local.ProviderType
import com.zephyrgraphic.musenexus.data.webview.ProfileManager

/**
 * Android WebKit CookieStore bridge for per-profile Cookie Import/Export
 * and live header extraction for [MuseProtocolClient].
 */
object CookieStoreBridge {

    data class ImportSummary(
        val importedCount: Int,
        val domains: List<String>
    )

    fun cookieManagerFor(profileId: String): CookieManager =
        if (ProfileManager.isMultiProfileSupported()) {
            ProfileStore.getInstance().getOrCreateProfile(profileId).cookieManager
        } else {
            CookieManager.getInstance()
        }

    /**
     * Parses [rawInput] (Netscape cookies.txt, JSON array, or raw Cookie header)
     * and writes matching cookies directly into [account]'s isolated WebView profile.
     */
    fun importIntoAccount(account: AccountEntity, rawInput: String): ImportSummary {
        val provider = account.parsedProvider()
        val allowed = CookieImporter.allowedDomainsFor(provider, account.siteUrl)
        val defaultDomain = when (provider) {
            ProviderType.MUSE -> "muse.ai"
            ProviderType.CUSTOM_SITE -> SiteAdapterPresets.extractHost(account.siteUrl).ifBlank { "muse.ai" }
            ProviderType.OPENAI_API -> return ImportSummary(0, emptyList())
        }
        val parsed = CookieImporter.parse(
            rawInput = rawInput,
            defaultDomain = defaultDomain,
            allowedDomains = allowed
        )
        if (parsed.isEmpty()) return ImportSummary(0, emptyList())

        val cm = cookieManagerFor(account.profileId)
        cm.setAcceptCookie(true)
        for (c in parsed) {
            cm.setCookie(c.targetUrl(), c.toSetCookieHeader())
        }
        cm.flush()
        val distinctDomains = parsed.map { it.domain.trim().trimStart('.').lowercase() }.distinct()
        return ImportSummary(parsed.size, distinctDomains)
    }

    /**
     * Extracts a deduplicated HTTP `Cookie:` header string from [account]'s isolated profile.
     * For Muse accounts, merges `.muse.ai` and `.meta.com` cookies matching MAAM behavior.
     */
    fun exportCookieHeader(account: AccountEntity): String {
        val provider = account.parsedProvider()
        if (provider == ProviderType.OPENAI_API) return ""
        val urls = when (provider) {
            ProviderType.MUSE -> listOf("https://muse.ai", "https://www.muse.ai", "https://meta.com")
            ProviderType.CUSTOM_SITE -> listOfNotNull(
                account.siteUrl?.takeIf { it.isNotBlank() },
                account.lastUrl?.takeIf { it.isNotBlank() }
            ).distinct()
            ProviderType.OPENAI_API -> emptyList()
        }
        if (urls.isEmpty()) return ""

        val merged = linkedMapOf<String, String>()
        for (url in urls) {
            val raw = runCatching { ProfileManager.cookiesFor(account.profileId, url) }.getOrNull()
            if (raw.isNullOrBlank()) continue
            for (part in raw.split(";")) {
                val eq = part.indexOf('=')
                if (eq <= 0) continue
                val name = part.substring(0, eq).trim()
                val value = part.substring(eq + 1).trim()
                if (name.isNotEmpty() && !merged.containsKey(name)) {
                    merged[name] = value
                }
            }
        }
        return merged.entries.joinToString("; ") { (k, v) -> "$k=$v" }
    }
}
