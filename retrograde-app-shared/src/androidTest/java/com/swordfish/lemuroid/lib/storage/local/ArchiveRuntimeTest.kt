package com.swordfish.lemuroid.lib.storage.local

import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.swordfish.lemuroid.lib.storage.BaseStorageFile
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer

@RunWith(AndroidJUnit4::class)
class ArchiveRuntimeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun wrappedUnicodeSevenZipUsesExplicitCharset() {
        // Synthetic solid 7z built with libarchive. No commercial content.
        val encoded = """
            N3q8ryccAAMnj1iV9gEAAAAAAAAiAAAAAAAAAN644WcAAABSUAqE+ZuygCGpadYn4D4GWl8EjVPUBLo5
            VwUJwVUk3p24cVkxYKGf+W9Jc/LI6oy6GospaSGA/jODZq9GbeyeiYoLg/A8DomOP+1f556Q2Rz/MvSy
            4DlRstIUFbTFcbrbBuN5mp+7OMGwAKyTC6oGGQMSCBVbm8hI8DIu/i2gh8jwpODSUeuNZ1aSsk2ExfGG
            Md9qYlvCeS3Z9zxzunR0B9g8qVYiJKFm+FqEXzBn0vZLSS5/IOvb+BAOlHh3xz9r77TNleJv9kRuBs8L
            ghrL23rwV42Y/5DAPubBEkF17gMolusT+6cozK8yu6QOJfJYsN7YVhxm8OIbOXb5l/+Po8gv9K3y2zgx
            MHrAdyIkheoCBAKhPETlITPreLz+YpVWangtg/9LJkhSBzHXP3W9ldOi6QKUWJs2JXQtYBq9Ll+qDz5L
            ZkKQEw7/EJP4cXhZ+AvN/5UoRg+p/Hze+5owLlbAj4Xzg2wZC8pJ1zTwy7HTCaTMq17c///cpKYAAACB
            MweuD9VAKDFpPm0T+822FmI00HfoPMBR/v8WJnZS8EuSoh4ceM/r6cZgC/r1oCQNGq5LHDjy4sC/3tpS
            Bqa5LGB46zFVlo64J7GhFwvy0T2tmBmegsC+uMDhqB6vXpfSrhCZRZ04ouv+hAFXn//DD2AAFwaBgQEJ
            dQAHCwEAASMDAQEFXQAAgAAMgIsKAaRhr24AAA==
        """
        val file = File(context.cacheDir, "unicode.7z")
        file.writeBytes(android.util.Base64.decode(encoded, android.util.Base64.DEFAULT))
        val names = listOf("Builder/Pokémon.gba", "Builder/ゲーム.gbc")
        assertEquals(names, ArchiveReader.inspect(file).map { it.name })
        val body = ArchiveReader.openEntry(context, Uri.fromFile(file), names.first()).use { it.readBytes() }
        assertArrayEquals(ByteArray(460800) { it.toByte() }, body)
    }

    @Test fun nativeSevenZipStagesSingleAndMultipleMembers() {
        val bytes = ByteArray(32791) { (it % 191).toByte() }
        val second = ByteArray(8192) { (it % 97).toByte() }
        for (count in 1..2) {
            val entries = listOf("first.gba" to bytes, "second.gbc" to second).take(count)
            val file = createSevenZip("rom$count.7z", *entries.toTypedArray())
            val base = BaseStorageFile(file.name, file.length(), Uri.fromFile(file), file.parent)
            val expanded = DocumentFileParser.expandArchiveEntries(context, base)
            assertEquals(entries.map { it.first }.toSet(), expanded.map { it.name }.toSet())
            for (member in expanded) {
                val out = File(context.cacheDir, "stage-$count/${member.name}")
                val staged = ArchiveReader.stageEntry(context, member.uri, member.name, out)
                assertArrayEquals(entries.toMap().getValue(member.name), staged.readBytes())
            }
        }
    }

    @Test fun wrappedSevenZipSurvivesRepeatedRefreshAndStaging() {
        val bytes = ByteArray(8123) { (it % 211).toByte() }
        val path = "Outer/Cart #1/Adventure.gba"
        val file = createSevenZip("wrapped.7Z", path to bytes)
        val base = BaseStorageFile(file.name, file.length(), Uri.fromFile(file), file.parent)
        val member = DocumentFileParser.expandArchiveEntries(context, base).single()
        assertEquals("Adventure.gba", member.name)
        assertEquals(member.uri, DocumentFileParser.expandArchiveEntries(context, base).single().uri)
        val entry = requireNotNull(ArchiveReader.entryName(context, member.uri, member.name))
        assertEquals(path, entry)
        val target = File(context.cacheDir, "wrapped-stage/Adventure.gba")
        assertArrayEquals(bytes, ArchiveReader.stageEntry(context, member.uri, entry, target).readBytes())
        val ambiguous = createSevenZip("groups.7z", "A/game.gba" to bytes, "B/game.gba" to bytes)
        val raw = BaseStorageFile(ambiguous.name, ambiguous.length(), Uri.fromFile(ambiguous), ambiguous.parent)
        assertEquals(listOf(raw), DocumentFileParser.expandArchiveEntries(context, raw))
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
