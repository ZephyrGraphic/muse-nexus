package com.zephyrgraphic.musenexus.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/** Persistent message row for Lightweight Native Direct Chat (⚡) per account (v3.0). */
@Entity(
    tableName = "direct_messages",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["accountId", "id"])]
)
data class DirectMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val accountId: String,
    val role: String, // USER, ASSISTANT, SYSTEM
    val content: String,
    val status: String = MessageStatus.DONE.name,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun parsedStatus(): MessageStatus =
        MessageStatus.entries.firstOrNull { it.name == status } ?: MessageStatus.DONE
}

/**
 * Router Proxy Pool entity (v3.0, ported from MAAM proxy pool architecture).
 * [nodesText] stores newline-separated HTTP/HTTPS/SOCKS5 URLs, port ranges
 * (e.g. `http://127.0.0.1:17891-17895`), and `{account}` / `{session}` / `{rand}` templates.
 */
@Entity(tableName = "proxy_pools")
data class ProxyPoolEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val nodesText: String,
    val dynamicRotation: Boolean = false,
    val lastTestSummary: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)
