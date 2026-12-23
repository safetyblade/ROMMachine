package com.swordfish.lemuroid.app.shared.game

import com.swordfish.lemuroid.app.shared.game.ps2next.Armsx2WidePatch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DisplayPatchTest {
    @get:Rule val files = TemporaryFolder()

    @Test fun requiresExactDiscOrNativeCrcFallbackWithAnActiveWideGroup() {
        ZipOutputStream(files.newFile("patches.zip").outputStream()).use { zip ->
            fun add(
                name: String,
                command: String,
            ) {
                zip.putNextEntry(ZipEntry("$name.pnach"))
                zip.write("[Widescreen 16:9]\n$command\n[Other]\npatch=1".toByteArray())
                zip.closeEntry()
            }
            add("12345678", "patch=1")
            add("SLUS-12345_12345678", "//patch=1")
            add("SLUS-12345_87654321", "patch=1")
        }
        assertTrue(Armsx2WidePatch.matches(files.root, "SLUS-12345", "87654321"))
        assertFalse(Armsx2WidePatch.matches(files.root, "SLUS-12345", "12345678"))
        assertTrue(Armsx2WidePatch.matches(files.root, "SLES-12345", "12345678"))
        assertFalse(Armsx2WidePatch.matches(files.root, "SLES-12345", "87654321"))
        assertFalse(Armsx2WidePatch.matches(files.root, "SLUS-12345", "00000000"))
    }

    @Test fun dolphinRequiresOneVerifiedExactGroup() {
        val code = "[Gecko]\n$16:9 Widescreen\n042C65A0 3FE38E39\n"
        val verified = "[Gecko_RetroAchievements_Verified]\n$16:9 Widescreen"
        org.junit.Assert.assertEquals("042C65A0 3FE38E39", DolphinWidePatch.parse(code + verified))
        org.junit.Assert.assertNull(DolphinWidePatch.parse(code))
        org.junit.Assert.assertNull(DolphinWidePatch.parse(code + code + verified))
        org.junit.Assert.assertNull(DolphinWidePatch.parse(code + "invalid\n" + verified))
    }
}
