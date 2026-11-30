package com.swordfish.lemuroid.app.shared.profile

import android.content.Context
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.lemuroid.lib.saves.ProfileSaveStorage
import com.swordfish.lemuroid.lib.saves.safesave.CartSaveArchive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/** Staged read-only SafeSave scope. No arbitrary paths, inferred owners, or launch permits. */
internal class ProfileSaveInventory(
    private val context: Context,
    private val database: RetrogradeDatabase,
    private val sessions: ProfileSessionCoordinator,
    private val fence: ProfileSwitchFence = ProfileSessionAdapters.idleFence(context),
) {
    enum class Status {
        DENIED,
        BUSY,
        INVALID_SELECTION,
        LEGACY_OWNER,
        ISOLATION_UNVERIFIED,
        NO_ADAPTER,
    }

    data class Item(val kind: CartSaveArchive.Kind, val slot: String?, val bytes: Long)

    data class Report(
        val status: Status,
        val items: List<Item> = emptyList(),
    )

    suspend fun inspect(
        epoch: UUID,
        ownerId: String,
        cartridgeId: String,
        core: CoreID?,
    ): Report =
        sessions.withCurrentSession(epoch) { actor ->
            if (!permits(actor, ownerId)) return@withCurrentSession Report(Status.DENIED)
            var result = Report(Status.BUSY)
            val acquired =
                fence.whileIdle {
                    result =
                        withContext(Dispatchers.IO) {
                            val owner = database.playerProfileDao().find(ownerId)
                            val game = database.gameDao().selectByCartridgeId(cartridgeId)
                            val system = SystemID.entries.firstOrNull { it.dbname == game?.systemId }
                            when {
                                owner == null || owner.archived || game == null || system == null ->
                                    Report(Status.INVALID_SELECTION)
                                ownerId == PlayerProfile.LEGACY_OWNER_ID -> Report(Status.LEGACY_OWNER)
                                core == null || !ProfileSaveStorage.supportsCandidate(system, core) ->
                                    Report(Status.NO_ADAPTER)
                                else -> {
                                    val storage =
                                        ProfileSaveStorage(
                                            context.filesDir, owner.profileId, game.cartridgeId, system, core,
                                        )
                                    Report(
                                        Status.ISOLATION_UNVERIFIED,
                                        storage.inspect(game).map { Item(it.kind, it.slot, it.file.length()) },
                                    )
                                }
                            }
                        }
                }
            if (acquired) result else Report(Status.BUSY)
        } ?: Report(Status.DENIED)

    companion object {
        /** Junior inventory requires its future trusted allowlist service, not caller-supplied grants. */
        fun permits(
            actor: ProfileSessionCoordinator.Session,
            ownerId: String,
        ): Boolean =
            actor.role != PlayerProfile.Role.JUNIOR &&
                (actor.profileId == ownerId || actor.role == PlayerProfile.Role.MANAGER)
    }
}
