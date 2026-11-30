package com.swordfish.lemuroid.app.shared.profile

import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/** Trusted adapters, not values supplied by an Activity Intent or navigation argument. */
internal fun interface ProfileDirectory {
    suspend fun find(id: String): PlayerProfile?
}

internal fun interface ParentCredentialVerifier {
    suspend fun verify(): Boolean
}

internal fun interface ProfileSwitchFence {
    suspend fun whileIdle(action: suspend () -> Unit): Boolean
}

internal fun interface ProfileActivationPolicy {
    suspend fun ready(player: PlayerProfile): Boolean
}

/**
 * Process-local session authority. A restarted process starts locked, never as Manager.
 * The legacy single-player application is unchanged until every entry point is guarded.
 */
internal class ProfileSessionCoordinator(
    private val directory: ProfileDirectory,
    private val credentials: ParentCredentialVerifier,
    private val fence: ProfileSwitchFence,
    private val activation: ProfileActivationPolicy,
    private val enabled: Boolean = PlayerProfile.MULTI_PLAYER_ENABLED,
) {
    data class Session internal constructor(
        val profileId: String,
        val role: PlayerProfile.Role,
        val epoch: UUID,
    )

    enum class Result {
        SWITCHED,
        UNCHANGED,
        DISABLED,
        STALE_SESSION,
        INVALID_PROFILE,
        AUTHENTICATION_REQUIRED,
        STORAGE_NOT_READY,
        BUSY,
    }

    private val mutex = Mutex()
    private val mutableSession = MutableStateFlow<Session?>(null)
    val session = mutableSession.asStateFlow()

    private data class Resolved(val player: PlayerProfile, val role: PlayerProfile.Role)

    private suspend fun resolve(id: String): Resolved? {
        if (runCatching { UUID.fromString(id).toString() }.getOrNull() != id) return null
        val player = directory.find(id) ?: return null
        if (player.archived || player.profileId != id) return null
        val role = runCatching { PlayerProfile.Role.valueOf(player.role) }.getOrNull() ?: return null
        return Resolved(player, role)
    }

    private suspend fun valid(session: Session): Boolean =
        resolve(session.profileId)?.role == session.role

    /**
     * Caller supplies only the current epoch and desired ID. Neither roles nor auth results
     * come from caller data. Authentication must be fresh for a locked start, Manager
     * elevation, or any exit from Junior, including a switch to a different Junior.
     */
    suspend fun switch(
        expectedEpoch: UUID?,
        targetId: String,
    ): Result =
        mutex.withLock {
            if (!enabled) return@withLock Result.DISABLED
            val current = mutableSession.value
            if (current?.epoch != expectedEpoch) return@withLock Result.STALE_SESSION
            if (current != null && !valid(current)) return@withLock Result.STALE_SESSION
            val target = resolve(targetId) ?: return@withLock Result.INVALID_PROFILE
            if (current?.profileId == targetId) return@withLock Result.UNCHANGED
            val needsCredential =
                current == null || current.role == PlayerProfile.Role.JUNIOR ||
                    target.role == PlayerProfile.Role.MANAGER
            if (needsCredential && !credentials.verify()) {
                return@withLock Result.AUTHENTICATION_REQUIRED
            }

            var outcome = Result.BUSY
            val acquired =
                fence.whileIdle {
                    if (current != null && !valid(current)) {
                        outcome = Result.STALE_SESSION
                    } else {
                        val latest = resolve(targetId)
                        outcome =
                            when {
                                latest != target -> Result.INVALID_PROFILE
                                !activation.ready(target.player) -> Result.STORAGE_NOT_READY
                                else -> {
                                    currentCoroutineContext().ensureActive()
                                    mutableSession.value = Session(targetId, target.role, UUID.randomUUID())
                                    Result.SWITCHED
                                }
                            }
                    }
                }
            if (acquired) outcome else Result.BUSY
        }

    /** Keep the current epoch stable throughout a fenced storage operation. */
    suspend fun <T> withCurrentSession(
        expectedEpoch: UUID,
        action: suspend (Session) -> T,
    ): T? =
        mutex.withLock {
            val current = mutableSession.value
            if (!enabled || current == null || current.epoch != expectedEpoch || !valid(current)) {
                return@withLock null
            }
            action(current)
        }

    /** No management privilege while locked, disabled, stale or archived. */
    suspend fun mayManage(expectedEpoch: UUID): Boolean =
        mutex.withLock {
            val current = mutableSession.value
            enabled && current != null && current.epoch == expectedEpoch &&
                current.role == PlayerProfile.Role.MANAGER && valid(current)
        }
}
