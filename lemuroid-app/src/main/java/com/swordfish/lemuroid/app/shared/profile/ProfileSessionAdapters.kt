package com.swordfish.lemuroid.app.shared.profile

import android.content.Context
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.saves.safesave.BoundSaveRestore
import com.swordfish.lemuroid.lib.saves.safesave.SaveStorageLease
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Staged wiring only. No Activity, launcher or native host consumes this service yet. */
internal object ProfileSessionAdapters {
    fun create(
        context: Context,
        database: RetrogradeDatabase,
        verifier: ParentCredentialVerifier,
    ): ProfileSessionCoordinator =
        ProfileSessionCoordinator(
            directory =
                ProfileDirectory { id ->
                    withContext(Dispatchers.IO) { database.playerProfileDao().find(id) }
                },
            credentials = verifier,
            fence =
                ProfileSwitchFence { action ->
                    withContext(Dispatchers.IO) {
                        var performed = false
                        val acquired =
                            GameProcessLock.withIdleAccess(context.applicationContext) {
                                SaveStorageLease.acquire(context.applicationContext)?.use {
                                    if (!BoundSaveRestore.recoveryPending(context.applicationContext)) {
                                        action()
                                        performed = true
                                    }
                                }
                            }
                        acquired && performed
                    }
                },
            // No new session can be activated until per-profile storage and all launch guards exist.
            activation = ProfileActivationPolicy { false },
        )
}
