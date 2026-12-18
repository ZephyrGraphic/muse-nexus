package com.zephyrgraphic.musenexus.data.repository

import com.zephyrgraphic.musenexus.data.local.AccountDao
import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.webview.ProfileManager
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AccountRepository @Inject constructor(
    private val dao: AccountDao
) {
    fun getAllAccounts(): Flow<List<AccountEntity>> = dao.getAllAccounts()

    suspend fun getAccountById(id: String): AccountEntity? = dao.getAccountById(id)

    suspend fun insertAccount(account: AccountEntity) = dao.insertAccount(account)

    suspend fun updateLoginStatus(id: String, isLoggedIn: Boolean) =
        dao.updateLoginStatus(id, isLoggedIn)

    suspend fun updateLastUsed(id: String, timestamp: Long) =
        dao.updateLastUsed(id, timestamp)

    suspend fun updateLastUrl(id: String, url: String?) = dao.updateLastUrl(id, url)

    suspend fun getAllAccountsOnce(): List<AccountEntity> = dao.getAllAccountsOnce()

    suspend fun checkLoginStatus(
        account: AccountEntity,
        cookieMarkers: List<String>? = null,
        baseUrl: String = ProfileManager.MUSE_URL
    ): Boolean {
        val loggedIn = ProfileManager.isLoggedIn(
            profileId = account.profileId,
            baseUrl = baseUrl,
            customMarkers = cookieMarkers
        )
        if (loggedIn != account.isLoggedIn) dao.updateLoginStatus(account.id, loggedIn)
        return loggedIn
    }

    suspend fun updateDefaultRole(id: String, role: String?) =
        dao.updateDefaultRole(id, role?.trim()?.ifEmpty { null })

    suspend fun updateHealthCheck(id: String, checkedAt: Long, error: String?) =
        dao.updateHealthCheck(id, checkedAt, error)

    suspend fun updateEmail(id: String, email: String?) = dao.updateEmail(id, email)

    suspend fun renameAccount(id: String, name: String) = dao.updateDisplayName(id, name)

    /** Deletes the account row, then its WebView profile data (best effort). */
    suspend fun deleteAccount(account: AccountEntity) {
        dao.deleteAccount(account)
        runCatching { ProfileManager.deleteProfile(account.profileId) }
    }

    /**
     * Logout: wipe the profile's cookies/storage but keep the account row.
     * The empty profile is recreated on the next open.
     */
    suspend fun logoutAccount(account: AccountEntity) {
        runCatching { ProfileManager.deleteProfile(account.profileId) }
        dao.updateLoginStatus(account.id, false)
        dao.updateQuota(account.id, null, 0L)
    }

    suspend fun setProxy(id: String, host: String?, port: Int?) = dao.updateProxy(id, host, port)

    suspend fun setNotifyEnabled(id: String, enabled: Boolean) = dao.updateNotifyEnabled(id, enabled)

    suspend fun updateQuota(id: String, quota: String?, syncedAt: Long) =
        dao.updateQuota(id, quota, syncedAt)

    suspend fun updateRichQuota(
        id: String,
        quotaInfo: String?,
        quotaPercent: Int?,
        resetText: String?,
        extraQuota: String?,
        syncedAt: Long = System.currentTimeMillis()
    ) = dao.updateRichQuota(id, quotaInfo, quotaPercent, resetText, extraQuota, syncedAt)

    suspend fun setLightweightMode(id: String, enabled: Boolean) =
        dao.updateLightweightMode(id, enabled)

    suspend fun setAdvancedProxy(id: String, poolId: String?, urlOverride: String?, sessionSalt: String?) =
        dao.updateAdvancedProxy(id, poolId, urlOverride?.trim()?.ifEmpty { null }, sessionSalt)

    suspend fun rotateProxySessionSalt(id: String, newSalt: String) =
        dao.updateProxySessionSalt(id, newSalt)

    suspend fun updateApiConfig(id: String, baseUrl: String?, apiKey: String?, model: String?) =
        dao.updateApiConfig(
            id,
            baseUrl?.trim()?.ifEmpty { null },
            apiKey?.trim()?.ifEmpty { null },
            model?.trim()?.ifEmpty { null }
        )

    suspend fun updateSiteUrl(id: String, siteUrl: String?) =
        dao.updateSiteUrl(id, siteUrl?.trim()?.ifEmpty { null })

    /**
     * Smart Switch (v3.0): picks the best ready account prioritizing logged-in accounts
     * with the highest remaining quota percentage.
     */
    suspend fun findSmartSwitchCandidate(excludeAccountId: String? = null): AccountEntity? {
        val all = dao.getAllAccountsOnce().filter { it.id != excludeAccountId }
        if (all.isEmpty()) return null
        return all.sortedWith(
            compareByDescending<AccountEntity> { it.isLoggedIn }
                .thenByDescending { it.quotaPercent ?: -1 }
                .thenByDescending { it.lastUsedTimestamp }
        ).firstOrNull()
    }
}
