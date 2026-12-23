package com.swordfish.lemuroid.app.mobile

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.lib.storage.BaseStorageFile
import com.swordfish.lemuroid.lib.storage.local.ArchiveReader
import com.swordfish.lemuroid.lib.storage.local.DocumentFileParser
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArchiveReaderTest {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun opaqueDocumentIdResolvesByDisplayNameWithoutRewritingIdentity() {
        val uri = Uri.parse("content://opaque/document/186")
        val provider =
            object : android.content.ContentProvider() {
                override fun onCreate() = true

                override fun getType(uri: Uri) = "application/octet-stream"

                override fun query(
                    uri: Uri,
                    projection: Array<out String>?,
                    selection: String?,
                    selectionArgs: Array<out String>?,
                    sortOrder: String?,
                ): android.database.Cursor {
                    val cursor = android.database.MatrixCursor(arrayOf(android.provider.OpenableColumns.DISPLAY_NAME))
                    cursor.addRow(arrayOf("Pack.7Z"))
                    return cursor
                }

                override fun insert(
                    uri: Uri,
                    values: android.content.ContentValues?,
                ): Uri? = null

                override fun delete(
                    uri: Uri,
                    selection: String?,
                    selectionArgs: Array<out String>?,
                ) = 0

                override fun update(
                    uri: Uri,
                    values: android.content.ContentValues?,
                    selection: String?,
                    selectionArgs: Array<out String>?,
                ) = 0
            }
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal("opaque", provider)
        assertEquals(uri, ArchiveReader.memberUri(uri, "Journey.gba", true))
        assertEquals("Journey.gba", ArchiveReader.entryName(context, uri, "Journey.gba"))
        assertEquals(null, ArchiveReader.entryName(context, uri, "Pack.7Z"))
        assertEquals(null, ArchiveReader.entryName(context, uri, "../escape.gba"))
    }

    @Test
    fun wrapperLookupIsDistinctFromCacheNameAndRejectsUnsafeSegments() {
        val source = Uri.parse("content://provider/document/123")
        val path = "Folder #1/100% ready/Journey.gba"
        val selected = ArchiveReader.memberUri(source, path, false)
        assertEquals(path, ArchiveReader.entryName(selected, "Journey.gba"))
        for (bad in listOf("/abs.gba", "a/../bad.gba", "a//bad.gba", "a/C:/bad.gba", "a/b\\c.gba")) {
            assertThrows(IllegalArgumentException::class.java) { ArchiveReader.memberUri(source, bad, false) }
        }
    }

    @Test
    fun rawSafArchiveIsNotMistakenForItsOwnMember() {
        val uri =
            Uri.parse(
                "content://com.android.externalstorage.documents/tree/primary%3AROMS/document/" +
                    "primary%3AROMS%2FPSX%2FDisc%20Archive.zip",
            )
        assertEquals(null, ArchiveReader.entryName(uri, "Disc Archive.zip"))
        assertEquals("Game.cue", ArchiveReader.entryName(uri, "Game.cue"))
        val rootArchive =
            Uri.parse("content://com.android.externalstorage.documents/document/primary%3ARoot.7z")
        assertEquals(null, ArchiveReader.entryName(rootArchive, "Root.7z"))
        val explicit = ArchiveReader.memberUri(uri, "Disc Archive.zip", keepSourceIdentity = false)
        assertEquals("Disc Archive.zip", ArchiveReader.entryName(explicit, "Disc Archive.zip"))
    }

    @Test
    fun zipArchiveIndexesEveryRomWithStableMemberIdentity() {
        val first = ByteArray(4096) { (it % 251).toByte() }
        val second = ByteArray(2048) { ((it + 17) % 251).toByte() }
        val archive = createZip("multi.zip", "first.gba" to first, "second.gbc" to second)
        val base = baseFile(archive)

        val expanded = DocumentFileParser.expandArchiveEntries(context, base)

        assertEquals(listOf("first.gba", "second.gbc"), expanded.map { it.name })
        assertNotEquals(expanded[0].uri, expanded[1].uri)
        assertEquals("first.gba", ArchiveReader.entryName(expanded[0].uri, expanded[0].name))
        assertEquals("second.gbc", ArchiveReader.entryName(expanded[1].uri, expanded[1].name))
        assertNotNull(expanded[0].parsedStorageFile)
        assertNotNull(expanded[1].parsedStorageFile)

        // Repeated opens must still work when native class initialization is unavailable.
        repeat(2) {
            val restored = ArchiveReader.openEntry(context, expanded[0].uri, "first.gba").use { it.readBytes() }
            assertArrayEquals(first, restored)
            val restoredSecond = ArchiveReader.openEntry(context, expanded[1].uri, "second.gbc").use { it.readBytes() }
            assertArrayEquals(second, restoredSecond)
        }
    }

    @Test
    fun zipArchivePreservesLegacyIdentityForDominantRom() {
        val primary = ByteArray(16 * 1024) { (it % 239).toByte() }
        val secondary = ByteArray(128) { it.toByte() }
        val archive = createZip("legacy.zip", "legacy.gba" to primary, "extra.gbc" to secondary)
        val base = baseFile(archive)

        val expanded = DocumentFileParser.expandArchiveEntries(context, base)
        val primaryFile = expanded.single { it.name == "legacy.gba" }
        val secondaryFile = expanded.single { it.name == "extra.gbc" }

        assertEquals(base.uri, primaryFile.uri)
        assertNotEquals(base.uri, secondaryFile.uri)
        assertEquals("extra.gbc", ArchiveReader.entryName(secondaryFile.uri, secondaryFile.name))
    }

    @Test
    fun zipArchiveRejectsTraversalEntriesBeforeIndexing() {
        val archive =
            createZip(
                "unsafe.zip",
                "../escape.gba" to byteArrayOf(1, 2, 3),
                "safe.gba" to byteArrayOf(4, 5, 6),
            )
        val base = baseFile(archive)

        assertThrows(IOException::class.java) {
            DocumentFileParser.expandArchiveEntries(context, base)
        }
    }

    @Test
    fun selectedZipMemberStagesToDisposableCache() {
        val expected = ByteArray(8192) { (it % 197).toByte() }
        val archive = createZip("stage.zip", "selected.gba" to expected)
        val destination = File(context.cacheDir, "archive-stage-test/selected.gba")
        destination.parentFile?.deleteRecursively()

        val staged = ArchiveReader.stageEntry(context, Uri.fromFile(archive), "selected.gba", destination)

        assertEquals(destination, staged)
        assertArrayEquals(expected, staged.readBytes())
    }

    @Test
    fun sevenZipArchiveIndexesAndReadsMembers() {
        assumeTrue(runCatching { Archive.versionDetails() }.isSuccess)
        val first = ByteArray(1024) { (it % 193).toByte() }
        val second = ByteArray(2048) { ((it + 31) % 193).toByte() }
        val archive = createSevenZip("multi.7z", "first.gba" to first, "second.gbc" to second)
        val expanded = DocumentFileParser.expandArchiveEntries(context, baseFile(archive))

        assertEquals(listOf("first.gba", "second.gbc"), expanded.map { it.name })
        val restored = ArchiveReader.openEntry(context, expanded[1].uri, "second.gbc").use { it.readBytes() }
        assertArrayEquals(second, restored)
    }

    @Test
    fun supplementarySevenZipUsesTheTitleVerifierAndExpandedLimit() {
        assumeTrue(runCatching { Archive.versionDetails() }.isSuccess)
        val archive = createSevenZip("data.7z", "Media/sample.dat" to ByteArray(1024))
        val zip = File(context.cacheDir, "review.zip")
        assertThrows(IllegalArgumentException::class.java) { ArchiveReader.stageSevenZip(archive, zip, 512L) {} }
        ArchiveReader.stageSevenZip(archive, zip, 1024L) {}
        val plan = com.swordfish.lemuroid.app.shared.game.vita.VitaGameData.inspect(zip, "data.7z", "DDIV00001")
        assertEquals("Media", plan.folder)
        assertEquals(1024L, plan.bytes)
    }

    @Test
    fun staleArchiveSourceCachesAreEvictedWithoutRemovingRecentCache() {
        val root = File(context.cacheDir, "cartdeck-archive-sources")
        root.deleteRecursively()
        val now = System.currentTimeMillis()
        val stale = File(root, "stale").apply { mkdirs() }
        File(stale, "last-used").writeText((now - 15L * 24L * 60L * 60L * 1000L).toString())
        val recent = File(root, "recent").apply { mkdirs() }
        File(recent, "last-used").writeText(now.toString())

        ArchiveReader.pruneSourceCache(context, now)

        assertFalse(stale.exists())
        assertTrue(recent.exists())
    }

    @Test
    fun nativeDiscContainerRoutesRemainUnexpanded() {
        val file = File(context.cacheDir, "native.chd").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val base = baseFile(file)

        val expanded = DocumentFileParser.expandArchiveEntries(context, base)

        assertEquals(1, expanded.size)
        assertSame(base, expanded.single())
    }

    private fun baseFile(file: File): BaseStorageFile =
        BaseStorageFile(
            name = file.name,
            size = file.length(),
            uri = Uri.fromFile(file),
            path = file.parent,
        )

    private fun createZip(
        name: String,
        vararg entries: Pair<String, ByteArray>,
    ): File {
        val file = File(context.cacheDir, name)
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { (entryName, bytes) ->
                zip.putNextEntry(ZipEntry(entryName))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return file
    }

    private fun createSevenZip(
        name: String,
        vararg entries: Pair<String, ByteArray>,
    ): File {
        val file = File(context.cacheDir, name)
        val descriptor =
            ParcelFileDescriptor.open(
                file,
                ParcelFileDescriptor.MODE_CREATE or
                    ParcelFileDescriptor.MODE_TRUNCATE or
                    ParcelFileDescriptor.MODE_READ_WRITE,
            )
        val archive = Archive.writeNew()
        try {
            Archive.writeSetFormat7zip(archive)
            Archive.writeOpenFd(archive, descriptor.fd)
            entries.forEach { (entryName, bytes) ->
                val entry = ArchiveEntry.new1()
                try {
                    ArchiveEntry.setPathnameUtf8(entry, entryName)
                    ArchiveEntry.setFiletype(entry, ArchiveEntry.AE_IFREG)
                    ArchiveEntry.setPerm(entry, 0x1A4)
                    ArchiveEntry.setSize(entry, bytes.size.toLong())
                    Archive.writeHeader(archive, entry)
                    Archive.writeData(archive, ByteBuffer.wrap(bytes))
                    Archive.writeFinishEntry(archive)
                } finally {
                    ArchiveEntry.free(entry)
                }
            }
            Archive.writeClose(archive)
        } finally {
            runCatching { Archive.writeFree(archive) }
            descriptor.close()
        }
        return file
    }
}
