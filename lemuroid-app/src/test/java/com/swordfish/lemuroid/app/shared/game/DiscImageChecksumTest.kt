package com.swordfish.lemuroid.app.shared.game

import com.swordfish.lemuroid.lib.storage.scanner.DiscImageChecksum
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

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
    fun largeInputStreamsAcrossBufferBoundaries() {
        val bytes = ByteArray(64 * 1024 + 7) { (it % 251).toByte() }
        val first = DiscImageChecksum.compute(ByteArrayInputStream(bytes))
        val second = DiscImageChecksum.compute(ByteArrayInputStream(bytes))
        assertEquals(first, second)
        val verification = DiscImageChecksum.verify(ByteArrayInputStream(bytes), first.crc32, first.md5, first.sha1)
        assertTrue(verification.allSuppliedMatched)
    }
}
