package com.swordfish.lemuroid.lib.game.rii

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// Runs on ART so Android's regex engine, XML parser, storage and SQLite are all exercised.
@RunWith(AndroidJUnit4::class)
class RiivolutionAndroidTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val session = "rii-test-${UUID.randomUUID()}"
    private val cache = File(context.cacheDir, session).canonicalFile.apply { check(mkdir()) }
    private val files = File(context.noBackupFilesDir, session).canonicalFile
    private val stage = File(cache, "stage")
    private val disc = WiiDisc("RMCE01", 0, 2)
    private val image =
        File(cache, "original.iso").apply {
            writeBytes(
                ByteBuffer.allocate(256).put("RMCE01".toByteArray()).put(0).put(2).putInt(24, 0x5d1c9ea3).array(),
            )
        }
    private val base = Game(0, image.name, image.toURI().toString(), "Original", "wii", null, null, 0)
    private val selection = listOf(listOf(1))

    @After fun cleanup() {
        cache.deleteRecursively()
        files.deleteRecursively()
    }

    private fun extract(
        path: String,
        extra: String = "",
    ): Riivolution.Extraction {
        val xml =
            """
            <wiidisc version="1" root="/{${'$'}pack.dir}">
              <id game="RMC" version="2" developer="01"><region type="E"/></id>
              <options><section name="Race"><option id="track" name="Course" default="1">
                <param name="pack.dir" value="tracks"/>
                <choice name="Custom"><param name="file-name" value="race"/>
                  <patch id="swap"><param name="ext" value="szs"/></patch>
                </choice>
              </option></section></options>
              <patch id="swap">
                <folder disc="/Ghosts" external="/mkwdx/Ghosts/Experts"/>
                <file disc="/race.szs" external="$path"/>
                $extra
              </patch>
            </wiidisc>
            """.trimIndent()
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            fun entry(
                name: String,
                content: String,
            ) {
                zip.putNextEntry(ZipEntry("SD/$name"))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
            entry("apps/riivolution/meta.xml", "<app><name>Launcher</name></app>")
            entry("riivolution/race.xml", xml)
            entry("tracks/RMCE01/race.szs", "test resource")
            entry("MKWDX/ghosts/EXPERTS/", "")
        }
        return Riivolution.extract(bytes.toByteArray().inputStream(), stage)
    }

    @Test fun absentOverlayWithSelectedFileSurvivesRegistrationPreflight() {
        val snapshot = extract("RMCE01/race.szs", """<folder disc="/" external="/optional" create="true"/>""")
        val warnings = Riivolution.configure(stage, base, disc, selection)
        assertTrue(warnings.any { it.contains("Missing folder /optional") })
        assertTrue(warnings.any { it.contains("Empty folder") })
        snapshot.verify()
        assertEquals(selection, Riivolution.inspect(stage, disc).second)
    }

    @Test fun namedParametersFromOptionChoiceAndPatch() {
        extract("RMCE01/{\$file-name}.{\$ext}")
        Riivolution.configure(stage, base, disc, selection)
        assertEquals(selection, Riivolution.inspect(stage, disc).second)
    }

    @Test fun builtInGameRegionAndMakerResolveTogether() {
        extract("{\$__gameid}{\$__region}{\$__maker}/race.szs")
        assertEquals(1, Riivolution.scan(stage, disc).single().validate(selection.single()))
    }

    @Test fun unresolvedParameterCannotCommitChoicesOrProduceDescriptor() {
        extract("RMCE01/{\$missing}.{\$ext}")
        val failure = runCatching { Riivolution.configure(stage, base, disc, selection) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertTrue(failure?.message.orEmpty().contains("Missing parameter {\$missing}"))
        assertFalse(File(stage, "installation").exists())
        assertTrue(runCatching { Riivolution.prepare(stage, image) }.isFailure)
        assertFalse(File(stage, "launch.json").exists())
    }

    @Test fun reportsEveryMissingResourceAndKeepsExtractionAvailable() {
        val snapshot = extract("missing.szs", """<folder disc="/Race" external="/MissingTracks"/>""")
        val error = runCatching { Riivolution.configure(stage, base, disc, selection) }.exceptionOrNull()
        val report = error?.message.orEmpty()
        assertTrue(report, report.contains("Missing file /tracks/missing.szs"))
        assertTrue(report, report.contains("Missing folder /MissingTracks"))
        assertFalse(File(stage, "installation").exists())
        snapshot.verify()
    }

    @Test fun mixedParametersSurviveRetryRegistrationAndDescriptorGeneration() {
        val snapshot = extract("{\$__gameid}{\$__region}{\$__maker}/{\$file-name}.{\$ext}")
        assertTrue(runCatching { Riivolution.scan(stage, disc.copy(id = "RMCP01")) }.isFailure)
        snapshot.verify()
        val configs = Riivolution.scan(stage, disc) { assertEquals(listOf("meta.xml"), it.ignored) }
        assertEquals("race.xml", configs.single().file.name)
        Riivolution.configure(stage, base, disc, selection)
        val mod = Riivolution.cartridge(base, "Modified")
        val installed = Riivolution.directory(files, mod)
        check(installed.parentFile!!.mkdirs())
        check(stage.renameTo(installed))
        val db = Room.inMemoryDatabaseBuilder(context, RetrogradeDatabase::class.java).build()
        try {
            val dao = db.gameDao()
            assertTrue(dao.insert(listOf(base, mod)).all { it > 0 })
            val row = runBlocking { requireNotNull(dao.selectByCartridgeId(mod.cartridgeId)) }
            val shelf = runBlocking { dao.visibleGames().first() }
            assertEquals(setOf(base.cartridgeId, mod.cartridgeId), shelf.map { it.cartridgeId }.toSet())
            assertEquals(row, shelf.single(Riivolution::installed))
            val directory = Riivolution.directory(files, row)
            assertEquals(selection, Riivolution.inspect(directory, disc).second)
            assertEquals(base.cartridgeId, Riivolution.baseId(directory))
            val descriptor = JSONObject(Riivolution.prepare(directory, image).readText())
            assertEquals("dolphin-game-mod-descriptor", descriptor.getString("type"))
            assertEquals(1, descriptor.getInt("version"))
            assertEquals(image.absolutePath, descriptor.getString("base-file"))
            val patches = descriptor.getJSONObject("riivolution").getJSONArray("patches")
            assertEquals(1, patches.length())
            val patch = patches.getJSONObject(0)
            assertEquals(File(directory, "package/SD").path, patch.getString("root"))
            assertEquals(File(directory, "package/SD/riivolution/race.xml").path, patch.getString("xml"))
            val option = patch.getJSONArray("options").getJSONObject(0)
            assertEquals("Race", option.getString("section-name"))
            assertEquals("track", option.getString("option-id"))
            assertEquals("Course", option.getString("option-name"))
            assertEquals(1, option.getInt("choice"))
        } finally {
            db.close()
        }
    }
}
