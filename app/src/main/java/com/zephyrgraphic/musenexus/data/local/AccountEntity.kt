package com.zephyrgraphic.musenexus.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/** Provider type supported in Muse Nexus v3.0 (ported from MAAM architecture). */
enum class ProviderType(val label: String, val shortTag: String) {
    MUSE("Muse · Meta", "MUSE"),
    OPENAI_API("OpenAI-Compatible API", "API"),
    CUSTOM_SITE("Custom Isolated Site", "WEB");

    companion object {
        fun fromStored(raw: String?): ProviderType =
            entries.firstOrNull { it.name == raw } ?: MUSE
    }
}

/**
 * One managed AI account (Muse.ai, OpenAI-compatible API, or Custom Isolated Site).
 * Web cookies/sessions live inside AndroidX WebKit ProfileStore [profileId].
 */
@Entity(
    tableName = "accounts",
    indices = [Index(value = ["profileId"], unique = true)]
)
data class AccountEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val displayName: String,
    val email: String? = null,
    val profileId: String,
    val isLoggedIn: Boolean = false,
    val lastUsedTimestamp: Long = 0L,
    val lastUrl: String? = null,
    /** Quota / usage text (e.g. "Sisa 78%" or plan label). */
    val quotaInfo: String? = null,
    val quotaSyncedAt: Long = 0L,
    /** Legacy per-account HTTP host/port (preserved for v1-v2 compatibility). */
    val proxyHost: String? = null,
    val proxyPort: Int? = null,
    /** Per-agent notification switch. */
    val notifyEnabled: Boolean = true,
    /** Default persona/role prompt when joining a group room. */
    val defaultRole: String? = null,
    /** Timestamp of latest health sweep / protocol check. */
    val lastHealthCheckAt: Long = 0L,
    /** Latest runtime / auth / rate-limit error note. */
    val lastError: String? = null,
    // --- v3.0 MAAM-inspired multi-provider, native protocol & proxy pool columns ---
    val providerType: String = ProviderType.MUSE.name,
    /** Target base URL for CUSTOM_SITE (e.g. https://chatgpt.com). */
    val siteUrl: String? = null,
    /** OpenAI-compatible API base URL (e.g. https://api.deepseek.com/v1). */
    val apiBaseUrl: String? = null,
    /** OpenAI-compatible API key (stored locally only). */
    val apiKey: String? = null,
    /** Selected model ID for OPENAI_API (e.g. deepseek-chat). */
    val apiModel: String? = null,
    /** Lightweight Native Direct Chat toggle (⚡) — defaults true for Muse & API. */
    val lightweightMode: Boolean = true,
    /** Remaining quota percentage (0..100) synced via native Muse protocol. */
    val quotaPercent: Int? = null,
    /** Short reset countdown label (e.g. "~3 jam lagi"). */
    val quotaResetText: String? = null,
    /** Extra / top-up quota summary if present. */
    val extraQuotaInfo: String? = null,
    /** Optional Router Proxy Pool ID binding. */
    val proxyPoolId: String? = null,
    /** Sticky session salt for `{session}` proxy templates (1-tap Rotate IP). */
    val proxySessionSalt: String? = null,
    /** Full proxy URL override supporting http/https/socks5 & auth/templates. */
    val proxyUrlOverride: String? = null
) {
    fun parsedProvider(): ProviderType = ProviderType.fromStored(providerType)

    fun effectiveStartUrl(defaultMuseUrl: String = "https://muse.ai"): String =
        when (parsedProvider()) {
            ProviderType.MUSE -> lastUrl?.takeIf { it.isNotBlank() } ?: defaultMuseUrl
            ProviderType.CUSTOM_SITE -> lastUrl?.takeIf { it.isNotBlank() }
                ?: siteUrl?.takeIf { it.isNotBlank() }
                ?: defaultMuseUrl
            ProviderType.OPENAI_API -> apiBaseUrl ?: ""
        }
}
