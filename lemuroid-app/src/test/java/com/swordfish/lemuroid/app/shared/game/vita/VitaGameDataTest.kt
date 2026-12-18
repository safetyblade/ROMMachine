package com.swordfish.lemuroid.app.shared.game.vita

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class VitaGameDataTest {
    @get:Rule
    val temp = TemporaryFolder()
    private val id = "DDIV00001"
    private val root get() = temp.root.canonicalFile
    private val app get() = File(root, "cartdeck/vita-owner/vita/ux0/app/$id")
    private val media get() = File(app, "Media")

    private fun prepare() {
        app.mkdirs()
        File(app, "eboot.bin").writeText("vpk")
    }

    private fun zip(vararg paths: String): File {
        val result = temp.newFile()
        ZipOutputStream(result.outputStream()).use { out ->
            paths.forEach { path ->
                out.putNextEntry(ZipEntry(path))
                out.write("data".toByteArray())
                out.closeEntry()
            }
        }
        return result
    }

    private fun install(source: File) = VitaGameData.install(root, id, source, "Media.zip", "Media") { _, _ -> }

    @Test
    fun installedVpkAcceptsWrappedFlatAndTitlePrefixedMediaWithoutNesting() {
        prepare()
        val save = File(app.parentFile!!.parentFile, "user/00/savedata/$id/progress")
        save.parentFile!!.mkdirs()
        save.writeText("keep")
        for (prefix in listOf("Media/", "", "$id/Media/", "Media/Media/")) {
            val plan = install(zip("${prefix}images/background.png", "${prefix}music/intro.ogg"))
            assertEquals(2, plan.count)
            assertEquals("data", File(media, "music/intro.ogg").readText())
            assertFalse(File(media, "Media").exists())
        }
        assertEquals("vpk", File(app, "eboot.bin").readText())
        assertEquals("keep", save.readText())
    }

    @Test
    fun repairAddsOnlyMissingFilesAndRefusesConflictingData() {
        prepare()
        install(zip("a"))
        File(media, "custom").writeText("owner")
        install(zip("a", "b"))
        assertEquals("data", File(media, "b").readText())
        assertThrows(IllegalArgumentException::class.java) { install(zip("new", "custom")) }
        assertFalse(File(media, "new").exists())
        assertEquals("owner", File(media, "custom").readText())
    }

    @Test
    fun invalidOrWrongTitleAndArchivePathsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { install(zip("a")) }
        prepare()
        for (name in listOf(
            "../a", "/a", "A/../../b", "a\\b", "ux0:app/file", "sce_sys/icon.png",
            "OTHER0001/eboot.bin", "ABCD00002/Media/x", "a.suprx",
        )) {
            assertThrows(IllegalArgumentException::class.java) { install(zip(name)) }
        }
        assertThrows(IllegalArgumentException::class.java) { install(zip("a", "A")) }
        for (path in listOf("..", "Media/Media", "sce_sys", "eboot.bin", "/absolute")) {
            assertThrows(IllegalArgumentException::class.java) { VitaGameData.folder(path) }
        }
        assertFalse(media.exists())
    }

    @Test
    fun damagedCrcCannotPublishAnOtherwiseReadableArchive() {
        prepare()
        val source = zip("asset.png")
        val bytes = source.readBytes()
        val start =
            (0..bytes.size - 4).first { offset ->
                bytes.copyOfRange(offset, offset + 4).contentEquals(byteArrayOf(0x50, 0x4b, 1, 2))
            }
        bytes[start + 16] = (bytes[start + 16].toInt() xor 1).toByte()
        source.writeBytes(bytes)
        assertThrows(Exception::class.java) { install(source) }
        assertFalse(media.exists())
    }

    @Test
    fun cancellationLeavesExistingDataAndNoPartialFiles() {
        prepare()
        install(zip("a"))
        assertThrows(IllegalStateException::class.java) {
            VitaGameData.install(root, id, zip("b", "c"), "Media.zip", "Media") { _, _ -> error("interrupted") }
        }
        assertEquals(listOf("a"), media.list()!!.toList())
        install(zip("a", "b"))
        assertTrue(File(media, "b").isFile)
    }

    @Test
    fun processDeathBetweenRenamesRollsBackBeforeLaunch() {
        prepare()
        install(zip("a"))
        val dir = File(root, "cartdeck/vita-data-install/$id")
        dir.mkdirs()
        File(dir, "destination").writeText("Media")
        assertTrue(media.renameTo(File(dir, "previous")))
        File(dir, "incoming").mkdir()
        VitaGameData.recover(root, id)
        assertEquals("data", File(media, "a").readText())
        assertFalse(dir.exists())
    }

    @Test
    fun symlinksCannotRedirectAnInstall() {
        prepare()
        val other = temp.newFolder()
        Files.createSymbolicLink(media.toPath(), other.toPath())
        assertThrows(IllegalArgumentException::class.java) { install(zip("x")) }
        assertFalse(File(other, "x").exists())
    }

    @Test
    fun independentHomebrewFolderAndManualDestinationAreRespected() {
        prepare()
        var total = 0L
        VitaGameData.install(root, id, zip("game/data/sound.ogg"), "download.zip", "game") { done, _ ->
            total = done
        }
        assertEquals(4L, total)
        assertEquals("data", File(app, "game/data/sound.ogg").readText())
    }
}
