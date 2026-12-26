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

    @Test fun pokemonXdUsNeedsItsOwnActionReplayVerification() {
        val group = "[ActionReplay]\n$16:9 Widescreen\n044ED860 3FC962F9\n"
        val verified = "[AR_RetroAchievements_Verified]\n$16:9 Widescreen\n"
        org.junit.Assert.assertEquals("044ED860 3FC962F9", DolphinWidePatch.parse(group + verified))
        org.junit.Assert.assertNull(DolphinWidePatch.parse(group + verified.replace("AR_", "Gecko_")))
        org.junit.Assert.assertNull(
            DolphinWidePatch.parse(
                group + verified + group.replace("ActionReplay", "Gecko") + verified.replace("AR_", "Gecko_"),
            ),
        )
    }

    @Test fun cisoAtThreeTimesScaleSelectsTheDiscCodeWithoutStackingTheHack() {
        val header = ByteArray(32)
        "GXXE01".toByteArray().copyInto(header)
        header[7] = 0
        java.nio.ByteBuffer.wrap(header).putInt(28, 0xc2339f3d.toInt())
        val ciso = ByteArray(0x8000) + header
        "CISO".toByteArray().copyInto(ciso)
        ciso[6] = 32
        ciso[8] = 1

        fun read(bytes: ByteArray) =
            DolphinWidePatch.header { dest, offset ->
                val count = minOf(71, dest.size - offset, bytes.size - offset)
                bytes.copyInto(dest, offset, offset, offset + count)
                count
            }
        assertTrue(read(ciso).contentEquals(read(header)))
        val buffer = java.io.ByteArrayOutputStream()
        ZipOutputStream(buffer).use { zip ->
            zip.putNextEntry(ZipEntry("GameSettings/GXXE01.ini"))
            val code =
                "[ActionReplay]\n$16:9 Widescreen\n044ED860 3FC962F9\n" +
                    "[AR_RetroAchievements_Verified]\n$16:9 Widescreen"
            zip.write(code.toByteArray())
        }
        val bundle =
            System.getenv("CARTDECK_DISC_SETTINGS")?.let { java.io.File(it).readBytes() } ?: buffer.toByteArray()
        val match = DolphinWidePatch.match(read(ciso), bundle.inputStream())
        assertTrue(match.disc == "GXXE01" && match.revision == 0 && match.code == "044ED860 3FC962F9")
        val policy = DolphinPresentation
        val saved = mapOf("gc:${policy.HACK}" to "enabled", "gc:${policy.SCALE}" to "3")

        fun values(active: Boolean) =
            policy.options(
                com.swordfish.lemuroid.lib.library.SystemID.GAMECUBE,
                saved,
                "gc",
                active,
            ).associate { it.key to it.value }
        val on = values(true)
        assertTrue(on[policy.ASPECT] == "1" && on[policy.HACK] == "disabled" && on[policy.SCALE] == "3")
        assertTrue(values(false)[policy.HACK] == "enabled" && values(false)[policy.ASPECT] == "0")
        assertTrue(runCatching { read(ciso.copyOf(0x8001)) }.isFailure)
        ciso[8] = 0
        assertTrue(runCatching { read(ciso) }.isFailure)
    }

    @Test fun exactRevisionOnlyAndDoubleDashV2() {
        val out = java.io.ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for (name in listOf("GALE01r0", "GM4E01")) {
                zip.putNextEntry(ZipEntry("GameSettings/$name.ini"))
                val group = if (name == "GM4E01") "16:9 Widescreen v2" else "Proper 16:9 Widescreen Support"
                val ini = "[Gecko]\n$$group [Author]\n04003F20 809F4EB4\n[Gecko_RetroAchievements_Verified]\n$$group"
                zip.write(ini.toByteArray())
            }
        }
        val bundle = System.getenv("CARTDECK_DISC_SETTINGS")?.let { java.io.File(it).readBytes() } ?: out.toByteArray()

        fun code(
            id: String,
            revision: Int,
        ): String? {
            val header = id.toByteArray().copyOf(32)
            header[7] = revision.toByte()
            java.nio.ByteBuffer.wrap(header).putInt(28, 0xc2339f3d.toInt())
            return DolphinWidePatch.match(header, bundle.inputStream()).code
        }
        assertTrue(code("GM4E01", 0)?.startsWith("04003F20 809F4EB4") == true)
        assertTrue(code("GALE01", 0) != null)
        assertTrue(code("GALE01", 1) == null)
        assertTrue(code("GM8E01", 0) == null)
    }

    @Test fun changingBundledCodeDoesNotResumePatchedGuestRam() {
        val policy = DolphinPresentation
        assertTrue(policy.skipResume(true, "off", false))
        assertTrue(policy.skipResume(null, "off", false))
        assertTrue(policy.skipResume(false, "on", true))
        assertFalse(policy.skipResume(null, null, false))
        assertFalse(policy.skipResume(false, "off", false))
        assertFalse(policy.skipResume(true, "on", true))
        assertFalse(policy.skipResume(false, "on", false))
    }
}
