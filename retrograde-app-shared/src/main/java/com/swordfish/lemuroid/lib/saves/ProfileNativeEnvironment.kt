package com.swordfish.lemuroid.lib.saves

import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import java.io.File
import java.util.UUID

/**
 * Engine-specific ownership planning, not provisioning or a launch permit.
 * Native hosts must explicitly consume a verified binding before any write.
 */
object ProfileNativeEnvironment {
    enum class Scope { PLAYER_ENGINE, PLAYER_CARTRIDGE }

    enum class NativeIdentity { NONE, XUID, PS3_USER, CONSOLE_USER, PC_WORKSPACE }

    enum class SaveType { DIRECTORY, CARD, VMU, MIXED_DISK, MIXED_NAND, UNKNOWN }

    enum class Readiness { LEGACY_OWNER, UNVERIFIED, UNSUPPORTED }

    enum class Engine(
        val id: String,
        val systems: Set<SystemID>,
        val scope: Scope,
        val identity: NativeIdentity,
        val saves: SaveType,
    ) {
        PSP(
            "ppsspp",
            setOf(SystemID.PSP),
            Scope.PLAYER_ENGINE,
            NativeIdentity.NONE,
            SaveType.DIRECTORY,
        ),
        PSP_MODERN(
            "ppsspp_modern",
            setOf(SystemID.PSP),
            Scope.PLAYER_ENGINE,
            NativeIdentity.NONE,
            SaveType.DIRECTORY,
        ),
        FLYCAST(
            "flycast_modern",
            setOf(SystemID.DREAMCAST),
            Scope.PLAYER_ENGINE,
            NativeIdentity.NONE,
            SaveType.VMU,
        ),
        DOLPHIN(
            "dolphin_modern",
            setOf(SystemID.GAMECUBE, SystemID.WII),
            Scope.PLAYER_ENGINE,
            NativeIdentity.CONSOLE_USER,
            SaveType.MIXED_NAND,
        ),
        PLAY(
            "play_modern",
            setOf(SystemID.PLAYSTATION_2),
            Scope.PLAYER_ENGINE,
            NativeIdentity.NONE,
            SaveType.UNKNOWN,
        ),
        ARMSX2(
            "armsx2-android",
            setOf(SystemID.PLAYSTATION_2),
            Scope.PLAYER_CARTRIDGE,
            NativeIdentity.NONE,
            SaveType.CARD,
        ),
        HAKUX(
            "hakux",
            setOf(SystemID.XBOX),
            Scope.PLAYER_ENGINE,
            NativeIdentity.CONSOLE_USER,
            SaveType.MIXED_DISK,
        ),
        XENIA(
            "xenia-android",
            setOf(SystemID.XBOX360),
            Scope.PLAYER_ENGINE,
            NativeIdentity.XUID,
            SaveType.MIXED_DISK,
        ),
        ARMSX3(
            "armsx3",
            setOf(SystemID.PLAYSTATION_3),
            Scope.PLAYER_ENGINE,
            NativeIdentity.PS3_USER,
            SaveType.MIXED_DISK,
        ),
        RPCS3(
            "rpcs3-libretro",
            setOf(SystemID.PLAYSTATION_3),
            Scope.PLAYER_ENGINE,
            NativeIdentity.PS3_USER,
            SaveType.MIXED_DISK,
        ),
        CEMU(
            "cemu-vulkan",
            setOf(SystemID.WII_U),
            Scope.PLAYER_CARTRIDGE,
            NativeIdentity.CONSOLE_USER,
            SaveType.MIXED_NAND,
        ),
        CITRA(
            "citra",
            setOf(SystemID.NINTENDO_3DS),
            Scope.PLAYER_ENGINE,
            NativeIdentity.CONSOLE_USER,
            SaveType.UNKNOWN,
        ),
        DOSBOX(
            "dosbox_pure",
            setOf(SystemID.DOS),
            Scope.PLAYER_CARTRIDGE,
            NativeIdentity.PC_WORKSPACE,
            SaveType.MIXED_DISK,
        ),
        WINE(
            "wine",
            setOf(SystemID.DOS),
            Scope.PLAYER_CARTRIDGE,
            NativeIdentity.PC_WORKSPACE,
            SaveType.MIXED_DISK,
        ),
    }

    data class Plan(
        val readiness: Readiness,
        val engine: Engine? = null,
        val root: File? = null,
    )

    fun plan(
        privateFiles: File,
        playerId: String,
        cartridgeId: String,
        system: SystemID,
        engineId: String,
    ): Plan {
        require(UUID.fromString(playerId).toString() == playerId)
        require(UUID.fromString(cartridgeId).toString() == cartridgeId)
        if (playerId == PlayerProfile.LEGACY_OWNER_ID) return Plan(Readiness.LEGACY_OWNER)
        val engine =
            Engine.entries.singleOrNull { it.id == engineId && system in it.systems }
                ?: return Plan(Readiness.UNSUPPORTED)
        // Keep shared native card banks/accounts within this player and engine, never across players.
        val base = File(privateFiles.canonicalFile, "cartdeck/player-native-v1/$playerId/${engine.id}")
        val root =
            if (engine.scope == Scope.PLAYER_CARTRIDGE) {
                File(base, "cartridges/$cartridgeId")
            } else {
                base
            }
        require(root == root.canonicalFile) { "Unexpected native storage alias" }
        return Plan(Readiness.UNVERIFIED, engine, root)
    }
}
