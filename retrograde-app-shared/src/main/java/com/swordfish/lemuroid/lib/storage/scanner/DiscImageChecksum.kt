package com.swordfish.lemuroid.lib.storage.scanner

import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.CRC32

/**
 * Streaming checksums for a full disc image, in the formats disc databases publish:
 * CRC32 as eight lowercase hex digits, MD5 and SHA1 as lowercase hex.
 *
 * This complements the single algorithm helpers in FileKt (CRC32 for a stream, MD5 for a
 * file). Neither computes all three in one pass or verifies against expected values, which
 * is what checking an image against a published disc entry needs.
 *
 * Pure JVM: no Android types, reads in bounded chunks and never loads the image in memory.
 */
object DiscImageChecksum {
    private const val BUFFER_SIZE = 16 * 1024

    data class Checksums(
        val crc32: String,
        val md5: String,
        val sha1: String,
    )

    /**
     * Outcome of [verify]. Each field is true or false when an expected value was supplied
     * for that algorithm, and null when none was supplied, so an unchecked algorithm is
     * never reported as a match.
     */
    data class Verification(
        val crc32Matched: Boolean?,
        val md5Matched: Boolean?,
        val sha1Matched: Boolean?,
    ) {
        /**
         * True only when at least one expected value was supplied and every supplied value
         * matched. A verification with nothing supplied never reports a match.
         */
        val allSuppliedMatched: Boolean
            get() {
                val supplied = listOfNotNull(crc32Matched, md5Matched, sha1Matched)
                return supplied.isNotEmpty() && supplied.all { it }
            }

        val anySuppliedMismatched: Boolean
            get() = listOfNotNull(crc32Matched, md5Matched, sha1Matched).any { !it }
    }

    /** Computes all three checksums in a single streaming pass. Does not close [input]. */
    fun compute(input: InputStream): Checksums = compute(input) {}

    fun compute(
        input: InputStream,
        checkActive: () -> Unit,
    ): Checksums {
        val crc = CRC32()
        val md5 = MessageDigest.getInstance("MD5")
        val sha1 = MessageDigest.getInstance("SHA-1")
        val buffer = ByteArray(BUFFER_SIZE)
        while (true) {
            checkActive()
            val read = input.read(buffer)
            if (read == -1) break
            crc.update(buffer, 0, read)
            md5.update(buffer, 0, read)
            sha1.update(buffer, 0, read)
        }
        return Checksums(
            crc32 = crc.value.toString(16).padStart(8, '0'),
            md5 = md5.digest().toHexString(),
            sha1 = sha1.digest().toHexString(),
        )
    }

    fun compute(file: File): Checksums = file.inputStream().use { compute(it) }

    /** Computes only the CRC32 of [input] in a single streaming pass. Does not close [input]. */
    fun computeCrc32(input: InputStream): String {
        val crc = CRC32()
        val buffer = ByteArray(BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            crc.update(buffer, 0, read)
        }
        return crc.value.toString(16).padStart(8, '0')
    }

    /** Computes only the MD5 of [input] in a single streaming pass. Does not close [input]. */
    fun computeMd5(input: InputStream): String = computeDigest(input, "MD5")

    /** Computes only the SHA1 of [input] in a single streaming pass. Does not close [input]. */
    fun computeSha1(input: InputStream): String = computeDigest(input, "SHA-1")

    private fun computeDigest(
        input: InputStream,
        algorithm: String,
    ): String {
        val digest = MessageDigest.getInstance(algorithm)
        val buffer = ByteArray(BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            digest.update(buffer, 0, read)
        }
        return digest.digest().toHexString()
    }

    fun verify(
        actual: Checksums,
        expectedCrc32: String? = null,
        expectedMd5: String? = null,
        expectedSha1: String? = null,
    ): Verification =
        Verification(
            crc32Matched = expectedCrc32?.let { normalizeCrc32(it) == actual.crc32 },
            md5Matched = expectedMd5?.let { it.trim().lowercase() == actual.md5 },
            sha1Matched = expectedSha1?.let { it.trim().lowercase() == actual.sha1 },
        )

    fun verify(
        input: InputStream,
        expectedCrc32: String? = null,
        expectedMd5: String? = null,
        expectedSha1: String? = null,
    ): Verification = verify(compute(input), expectedCrc32, expectedMd5, expectedSha1)

    private fun normalizeCrc32(value: String): String =
        value
            .trim()
            .lowercase()
            .removePrefix("0x")
            .padStart(8, '0')

    private fun ByteArray.toHexString(): String = joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
