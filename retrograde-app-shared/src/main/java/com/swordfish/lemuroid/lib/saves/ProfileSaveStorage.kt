package com.swordfish.lemuroid.lib.saves

import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.lemuroid.lib.saves.safesave.CartSaveArchive
import java.io.File
import java.util.UUID

/**
 * Explicit, immutable secondary-player binding. This is a storage adapter, not a launch permit.
 * Keep it outside legacy external save roots and legacy Google Drive sync.
 */
class ProfileSaveStorage(
    private val privateFiles: File,
    val playerId: String,
    val cartridgeId: String,
    val systemId: SystemID,
    val core: CoreID,
) {
    init {
        require(canonicalUuid(playerId) && canonicalUuid(cartridgeId))
        require(playerId != PlayerProfile.LEGACY_OWNER_ID) { "Legacy Owner retains existing save bindings" }
        require(supportsCandidate(systemId, core)) { "This engine has no isolated save adapter" }
    }

    enum class Coverage { CANDIDATE_UNVERIFIED, UNSUPPORTED }

    data class Artifact(
        val file: File,
        val kind: CartSaveArchive.Kind,
        val slot: String? = null,
    )

    fun sramFile(
        game: Game,
        requestedCore: CoreID?,
    ): File {
        requireGame(game)
        require(requestedCore == null || requestedCore == core)
        return path("ram", "battery.srm", true)
    }

    fun stateFile(
        game: Game,
        namespace: String,
        fileName: String,
    ): File {
        requireGame(game)
        require(namespace == core.coreName)
        return path("states", stateName(game, fileName), true)
    }

    fun previewFile(
        game: Game,
        namespace: String,
        fileName: String,
    ): File {
        requireGame(game)
        require(namespace == core.coreName)
        val slot =
            (1..StatesManager.MAX_STATES).firstOrNull {
                fileName == "${game.saveFileName()}.slot$it.jpg"
            } ?: error("Unknown preview slot")
        return path("previews", "slot$slot.jpg", true)
    }

    private fun stateName(
        game: Game,
        requested: String,
    ): String {
        val base = game.saveFileName()
        for (slot in 0..StatesManager.MAX_STATES) {
            val legacy = if (slot == 0) "$base.state" else "$base.slot$slot"
            val canonical = if (slot == 0) "auto.state" else "slot$slot.state"
            if (requested == legacy) return canonical
            if (requested == "$legacy.metadata") return "$canonical.metadata"
        }
        error("Unknown state slot")
    }

    /** Inspect only known artifact paths. No mkdir, migration, scanning arbitrary trees or export claim. */
    fun inspect(game: Game): List<Artifact> {
        requireGame(game)
        val artifacts = mutableListOf<Artifact>()

        fun add(
            dir: String,
            name: String,
            kind: CartSaveArchive.Kind,
            slot: String? = null,
        ): Boolean {
            val file = path(dir, name, false)
            if (!file.isFile) return false
            artifacts += Artifact(file, kind, slot)
            return true
        }

        val ram = path("ram", "battery.srm", false)
        if (ram.isFile) {
            validateRamFile(ram)
            artifacts += Artifact(ram, ramKind)
        }
        for (slot in 0..StatesManager.MAX_STATES) {
            val key = if (slot == 0) "auto" else slot.toString()
            val name = if (slot == 0) "auto.state" else "slot$slot.state"
            val kind = if (slot == 0) CartSaveArchive.Kind.AUTOSAVE else CartSaveArchive.Kind.MANUAL_STATE
            if (add("states", name, kind, key)) {
                add("states", "$name.metadata", CartSaveArchive.Kind.STATE_METADATA, key)
                if (slot > 0) add("previews", "slot$slot.jpg", CartSaveArchive.Kind.STATE_PREVIEW, key)
            }
        }
        return artifacts
    }

    /** Archive metadata cannot name a destination path. Resolve only typed slots. */
    fun destination(
        game: Game,
        kind: CartSaveArchive.Kind,
        slot: String?,
        create: Boolean = false,
    ): File {
        requireGame(game)
        val manual = slot?.toIntOrNull()?.takeIf { it in 1..StatesManager.MAX_STATES && it.toString() == slot }
        return when (kind) {
            CartSaveArchive.Kind.GAME_SAVE, CartSaveArchive.Kind.MEMORY_CARD -> {
                require(kind == ramKind && slot == null)
                path("ram", "battery.srm", create)
            }
            CartSaveArchive.Kind.AUTOSAVE -> {
                require(slot == "auto")
                path("states", "auto.state", create)
            }
            CartSaveArchive.Kind.MANUAL_STATE -> path("states", "slot${requireNotNull(manual)}.state", create)
            CartSaveArchive.Kind.STATE_METADATA -> {
                val name = if (slot == "auto") "auto.state.metadata" else "slot${requireNotNull(manual)}.state.metadata"
                path("states", name, create)
            }
            CartSaveArchive.Kind.STATE_PREVIEW -> path("previews", "slot${requireNotNull(manual)}.jpg", create)
            else -> error("Unsupported profile save artifact")
        }
    }

    private val ramKind: CartSaveArchive.Kind
        get() =
            if (systemId == SystemID.PSX) CartSaveArchive.Kind.MEMORY_CARD else CartSaveArchive.Kind.GAME_SAVE

    fun validateRam(data: ByteArray) {
        if (systemId == SystemID.PSX) require(PlayStationMemoryCard.isRawCard(data)) { "Invalid PS1 memory card" }
    }

    fun validateRamFile(file: File) {
        if (systemId == SystemID.PSX) {
            require(file.length() == PlayStationMemoryCard.SIZE.toLong())
            validateRam(file.readBytes())
        }
    }

    /** Writable native paths are separate from exported artifacts and legacy system directories. */
    fun nativeDirectory(name: String): File {
        require(name == "system" || name == "save")
        val marker = path("native-$name", "directory-anchor", true)
        return requireNotNull(marker.parentFile)
    }

    /** Called under the game/storage fence. Refuse silent upgrades or adoption of unversioned data. */
    fun bindEngineVersion(hash: String) {
        require(Regex("[a-f0-9]{64}").matches(hash))
        val receipt = path("binding", "engine.sha256", true)
        val atomic = android.util.AtomicFile(receipt)
        if (receipt.exists() || File(receipt.path + ".bak").exists()) {
            requireEngineVersion(hash)
            return
        }
        val root = requireNotNull(receipt.parentFile?.parentFile)
        require(root.listFiles()?.all { it.name == "binding" } == true) {
            "Unversioned save storage requires explicit recovery"
        }
        val stream = atomic.startWrite()
        try {
            stream.write(hash.toByteArray(Charsets.US_ASCII))
            atomic.finishWrite(stream)
        } catch (failure: Throwable) {
            atomic.failWrite(stream)
            throw failure
        }
    }

    fun requireEngineVersion(hash: String) {
        require(Regex("[a-f0-9]{64}").matches(hash))
        val receipt = path("binding", "engine.sha256", false)
        val stored =
            android.util.AtomicFile(receipt).openRead().use { stream ->
                val bytes = ByteArray(64)
                java.io.DataInputStream(stream).readFully(bytes)
                require(stream.read() == -1)
                bytes.toString(Charsets.US_ASCII)
            }
        require(stored == hash) { "Engine version changed; explicit compatibility review required" }
    }

    private fun requireGame(game: Game) {
        require(game.cartridgeId == cartridgeId && game.systemId == systemId.dbname)
    }

    private fun path(
        directory: String,
        name: String,
        create: Boolean,
    ): File {
        // Resolve relative to the canonical app-private root; never follow an unexpected alias.
        val root = privateFiles.canonicalFile
        val parent = File(root, "cartdeck/player-saves-v1/$playerId/$cartridgeId/${core.coreName}/$directory")
        val target = File(parent, name)
        require(target.absoluteFile == target.canonicalFile) { "Unexpected save path alias" }
        if (create) {
            check(parent.mkdirs() || parent.isDirectory) { "Cannot prepare player save storage" }
            require(target.absoluteFile == target.canonicalFile)
        }
        return target
    }

    companion object {
        private val candidateCoreNames =
            setOf(
                CoreID.GAMBATTE,
                CoreID.MGBA,
                CoreID.PCSX_REARMED,
                CoreID.PCSX_REARMED_MODERN,
                CoreID.MELONDS,
                CoreID.FCEUMM,
                CoreID.SNES9X,
                CoreID.GENESIS_PLUS_GX,
                CoreID.MUPEN64_PLUS_NEXT,
                CoreID.MEDNAFEN_PCE_FAST,
                CoreID.STELLA,
                CoreID.PROSYSTEM,
                CoreID.HANDY,
                CoreID.MEDNAFEN_NGP,
                CoreID.MEDNAFEN_WSWAN,
                CoreID.FBNEO,
                CoreID.MAME2003PLUS,
            ).map { it.coreName }.toSet()

        private fun canonicalUuid(value: String): Boolean =
            runCatching { UUID.fromString(value).toString() == value }.getOrDefault(false)

        fun supportsCandidate(
            system: SystemID,
            core: CoreID,
        ): Boolean =
            when (system) {
                SystemID.GB, SystemID.GBC -> core == CoreID.GAMBATTE || core == CoreID.MGBA
                SystemID.GBA -> core == CoreID.MGBA
                SystemID.PSX -> core == CoreID.PCSX_REARMED || core == CoreID.PCSX_REARMED_MODERN
                SystemID.NDS -> core == CoreID.MELONDS
                SystemID.NES -> core == CoreID.FCEUMM
                SystemID.SNES -> core == CoreID.SNES9X
                SystemID.GENESIS, SystemID.SEGACD, SystemID.SMS, SystemID.GG -> core == CoreID.GENESIS_PLUS_GX
                SystemID.N64 -> core == CoreID.MUPEN64_PLUS_NEXT
                SystemID.PC_ENGINE -> core == CoreID.MEDNAFEN_PCE_FAST
                SystemID.ATARI2600 -> core == CoreID.STELLA
                SystemID.ATARI7800 -> core == CoreID.PROSYSTEM
                SystemID.LYNX -> core == CoreID.HANDY
                SystemID.NGP, SystemID.NGC -> core == CoreID.MEDNAFEN_NGP
                SystemID.WS, SystemID.WSC -> core == CoreID.MEDNAFEN_WSWAN
                SystemID.FBNEO -> core == CoreID.FBNEO
                SystemID.MAME2003PLUS -> core == CoreID.MAME2003PLUS
                else -> false
            }

        /** Narrow recovery whitelist; never treat an arbitrary private file as a save. */
        fun isPrivateArtifact(
            privateFiles: File,
            file: File,
        ): Boolean {
            val prefix = File(privateFiles.canonicalFile, "cartdeck/player-saves-v1").path + File.separator
            if (file != file.canonicalFile || !file.path.startsWith(prefix)) return false
            val parts = file.path.removePrefix(prefix).split(File.separatorChar)
            if (parts.size != 5 || !canonicalUuid(parts[0]) || !canonicalUuid(parts[1])) return false
            if (parts[0] == PlayerProfile.LEGACY_OWNER_ID || parts[2] !in candidateCoreNames) return false
            val name = parts[4]
            return when (parts[3]) {
                "ram" -> name == "battery.srm"
                "states" -> Regex("(auto|slot[1-4])\\.state(\\.metadata)?").matches(name)
                "previews" -> Regex("slot[1-4]\\.jpg").matches(name)
                else -> false
            }
        }

        /** No engine is promoted on source evidence alone. */
        fun coverage(
            system: SystemID,
            core: CoreID?,
        ): Coverage =
            if (core != null && supportsCandidate(system, core)) {
                Coverage.CANDIDATE_UNVERIFIED
            } else {
                Coverage.UNSUPPORTED
            }
    }
}
