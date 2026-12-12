package com.swordfish.lemuroid.app.shared.cartvault

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.SeekableByteChannel

/**
 * Bounded, read-only metadata evidence. Not cryptographic signature, entitlement,
 * installed-content integrity or guest recognition. Never decrypts or writes NAND.
 */
internal object NintendoInstallEvidence {
    enum class Format { CIA, WAD }

    data class Title(val format: Format, val id: String, val version: Int, val contents: Int)

    data class Observed(val title: Title, val contentFiles: Int, val storage: String)

    private fun read(
        channel: SeekableByteChannel,
        offset: Long,
        size: Int,
    ): ByteArray {
        require(size in 1..1048576 && offset >= 0 && offset <= channel.size() - size)
        val buffer = ByteBuffer.allocate(size)
        channel.position(offset)
        while (buffer.hasRemaining()) require(channel.read(buffer) > 0)
        return buffer.array()
    }

    private fun align(size: Long): Long {
        require(size in 0..(64L * 1024 * 1024 * 1024))
        return (size + 63) and -64L
    }

    fun tmd(
        bytes: ByteArray,
        format: Format,
    ): Title? =
        runCatching {
            require(bytes.size >= 4)
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            val signature = buffer.int
            val body =
                when (signature) {
                    0x10000, 0x10003 -> 0x240
                    0x10001, 0x10004 -> 0x140
                    0x10002, 0x10005 -> 0x80
                    else -> error("Unknown metadata signature type")
                }
            if (format == Format.WAD) require(signature == 0x10001)
            val header = if (format == Format.CIA) body + 0x9C4 else 0x1E4
            val stride = if (format == Format.CIA) 0x30 else 36
            require(bytes.size >= header)
            val count = buffer.getShort(body + 0x9e).toInt() and 65535
            require(count in 1..4096 && bytes.size >= header + count * stride)
            val id = "%016x".format(buffer.getLong(body + 0x4c))
            val prefix = id.substring(0, 8)
            require(
                if (format == Format.CIA) {
                    prefix in setOf("00040000", "0004000e", "0004008c")
                } else {
                    prefix == "00010001"
                },
            ) { "System, hidden or unsupported title type" }
            Title(format, id, buffer.getShort(body + 0x9c).toInt() and 65535, count)
        }.getOrNull()

    fun inspect(
        channel: SeekableByteChannel,
        format: Format,
    ): Title? =
        runCatching {
            val order = if (format == Format.CIA) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
            val h = ByteBuffer.wrap(read(channel, 0, 32)).order(order)

            fun u32(offset: Int) = h.getInt(offset).toLong() and 0xffffffffL

            val header = u32(0)
            val cert = u32(8)
            val ticket = if (format == Format.CIA) u32(12) else u32(16)
            val metadata = if (format == Format.CIA) u32(16) else u32(20)
            val data = if (format == Format.CIA) h.getLong(24) else u32(24)
            require(
                if (format == Format.CIA) {
                    header == 0x2020L
                } else {
                    header == 32L && h.getShort(4).toInt() in setOf(0x4973, 0x6962)
                },
            )
            require(cert in 1L..1048576L && ticket in 1L..1048576L && metadata in 1L..1048576L && data > 0)
            val ticketOffset = align(header) + align(cert)
            val metadataOffset = ticketOffset + align(ticket)
            val dataOffset = metadataOffset + align(metadata)
            require(dataOffset <= channel.size() && data <= channel.size() - dataOffset)
            val title = requireNotNull(tmd(read(channel, metadataOffset, metadata.toInt()), format))
            if (format == Format.WAD) {
                require(ticket >= 0x2a4)
                val ticketBytes = ByteBuffer.wrap(read(channel, ticketOffset, 0x2a4)).order(ByteOrder.BIG_ENDIAN)
                require(ticketBytes.int == 0x10001 && "%016x".format(ticketBytes.getLong(0x1dc)) == title.id)
            }
            title
        }.getOrNull()

    fun inspect(
        context: Context,
        uri: Uri,
        format: Format,
    ): Title? =
        runCatching {
            val fd = requireNotNull(context.contentResolver.openFileDescriptor(uri, "r"))
            ParcelFileDescriptor.AutoCloseInputStream(fd).use { inspect(it.channel, format) }
        }.getOrNull()

    private fun directories(root: File): List<File> {
        if (root != root.canonicalFile || !root.isDirectory) return emptyList()
        return root.listFiles().orEmpty().filter { it.isDirectory && it == it.canonicalFile }.take(2048)
    }

    fun observed(context: Context): List<Observed> {
        val saves = DirectoriesManager(context).getSavesDirectory().canonicalFile
        return buildList {
            val wii = File(saves, "native/wii/User/Wii/title/00010001")
            directories(wii).forEach { folder ->
                val content = File(folder, "content")
                val metadata = File(content, "title.tmd")
                val title =
                    metadata.takeIf { it == it.canonicalFile && it.length() in 1L..1048576L }
                        ?.readBytes()?.let { tmd(it, Format.WAD) }
                if (title != null && title.id == "00010001${folder.name.lowercase()}") {
                    val count =
                        content.listFiles().orEmpty().count {
                            it.isFile && it == it.canonicalFile && it.extension == "app"
                        }
                    add(Observed(title, count, "Dolphin Wii NAND"))
                }
            }
            for (relative in listOf("Citra/sdmc/Nintendo 3DS", "Citra/Citra/sdmc/Nintendo 3DS")) {
                for (id0 in directories(File(saves, relative)).take(16)) {
                    for (id1 in directories(id0).take(16)) {
                        for (type in listOf("00040000", "0004000e", "0004008c")) {
                            for (folder in directories(File(id1, "title/$type"))) {
                                val content = File(folder, "content")
                                if (content != content.canonicalFile) continue
                                val metadata =
                                    content.listFiles().orEmpty().filter {
                                        it.isFile && it == it.canonicalFile && it.extension == "tmd" &&
                                            it.length() in 1L..1048576L
                                    }.take(16)
                                for (file in metadata) {
                                    val title = tmd(file.readBytes(), Format.CIA) ?: continue
                                    if (title.id != "$type${folder.name.lowercase()}") continue
                                    val count =
                                        content.listFiles().orEmpty().count {
                                            it.isFile && it == it.canonicalFile && it.extension == "app"
                                        }
                                    add(Observed(title, count, "Citra SD title storage"))
                                }
                            }
                        }
                    }
                }
            }
        }.distinct().take(2048)
    }
}
