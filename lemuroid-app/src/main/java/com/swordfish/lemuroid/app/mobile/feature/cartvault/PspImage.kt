package com.swordfish.lemuroid.app.mobile.feature.cartvault

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Make a plain ISO9660 image from supplied disc files only. No executable conversion. */
internal fun buildPspImage(
    root: File,
    entries: List<PspPart>,
    layout: PspOverlay.Layout? = null,
    tick: (String, Long) -> Unit,
): PspPart {
    val files = entries.associateBy { it.path.removePrefix("DISC/root/") }
    val prior = layout?.files.orEmpty()
    val all = prior.values.map { it.path }.toSet() + files.keys
    require(all.size <= 100000)
    require(layout != null || ("PSP_GAME/SYSDIR/EBOOT.BIN" in files && "PSP_GAME/PARAM.SFO" in files)) {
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
    val directoryPaths = layout?.directories?.values.orEmpty().toSet()
    require(directoryPaths.intersect(all).isEmpty())
    for (file in (all + directoryPaths).sorted()) {
        var at = ""
        for (name in file.split('/')) {
            require(
                name.length in 1..120 && name.all { it.code in 32..126 && it != ';' },
            ) { "Unsupported extracted disc filename" }
            val next = if (at.isEmpty()) name else "$at/$name"
            if (next !in children) children.getValue(at).add(next)
            if (next != file || next in directoryPaths) {
                require(next !in all) { "File blocks a PSP directory." }
                children.getOrPut(next) { mutableListOf() }
            }
            at = next
        }
    }
    val dirs = children.keys.sortedBy { it.count { c -> c == '/' } + if (it == "") 0 else 1 }
    require(dirs.size <= 8192)
    val numbers = dirs.mapIndexed { i, d -> d to i + 1 }.toMap()
    val sizes = prior.values.associate { it.path to it.bytes.toInt() }.toMutableMap()
    sizes.putAll(files.mapValues { it.value.bytes.toInt() })
    val sectors = mutableMapOf<String, Int>()

    fun name(d: String) = if (d == "") byteArrayOf(0) else d.substringAfterLast('/').toByteArray()

    fun blocks(n: Int) = ((n.toLong() + 2047) / 2048).toInt()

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
    require(layout == null || layout.source.length() <= Int.MAX_VALUE) { "Base image too large." }
    val tableStart = layout?.let { (it.source.length() / 2048).toInt() } ?: 18
    var sector = tableStart + 2 * blocks(tableSize)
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
    for (f in all) {
        val old = prior[f.uppercase()]
        val length = blocks(sizes.getValue(f))
        if (old != null && length <= blocks(old.bytes.toInt())) {
            sectors[f] = (old.start / 2048).toInt()
        } else {
            sectors[f] = sector
            sector += length
        }
    }
    require(sector * 2048L <= Int.MAX_VALUE) { "Disc layout would exceed the supported PSP image size." }
    require(root.usableSpace > sector * 2048L + 70 * MB) { "Free space to assemble the PSP image." }
    val image = File(root, "extracted.iso")
    require(image.createNewFile()) { "PSP staging destination already exists. Retry the installation." }
    if (layout != null) {
        val sourceHash =
            layout.source.inputStream().use {
                it.digestTo(
                    image,
                ) { n -> tick("Copying original ISO", n) }
            }
        require(
            image.inputStream().use { it.digestTo(null) { n -> tick("Checking original copy", n) } } == sourceHash,
        )
    }
    RandomAccessFile(image, "rw").use { out ->
        out.setLength(sector * 2048L)
        out.seek(32768)
        val p = ByteBuffer.allocate(2048)
        if (layout != null) {
            out.readFully(p.array())
            out.seek(32768)
        } else {
            p.put(1).put("CD001".toByteArray()).put(1)
            p.position(8)
            p.put("PSP GAME".padEnd(32).toByteArray()).put("PSP".padEnd(32).toByteArray())
        }
        p.position(80)
        p.order(ByteOrder.LITTLE_ENDIAN).putInt(sector).order(ByteOrder.BIG_ENDIAN).putInt(sector)
        if (layout == null) {
            p.position(120)
            p.putInt(0x01000001).putInt(0x01000001).putInt(0x00080800)
        }
        p.position(132)
        p.order(ByteOrder.LITTLE_ENDIAN).putInt(tableSize).order(ByteOrder.BIG_ENDIAN).putInt(tableSize)
        p.order(
            ByteOrder.LITTLE_ENDIAN,
        ).putInt(tableStart).putInt(0).order(ByteOrder.BIG_ENDIAN).putInt(tableStart + blocks(tableSize)).putInt(0)
        record(p, "", byteArrayOf(0))
        p.put(881, 1)
        out.write(p.array())
        if (layout == null) out.write(byteArrayOf(-1, 67, 68, 48, 48, 49, 1))
        out.seek(tableStart * 2048L)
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
        val buffer = ByteArray(131072)
        for ((path, part) in files) {
            out.seek(sectors.getValue(path) * 2048L)
            var left = part.bytes
            part.file.inputStream().use { input ->
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0)break
                    require(n <= left) { "Changed PSP file size." }
                    left -= n
                    out.write(buffer, 0, n)
                    tick("Assembling PSP image", out.filePointer)
                }
            }
            require(left == 0L) { "Incomplete PSP file." }
        }
    }
    PspOverlay.verifyExtracted(image, entries, layout, tick)
    val hash = image.inputStream().use { it.digestTo(null) { n -> tick("Verifying PSP image", n) } }
    return PspPart(image.name, image, hash, image.length())
}
