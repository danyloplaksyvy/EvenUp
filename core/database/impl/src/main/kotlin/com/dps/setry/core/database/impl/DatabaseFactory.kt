package com.dps.setry.core.database.impl

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object DatabaseFactory {
    fun create(context: Context): RoomAccountCache {
        val database = Room.databaseBuilder(
            context.applicationContext,
            SetryDatabase::class.java,
            "setry_account_cache.db",
        ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build()
        return RoomAccountCache(database.accountCacheDao())
    }

    private val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL(
                """
                CREATE TABLE IF NOT EXISTS account_profiles_new (
                    ownerAccountId TEXT NOT NULL PRIMARY KEY,
                    username TEXT NOT NULL,
                    displayName TEXT NOT NULL,
                    avatarState TEXT NOT NULL,
                    avatarAvailable INTEGER NOT NULL,
                    avatarRevision INTEGER NOT NULL,
                    version INTEGER NOT NULL,
                    updatedAt TEXT NOT NULL
                )
                """.trimIndent(),
            )
            database.execSQL(
                """
                INSERT INTO account_profiles_new (
                    ownerAccountId, username, displayName, avatarState,
                    avatarAvailable, avatarRevision, version, updatedAt
                )
                SELECT ownerAccountId, username, displayName, 'NONE', 0, 0, version, updatedAt
                FROM account_profiles
                """.trimIndent(),
            )
            database.execSQL("DROP TABLE account_profiles")
            database.execSQL("ALTER TABLE account_profiles_new RENAME TO account_profiles")
        }
    }

    private val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL(
                "ALTER TABLE account_profiles ADD COLUMN googleAvatarSyncEnabled INTEGER NOT NULL DEFAULT 1",
            )
            database.execSQL(
                "ALTER TABLE account_profiles ADD COLUMN avatarSource TEXT NOT NULL DEFAULT 'NONE'",
            )
        }
    }

    private val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL("ALTER TABLE account_profiles ADD COLUMN characterKey TEXT")
        }
    }
}
