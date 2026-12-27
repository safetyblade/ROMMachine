// Adapted from core/ui/save_transfer_bundle.cpp, Hollycast 431de770021fee2d86b1f9d2b95dd28f8e977997
// Portions Copyright 2026 The Hollycast Authors
// SPDX-License-Identifier: GPL-2.0-or-later
package com.swordfish.lemuroid.lib.saves.safesave

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32

/** Names are display labels only. Never resolve a document-provided path. */
object HollycastVmu {
    private val magic = byteArrayOf(72, 67, 83, 65, 86, 69, 0, 1)
    private const val SIZE = 131072

    private fun checkCard(
        name: String,
        data: ByteArray,
        seen: MutableSet<String>,
    ) {
        require(
            name.toByteArray().size in 1..255 &&
                name.matches(Regex("""[\p{L}\p{N}_()+-][\p{L}\p{N}_ ().+-]*\.(bin|vmu)""", RegexOption.IGNORE_CASE)) &&
                name.lowercase() !in setOf("dc_nvmem.bin", "dc_flash.bin", "dc_boot.bin", "naomi_nvmem.bin") &&
                seen.add(name.lowercase()),
        ) { "Invalid or duplicate VMU name" }
        require(
            data.size == SIZE &&
                (0..15).all {
                    data[255 * 512 + it] == 0x55.toByte()
                },
        ) { "Expected a formatted 128 KiB VMU" }
    }

    private fun checksum(data: ByteArray) = CRC32().apply { update(data) }.value.toInt()

    fun read(source: InputStream): Map<String, ByteArray> {
        val input = DataInputStream(source)

        fun number() = Integer.reverseBytes(input.readInt())

        fun bytes(n: Int) = ByteArray(n).also { input.readFully(it) }
        require(bytes(8).contentEquals(magic)) { "Expected an HCSAVE version 1 bundle" }
        val seen = mutableSetOf<String>()
        val cards = linkedMapOf<String, ByteArray>()
        val count = number()
        require(count in 1..8) { "Choose a bundle with one to eight VMUs" }
        repeat(count) {
            val length = number()
            require(length in 1..255 && java.lang.Long.reverseBytes(input.readLong()) == SIZE.toLong()) {
                "Only 128 KiB VMUs can be imported"
            }
            val name = bytes(length).decodeToString(throwOnInvalidSequence = true)
            val data = bytes(SIZE)
            require(number() == checksum(data)) { "VMU checksum mismatch" }
            checkCard(name, data, seen)
            cards[name] = data
        }
        require(input.read() == -1) { "Unexpected trailing bundle data" }
        return cards
    }

    fun write(
        cards: Map<String, ByteArray>,
        destination: OutputStream,
    ) {
        require(cards.size in 1..8)
        val seen = mutableSetOf<String>()
        cards.forEach { (name, data) -> checkCard(name, data, seen) }
        val output = DataOutputStream(destination)
        output.write(magic)
        output.writeInt(Integer.reverseBytes(cards.size))
        cards.forEach { (name, data) ->
            val label = name.toByteArray()
            output.writeInt(Integer.reverseBytes(label.size))
            output.writeLong(java.lang.Long.reverseBytes(SIZE.toLong()))
            output.write(label)
            output.write(data)
            output.writeInt(Integer.reverseBytes(checksum(data)))
        }
        output.flush()
    }
}
