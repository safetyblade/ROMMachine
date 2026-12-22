package com.swordfish.lemuroid.app.wii

import com.swordfish.lemuroid.lib.game.rii.Riivolution
import com.swordfish.lemuroid.lib.game.rii.WiiDisc
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class RiivolutionTest {
    @get:Rule val temp = TemporaryFolder()
    private val base = Game(1, "kart.iso", "file:///kart.iso", "Kart", "wii", null, null, 0)
    private val disc = WiiDisc("RMCE01", 0, 2)
    private val config =
        """
        <wiidisc version="1" root="/tracks">
          <id game="RMC" version="2" developer="01" disc="0"><region type="E"/></id>
          <options><section name="Race"><option id="track" name="Course" default="1">
            <choice name="Custom"><patch id="replace"/></choice>
            <choice name="Other"><patch id="missing"/></choice>
          </option></section></options>
          <patch id="replace"><file disc="/race.szs" external="{${'$'}__region}.szs"/></patch>
          <patch id="missing"><folder disc="/Other" external="/absent"/></patch>
        </wiidisc>
        """.trimIndent()

    private fun zip(vararg files: Pair<String, String>) =
        ByteArrayOutputStream().also { output ->
            ZipOutputStream(output).use { zip ->
                files.forEach { (path, data) ->
                    zip.putNextEntry(ZipEntry(path))
                    zip.write(data.toByteArray())
                    zip.closeEntry()
                }
            }
        }.toByteArray().inputStream()

    private fun install(xml: String = config): File {
        val directory = File(temp.root, "installation")
        Riivolution.extract(zip("SD/riivolution/test.xml" to xml, "SD/tracks/E.szs" to "course"), directory)
        return directory
    }

    private fun replacement(
        items: String,
        root: String = "/tracks",
    ) = config.replace("root=\"/tracks\"", "root=\"$root\"")
        .replaceAfter("<patch id=\"replace\">", items + "</patch></wiidisc>")

    @Test fun previouslyPresentEmptyFolderIsPartOfInstalledInventory() {
        val xml =
            replacement(
                """<folder disc="/Ghosts" external="/mkwdx/Ghosts/Experts"/>
               <file disc="/course" external="e.SZS"/>""",
            )
        val dir = File(temp.root, "staged")
        val snapshot =
            Riivolution.extract(
                zip(
                    "Deluxe/SD/riivolution/mod.xml" to xml,
                    "Deluxe/SD/MKWDX/ghosts/EXPERTS/" to "",
                    "Deluxe/SD/Tracks/E.szs" to "race",
                ),
                dir,
            )
        snapshot.verify()
        assertEquals(1, Riivolution.scan(dir, disc).single().validate(listOf(1)))
        Riivolution.configure(dir, base, disc, listOf(listOf(1)))
        val iso = image()
        assertTrue(Riivolution.prepare(dir, iso).isFile)
        assertTrue(File(dir, "package/Deluxe/SD/MKWDX/ghosts/EXPERTS").delete())
        assertTrue(runCatching { snapshot.verify() }.isFailure)
        val failure = runCatching { Riivolution.prepare(dir, iso) }.exceptionOrNull()
        assertTrue(failure?.message.orEmpty().contains("Missing folder"))
    }

    @Test fun folderOverlayRespectsRecursionAndCannotLaunchAnEmptySelection() {
        val xml = replacement("""<folder disc="/" external="/ghosts" recursive="false"/>""")
        val dir = install(xml)
        val target = File(dir, "package/SD/ghosts/Experts")
        assertTrue(target.mkdirs())
        File(target, "time.rkg").writeText("data")
        val fail = runCatching { Riivolution.configure(dir, base, disc, listOf(listOf(1))) }.exceptionOrNull()
        assertTrue(fail?.message.orEmpty().contains("No direct files"))
        assertFalse(File(dir, "installation").exists())
        File(dir, "package/SD/riivolution/test.xml").writeText(xml.replace("false", "true"))
        assertEquals(1, Riivolution.scan(dir, disc).single().validate(listOf(1)))
    }

    @Test fun resolvesRelativeRootsFromXmlAndAbsolutePathsFromSd() {
        val xml =
            replacement(
                """<file disc="/a" external="extra/../E.szs"/>
               <file disc="/b" external="/TRACKS//E.szs"/>""",
                "unused",
            ).replace("<patch id=\"replace\">", "<patch id=\"replace\" root=\"./data\">")
        val dir = install(xml)
        val relative = File(dir, "package/SD/riivolution/Data")
        assertTrue(relative.mkdir())
        File(relative, "E.szs").writeText("data")
        assertEquals(2, Riivolution.scan(dir, disc).single().validate(listOf(1)))
    }

    @Test fun allSelectedFailuresAreReportedTogetherWithoutChangingTheStage() {
        val dir = File(temp.root, "retry-all")
        val first =
            replacement(
                """<folder disc="/a" external="/mkwdx/Ghosts/Experts"/>
               <folder disc="/b" external="/absent"/>
               <folder disc="/c" external="E.szs"/>
               <file disc="/d" external="absent.szs"/>
               <memory valuefile="/codes.bin"/>
               <file disc="/e" external="../escape"/>
               <file disc="/f" external="{${'$'}missing}"/>""",
            )
        val second = replacement("""<folder disc="/" external="/empty"/><file disc="/x" external="bad"/>""")
        val snapshot =
            Riivolution.extract(
                zip(
                    "SD/riivolution/a.xml" to first,
                    "SD/riivolution/b.xml" to second,
                    "SD/other/Ghosts/Experts/" to "",
                    "SD/empty/" to "",
                    "SD/tracks/E.szs" to "race",
                ),
                dir,
            )
        val failed =
            runCatching {
                Riivolution.configure(dir, base, disc, listOf(listOf(1), listOf(1)))
            }.exceptionOrNull()
        val message = failed?.message.orEmpty()
        for (expected in listOf(
            "a.xml", "Check XML root", "/mkwdx/Ghosts/Experts", "/other/Ghosts/Experts",
            "Missing folder /absent", "Expected folder at /tracks/E.szs", "Missing file /tracks/absent.szs",
            "Missing file /codes.bin", "Unsafe patch path", "Missing parameter", "b.xml",
            "Empty folder /empty", "Missing file /tracks/bad",
        )) assertTrue("$expected absent from $message", message.contains(expected))
        assertFalse(File(dir, "installation").exists())
        snapshot.verify()
    }

    @Test fun readWiiHeaderFromNonSeekableDocument() {
        val bytes = "RVZ\u0001".toByteArray() + ByteArray(0x58 - 4) + image().readBytes()
        val pipe =
            object : java.io.ByteArrayInputStream(bytes) {
                override fun skip(n: Long): Long = 0
            }
        assertEquals(disc, WiiDisc.read(pipe))
    }

    @Test fun ignoreMacResourceForksWhileKeepingActualPatchValidation() {
        val dir = File(temp.root, "fromMac")
        Riivolution.extract(
            zip(
                "__MACOSX/riivolution/._test.xml" to "metadata",
                "riivolution/test.xml" to config,
                "tracks/E.szs" to "course",
            ),
            dir,
        )
        assertEquals(1, Riivolution.scan(dir, disc).single().validate(listOf(1)))
    }

    @Test fun deluxeLayoutIgnoresHomebrewMetadataBesidePatch() {
        val dir = install()
        File(dir, "package/SD/riivolution/meta.xml").writeText("<app version='1'><name>Launcher</name></app>")
        assertEquals("test.xml", Riivolution.scan(dir, disc).single().file.name)
    }

    @Test fun nestedPackageUsesSdRootAndReportsMetadataByRootNotFilename() {
        val dir = File(temp.root, "nested")
        val prefix = "Deluxe/SD/"
        val xml = "${prefix}Riivolution/pack/meta.XML"
        Riivolution.extract(
            zip(
                "apps/riivolution/meta.xml" to "<app version='1'><name>Launcher</name></app>",
                "${prefix}Riivolution/info.xml" to "<settings><wiidisc version='1'/></settings>",
                xml to "\uFEFF<!--config-->$config",
                "${prefix}tracks/E.szs" to "course",
            ),
            dir,
        )
        var result: Riivolution.Discovery? = null
        val patch = Riivolution.scan(dir, disc) { result = it }.single()
        assertEquals(listOf("meta.XML"), result!!.detected)
        assertEquals(setOf("meta.xml", "info.xml"), result!!.ignored.toSet())
        assertEquals(1, result!!.compatible)
        assertEquals(File(dir, "package/$prefix"), patch.root)
        Riivolution.configure(dir, base, disc, listOf(listOf(1)))
        assertTrue(Riivolution.prepare(dir, image()).readText().contains("meta.XML"))
    }

    @Test fun metadataDoesNotMaskRootOrWrappedConfigurations() {
        for (wrapper in listOf("", "Deluxe/")) {
            val dir = File(temp.root, "check-${wrapper.length}")
            Riivolution.extract(
                zip(
                    "apps/riivolution/meta.xml" to "<app/>",
                    "${wrapper}patch.xml" to config,
                    "${wrapper}tracks/E.szs" to "course",
                ),
                dir,
            )
            assertEquals(1, Riivolution.scan(dir, disc).single().validate(listOf(1)))
        }
    }

    @Test fun metadataAloneIsNotAConfigurationAndUnsafeOrInvalidXmlStillFails() {
        val dir = File(temp.root, "strict")
        Riivolution.extract(zip("riivolution/meta.xml" to "<app/>"), dir)
        val missing = runCatching { Riivolution.scan(dir, disc) }.exceptionOrNull()
        assertTrue(missing?.message.orEmpty().contains("No wiidisc"))
        File(dir, "package/riivolution/good.xml").writeText(config)
        val xml = File(dir, "package/riivolution/meta.xml")
        for (bad in listOf("<wiidisc version='2'/>", "<wiidisc version='1'/>", "<wiidisc>", "<!DOCTYPE app><app/>")) {
            xml.writeText(bad)
            val failure = runCatching { Riivolution.scan(dir, disc) }.exceptionOrNull()
            assertTrue(failure?.message.orEmpty().contains("meta.xml"))
        }
    }

    @Test fun retryDifferentDiscWithoutReExtractionRejectsTamperingAndCacheLoss() {
        val dir = File(temp.root, "retry")
        val staged =
            Riivolution.extract(
                zip("riivolution/meta.xml" to "<app/>", "riivolution/race.xml" to config, "tracks/E.szs" to "course"),
                dir,
            )
        val wrong = runCatching { Riivolution.scan(dir, disc.copy(id = "RMCP01")) }.exceptionOrNull()
        assertTrue(wrong?.message.orEmpty().contains("region"))
        val revision = runCatching { Riivolution.scan(dir, disc.copy(revision = 0)) }.exceptionOrNull()
        assertTrue(revision?.message.orEmpty().contains("requires revision 2"))
        var progress = 0L
        staged.verify { _, bytes -> progress = bytes }
        assertEquals(staged.bytes, progress)
        assertEquals(1, Riivolution.scan(dir, disc).single().validate(listOf(1)))
        val track = File(dir, "package/tracks/E.szs")
        track.writeText("edited")
        assertTrue(runCatching { staged.verify() }.isFailure)
        assertTrue(track.delete())
        assertTrue(runCatching { staged.verify() }.isFailure)
        val missing = runCatching { Riivolution.configure(dir, base, disc, listOf(listOf(1))) }.exceptionOrNull()
        assertTrue(missing?.message.orEmpty().contains("race.xml"))
        assertTrue(missing?.message.orEmpty().contains("E.szs"))
    }

    @Test fun absentOverlaysWarnWithoutCreatingFoldersOrChangingSelectedPatches() {
        val xml =
            replacement(
                """<folder disc="/Ghosts" external="/mkwdx/Ghosts/Experts" create="true"/>
               <folder disc="/" external="/ctgp/My Stuff"/>
               <folder disc="/" external="/other/tracks"/>
               <file disc="/race.szs" external="E.szs"/>""",
            )
        val dir = install(xml)
        val warnings = Riivolution.configure(dir, base, disc, listOf(listOf(1)))
        assertEquals(3, warnings.size)
        assertTrue(warnings[0].contains("Missing folder /mkwdx/Ghosts/Experts"))
        assertTrue(warnings[1].contains("Missing folder /ctgp/My Stuff"))
        assertTrue(warnings[2].contains("Check XML root"))
        assertFalse(File(dir, "package/SD/mkwdx").exists())
        val iso = image()
        repeat(2) { assertTrue(Riivolution.prepare(dir, iso).isFile) }
        assertEquals(xml, File(dir, "package/SD/riivolution/test.xml").readText())
    }

    @Test fun firstDefinitionAndNativeOverlayDefaultsSurviveIgnoredExtensions() {
        val xml =
            replacement(
                """<folder/><extra external="{&#36;unbound}"/>
               </patch><patch id="replace"><file disc="/ignored" external="missing"/>""",
            ).replace("</options>", """<macros id="track" name="Clone"/></options>""")
        val dir = install(xml)
        val parsed = Riivolution.scan(dir, disc).single()
        assertEquals(1, parsed.options.size)
        assertEquals(1, parsed.validate(listOf(1)))
        assertTrue(Riivolution.configure(dir, base, disc, listOf(listOf(1))).single().contains("extra"))
    }

    @Test fun memoryAndFileResourcesHaveDifferentEmptyFileSemantics() {
        val dir = install(replacement("""<file disc="/target" external="zero"/>"""))
        File(dir, "package/SD/tracks/zero").createNewFile()
        assertEquals(1, Riivolution.scan(dir, disc).single().validate(listOf(1)))
        for (noop in listOf(
            """<memory offset="0x80004000" valuefile="zero"/>""",
            """<memory value="0102"/>""",
            """<memory search="true" value="0102"/>""",
            """<folder external="/absent"/>""",
            """<savegame external="/shared"/>""",
        )) {
            File(dir, "package/SD/riivolution/test.xml").writeText(replacement(noop))
            assertTrue(noop, runCatching { Riivolution.configure(dir, base, disc, listOf(listOf(1))) }.isFailure)
        }
    }

    private fun image() =
        temp.newFile("kart.iso").apply {
            writeBytes(
                ByteBuffer.allocate(256).put("RMCE01".toByteArray()).put(0).put(2).putInt(24, 0x5d1c9ea3).array(),
            )
        }

    @Test fun recoveryKeepsCommittedAndLegacyInstallationsAndClearsOnlyMarkedOrphans() {
        val files = temp.newFolder("permanent")
        val game = Riivolution.cartridge(base, "Custom")
        val dir = Riivolution.directory(files, game)
        assertTrue(dir.mkdirs())
        val settings = File(dir, "installation").apply { writeText("keep") }
        val marker = File(dir, ".registering")
        assertFalse(Riivolution.recoverRegistration(files, game.cartridgeId, null))
        marker.writeText(game.cartridgeId)
        assertFalse(Riivolution.recoverRegistration(files, game.cartridgeId, game))
        assertFalse(marker.exists())
        assertEquals("keep", settings.readText())
        marker.writeText(game.cartridgeId)
        assertTrue(Riivolution.recoverRegistration(files, game.cartridgeId, null))
        assertFalse(dir.exists())
    }

    @Test fun extractionCountsRealBytesAndCancellationDiscardsOnlyStaging() {
        val stage = File(temp.root, "partial")
        var count = 0
        var bytes = 0L
        Riivolution.extract(zip("a" to "abc", "b" to "defg"), stage) { n, size ->
            count = n
            bytes = size
        }
        assertEquals(2, count)
        assertEquals(7L, bytes)
        val cancelled = File(temp.root, "cancelled")
        val failure =
            runCatching {
                Riivolution.extract(zip("c" to "data"), cancelled) { _, size ->
                    if (size > 0) throw java.util.concurrent.CancellationException()
                }
            }
        assertTrue(failure.exceptionOrNull() is java.util.concurrent.CancellationException)
        assertFalse(cancelled.exists())
        assertEquals("abc", File(stage, "package/a").readText())
    }

    @Test fun permanentInstallSurvivesSourceRemovalAndCachePruning() {
        val cache = temp.newFolder("cache")
        val source = File(cache, "owner.zip")
        source.writeBytes(zip("SD/riivolution/test.xml" to config, "SD/tracks/E.szs" to "course").readBytes())
        val stage = File(cache, "rii-stage")
        Riivolution.extract(source.inputStream(), stage)
        Riivolution.configure(stage, base, disc, listOf(listOf(1)))
        val game = Riivolution.cartridge(base, "Race")
        val permanent = Riivolution.directory(temp.newFolder("noBackup"), game)
        permanent.parentFile!!.mkdirs()
        assertTrue(stage.renameTo(permanent))
        assertTrue(source.delete())
        com.swordfish.lemuroid.lib.storage.cache.RomCachePruner.prune(cache, temp.newFolder("files"), 0L) {}
        assertTrue(Riivolution.prepare(permanent, image()).isFile)
        assertEquals(base.cartridgeId, Riivolution.baseId(permanent))
    }

    @Test fun validSelectionSurvivesRelaunchAndUsesAbsolutePaths() {
        val dir = install()
        val option = Riivolution.scan(dir, disc).single().options.single()
        assertEquals(1, option.default)
        Riivolution.configure(dir, base, disc, listOf(listOf(1)))
        assertEquals(base.cartridgeId, Riivolution.baseId(dir))
        val iso = image()
        val file = Riivolution.prepare(dir, iso)
        assertTrue(file.isAbsolute && file.extension == "json")
        val descriptor = Json.parseToJsonElement(file.readText()).jsonObject
        assertEquals("dolphin-game-mod-descriptor", descriptor.getValue("type").jsonPrimitive.content)
        assertEquals("1", descriptor.getValue("version").toString())
        assertEquals(iso.path, descriptor.getValue("base-file").jsonPrimitive.content)
        val patch = descriptor.getValue("riivolution").jsonObject.getValue("patches").jsonArray.single().jsonObject
        assertEquals(File(dir, "package/SD").path, patch.getValue("root").jsonPrimitive.content)
        assertEquals(File(dir, "package/SD/riivolution/test.xml").path, patch.getValue("xml").jsonPrimitive.content)
        val selection = patch.getValue("options").jsonArray.single().jsonObject
        assertEquals("Race", selection.getValue("section-name").jsonPrimitive.content)
        assertEquals("track", selection.getValue("option-id").jsonPrimitive.content)
        assertEquals("1", selection.getValue("choice").toString())
        file.writeText("{}")
        assertEquals(descriptor, Json.parseToJsonElement(Riivolution.prepare(dir, iso).readText()))
        File(dir, "package/SD/tracks/E.szs").delete()
        assertTrue(runCatching { Riivolution.prepare(dir, iso) }.isFailure)
    }

    @Test fun managerReadsInstalledSelectionsAndFailedEditPreservesLaunch() {
        val dir = install()
        val selected = listOf(listOf(1))
        Riivolution.configure(dir, base, disc, selected)
        val original = File(dir, "installation").readBytes()
        assertEquals(selected, Riivolution.inspect(dir, disc).second)
        assertTrue(runCatching { Riivolution.inspect(dir, disc.copy(revision = 99)) }.isFailure)
        assertTrue(runCatching { Riivolution.configure(dir, base, disc, listOf(listOf(99))) }.isFailure)
        assertTrue(original.contentEquals(File(dir, "installation").readBytes()))
        assertTrue(Riivolution.prepare(dir, image()).isFile)
    }

    @Test fun incompatibleDiscAndInvalidSelectionsFailClosed() {
        val dir = install()
        listOf(
            disc.copy(id = "RMCP01"),
            disc.copy(revision = 1),
            disc.copy(number = 1),
            disc.copy(id = "RMCE99"),
        ).forEach {
            assertTrue(runCatching { Riivolution.scan(dir, it) }.isFailure)
        }
        listOf(-1, 0, 2, 3).forEach {
            assertTrue(runCatching { Riivolution.configure(dir, base, disc, listOf(listOf(it))) }.isFailure)
        }
        assertFalse(File(dir, "installation").exists())
    }

    @Test fun rejectsTraversalAndDuplicateNamesWithoutPartialImports() {
        val dest = File(temp.root, "package")
        for (name in listOf("../outside", "/root", "folder/../bad", "a\\b", "c:/bad", "A")) {
            assertTrue(runCatching { Riivolution.extract(zip("a" to "ok", name to "bad"), dest) }.isFailure)
            assertFalse(dest.exists())
        }
    }

    @Test fun rejectsDoctypeAndUnsafeReferences() {
        val dir = install("<!DOCTYPE wiidisc SYSTEM 'file:///invalid'>$config")
        assertTrue(runCatching { Riivolution.scan(dir, disc) }.isFailure)
        File(
            dir,
            "package/SD/riivolution/test.xml",
        ).writeText(config.replace("{${'$'}__region}", "../E"))
        assertTrue(runCatching { Riivolution.configure(dir, base, disc, listOf(listOf(1))) }.isFailure)
    }

    @Test fun missingFolderMembersAndChangedXmlStopRelaunch() {
        val dir = install(config.replace("<file ", "<folder "))
        val xml = File(dir, "package/SD/riivolution/test.xml")
        xml.writeText(xml.readText().replace(Regex("external=.*?/>"), "external=\"/tracks\"/>"))
        val member = File(dir, "package/SD/tracks/another.szs").apply { writeText("race") }
        Riivolution.configure(dir, base, disc, listOf(listOf(1)))
        val iso = image()
        Riivolution.prepare(dir, iso)
        member.delete()
        assertTrue(runCatching { Riivolution.prepare(dir, iso) }.isFailure)
        member.writeText("race")
        xml.writeText(xml.readText().replace("Custom", "Edited"))
        assertTrue(runCatching { Riivolution.prepare(dir, iso) }.isFailure)
    }

    @Test fun nandStaysIndependentAcrossProfilesAndInstalls() {
        val first = Riivolution.cartridge(base, "Custom")
        val second = Riivolution.cartridge(base, "Custom")
        val root = temp.newFolder("wii")
        val original = File(root, "User").apply { mkdir() }
        File(original, "save").writeText("original")
        val path = Riivolution.saveDirectory(root, first)
        assertEquals(root, Riivolution.saveDirectory(root, base))
        assertEquals(root, Riivolution.saveDirectory(root, base.copy(systemId = "gc")))
        assertNotEquals(path, Riivolution.saveDirectory(root, second))
        assertNotEquals(path, Riivolution.saveDirectory(temp.newFolder("player"), first))
        assertEquals(path, Riivolution.saveDirectory(root, first))
        assertEquals("original", File(original, "save").readText())
    }

    @Test fun installsNeverShareCartridgeOrLegacyStateKeys() {
        val first = Riivolution.cartridge(base, "Race")
        val second = Riivolution.cartridge(base, "Race")
        assertEquals(3, setOf(first, second, base).map { it.cartridgeId }.distinct().size)
        assertEquals(3, listOf(first, second, base).map { it.saveFileName() }.distinct().size)
        assertNotEquals(Riivolution.directory(temp.root, first), Riivolution.directory(temp.root, second))
        assertFalse(Riivolution.installed(base.copy(fileUri = "file:///any.json")))
    }
}
