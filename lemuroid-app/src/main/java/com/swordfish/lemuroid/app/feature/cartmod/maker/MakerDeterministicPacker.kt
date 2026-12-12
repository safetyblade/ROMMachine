package com.swordfish.lemuroid.app.feature.cartmod.maker

import java.security.MessageDigest
import java.util.zip.CRC32

/**
 * MK-N01 / MK-03 foundation (PREP-07): deterministic cartridge packing.
 * Entries are sorted by name, offsets are bounded and recorded in a manifest, the payload
 * region is immutable once packed, and packing the same input twice yields identical bytes
 * (and therefore an identical SHA-256). No runtime or compiler is embedded here.
 */

data class PackEntry(
    val name: String,
    val bytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean = other is PackEntry && name == other.name

    override fun hashCode(): Int = name.hashCode()
}

data class PackedEntryRecord(
    val name: String,
    val offset: Int,
    val size: Int,
    val crc32: Long,
)

data class PackManifest(
    val schemaVersion: Int,
    val entries: List<PackedEntryRecord>,
    val payloadSha256: String,
    val totalBytes: Int,
)

object MakerDeterministicPacker {
    const val MAX_ENTRIES = 1024
    const val MAX_TOTAL_BYTES = 32 * 1024 * 1024

    fun pack(entries: List<PackEntry>): Pair<ByteArray, PackManifest> {
        require(entries.size <= MAX_ENTRIES) { "Too many entries" }
        require(entries.map { it.name }.distinct().size == entries.size) { "Duplicate entry names" }
        val sorted = entries.sortedBy { it.name }
        val total = sorted.sumOf { it.bytes.size }
        require(total <= MAX_TOTAL_BYTES) { "Payload exceeds $MAX_TOTAL_BYTES bytes" }

        val payload = ByteArray(total)
        val records = mutableListOf<PackedEntryRecord>()
        var offset = 0
        for (entry in sorted) {
            entry.bytes.copyInto(payload, offset)
            val crc = CRC32().apply { update(entry.bytes) }.value
            records += PackedEntryRecord(entry.name, offset, entry.bytes.size, crc)
            offset += entry.bytes.size
        }
        val digest =
            MessageDigest
                .getInstance("SHA-256")
                .digest(payload)
                .joinToString("") { "%02x".format(it) }
        return payload to PackManifest(MakerProjectContract.SCHEMA_VERSION, records, digest, total)
    }
}
