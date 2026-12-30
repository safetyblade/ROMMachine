package com.swordfish.lemuroid.app.mobile.feature.cartvault

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Make a plain ISO9660 image from supplied disc files only. No executable conversion. */
internal fun buildPspImage(
    root: File,
    entries: List<PspPart>,
    tick: (String, Long) -> Unit,
): PspPart {
    val files = entries.associateBy { it.path.removePrefix("DISC/root/") }
    require("PSP_GAME/SYSDIR/EBOOT.BIN" in files && "PSP_GAME/PARAM.SFO" in files) {
        "Select the complete extracted PSP_GAME directory."
    }
    require(
        entries.isNotEmpty() && entries.size <= 50000 && files.size == entries.size &&
            entries.all { it.bytes in 0..2000 * MB && it.file.length() == it.bytes } &&
            entries.sumOf { it.bytes } < 2000 * MB,
    ) {
        "Incomplete or oversized extracted PSP image."
    }
    val children = linkedMapOf("" to mutableListOf<String>())

    fun parent(path: String) = path.substringBeforeLast('/', "")
    for (file in files.keys.sorted()) {
        var at = ""
        for (name in file.split('/')) {
            require(
                name.length in 1..120 && name.all { it.code in 32..126 && it != ';' },
            ) { "Unsupported extracted disc filename" }
            val next = if (at.isEmpty()) name else "$at/$name"
            if (next !in children) children.getValue(at).add(next)
            if (next != file) children.getOrPut(next) { mutableListOf() }
            at = next
        }
    }
    val dirs = children.keys.sortedBy { it.count { c -> c == '/' } + if (it == "") 0 else 1 }
    require(dirs.size <= 8192)
    val numbers = dirs.mapIndexed { i, d -> d to i + 1 }.toMap()
    val sizes = files.mapValues { it.value.bytes.toInt() }.toMutableMap()
    val sectors = mutableMapOf<String, Int>()

    fun name(d: String) = if (d == "") byteArrayOf(0) else d.substringAfterLast('/').toByteArray()

    fun blocks(n: Int) = (n + 2047) / 2048

    fun record(
        b: ByteBuffer,
        target: String,
        id: ByteArray,
    ) {
        val len = (34 + id.size) and -2
        if ((b.position() % 2048) + len > 2048)b.position(blocks(b.position()) * 2048)
        val pos = b.position()
        b.put(len.toByte()).put(0)
        for (n in listOf(
            sectors.getValue(target),
            sizes.getValue(target),
        )) b.order(ByteOrder.LITTLE_ENDIAN).putInt(n).order(ByteOrder.BIG_ENDIAN).putInt(n)
        b.put(byteArrayOf(120, 1, 1, 0, 0, 0, 0)).put(if (target in children) 2.toByte() else 0.toByte()).putShort(0)
        b.putInt(0x01000001).put(id.size.toByte()).put(id)
        b.position(pos + len)
    }
    val tableSize = dirs.sumOf { (9 + name(it).size) and -2 }
    var sector = 18 + 2 * blocks(tableSize)
    for (d in dirs) {
        var used = 68
        for (c in children.getValue(d)) {
            val n = (34 + name(c).size) and -2
            if (used % 2048 + n > 2048) used = blocks(used) * 2048
            used += n
        }
        require(used <= 1048576)
        sectors[d] = sector
        sizes[d] = blocks(used) * 2048
        sector += blocks(used)
    }
    for (f in files.keys) {
        sectors[f] = sector
        sector += blocks(sizes.getValue(f))
    }
    require(root.usableSpace > sector * 2048L + 70 * MB) { "Free space to assemble the PSP image." }
    val image = File(root, "extracted.iso")
    RandomAccessFile(image, "rw").use { out ->
        out.setLength(sector * 2048L)
        out.seek(32768)
        val p = ByteBuffer.allocate(2048)
        p.put(1).put("CD001".toByteArray()).put(1)
        p.position(8)
        p.put("PSP GAME".padEnd(32).toByteArray()).put("PSP".padEnd(32).toByteArray())
        p.position(80)
        p.order(ByteOrder.LITTLE_ENDIAN).putInt(sector).order(ByteOrder.BIG_ENDIAN).putInt(sector)
        p.position(120)
        p.putInt(0x01000001).putInt(0x01000001).putInt(0x00080800)
        p.order(ByteOrder.LITTLE_ENDIAN).putInt(tableSize).order(ByteOrder.BIG_ENDIAN).putInt(tableSize)
        p.order(
            ByteOrder.LITTLE_ENDIAN,
        ).putInt(18).putInt(0).order(ByteOrder.BIG_ENDIAN).putInt(18 + blocks(tableSize)).putInt(0)
        record(p, "", byteArrayOf(0))
        p.put(881, 1)
        out.write(p.array())
        out.write(byteArrayOf(-1, 67, 68, 48, 48, 49, 1))
        out.seek(18 * 2048L)
        for (order in listOf(ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN)) {
            val t = ByteBuffer.allocate(blocks(tableSize) * 2048).order(order)
            for (d in dirs) {
                val id = name(d)
                t.put(
                    id.size.toByte(),
                ).put(0).putInt(sectors.getValue(d)).putShort(numbers.getValue(parent(d)).toShort()).put(id)
                if (id.size % 2 == 1)t.put(0)
            }
            out.write(t.array())
        }
        for (d in dirs) {
            val b = ByteBuffer.allocate(sizes.getValue(d))
            record(b, d, byteArrayOf(0))
            record(b, parent(d), byteArrayOf(1))
            for (c in children.getValue(d)) record(b, c, name(c))
            out.write(b.array())
        }
        for ((path, part) in files) {
            out.seek(sectors.getValue(path) * 2048L)
            val buffer = ByteArray(131072)
            part.file.inputStream().use { input ->
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0)break
                    out.write(buffer, 0, n)
                    tick("Assembling PSP image", out.filePointer)
                }
            }
        }
    }
    PspOverlay.verifyExtracted(image, entries, tick)
    val hash = image.inputStream().use { it.digestTo(null) { n -> tick("Verifying PSP image", n) } }
    return PspPart(image.name, image, hash, image.length())
}
