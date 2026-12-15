package com.zephyrgraphic.musenexus.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GroupDao {
    @Query("SELECT * FROM group_rooms ORDER BY updatedAt DESC")
    fun observeRooms(): Flow<List<GroupRoomEntity>>

    @Query("SELECT * FROM group_rooms WHERE id = :roomId")
    fun observeRoom(roomId: String): Flow<GroupRoomEntity?>

    @Query("SELECT * FROM group_rooms WHERE id = :roomId")
    suspend fun getRoomById(roomId: String): GroupRoomEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoom(room: GroupRoomEntity)

    @Query("UPDATE group_rooms SET mode = :mode, updatedAt = :updatedAt WHERE id = :roomId")
    suspend fun updateRoomMode(roomId: String, mode: String, updatedAt: Long)

    @Query("UPDATE group_rooms SET commanderAccountId = :commanderId, updatedAt = :updatedAt WHERE id = :roomId")
    suspend fun updateRoomCommander(roomId: String, commanderId: String?, updatedAt: Long)

    @Query(
        "UPDATE group_rooms SET maxAutoTurns = :maxTurns, approvalGateEnabled = :approvalGate, " +
            "updatedAt = :updatedAt WHERE id = :roomId"
    )
    suspend fun updateRoomPolicy(roomId: String, maxTurns: Int, approvalGate: Boolean, updatedAt: Long)

    @Query("UPDATE group_rooms SET name = :name, updatedAt = :updatedAt WHERE id = :roomId")
    suspend fun renameRoom(roomId: String, name: String, updatedAt: Long)

    @Query("UPDATE group_rooms SET lastMessagePreview = :preview, updatedAt = :updatedAt WHERE id = :roomId")
    suspend fun touchRoom(roomId: String, preview: String?, updatedAt: Long)

    @Query("DELETE FROM group_rooms WHERE id = :roomId")
    suspend fun deleteRoom(roomId: String)

    @Query("SELECT * FROM group_members WHERE roomId = :roomId ORDER BY orderIndex ASC")
    fun observeMembers(roomId: String): Flow<List<GroupMemberEntity>>

    @Query("SELECT * FROM group_members WHERE roomId = :roomId ORDER BY orderIndex ASC")
    suspend fun getMembersOnce(roomId: String): List<GroupMemberEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMember(member: GroupMemberEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMembers(members: List<GroupMemberEntity>)

    @Query("DELETE FROM group_members WHERE roomId = :roomId AND accountId = :accountId")
    suspend fun removeMember(roomId: String, accountId: String)

    @Query("UPDATE group_members SET threadUrl = :url WHERE roomId = :roomId AND accountId = :accountId")
    suspend fun updateMemberThreadUrl(roomId: String, accountId: String, url: String?)

    @Query("UPDATE group_members SET lastSyncedMessageId = :messageId WHERE roomId = :roomId AND accountId = :accountId")
    suspend fun updateMemberLastSynced(roomId: String, accountId: String, messageId: Long)

    @Query("UPDATE group_members SET rolePrompt = :rolePrompt WHERE roomId = :roomId AND accountId = :accountId")
    suspend fun updateMemberRole(roomId: String, accountId: String, rolePrompt: String?)

    @Query("UPDATE group_members SET isMuted = :muted WHERE roomId = :roomId AND accountId = :accountId")
    suspend fun updateMemberMuted(roomId: String, accountId: String, muted: Boolean)

    @Query("SELECT * FROM group_messages WHERE roomId = :roomId ORDER BY id ASC")
    fun observeMessages(roomId: String): Flow<List<GroupMessageEntity>>

    @Query("SELECT * FROM group_messages WHERE roomId = :roomId ORDER BY id ASC")
    suspend fun getMessagesOnce(roomId: String): List<GroupMessageEntity>

    @Query("SELECT * FROM group_messages WHERE roomId = :roomId AND id > :afterId ORDER BY id ASC")
    suspend fun getMessagesAfter(roomId: String, afterId: Long): List<GroupMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: GroupMessageEntity): Long

    @Query("UPDATE group_messages SET content = :content, status = :status WHERE id = :messageId")
    suspend fun updateMessage(messageId: Long, content: String, status: String)

    @Query("DELETE FROM group_messages WHERE roomId = :roomId")
    suspend fun clearMessages(roomId: String)
}
