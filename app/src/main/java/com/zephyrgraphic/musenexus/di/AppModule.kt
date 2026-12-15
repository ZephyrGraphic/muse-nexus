package com.zephyrgraphic.musenexus.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.zephyrgraphic.musenexus.data.local.AccountDao
import com.zephyrgraphic.musenexus.data.local.AppDatabase
import com.zephyrgraphic.musenexus.data.local.GroupDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    private val migration1To2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE accounts ADD COLUMN quotaInfo TEXT")
            db.execSQL("ALTER TABLE accounts ADD COLUMN quotaSyncedAt INTEGER NOT NULL DEFAULT 0")
        }
    }

    private val migration2To3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE accounts ADD COLUMN proxyHost TEXT")
            db.execSQL("ALTER TABLE accounts ADD COLUMN proxyPort INTEGER")
        }
    }

    private val migration3To4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE accounts ADD COLUMN notifyEnabled INTEGER NOT NULL DEFAULT 1")
        }
    }

    private val migration4To5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE accounts ADD COLUMN defaultRole TEXT")
            db.execSQL("ALTER TABLE accounts ADD COLUMN lastHealthCheckAt INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE accounts ADD COLUMN lastError TEXT")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS group_rooms (
                    id TEXT NOT NULL,
                    name TEXT NOT NULL,
                    mode TEXT NOT NULL,
                    maxAutoTurns INTEGER NOT NULL,
                    approvalGateEnabled INTEGER NOT NULL,
                    createdAt INTEGER NOT NULL,
                    updatedAt INTEGER NOT NULL,
                    lastMessagePreview TEXT,
                    PRIMARY KEY(id)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS group_members (
                    roomId TEXT NOT NULL,
                    accountId TEXT NOT NULL,
                    orderIndex INTEGER NOT NULL,
                    rolePrompt TEXT,
                    threadUrl TEXT,
                    lastSyncedMessageId INTEGER NOT NULL,
                    isMuted INTEGER NOT NULL,
                    PRIMARY KEY(roomId, accountId),
                    FOREIGN KEY(roomId) REFERENCES group_rooms(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(accountId) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS index_group_members_roomId ON group_members(roomId)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_group_members_accountId ON group_members(accountId)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS group_messages (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    roomId TEXT NOT NULL,
                    senderType TEXT NOT NULL,
                    senderAccountId TEXT,
                    senderName TEXT NOT NULL,
                    content TEXT NOT NULL,
                    status TEXT NOT NULL,
                    turnNumber INTEGER NOT NULL,
                    createdAt INTEGER NOT NULL,
                    FOREIGN KEY(roomId) REFERENCES group_rooms(id) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS index_group_messages_roomId_id ON group_messages(roomId, id)")
        }
    }

    /** All migrations, shared with the home-screen widget's direct DB access. */
    val ALL_MIGRATIONS = arrayOf(migration1To2, migration2To3, migration3To4, migration4To5)

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "muse_nexus.db")
            .addMigrations(*ALL_MIGRATIONS)
            .build()

    @Provides
    fun provideAccountDao(db: AppDatabase): AccountDao = db.accountDao()

    @Provides
    fun provideGroupDao(db: AppDatabase): GroupDao = db.groupDao()
}
