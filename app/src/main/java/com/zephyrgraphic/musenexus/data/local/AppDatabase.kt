package com.zephyrgraphic.musenexus.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        AccountEntity::class,
        GroupRoomEntity::class,
        GroupMemberEntity::class,
        GroupMessageEntity::class,
        DirectMessageEntity::class,
        ProxyPoolEntity::class
    ],
    version = 6,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun groupDao(): GroupDao
    abstract fun directMessageDao(): DirectMessageDao
    abstract fun proxyPoolDao(): ProxyPoolDao
}
