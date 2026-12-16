package com.swordfish.lemuroid.app.shared.cartvault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CartVaultManagerTest {
    private fun managerWithConsole(): CartVaultManager {
        val manager = CartVaultManager()
        manager.createConsole("profile-a", ConsoleIdentity("console-a", "persist-a", "Den"), capacityBytes = 1_000L)
        manager.registerVolume("profile-a", StorageVolume("vol-1", "", VolumeKind.VIRTUAL_HDD, 500L, "profile-a"))
        manager.assignVolume("profile-a", "vol-1", "console-a")
        return manager
    }

    @Test
    fun archiveIsRefusedWhileSessionActive() {
        val manager = managerWithConsole()
        manager.setActiveSession("profile-a", "console-a", "session-1")
        val result = manager.archiveConsole("profile-a", "console-a")
        assertTrue(result is ManagerResult.Rejected)
        assertTrue((result as ManagerResult.Rejected).reason.contains("active session"))
    }

    @Test
    fun assignmentConflictIsReportedNotResolved() {
        val manager = managerWithConsole()
        manager.createConsole("profile-a", ConsoleIdentity("console-b", "persist-b", "Study"))
        val result = manager.assignVolume("profile-a", "vol-1", "console-b")
        assertTrue(result is ManagerResult.Rejected)
        assertTrue((result as ManagerResult.Rejected).reason.contains("already assigned"))
    }

    @Test
    fun overCapacityInstallIsRejectedWithNumbers() {
        val manager = managerWithConsole()
        manager.installContent("profile-a", InstalledContent("game-1", "vol-1", ContentKind.GAME, "One", 300L, null))
        val result =
            manager.installContent(
                "profile-a",
                InstalledContent("game-2", "vol-1", ContentKind.GAME, "Big", 300L, null),
            )
        assertTrue(result is ManagerResult.Rejected)
        assertTrue((result as ManagerResult.Rejected).reason.contains("300 + 300 > 500"))
        assertEquals(200L, manager.remainingBytes("vol-1"))
    }

    @Test
    fun duplicateContentIdIsRejected() {
        val manager = managerWithConsole()
        val game = InstalledContent("game-1", "vol-1", ContentKind.GAME, "One", 100L, null)
        assertTrue(manager.installContent("profile-a", game) is ManagerResult.Ok)
        assertTrue(manager.installContent("profile-a", game) is ManagerResult.Rejected)
    }

    @Test
    fun contentWithoutEvidenceStaysUnverified() {
        val manager = managerWithConsole()
        manager.installContent("profile-a", InstalledContent("game-1", "vol-1", ContentKind.GAME, "One", 100L, null))
        assertEquals(RecognitionStatus.UNVERIFIED, manager.recognitionOf("profile-a", "game-1"))
    }

    @Test
    fun explicitEvidenceRecognisesContent() {
        val manager = managerWithConsole()
        val evidence = RecognitionEvidence("game-1", "serial-scan", "SERIAL-123", 1_700_000_000_000L)
        manager.installContent(
            "profile-a",
            InstalledContent("game-1", "vol-1", ContentKind.GAME, "One", 100L, null),
            evidence,
        )
        assertEquals(RecognitionStatus.RECOGNISED, manager.recognitionOf("profile-a", "game-1"))
    }

    @Test
    fun otherProfileSeesNothing() {
        val manager = managerWithConsole()
        manager.installContent("profile-a", InstalledContent("game-1", "vol-1", ContentKind.GAME, "One", 100L, null))
        assertTrue(manager.consolesFor("profile-b").isEmpty())
        assertTrue(manager.volumesFor("profile-b", "console-a").isEmpty())
        assertTrue(manager.contentFor("profile-b", "vol-1").isEmpty())
        assertNull(manager.recognitionOf("profile-b", "game-1"))
    }

    @Test
    fun corruptStateFallsBackEmptyWithRecoveryFlag() {
        val result = CartVaultCodec.decode("cartvault-manager-v1\nconsole|broken")
        assertTrue(result.recoveredFromCorruption)
        assertTrue(result.state.consoles.isEmpty())
    }

    @Test
    fun codecRoundTripPreservesState() {
        val manager = managerWithConsole()
        val decoded = CartVaultCodec.decode(CartVaultCodec.encode(manager.snapshot()))
        assertEquals(manager.snapshot(), decoded.state)
    }
}
