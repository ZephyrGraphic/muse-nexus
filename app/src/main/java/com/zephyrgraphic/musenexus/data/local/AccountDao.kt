package com.zephyrgraphic.musenexus.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY lastUsedTimestamp DESC")
    fun getAllAccounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun getAccountById(id: String): AccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAccount(account: AccountEntity)

    @Query("UPDATE accounts SET isLoggedIn = :isLoggedIn WHERE id = :id")
    suspend fun updateLoginStatus(id: String, isLoggedIn: Boolean)

    @Query("UPDATE accounts SET lastUsedTimestamp = :timestamp WHERE id = :id")
    suspend fun updateLastUsed(id: String, timestamp: Long)

    @Query("UPDATE accounts SET lastUrl = :url WHERE id = :id")
    suspend fun updateLastUrl(id: String, url: String?)

    @Query("UPDATE accounts SET email = :email WHERE id = :id")
    suspend fun updateEmail(id: String, email: String?)

    @Query("UPDATE accounts SET displayName = :name WHERE id = :id")
    suspend fun updateDisplayName(id: String, name: String)

    @Query("UPDATE accounts SET quotaInfo = :quota, quotaSyncedAt = :syncedAt WHERE id = :id")
    suspend fun updateQuota(id: String, quota: String?, syncedAt: Long)

    @Query("UPDATE accounts SET proxyHost = :host, proxyPort = :port WHERE id = :id")
    suspend fun updateProxy(id: String, host: String?, port: Int?)

    @Query("UPDATE accounts SET notifyEnabled = :enabled WHERE id = :id")
    suspend fun updateNotifyEnabled(id: String, enabled: Boolean)

    @Query("UPDATE accounts SET defaultRole = :role WHERE id = :id")
    suspend fun updateDefaultRole(id: String, role: String?)

    @Query("UPDATE accounts SET lastHealthCheckAt = :checkedAt, lastError = :error WHERE id = :id")
    suspend fun updateHealthCheck(id: String, checkedAt: Long, error: String?)

    @Query(
        "UPDATE accounts SET quotaInfo = :quotaInfo, quotaPercent = :quotaPercent, " +
            "quotaResetText = :resetText, extraQuotaInfo = :extraQuota, quotaSyncedAt = :syncedAt WHERE id = :id"
    )
    suspend fun updateRichQuota(
        id: String,
        quotaInfo: String?,
        quotaPercent: Int?,
        resetText: String?,
        extraQuota: String?,
        syncedAt: Long
    )

    @Query("UPDATE accounts SET lightweightMode = :enabled WHERE id = :id")
    suspend fun updateLightweightMode(id: String, enabled: Boolean)

    @Query(
        "UPDATE accounts SET proxyPoolId = :poolId, proxyUrlOverride = :urlOverride, " +
            "proxySessionSalt = :sessionSalt WHERE id = :id"
    )
    suspend fun updateAdvancedProxy(id: String, poolId: String?, urlOverride: String?, sessionSalt: String?)

    @Query("UPDATE accounts SET proxySessionSalt = :salt WHERE id = :id")
    suspend fun updateProxySessionSalt(id: String, salt: String)

    @Query("UPDATE accounts SET apiBaseUrl = :baseUrl, apiKey = :apiKey, apiModel = :model WHERE id = :id")
    suspend fun updateApiConfig(id: String, baseUrl: String?, apiKey: String?, model: String?)

    @Query("UPDATE accounts SET siteUrl = :siteUrl WHERE id = :id")
    suspend fun updateSiteUrl(id: String, siteUrl: String?)

    @Query("SELECT * FROM accounts ORDER BY lastUsedTimestamp DESC")
    suspend fun getAllAccountsOnce(): List<AccountEntity>

    @Delete
    suspend fun deleteAccount(account: AccountEntity)
}
