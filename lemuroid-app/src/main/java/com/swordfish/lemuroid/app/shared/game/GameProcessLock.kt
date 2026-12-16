package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import com.swordfish.lemuroid.lib.saves.safesave.SaveStorageLease
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException

enum class StorageOperationKind {
    GAMEPLAY,
    FIRMWARE_INSTALL,
    GAME_INSTALL,
    CATALOGUE_DISCOVERY,
    SAFESAVE,
    MAINTENANCE,
}

enum class MaintenanceLeaseOutcome {
    ACQUIRED,
    GAME_OR_OPERATION_ACTIVE,
    SAFESAVE_BUSY,
}

object GameProcessLock {
    private const val LOCK_FILE_NAME = "game_process.lock"

    private var channel: FileChannel? = null
    private var lock: FileLock? = null
    private var activeOperationKind: StorageOperationKind? = null

    // Avoid opening a second channel to the same lock file in this JVM while it
    // owns a maintenance lock: closing another descriptor can release OS locks.
    private var idleLock: FileLock? = null

    @Synchronized
    fun activeOperation(): StorageOperationKind? = activeOperationKind

    @Synchronized
    fun acquire(appContext: Context) {
        if (lock?.isValid == true || idleLock != null) return
        val lockFile = File(appContext.filesDir, LOCK_FILE_NAME)
        val candidate = RandomAccessFile(lockFile, "rw").channel
        try {
            val acquired = candidate.tryLock()
            if (acquired != null) {
                channel = candidate
                lock = acquired
                activeOperationKind = StorageOperationKind.GAMEPLAY
            }
        } catch (_: OverlappingFileLockException) {
            // The actual game-loading boundary will fail closed if still unavailable.
        } finally {
            if (channel !== candidate) candidate.close()
        }
    }

    @Synchronized
    private fun releaseExclusiveLocked() {
        try {
            lock?.release()
        } catch (_: Throwable) {
            // Best-effort release before closing the backing channel.
        } finally {
            try {
                channel?.close()
            } catch (_: Throwable) {
                // Best-effort close.
            } finally {
                lock = null
                channel = null
                if (activeOperationKind == StorageOperationKind.GAMEPLAY) {
                    activeOperationKind = null
                }
            }
        }
    }

    @Synchronized
    internal fun releaseExclusiveForTesting() {
        releaseExclusiveLocked()
    }

    @Synchronized
    private fun beginIdleAccess(
        lockFile: File,
        operation: StorageOperationKind,
    ): FileLock? {
        if (lock?.isValid == true || idleLock != null) return null
        val candidate = RandomAccessFile(lockFile, "rw").channel
        try {
            val acquired = candidate.tryLock()
            if (acquired != null) {
                idleLock = acquired
                activeOperationKind = operation
            }
            return acquired
        } catch (_: OverlappingFileLockException) {
            return null
        } finally {
            if (idleLock == null) candidate.close()
        }
    }

    @Synchronized
    private fun endIdleAccess(acquired: FileLock) {
        try {
            acquired.release()
        } finally {
            try {
                acquired.channel().close()
            } finally {
                idleLock = null
                activeOperationKind = null
            }
        }
    }

    /** Own the launch lock for the complete operation, including across coroutine suspension. */
    suspend fun withIdleAccess(
        appContext: Context,
        action: suspend () -> Unit,
    ): Boolean = withIdleAccess(File(appContext.filesDir, LOCK_FILE_NAME), StorageOperationKind.MAINTENANCE, action)

    internal suspend fun withIdleAccess(
        lockFile: File,
        action: suspend () -> Unit,
    ): Boolean = withIdleAccess(lockFile, StorageOperationKind.MAINTENANCE, action)

    internal suspend fun withIdleAccess(
        lockFile: File,
        operation: StorageOperationKind,
        action: suspend () -> Unit,
    ): Boolean {
        val acquired = beginIdleAccess(lockFile, operation) ?: return false
        try {
            action()
            return true
        } finally {
            endIdleAccess(acquired)
        }
    }

    /**
     * Acquire a scoped cross-process maintenance lease coordinated with SaveStorageLease.
     * Rejects concurrent gameplay, concurrent maintenance, and active SafeSave operations,
     * and releases both leases on completion, cancellation, or error.
     */
    suspend fun withMaintenanceLease(
        appContext: Context,
        operation: StorageOperationKind,
        action: suspend () -> Unit,
    ): MaintenanceLeaseOutcome {
        require(operation != StorageOperationKind.GAMEPLAY) {
            "Use acquireExclusive for gameplay process ownership."
        }
        val lockFile = File(appContext.filesDir, LOCK_FILE_NAME)
        val acquired = beginIdleAccess(lockFile, operation) ?: return MaintenanceLeaseOutcome.GAME_OR_OPERATION_ACTIVE
        try {
            val saveLease = SaveStorageLease.acquire(appContext) ?: return MaintenanceLeaseOutcome.SAFESAVE_BUSY
            saveLease.use {
                action()
            }
            return MaintenanceLeaseOutcome.ACQUIRED
        } finally {
            endIdleAccess(acquired)
        }
    }

    @Synchronized
    fun acquireExclusive(appContext: Context) {
        val alreadyHeld = lock?.isValid == true
        acquire(appContext)
        check(lock?.isValid == true) { "Another CARTDECK game or storage operation is active" }
        val enteredSave = SaveStorageLease.enterGameProcess(appContext)
        if (!enteredSave) {
            if (!alreadyHeld) releaseExclusiveLocked()
            error("Save storage is busy or needs recovery. Finish the SafeSave operation before reopening the game.")
        }
        runCatching { GameSessionCheckpoint(appContext).bindProcess() }
    }

    @Synchronized
    fun isHeldByAnotherProcess(appContext: Context): Boolean {
        if (lock?.isValid == true || idleLock != null) return true
        val lockFile = File(appContext.filesDir, LOCK_FILE_NAME)
        RandomAccessFile(lockFile, "rw").channel.use { ch ->
            val testLock =
                try {
                    ch.tryLock()
                } catch (_: OverlappingFileLockException) {
                    return true
                }
            return if (testLock != null) {
                testLock.release()
                false
            } else {
                true
            }
        }
    }
}
