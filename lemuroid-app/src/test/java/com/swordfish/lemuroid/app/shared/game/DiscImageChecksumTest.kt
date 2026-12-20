package com.swordfish.lemuroid.app.shared.game

import com.swordfish.lemuroid.lib.storage.scanner.DiscImageChecksum
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.util.zip.CRC32

class DiscImageChecksumTest {
    private fun streamOf(text: String) = ByteArrayInputStream(text.toByteArray(Charsets.UTF_8))

    @Test
    fun knownVector123456789() {
        val checksums = DiscImageChecksum.compute(streamOf("123456789"))
        assertEquals("cbf43926", checksums.crc32)
        assertEquals("25f9e794323b453885f5181f1b624d0b", checksums.md5)
        assertEquals("f7c3bc1d808e04732adf679965ccc34ca7ae3441", checksums.sha1)
    }

    @Test
    fun knownVectorEmpty() {
        val checksums = DiscImageChecksum.compute(streamOf(""))
        assertEquals("00000000", checksums.crc32)
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", checksums.md5)
        assertEquals("da39a3ee5e6b4b0d3255bfef95601890afd80709", checksums.sha1)
    }

    @Test
    fun individualAlgorithmsMatchCombinedCompute() {
        assertEquals("cbf43926", DiscImageChecksum.computeCrc32(streamOf("123456789")))
        assertEquals("25f9e794323b453885f5181f1b624d0b", DiscImageChecksum.computeMd5(streamOf("123456789")))
        assertEquals(
            "f7c3bc1d808e04732adf679965ccc34ca7ae3441",
            DiscImageChecksum.computeSha1(streamOf("123456789")),
        )
    }

    @Test
    fun verifyReportsEachSuppliedAlgorithm() {
        val checksums = DiscImageChecksum.compute(streamOf("123456789"))
        val verification =
            DiscImageChecksum.verify(
                actual = checksums,
                expectedCrc32 = "CBF43926",
                expectedMd5 = "25f9e794323b453885f5181f1b624d0b",
                expectedSha1 = "0000000000000000000000000000000000000000",
            )
        assertEquals(true, verification.crc32Matched)
        assertEquals(true, verification.md5Matched)
        assertEquals(false, verification.sha1Matched)
        assertFalse(verification.allSuppliedMatched)
        assertTrue(verification.anySuppliedMismatched)
    }

    @Test
    fun verifyLeavesUnsuppliedAlgorithmsUnchecked() {
        val checksums = DiscImageChecksum.compute(streamOf("123456789"))
        val verification = DiscImageChecksum.verify(actual = checksums, expectedMd5 = checksums.md5)
        assertNull(verification.crc32Matched)
        assertEquals(true, verification.md5Matched)
        assertNull(verification.sha1Matched)
        assertTrue(verification.allSuppliedMatched)
        assertFalse(verification.anySuppliedMismatched)
    }

    @Test
    fun verifyWithNothingSuppliedNeverReportsAMatch() {
        val checksums = DiscImageChecksum.compute(streamOf("123456789"))
        val verification = DiscImageChecksum.verify(actual = checksums)
        assertNull(verification.crc32Matched)
        assertNull(verification.md5Matched)
        assertNull(verification.sha1Matched)
        assertFalse(verification.allSuppliedMatched)
        assertFalse(verification.anySuppliedMismatched)

        val empty = DiscImageChecksum.Verification(crc32Matched = null, md5Matched = null, sha1Matched = null)
        assertFalse(empty.allSuppliedMatched)
        assertFalse(empty.anySuppliedMismatched)
    }

    @Test
    fun largeInputStreamsAcrossBufferBoundaries() {
        val bytes = ByteArray(64 * 1024 + 7) { (it % 251).toByte() }

        // Known answers computed independently of the class under test, straight from the
        // JDK primitives, so a buffer boundary bug in DiscImageChecksum cannot pass by
        // agreeing with itself.
        val crc = CRC32()
        crc.update(bytes)
        val expectedCrc32 = crc.value.toString(16).padStart(8, '0')
        val expectedMd5 = MessageDigest.getInstance("MD5").digest(bytes).toHexString()
        val expectedSha1 = MessageDigest.getInstance("SHA-1").digest(bytes).toHexString()

        val checksums = DiscImageChecksum.compute(ByteArrayInputStream(bytes))
        assertEquals(expectedCrc32, checksums.crc32)
        assertEquals(expectedMd5, checksums.md5)
        assertEquals(expectedSha1, checksums.sha1)

        assertEquals(expectedCrc32, DiscImageChecksum.computeCrc32(ByteArrayInputStream(bytes)))
        assertEquals(expectedMd5, DiscImageChecksum.computeMd5(ByteArrayInputStream(bytes)))
        assertEquals(expectedSha1, DiscImageChecksum.computeSha1(ByteArrayInputStream(bytes)))

        val verification =
            DiscImageChecksum.verify(ByteArrayInputStream(bytes), expectedCrc32, expectedMd5, expectedSha1)
        assertTrue(verification.allSuppliedMatched)
    }

    private fun ByteArray.toHexString(): String = joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
