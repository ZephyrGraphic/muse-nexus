package com.zephyrgraphic.musenexus.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.zephyrgraphic.musenexus.data.local.AccountDao
import com.zephyrgraphic.musenexus.data.local.AppDatabase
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

    /** All migrations, shared with the home-screen widget's direct DB access. */
    val ALL_MIGRATIONS = arrayOf(migration1To2, migration2To3, migration3To4)

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "muse_nexus.db")
            .addMigrations(*ALL_MIGRATIONS)
            .build()

    @Provides
    fun provideAccountDao(db: AppDatabase): AccountDao = db.accountDao()
}
