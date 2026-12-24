package com.swordfish.lemuroid.app.shared.game

import com.swordfish.lemuroid.app.mobile.feature.cartvault.comparison
import com.swordfish.lemuroid.app.mobile.feature.cartvault.mediaKind
import com.swordfish.lemuroid.lib.game.MediaStageFailure
import com.swordfish.lemuroid.lib.game.rii.WiiResumeRecovery
import com.swordfish.lemuroid.lib.storage.scanner.DiscImageChecksum
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CancellationException

class RecoveryCheckpointTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun coldOnlyIsReversibleAndDoesNotTouchEitherCartridgesData() {
        val id = UUID.randomUUID().toString()
        val other = UUID.randomUUID().toString()
        val state = folder.newFile("rii-$id.wiimod.state").apply { writeText("prior") }
        val nand = folder.newFile("rksys.dat").apply { writeText("progress") }
        WiiResumeRecovery.setColdOnly(folder.root, id, true)
        assertTrue(WiiResumeRecovery.coldOnly(folder.root, id))
        assertFalse(WiiResumeRecovery.coldOnly(folder.root, other))
        WiiResumeRecovery.setColdOnly(folder.root, id, false)
        assertFalse(WiiResumeRecovery.coldOnly(folder.root, id))
        assertEquals("prior", state.readText())
        assertEquals("progress", nand.readText())
    }

    @Test fun restartMovesOnlyThisCartridgesAutomaticStateIncludingAtomicBackups() {
        val id = UUID.randomUUID().toString()
        val name = "rii-$id.wiimod.state"
        val state = folder.newFile(name)
        val backups = listOf("", ".bak", ".metadata", ".metadata.new")
        backups.forEach { File(folder.root, name + it).writeText("before$it") }
        val untouched = listOf("original.state", "$name.1", "rksys.dat", "installation", "other.wiimod.state")
        untouched.forEach { folder.newFile(it).writeText(it) }
        assertThrows(
            IllegalArgumentException::class.java,
        ) { WiiResumeRecovery.preserve(state, UUID.randomUUID().toString()) }
        assertTrue(WiiResumeRecovery.preserve(state, id))
        assertFalse(WiiResumeRecovery.preserve(state, id))
        val recovery = folder.root.listFiles()!!.single { it.isDirectory }
        backups.forEach {
            assertFalse(File(folder.root, name + it).exists())
            assertEquals("before$it", File(recovery, name + it).readText())
        }
        state.writeText("fresh")
        assertEquals("before", File(recovery, name).readText())
        untouched.forEach { assertEquals(it, File(folder.root, it).readText()) }
    }

    @Test fun stagingDiagnosticsDoNotIncludePrivatePaths() {
        val error = MediaStageFailure.classify(SecurityException("content://private"))
        assertFalse(error.recovery.contains("private"))
        assertEquals("SOURCE_PERMISSION", error.reason)
        assertEquals("STAGE_SPACE", MediaStageFailure.classify(IOException("ENOSPC")).reason)
        assertEquals("ARCHIVE_READER", MediaStageFailure.classify(IOException("The 7z reader is unavailable")).reason)
    }

    @Test fun verificationCancelsBetweenChunksAndRequiresExplicitComparableEvidence() {
        var reads = 0
        assertThrows(CancellationException::class.java) {
            DiscImageChecksum.compute(ByteArray(50000).inputStream()) { if (++reads == 2)throw CancellationException() }
        }
        assertEquals(2, reads)
        val hashes = DiscImageChecksum.compute("123456789".byteInputStream())
        assertTrue(comparison(hashes, "CBF43926").contains("matches"))
        assertTrue(comparison(hashes, hashes.md5).contains("matches"))
        assertTrue(comparison(hashes, hashes.sha1).contains("matches"))
        assertTrue(comparison(hashes, "00000000").contains("mismatch"))
        assertTrue(comparison(hashes, "").contains("No reference"))
        assertTrue(mediaKind("GAME.CHD").contains("container"))
        assertTrue(mediaKind("disc.cue").contains("Descriptor"))
    }
}
