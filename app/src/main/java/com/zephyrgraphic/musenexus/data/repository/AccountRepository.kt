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

    suspend fun checkLoginStatus(account: AccountEntity): Boolean {
        val loggedIn = ProfileManager.isLoggedIn(account.profileId)
        if (loggedIn != account.isLoggedIn) dao.updateLoginStatus(account.id, loggedIn)
        return loggedIn
    }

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
}
