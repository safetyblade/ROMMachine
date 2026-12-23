package com.swordfish.lemuroid.app.shared.game.xbox360

import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.storage.scanner.NativeDiscFolderIdentity
import com.swordfish.lemuroid.lib.storage.scanner.Xbox360ContentIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class Xbox360ContentTest {
    private fun probe(
        name: String,
        bytes: ByteArray,
    ): Boolean {
        val file = File.createTempFile("x360-synthetic", ".bin")
        return try {
            file.writeBytes(bytes)
            file.inputStream().channel.use { Xbox360ContentIdentity.probe(name, it).valid }
        } finally {
            file.delete()
        }
    }

    private fun xex() = ByteArray(24).apply { "XEX2".toByteArray().copyInto(this) }

    @Test fun isoRequiresXbox360ExecutableNotSharedSuffixOrOriginalXbox() {
        val disc = ByteArray(40 * 2048)
        val header = ByteBuffer.wrap(disc).order(ByteOrder.LITTLE_ENDIAN)
        "MICROSOFT*XBOX*MEDIA".toByteArray().copyInto(disc, 32 * 2048)
        "MICROSOFT*XBOX*MEDIA".toByteArray().copyInto(disc, 33 * 2048 - 20)
        header.putInt(32 * 2048 + 20, 34)
        header.putInt(32 * 2048 + 24, 64)
        header.putInt(34 * 2048 + 4, 36)
        header.putInt(34 * 2048 + 8, 24)
        disc[34 * 2048 + 13] = 11
        "default.xbe".toByteArray().copyInto(disc, 34 * 2048 + 14)
        "XBEH".toByteArray().copyInto(disc, 36 * 2048)
        assertFalse(probe("original.iso", disc))
        "default.xex".toByteArray().copyInto(disc, 34 * 2048 + 14)
        assertFalse(probe("renamed.iso", disc))
        xex().copyInto(disc, 36 * 2048)
        assertTrue(probe("homebrew.iso", disc))
        header.putInt(32 * 2048 + 24, Int.MAX_VALUE)
        assertFalse(probe("corrupt.iso", disc))
    }

    @Test fun formatsRequireRecognisedSignaturesAndBoundedReads() {
        assertTrue(probe("default.XEX", xex()))
        assertFalse(probe("bad.xex", ByteArray(23)))
        assertFalse(probe("unsupported.m3u", xex()))
        assertFalse(probe("not-a-disc.iso", xex()))
        assertTrue(probe("synthetic.xcp", ByteArray(0x3AD).apply { "LIVE".toByteArray().copyInto(this) }))
        assertFalse(probe("bad.xcp", xex()))
    }

    @Test fun stfsTitleUsesBoundedMetadataOnlyForOpaqueNames() {
        val file = File.createTempFile("package", ".xcp")
        try {
            val bytes = ByteArray(0x1800)
            "LIVE".toByteArray().copyInto(bytes)
            ByteBuffer.wrap(bytes).putInt(0x348, 2).putInt(0x360, 0x12345678)

            fun name(current: String): String? {
                file.writeBytes(bytes)
                val result = file.inputStream().channel.use { Xbox360ContentIdentity.probe("game.xcp", it) }
                return Xbox360ContentIdentity.displayTitle(current, result.packageIdentity)
            }
            val hash = "0123456789ABCDEF0123456789ABCDEF"
            assertNull(name(hash))
            "Example game".toByteArray(Charsets.UTF_16BE).copyInto(bytes, 0x411)
            assertEquals("Example game", name(hash))
            "Official title".toByteArray(Charsets.UTF_16BE).copyInto(bytes, 0x1691)
            assertEquals("Official title", name(hash))
            assertNull(name("My cartridge"))
            bytes[0x1692] = 10
            bytes[0x1694] = 9
            bytes[0x1696] = 0
            assertEquals("Example game", name(hash))
        } finally {
            file.delete()
        }
    }

    @Test fun extensionlessFilesAreIdentifiedByTheirStfsHeaderOnly() {
        // XBLA dumps are usually a single extensionless STFS file; the header
        // is the only evidence available, so it has to be a valid package.
        val live = ByteArray(0x3AD).apply { "LIVE".toByteArray().copyInto(this) }
        assertTrue(probe("synthetic-xbla", live))
        val con = ByteArray(0x3AD).apply { "CON ".toByteArray().copyInto(this) }
        assertTrue(probe("synthetic-xbla-alt", con))
        assertFalse(probe("synthetic-xbla", xex()))
        assertFalse(probe("synthetic-xbla", ByteArray(0x3AD)))
        val badVolume =
            ByteArray(0x3AD).apply {
                "LIVE".toByteArray().copyInto(this)
                this[0x3AC] = 2
            }
        assertFalse(probe("synthetic-xbla", badVolume))
        val truncated = ByteArray(0x100).apply { "LIVE".toByteArray().copyInto(this) }
        assertFalse(probe("synthetic-xbla", truncated))
    }

    @Test fun fullLicenseArgumentRequiresAnArcadeStfsLicenseForTheActiveProfile() {
        val bytes = ByteArray(0x3AD).apply { "LIVE".toByteArray().copyInto(this) }
        val header = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        val xuid = "E000000000000001"
        header.putLong(0x22C, xuid.toULong(16).toLong())
        header.putInt(0x344, 0xD0000)
        header.putInt(0x360, 0x58410001)
        val file = File.createTempFile("arcade-license", ".bin")
        try {
            fun packageIdentity(): Xbox360ContentIdentity.PackageIdentity {
                file.writeBytes(bytes)
                return file.inputStream().channel.use {
                    checkNotNull(Xbox360ContentIdentity.probe("extensionless-arcade", it).packageIdentity)
                }
            }

            assertNull(packageIdentity().fullLicenseLaunchOption(xuid))
            header.putInt(0x234, 1)
            val arcade = packageIdentity()
            assertEquals("58410001", arcade.titleId)
            assertEquals("--license_mask=1", arcade.fullLicenseLaunchOption(xuid))
            assertNull(arcade.fullLicenseLaunchOption("E000000000000002"))
            header.putInt(0x344, 0x4000)
            assertNull(packageIdentity().fullLicenseLaunchOption(xuid))
            header.putInt(0x344, 0xD0000)
            header.putInt(0x3A9, 1)
            assertTrue(packageIdentity().svod)
            assertNull(packageIdentity().fullLicenseLaunchOption(xuid))
        } finally {
            file.delete()
        }
    }

    @Test fun zarFooterMustMatchPinnedVersionAndFileRanges() {
        val data = ByteArray(160)
        val b = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
        b.putLong(16 + 128, 160)
        b.putInt(16 + 136, 0x61bf3a01)
        b.putInt(16 + 140, 0x169f52d6)
        assertTrue(probe("synthetic.zar", data))
        b.putLong(16, Long.MAX_VALUE)
        assertFalse(probe("corrupt.zar", data))
        assertFalse(probe("truncated.zar", ByteArray(143)))
    }

    @Test fun explicitContextNeverOverridesOriginalXboxEvidence() {
        val identity = NativeDiscFolderIdentity
        val ids = SystemID.entries.toSet()
        assertTrue(
            identity.resolve(
                "original.iso", "/ROMs/Xbox 360/original.iso", ids,
                verified = SystemID.XBOX,
            ) == SystemID.XBOX,
        )
        assertTrue(
            identity.infer("game.iso", "/ROMs/Xbox 360/game.iso", ids) ==
                SystemID.XBOX360,
        )
        assertTrue(identity.infer("game.iso", "/ROMs/game.iso", ids) == null)
    }

    @Test fun arcadeCompatibilityModeIsTitleScopedAndPreservesTrialChoice() {
        val xuid = "E030000012345678"
        val arcade = Xbox360ContentIdentity.PackageIdentity(false, "58410ACB", emptySet(), arcade = true)
        assertEquals(Xbox360ContentIdentity.ArcadeMode.NEEDS_CHOICE, arcade.arcadeMode(xuid, null))
        assertEquals(Xbox360ContentIdentity.ArcadeMode.USER_CONFIRMED_FULL, arcade.arcadeMode(xuid, "OWNED_FULL"))
        assertEquals(Xbox360ContentIdentity.ArcadeMode.TRIAL, arcade.arcadeMode(xuid, "TRIAL"))
        val matched = arcade.copy(fullArcadeLicensees = setOf(xuid.toULong(16)))
        assertEquals(Xbox360ContentIdentity.ArcadeMode.MATCHING_METADATA, matched.arcadeMode(xuid, null))
        assertEquals(Xbox360ContentIdentity.ArcadeMode.TRIAL, matched.arcadeMode(xuid, "TRIAL"))
        assertEquals(
            Xbox360ContentIdentity.ArcadeMode.NOT_APPLICABLE,
            arcade.copy(svod = true).arcadeMode(xuid, "OWNED_FULL"),
        )
        assertEquals(
            Xbox360ContentIdentity.ArcadeMode.NOT_APPLICABLE,
            arcade.copy(arcade = false).arcadeMode(xuid, "OWNED_FULL"),
        )
        assertEquals(
            Xbox360ContentIdentity.ArcadeMode.NOT_APPLICABLE,
            arcade.copy(titleId = null).arcadeMode(xuid, "OWNED_FULL"),
        )
    }
}
