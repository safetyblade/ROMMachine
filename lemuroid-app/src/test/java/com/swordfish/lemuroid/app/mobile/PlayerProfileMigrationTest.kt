package com.swordfish.lemuroid.app.mobile

import android.app.Application
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.app.shared.game.pc.PcManagedSession
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.dao.Migrations
import com.swordfish.lemuroid.lib.library.db.dao.PlayerProfileSchema
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class PlayerProfileMigrationTest {
    @Test
    fun freshAndMigratedInstallationsKeepOneStableLocalManager() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        for (legacy in listOf(false, true)) {
            val name = "profile-foundation-$legacy"
            context.deleteDatabase(name)
            val save = File(context.filesDir, "$name.srm").apply { writeText("unchanged legacy save") }
            if (legacy) {
                val schema =
                    JSONObject(javaClass.getResource("/cartdeck-schema13.json")!!.readText())
                        .getJSONObject("database")
                val helper =
                    FrameworkSQLiteOpenHelperFactory().create(
                        SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(
                            object : SupportSQLiteOpenHelper.Callback(13) {
                                override fun onCreate(db: SupportSQLiteDatabase) {
                                    val entities = schema.getJSONArray("entities")
                                    for (i in 0 until entities.length()) {
                                        val entity = entities.getJSONObject(i)
                                        val table = entity.getString("tableName")
                                        db.execSQL(entity.getString("createSql").replace("\u0024{TABLE_NAME}", table))
                                        val indexes = entity.getJSONArray("indices")
                                        for (j in 0 until indexes.length()) {
                                            val sql = indexes.getJSONObject(j).getString("createSql")
                                            db.execSQL(sql.replace("\u0024{TABLE_NAME}", table))
                                        }
                                    }
                                    val setup = schema.getJSONArray("setupQueries")
                                    for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
                                    db.execSQL(
                                        """
                                        INSERT INTO games (id,fileName,fileUri,title,systemId,lastIndexedAt,isFavorite,
                                            cartridgeId,legacyFileName,legacySourceUri)
                                        VALUES (41,'game.gb','content://fixture/game','Game','gb',123,1,
                                            '11111111-1111-4111-8111-111111111111','game.gb','content://fixture/game')
                                        """.trimIndent(),
                                    )
                                }

                                override fun onUpgrade(
                                    db: SupportSQLiteDatabase,
                                    oldVersion: Int,
                                    newVersion: Int,
                                ) = Unit
                            },
                        ).build(),
                    )
                assertEquals(13, helper.writableDatabase.version)
                helper.close()
            }

            fun open() =
                Room.databaseBuilder(context, RetrogradeDatabase::class.java, name)
                    .addCallback(PlayerProfileSchema.CALLBACK)
                    .addMigrations(Migrations.VERSION_13_14)
                    .allowMainThreadQueries()
                    .build()
            try {
                val first = open()
                val owner =
                    try {
                        assertEquals(14, first.openHelper.writableDatabase.version)
                        val player = first.playerProfileDao().selectAll().single()
                        assertEquals(PcManagedSession.localOwner.toString(), player.profileId)
                        assertEquals(PlayerProfile.Role.MANAGER.name, player.role)
                        assertFalse(player.archived)
                        assertFalse(PlayerProfile.MULTI_PLAYER_ENABLED)
                        if (legacy) {
                            first.openHelper.writableDatabase.query(
                                "SELECT cartridgeId, legacyFileName, isFavorite FROM games WHERE id = 41",
                            ).use {
                                assertTrue(it.moveToFirst())
                                assertEquals("11111111-1111-4111-8111-111111111111", it.getString(0))
                                assertEquals("game.gb", it.getString(1))
                                assertEquals(1, it.getInt(2))
                            }
                        }
                        player
                    } finally {
                        first.close()
                    }
                val reopened = open()
                try {
                    assertEquals(owner, reopened.playerProfileDao().selectAll().single())
                    assertEquals(owner, reopened.playerProfileDao().find(owner.profileId))
                    assertEquals("unchanged legacy save", save.readText())
                } finally {
                    reopened.close()
                }
            } finally {
                context.deleteDatabase(name)
                save.delete()
            }
        }
    }
}
