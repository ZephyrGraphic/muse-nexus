package com.zephyrgraphic.musenexus.data.repository

import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.local.GroupDao
import com.zephyrgraphic.musenexus.data.local.GroupMemberEntity
import com.zephyrgraphic.musenexus.data.local.GroupMessageEntity
import com.zephyrgraphic.musenexus.data.local.GroupRoomEntity
import com.zephyrgraphic.musenexus.data.local.MessageStatus
import com.zephyrgraphic.musenexus.data.local.RoomMode
import com.zephyrgraphic.musenexus.data.local.SenderType
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GroupRepository @Inject constructor(
    private val dao: GroupDao
) {
    fun observeRooms(): Flow<List<GroupRoomEntity>> = dao.observeRooms()

    fun observeRoom(roomId: String): Flow<GroupRoomEntity?> = dao.observeRoom(roomId)

    suspend fun getRoomById(roomId: String): GroupRoomEntity? = dao.getRoomById(roomId)

    fun observeMembers(roomId: String): Flow<List<GroupMemberEntity>> = dao.observeMembers(roomId)

    suspend fun getMembersOnce(roomId: String): List<GroupMemberEntity> = dao.getMembersOnce(roomId)

    fun observeMessages(roomId: String): Flow<List<GroupMessageEntity>> = dao.observeMessages(roomId)

    suspend fun getMessagesOnce(roomId: String): List<GroupMessageEntity> = dao.getMessagesOnce(roomId)

    suspend fun getMessagesAfter(roomId: String, afterId: Long): List<GroupMessageEntity> =
        dao.getMessagesAfter(roomId, afterId)

    suspend fun createRoom(
        name: String,
        mode: RoomMode,
        members: List<Pair<AccountEntity, String?>>,
        maxAutoTurns: Int = 4,
        approvalGateEnabled: Boolean = false,
        commanderAccountId: String? = null
    ): GroupRoomEntity {
        val now = System.currentTimeMillis()
        val resolvedCommander = if (mode == RoomMode.COMMANDER) {
            commanderAccountId ?: members.firstOrNull()?.first?.id
        } else {
            commanderAccountId
        }
        val room = GroupRoomEntity(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { "Grup Muse" },
            mode = mode.name,
            maxAutoTurns = maxAutoTurns.coerceIn(1, 20),
            approvalGateEnabled = approvalGateEnabled,
            createdAt = now,
            updatedAt = now,
            commanderAccountId = resolvedCommander
        )
        dao.upsertRoom(room)
        val memberRows = members.mapIndexed { idx, (account, role) ->
            GroupMemberEntity(
                roomId = room.id,
                accountId = account.id,
                orderIndex = idx,
                rolePrompt = role?.trim()?.ifEmpty { null } ?: account.defaultRole
            )
        }
        dao.upsertMembers(memberRows)
        return room
    }

    suspend fun updateRoomMode(roomId: String, mode: RoomMode) {
        dao.updateRoomMode(roomId, mode.name, System.currentTimeMillis())
    }

    suspend fun updateRoomCommander(roomId: String, commanderAccountId: String?) {
        dao.updateRoomCommander(roomId, commanderAccountId, System.currentTimeMillis())
    }

    suspend fun updateRoomPolicy(roomId: String, maxAutoTurns: Int, approvalGateEnabled: Boolean) {
        dao.updateRoomPolicy(
            roomId = roomId,
            maxTurns = maxAutoTurns.coerceIn(1, 20),
            approvalGate = approvalGateEnabled,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun renameRoom(roomId: String, name: String) {
        val trimmed = name.trim()
        if (trimmed.isNotEmpty()) {
            dao.renameRoom(roomId, trimmed, System.currentTimeMillis())
        }
    }

    suspend fun deleteRoom(roomId: String) = dao.deleteRoom(roomId)

    suspend fun upsertMember(member: GroupMemberEntity) = dao.upsertMember(member)

    suspend fun removeMember(roomId: String, accountId: String) = dao.removeMember(roomId, accountId)

    suspend fun updateMemberThreadUrl(roomId: String, accountId: String, url: String?) =
        dao.updateMemberThreadUrl(roomId, accountId, url)

    suspend fun updateMemberLastSynced(roomId: String, accountId: String, messageId: Long) =
        dao.updateMemberLastSynced(roomId, accountId, messageId)

    suspend fun updateMemberRole(roomId: String, accountId: String, rolePrompt: String?) =
        dao.updateMemberRole(roomId, accountId, rolePrompt?.trim()?.ifEmpty { null })

    suspend fun updateMemberMuted(roomId: String, accountId: String, muted: Boolean) =
        dao.updateMemberMuted(roomId, accountId, muted)

    suspend fun appendMessage(
        roomId: String,
        senderType: SenderType,
        senderAccountId: String?,
        senderName: String,
        content: String,
        status: MessageStatus = MessageStatus.DONE,
        turnNumber: Int = 0
    ): Long {
        val now = System.currentTimeMillis()
        val id = dao.insertMessage(
            GroupMessageEntity(
                roomId = roomId,
                senderType = senderType.name,
                senderAccountId = senderAccountId,
                senderName = senderName,
                content = content,
                status = status.name,
                turnNumber = turnNumber,
                createdAt = now
            )
        )
        val preview = "$senderName: ${content.replace('\n', ' ').trim()}".take(100)
        dao.touchRoom(roomId, preview, now)
        return id
    }

    suspend fun updateMessage(roomId: String, messageId: Long, senderName: String, content: String, status: MessageStatus) {
        dao.updateMessage(messageId, content, status.name)
        if (content.isNotBlank()) {
            val preview = "$senderName: ${content.replace('\n', ' ').trim()}".take(100)
            dao.touchRoom(roomId, preview, System.currentTimeMillis())
        }
    }

    suspend fun clearMessages(roomId: String) {
        dao.clearMessages(roomId)
        val members = dao.getMembersOnce(roomId)
        for (member in members) {
            dao.updateMemberLastSynced(roomId, member.accountId, 0L)
        }
        dao.touchRoom(roomId, null, System.currentTimeMillis())
    }
}
