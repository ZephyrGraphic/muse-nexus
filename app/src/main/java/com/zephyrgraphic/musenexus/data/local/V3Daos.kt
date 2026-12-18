package com.zephyrgraphic.musenexus.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DirectMessageDao {
    @Query("SELECT * FROM direct_messages WHERE accountId = :accountId ORDER BY id ASC")
    fun observeMessages(accountId: String): Flow<List<DirectMessageEntity>>

    @Query("SELECT * FROM direct_messages WHERE accountId = :accountId ORDER BY id ASC")
    suspend fun getMessagesOnce(accountId: String): List<DirectMessageEntity>

    @Query(
        "SELECT dm.* FROM direct_messages dm " +
            "INNER JOIN (SELECT accountId, MAX(id) AS maxId FROM direct_messages GROUP BY accountId) latest " +
            "ON dm.accountId = latest.accountId AND dm.id = latest.maxId " +
            "ORDER BY dm.createdAt DESC"
    )
    fun observeLatestMessagePerAccount(): Flow<List<DirectMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: DirectMessageEntity): Long

    @Query("UPDATE direct_messages SET content = :content, status = :status WHERE id = :id")
    suspend fun update(id: Long, content: String, status: String)

    @Query("DELETE FROM direct_messages WHERE accountId = :accountId")
    suspend fun clearForAccount(accountId: String)
}

@Dao
interface ProxyPoolDao {
    @Query("SELECT * FROM proxy_pools ORDER BY updatedAt DESC")
    fun observePools(): Flow<List<ProxyPoolEntity>>

    @Query("SELECT * FROM proxy_pools ORDER BY updatedAt DESC")
    suspend fun getPoolsOnce(): List<ProxyPoolEntity>

    @Query("SELECT * FROM proxy_pools WHERE id = :id")
    suspend fun getPoolById(id: String): ProxyPoolEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(pool: ProxyPoolEntity)

    @Query("UPDATE proxy_pools SET lastTestSummary = :summary, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateTestSummary(id: String, summary: String?, updatedAt: Long)

    @Query("DELETE FROM proxy_pools WHERE id = :id")
    suspend fun deleteById(id: String)
}
