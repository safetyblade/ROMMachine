package com.swordfish.lemuroid.app.shared.game.xbox360

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class Xbox360ArcadeEvidenceTest {
    @Test
    fun comparesDiskConfigurationAndDoesNotExposeIdentity() {
        val root = Files.createTempDirectory("arcade-evidence").toFile()
        try {
            val profile = "E030000012345678"
            val config = File(root, "config/xenia.config.toml")
            check(config.parentFile!!.mkdirs())
            config.writeText("logged_profile_slot_0_xuid = \"$profile\"\nlicense_mask = 0\n")
            val evidence = Xbox360ArcadeEvidence(root, profile, 1)
            val before = evidence.summary()
            assertTrue(before.contains("UNCHANGED_PREEXISTING"))
            assertTrue(before.contains("slot0_requested_match=MATCH"))
            assertTrue(before.contains("license_mask_requested_match=DIFFERENT"))
            config.writeText("logged_profile_slot_0_xuid = \"$profile\"\nlicense_mask = 0x1\n")
            val log = File(root, "logs/xenia.log")
            check(log.parentFile!!.mkdirs())
            log.writeText("private path and profile $profile")
            val after = evidence.summary()
            assertTrue(after.contains("xbla_config_on_disk=CHANGED_SINCE_LAUNCH"))
            assertTrue(after.contains("license_mask_requested_match=MATCH"))
            assertTrue(after.contains("xenia_log=CHANGED_SINCE_LAUNCH"))
            assertTrue(after.contains("effective_native_license=UNVERIFIED"))
            assertFalse(after.contains(profile))
            assertFalse(after.contains(root.absolutePath))
        } finally {
            root.deleteRecursively()
        }
    }
}
