package com.swordfish.lemuroid.lib.library.db.dao

import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile

/** Additive, transactional identity adoption; no access to ROMs, settings or save files. */
object PlayerProfileSchema {
    internal fun create(database: SupportSQLiteDatabase) {
        database.execSQL(
            """
            CREATE TABLE `player_profiles` (
                `profileId` TEXT NOT NULL PRIMARY KEY,
                `displayName` TEXT NOT NULL,
                `role` TEXT NOT NULL,
                `avatarRef` TEXT,
                `themeId` TEXT,
                `createdAt` INTEGER NOT NULL,
                `archived` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
    }

    internal fun seedOwner(database: SupportSQLiteDatabase) {
        database.execSQL(
            """
            INSERT INTO player_profiles (profileId, displayName, role, avatarRef, themeId, createdAt, archived)
            VALUES (?, ?, ?, NULL, NULL, ?, 0)
            """.trimIndent(),
            arrayOf(
                PlayerProfile.LEGACY_OWNER_ID,
                "Owner",
                PlayerProfile.Role.MANAGER.name,
                System.currentTimeMillis(),
            ),
        )
    }

    object CALLBACK : RoomDatabase.Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            super.onCreate(db)
            seedOwner(db)
        }
    }
}
