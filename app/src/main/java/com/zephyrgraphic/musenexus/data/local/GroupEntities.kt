package com.zephyrgraphic.musenexus.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/** Orchestration mode for a persistent multi-account group room (v2.0). */
enum class RoomMode(val label: String, val shortDesc: String) {
    ROUNDTABLE("Roundtable A2A", "Akun saling sahut otomatis hingga batas ronde"),
    MENTION("@Mention", "Panggil akun spesifik lewat @NamaAkun atau @all"),
    REVIEW("Review & Revisi", "Akun 1 buat draf -> Akun 2 kritik -> Akun 1 revisi"),
    BROADCAST_POOL("Broadcast / Pool", "Kirim paralel atau bagi batch ke semua anggota"),
    COMMANDER("Commander Dispatch", "1 Komandan pecah tugas -> bagi ke tim -> sintesis akhir");

    companion object {
        fun fromStored(raw: String?): RoomMode =
            entries.firstOrNull { it.name == raw } ?: ROUNDTABLE
    }
}

enum class SenderType { USER, AGENT, SYSTEM }

enum class MessageStatus {
    PENDING_APPROVAL,
    SENDING,
    STREAMING,
    DONE,
    NEEDS_MANUAL,
    FAILED
}

@Entity(tableName = "group_rooms")
data class GroupRoomEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val mode: String = RoomMode.ROUNDTABLE.name,
    val maxAutoTurns: Int = 4,
    val approvalGateEnabled: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastMessagePreview: String? = null,
    /** Designated Commander account ID when mode == COMMANDER (v3.0). */
    val commanderAccountId: String? = null
) {
    fun parsedMode(): RoomMode = RoomMode.fromStored(mode)
}

@Entity(
    tableName = "group_members",
    primaryKeys = ["roomId", "accountId"],
    foreignKeys = [
        ForeignKey(
            entity = GroupRoomEntity::class,
            parentColumns = ["id"],
            childColumns = ["roomId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["roomId"]),
        Index(value = ["accountId"])
    ]
)
data class GroupMemberEntity(
    val roomId: String,
    val accountId: String,
    val orderIndex: Int = 0,
    val rolePrompt: String? = null,
    val threadUrl: String? = null,
    val lastSyncedMessageId: Long = 0L,
    val isMuted: Boolean = false
)

@Entity(
    tableName = "group_messages",
    foreignKeys = [
        ForeignKey(
            entity = GroupRoomEntity::class,
            parentColumns = ["id"],
            childColumns = ["roomId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["roomId", "id"])
    ]
)
data class GroupMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val roomId: String,
    val senderType: String,
    val senderAccountId: String? = null,
    val senderName: String,
    val content: String,
    val status: String = MessageStatus.DONE.name,
    val turnNumber: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun parsedSenderType(): SenderType =
        SenderType.entries.firstOrNull { it.name == senderType } ?: SenderType.SYSTEM

    fun parsedStatus(): MessageStatus =
        MessageStatus.entries.firstOrNull { it.name == status } ?: MessageStatus.DONE
}
