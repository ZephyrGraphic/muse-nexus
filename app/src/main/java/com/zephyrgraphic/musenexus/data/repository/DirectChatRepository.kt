package com.zephyrgraphic.musenexus.data.repository

import com.zephyrgraphic.musenexus.data.local.DirectMessageDao
import com.zephyrgraphic.musenexus.data.local.DirectMessageEntity
import com.zephyrgraphic.musenexus.data.local.MessageStatus
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DirectChatRepository @Inject constructor(
    private val dao: DirectMessageDao
) {
    fun observeMessages(accountId: String): Flow<List<DirectMessageEntity>> =
        dao.observeMessages(accountId)

    suspend fun getMessagesOnce(accountId: String): List<DirectMessageEntity> =
        dao.getMessagesOnce(accountId)

    fun observeLatestMessagePerAccount(): Flow<List<DirectMessageEntity>> =
        dao.observeLatestMessagePerAccount()

    suspend fun appendMessage(
        accountId: String,
        role: String,
        content: String,
        status: MessageStatus = MessageStatus.DONE
    ): Long = dao.insert(
        DirectMessageEntity(
            accountId = accountId,
            role = role,
            content = content,
            status = status.name,
            createdAt = System.currentTimeMillis()
        )
    )

    suspend fun updateMessage(id: Long, content: String, status: MessageStatus) {
        dao.update(id, content, status.name)
    }

    suspend fun clearConversation(accountId: String) {
        dao.clearForAccount(accountId)
    }
}
