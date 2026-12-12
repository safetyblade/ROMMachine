package com.swordfish.lemuroid.app.shared.profile

import android.content.Context
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemCoreConfig
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.lemuroid.lib.mods.ModFiles
import com.swordfish.lemuroid.lib.saves.ProfileRuntimeSaves
import com.swordfish.lemuroid.lib.saves.ProfileSaveStorage
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import java.io.File
import java.security.MessageDigest

/**
 * Resolves the active authenticated player's save storage boundary (Commission 003 / A2).
 *
 * - Legacy Owner (`active == null` or `profileId == PlayerProfile.LEGACY_OWNER_ID`) always
 *   retains its existing save directories untouched — zero data loss across upgrades.
 * - Any secondary player (Standard or JUNIOR with a distinct UUID) MUST use isolated
 *   [ProfileSaveStorage] under `filesDir/cartdeck/player-saves-v1/<profileId>/<cartridgeId>/<core>/`.
 * - Vita uses shared engine-owned storage. Other engines require a supported profile binding.
 */
object ProfileRuntimeResolver {
    sealed interface ActiveIdentity {
        val profileId: String
        val displayName: String
        val kind: ProfileKind

        data class LegacyOwner(
            override val displayName: String = "Owner",
        ) : ActiveIdentity {
            override val profileId: String = PlayerProfile.LEGACY_OWNER_ID
            override val kind: ProfileKind = ProfileKind.MANAGER
        }

        data class SecondaryProfile(
            val profile: ManagedProfile,
        ) : ActiveIdentity {
            override val profileId: String = profile.profileId
            override val displayName: String = profile.displayName
            override val kind: ProfileKind = profile.kind
        }
    }

    sealed interface LaunchResolution {
        /** Owner retains existing legacy save bindings untouched. */
        data object UseLegacyOwner : LaunchResolution

        /** Unsupported isolation uses existing shared saves without moving any files. */
        data object UseSharedSave : LaunchResolution

        /** Non-Owner profile runs strictly against isolated [ProfileRuntimeSaves]. */
        data class UseIsolatedProfile(
            val profile: ManagedProfile,
            val runtime: ProfileRuntimeSaves,
        ) : LaunchResolution

        /** Fail-closed refusal when a non-Owner profile requests an un-isolated runtime. */
        data class BlockedUnsupportedIsolation(
            val profile: ManagedProfile,
            val systemName: String,
            val reason: String,
        ) : LaunchResolution
    }

    fun activeIdentity(context: Context): ActiveIdentity {
        val app = context.applicationContext
        val state =
            runCatching {
                ProfileRegistryStore(File(app.filesDir, "cartdeck/profile-registry.txt")).read()
            }.getOrNull() ?: return ActiveIdentity.LegacyOwner()
        val active = state.active() ?: return ActiveIdentity.LegacyOwner()
        if (active.profileId == PlayerProfile.LEGACY_OWNER_ID) {
            return ActiveIdentity.LegacyOwner(displayName = active.displayName)
        }
        return ActiveIdentity.SecondaryProfile(active)
    }

    /** Vita uses shared engine-owned saves. Content authorization is separate. */
    fun checkNativeEngineAccess(
        context: Context,
        system: GameSystem,
    ): String? {
        if (system.id == SystemID.PLAYSTATION_VITA || activeIdentity(context) is ActiveIdentity.LegacyOwner) return null
        return "${system.id.dbname.uppercase()} cannot isolate saves per profile yet. Switch to Owner to play."
    }

    /** Whether a Junior cartridge is actually approved, independent of save scope. */
    fun canPlay(
        context: Context,
        game: Game,
    ): Boolean {
        val identity = activeIdentity(context)
        if (identity.kind != ProfileKind.JUNIOR) return true
        return game.cartridgeId in JuniorAllowlistStore.open(context).approvedFor(identity.profileId)
    }

    /**
     * Resolves Libretro runtime save storage for [game] and [coreConfig].
     * For non-Owner profiles: creates isolated [ProfileRuntimeSaves] and copies any required
     * read-only BIOS files into the profile's isolated `native-system` directory so cores like
     * PCSX ReARMed and melonDS remain playable without sharing writable state with Owner.
     */
    fun resolveForLibretro(
        context: Context,
        game: Game,
        coreConfig: SystemCoreConfig,
        prepareEngineBinding: Boolean = true,
    ): LaunchResolution {
        val identity = activeIdentity(context)
        if (identity is ActiveIdentity.LegacyOwner) {
            return LaunchResolution.UseLegacyOwner
        }
        val profile = (identity as ActiveIdentity.SecondaryProfile).profile
        val system =
            runCatching { GameSystem.findById(game.systemId).id }.getOrNull()
                ?: return LaunchResolution.BlockedUnsupportedIsolation(
                    profile = profile,
                    systemName = game.systemId.uppercase(),
                    reason = "Unknown console cannot provide isolated profile saves.",
                )
        val core = coreConfig.coreID
        if (!ProfileSaveStorage.supportsCandidate(system, core) || coreConfig.stateNamespace != core.coreName) {
            return LaunchResolution.BlockedUnsupportedIsolation(
                profile = profile,
                systemName = system.dbname.uppercase(),
                reason = "${system.dbname.uppercase()} cannot isolate saves for ${profile.displayName}.",
            )
        }
        val app = context.applicationContext
        val directories = DirectoriesManager(app)
        val storage =
            runCatching {
                ProfileSaveStorage(
                    privateFiles = app.filesDir,
                    playerId = profile.profileId,
                    cartridgeId = game.cartridgeId,
                    systemId = system,
                    core = core,
                )
            }.getOrElse { error ->
                return LaunchResolution.BlockedUnsupportedIsolation(
                    profile = profile,
                    systemName = system.dbname.uppercase(),
                    reason = "Could not prepare isolated save storage for ${profile.displayName}: ${error.message}",
                )
            }
        val engineSha = resolveCoreSha256(app, core)
        val runtime = ProfileRuntimeSaves(storage, directories, engineSha)
        if (prepareEngineBinding) {
            runCatching { storage.bindEngineVersion(engineSha) }
            mirrorRequiredBiosReadOnly(directories.getSystemDirectory(), storage.nativeDirectory("system"), coreConfig)
        }
        return LaunchResolution.UseIsolatedProfile(profile, runtime)
    }

    /** Convenience lookup for Save/Load menu hosts that only need an isolated runtime when active. */
    fun isolatedRuntimeOrNull(
        context: Context,
        game: Game,
        coreConfig: SystemCoreConfig,
    ): ProfileRuntimeSaves? =
        (
            resolveForLibretro(context, game, coreConfig, prepareEngineBinding = false)
                as? LaunchResolution.UseIsolatedProfile
        )?.runtime

    /** Returns the fail-closed refusal message if launching [game] under [coreConfig] is blocked. */
    fun blockedReasonOrNull(
        context: Context,
        game: Game,
        coreConfig: SystemCoreConfig,
    ): String? =
        (
            resolveForLibretro(context, game, coreConfig, prepareEngineBinding = false)
                as? LaunchResolution.BlockedUnsupportedIsolation
        )?.reason

    /**
     * Resolves an isolated [ProfileSaveStorage] for SafeSave inspection / import / export
     * for a specific [profileId], [game], and [core]. Returns null for Legacy Owner or
     * unsupported system/core combinations.
     */
    fun storageForProfile(
        context: Context,
        profileId: String,
        game: Game,
        core: CoreID,
    ): ProfileSaveStorage? {
        if (profileId == PlayerProfile.LEGACY_OWNER_ID) return null
        val system = runCatching { GameSystem.findById(game.systemId).id }.getOrNull() ?: return null
        if (!ProfileSaveStorage.supportsCandidate(system, core)) return null
        return runCatching {
            ProfileSaveStorage(
                privateFiles = context.applicationContext.filesDir,
                playerId = profileId,
                cartridgeId = game.cartridgeId,
                systemId = system,
                core = core,
            )
        }.getOrNull()
    }

    internal fun resolveCoreSha256(
        context: Context,
        core: CoreID,
    ): String {
        val nativeBinary = File(context.applicationInfo.nativeLibraryDir, core.libretroFileName)
        if (nativeBinary.isFile) {
            return runCatching { ModFiles.sha256(nativeBinary) }.getOrElse { fallbackDigest(core) }
        }
        val filesBinary =
            runCatching {
                context.filesDir.walkTopDown().maxDepth(3).firstOrNull { it.isFile && it.name == core.libretroFileName }
            }.getOrNull()
        if (filesBinary != null) {
            return runCatching { ModFiles.sha256(filesBinary) }.getOrElse { fallbackDigest(core) }
        }
        return fallbackDigest(core)
    }

    private fun fallbackDigest(core: CoreID): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("cartdeck-core:${core.coreName}".toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Mirrors only known read-only BIOS files declared by [coreConfig] into the profile's
     * isolated `native-system` directory when absent. Never modifies Owner's BIOS directory
     * and never copies Owner's save/state files.
     */
    private fun mirrorRequiredBiosReadOnly(
        ownerSystemDir: File,
        isolatedSystemDir: File,
        coreConfig: SystemCoreConfig,
    ) {
        val biosNames = coreConfig.requiredBIOSFiles.distinct()
        if (biosNames.isEmpty() || !ownerSystemDir.isDirectory) return
        biosNames.forEach { biosName ->
            val src = File(ownerSystemDir, biosName)
            val dst = File(isolatedSystemDir, biosName)
            if (src.isFile && !dst.exists()) {
                runCatching {
                    dst.parentFile?.mkdirs()
                    src.copyTo(dst, overwrite = false)
                }
            }
        }
    }
}
