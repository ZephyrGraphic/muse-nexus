package com.zephyrgraphic.musenexus.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * One Muse.ai account. Cookies/passwords are NEVER stored here:
 * the session lives inside the WebView profile named [profileId]
 * (see AndroidX WebKit ProfileStore, PRD F-02).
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
    /** Last quota/usage text scraped from the Muse.ai page (F-08), if detected. */
    val quotaInfo: String? = null,
    val quotaSyncedAt: Long = 0L,
    /** Optional per-account proxy (F-11), applied via ProxyController while this account is open. */
    val proxyHost: String? = null,
    val proxyPort: Int? = null,
    /** Per-agent notification switch (F-12 refinement, Haikal 2026-12-06). */
    val notifyEnabled: Boolean = true,
    /** Optional default persona/role prompt used when adding this account to a group room (v2.0). */
    val defaultRole: String? = null,
    /** Timestamp of the latest health sweep / session probe (v2.0). */
    val lastHealthCheckAt: Long = 0L,
    /** Last recorded runtime/rate-limit/session error note (v2.0). */
    val lastError: String? = null
)
