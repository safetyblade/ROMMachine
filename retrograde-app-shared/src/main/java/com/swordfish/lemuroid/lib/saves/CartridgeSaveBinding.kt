package com.swordfish.lemuroid.lib.saves

import android.util.AtomicFile
import com.swordfish.lemuroid.lib.library.SystemCoreConfig
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.RetiredCartridge
import com.swordfish.lemuroid.lib.saves.safesave.CartSaveArchive
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Cartridge-scoped save ownership. Legacy files remain read-only migration sources.
 * Only a completed, verified copy followed by an atomic marker becomes authoritative.
 * Ambiguous legacy save ownership is never inferred from matching names alone.
 *
 * Engine-owned NAND, HDD, cards and PSP savedata are not filename-based artifacts and
 * intentionally remain under their existing engine-specific persistence contracts.
 */
class CartridgeSaveBinding(
    private val directories: DirectoriesManager,
    private val retiredCartridges: suspend () -> List<RetiredCartridge> = { emptyList() },
    private val installedGames: suspend () -> List<Game>,
) {
    private val locks = ConcurrentHashMap<String, Mutex>()

    private companion object {
        const val MAX_MANUAL_SRAM_BYTES = 32L * 1024L * 1024L
    }

    /** Only an explicit user choice can assign an ambiguous historical SRAM. */
    data class LegacySramCandidate(
        val fileName: String,
        val bytes: Long,
        val sha256: String,
    )

    suspend fun pendingSharedSram(game: Game): LegacySramCandidate? =
        withContext(Dispatchers.IO) {
            val source = legacySharedSram(game)
            if (!source.isFile || source.length() !in 1..MAX_MANUAL_SRAM_BYTES) return@withContext null
            if (installedGames().none { it.cartridgeId == game.cartridgeId && it.fileUri == game.fileUri }) {
                return@withContext null
            }
            LegacySramCandidate(source.name, source.length(), digest(source))
        }

    /**
     * The user must select a live cartridge and approve the exact SHA-256
     * observed in the preview. Copying is write-once, checks source stability,
     * and never overwrites newer UUID-bound progress. Legacy remains untouched.
     *
     * Existing savebinding-v1 ambiguous markers continue to work; the
     * user-confirmed marker uses the same backward-readable v1 prefix.
     */
    suspend fun confirmSharedSramRecovery(
        game: Game,
        approvedSha256: String,
    ): File =
        withContext(Dispatchers.IO) {
            require(approvedSha256.length == 64 && approvedSha256.all { it in '0'..'9' || it in 'a'..'f' })
            val cartridge = id(game)
            val scope = key("shared")
            locks.getOrPut("$cartridge:sram:$scope") { Mutex() }.withLock {
                check(
                    installedGames().any {
                        it.cartridgeId == game.cartridgeId &&
                            it.fileUri == game.fileUri &&
                            it.systemId == game.systemId
                    },
                ) { "The selected cartridge changed during save recovery" }
                val source = legacySharedSram(game)
                check(source.isFile && source.length() in 1..MAX_MANUAL_SRAM_BYTES) {
                    "The historical save is unavailable or exceeds the recovery limit"
                }
                check(digest(source) == approvedSha256) { "Historical save changed since preview" }
                val target =
                    File(directories.getSavesDirectory(), "cartridges/$cartridge/sram/$scope/${source.name}")
                val marker = File(directories.getSaveBindingsDirectory(), "$cartridge/sram/$scope.active")
                val atomic = AtomicFile(marker)
                if (marker.exists() || File(marker.path + ".bak").exists()) {
                    val value = atomic.openRead().bufferedReader().use { it.readText() }
                    check(value.startsWith("savebinding-v1:$cartridge:")) { "Unknown save-binding version" }
                    check(
                        value.contains(":ambiguous-unassigned") ||
                            value.contains(":fresh") ||
                            value.contains(":user-confirmed-shared-sram:"),
                    ) { "Existing progress is already authoritative; recovery will not overwrite it" }
                }
                if (!target.parentFile!!.isDirectory && !target.parentFile!!.mkdirs()) {
                    throw IOException("Cannot prepare isolated cartridge storage")
                }
                if (target.exists()) {
                    check(target.isFile && digest(target) == approvedSha256) {
                        "Cartridge already has different progress; recovery was refused"
                    }
                } else {
                    copyVerifyOnce(source, target)
                }
                check(digest(source) == approvedSha256 && digest(target) == approvedSha256) {
                    "Save verification failed; original progress retained"
                }
                if (!marker.parentFile!!.isDirectory && !marker.parentFile!!.mkdirs()) {
                    throw IOException("Cannot prepare save-binding confirmation")
                }
                val stream = atomic.startWrite()
                try {
                    stream.write(
                        "savebinding-v1:$cartridge:user-confirmed-shared-sram:sha256:$approvedSha256"
                            .toByteArray(Charsets.UTF_8),
                    )
                    atomic.finishWrite(stream)
                } catch (error: Exception) {
                    atomic.failWrite(stream)
                    throw error
                }
                target
            }
        }

    private fun legacySharedSram(game: Game): File {
        val base = game.saveFileName().substringBeforeLast('.')
        require(
            base.isNotBlank() &&
                base != "." &&
                base != ".." &&
                '/' !in base &&
                '\\' !in base &&
                '\u0000' !in base,
        ) { "Unsafe historical filename" }
        return File(directories.getSavesDirectory(), "$base.srm")
    }

    suspend fun mayImportLegacy(
        game: Game,
        byBasename: Boolean,
    ): Boolean {
        // A manually reattached source does not automatically inherit a
        // historical basename save; its owner must confirm it separately.
        if (File(directories.getSaveBindingsDirectory(), "${id(game)}/manual-source-binding.block").isFile) {
            return false
        }
        val matches =
            installedGames().filter {
                if (byBasename) {
                    it.saveFileName().substringBeforeLast('.') == game.saveFileName().substringBeforeLast('.')
                } else {
                    it.saveFileName() == game.saveFileName()
                }
            }
        val unresolvedRetired =
            retiredCartridges().any { old ->
                if (byBasename) {
                    (old.legacyFileName ?: old.fileName).substringBeforeLast('.') ==
                        game.saveFileName().substringBeforeLast('.')
                } else {
                    (old.legacyFileName ?: old.fileName) == game.saveFileName()
                }
            }
        return !unresolvedRetired && matches.size == 1 && matches.single().cartridgeId == game.cartridgeId
    }

    /** Read-only preview for an installed libretro SRAM cartridge that has never created a binding. */
    fun newSharedBatteryDestination(game: Game): File? {
        val legacy = legacySharedSram(game)
        if (game.systemId == SystemID.NDS.dbname) {
            val base = legacy.nameWithoutExtension
            if (File(legacy.parentFile, "$base.dsv").exists() || File(legacy.parentFile, "$base.sav").exists()) {
                return null
            }
        }
        val scope = key("shared")
        val cartridge = id(game)
        val marker = File(directories.getSaveBindingsDirectory(), "$cartridge/sram/$scope.active")
        val folder = File(directories.getSavesDirectory().canonicalFile, "cartridges/$cartridge/sram/$scope")
        if (folder.exists() || folder.canonicalFile != folder) return null
        if (listOf(legacy, marker).any { file ->
                listOf("", ".bak", ".new").any { File(file.path + it).exists() }
            }
        ) {
            return null
        }
        return File(folder, legacy.name)
    }

    /** Caller must hold the save storage lease and verify the active owner. */
    suspend fun nativeSharedBatteryDestination(game: Game): File {
        requireInstalledCartridge(game)
        if (game.systemId == SystemID.NDS.dbname) {
            val legacy = legacySharedSram(game)
            val base = legacy.nameWithoutExtension
            require(!File(legacy.parentFile, "$base.dsv").exists() && !File(legacy.parentFile, "$base.sav").exists()) {
                "Legacy Nintendo DS save conversion could override the import; resolve legacy saves first"
            }
        }
        return sramFile(game, legacySharedSram(game), "shared").canonicalFile
    }

    /** Read-only preview for an installed GBA cartridge that has never created a binding. */
    fun newGbaBatteryDestination(game: Game): File? {
        require(game.systemId == SystemID.GBA.dbname)
        return newSharedBatteryDestination(game)
    }

    /** Caller must hold the save storage lease and verify the active owner. */
    suspend fun nativeGbaBatteryFile(game: Game): File {
        require(game.systemId == SystemID.GBA.dbname)
        return nativeSharedBatteryDestination(game)
    }

    /** Read an already-authoritative SRAM slot; never activate legacy migration during an import preview. */
    suspend fun nativeSharedBatteryFile(
        game: Game,
        allowedSystem: SystemID,
    ): File {
        require(game.systemId == allowedSystem.dbname)
        requireInstalledCartridge(game)
        if (allowedSystem == SystemID.NDS) {
            val legacy = legacySharedSram(game)
            val base = legacy.nameWithoutExtension
            require(!File(legacy.parentFile, "$base.dsv").exists() && !File(legacy.parentFile, "$base.sav").exists()) {
                "Legacy Nintendo DS save conversion could override the import; resolve legacy saves first"
            }
        }
        val directory =
            checkNotNull(
                boundDirectory(id(game), "sram", "shared", directories.getSavesDirectory(), "sram/${key("shared")}"),
            ) { "Start this cartridge and create an in-game save first" }
        return checkNotNull(boundFile(directory, legacySharedSram(game).name, false)) {
            "No previously written cartridge-bound save"
        }
    }

    /** Resolve only an explicitly selected PCSX card, using the same scope as SavesManager. */
    suspend fun nativePs1CardFile(
        game: Game,
        modern: Boolean,
    ): File {
        require(game.systemId == SystemID.PSX.dbname)
        requireInstalledCartridge(game)
        val root = directories.getSavesDirectory()
        val scope = if (modern) "pcsx_rearmed_modern" else "shared"
        val directory = if (modern) File(root, "engine-save-ram/$scope") else root
        check(directory.isDirectory || directory.mkdirs())
        val legacy = File(directory, legacySharedSram(game).name)
        return sramFile(game, legacy, scope).canonicalFile
    }

    suspend fun requireInstalledCartridge(game: Game) {
        require(
            installedGames().any {
                it.cartridgeId == game.cartridgeId && it.fileUri == game.fileUri && it.systemId == game.systemId
            },
        ) { "Cartridge changed" }
    }

    suspend fun sramFile(
        game: Game,
        legacy: File,
        scope: String,
    ): File {
        val target = File(directories.getSavesDirectory(), "cartridges/${id(game)}/sram/${key(scope)}")
        val folder = bind(game, "sram", scope, legacy.parentFile!!, listOf(legacy.name), target, true)
        return File(folder, legacy.name)
    }

    suspend fun stateDirectory(
        game: Game,
        namespace: String,
    ): File {
        val root = directories.getStatesDirectory()
        val name = game.saveFileName()
        val states = listOf("$name.state") + (1..4).map { "$name.slot$it" }
        val files = states.flatMap { listOf(it, "$it.metadata") }
        return bind(
            game,
            "states",
            namespace,
            File(root, namespace),
            files,
            File(root, "cartridges/${id(game)}/${key(namespace)}"),
            false,
        )
    }

    suspend fun previewDirectory(
        game: Game,
        namespace: String,
    ): File {
        val root = directories.getStatesPreviewDirectory()
        val files = (1..4).map { "${game.saveFileName()}.slot$it.jpg" }
        return bind(
            game,
            "previews",
            namespace,
            File(root, namespace),
            files,
            File(root, "cartridges/${id(game)}/${key(namespace)}"),
            false,
        )
    }

    /**
     * Permanent-delete support: removes every cartridge-scoped save tree —
     * bound saves, save states, state previews and the binding markers that
     * activate them. Legacy shared saves are not cartridge-owned (their
     * ownership is historically ambiguous) and are never touched here.
     * The cartridge id is a validated canonical UUID, so the trees below are
     * always the cartridge's own directories under their roots.
     */
    fun deleteCartridgeData(cartridgeId: String) {
        val cartridge = UUID.fromString(cartridgeId).toString()
        val trees =
            listOf(
                File(directories.getSavesDirectory(), "cartridges/$cartridge"),
                File(directories.getStatesDirectory(), "cartridges/$cartridge"),
                File(directories.getStatesPreviewDirectory(), "cartridges/$cartridge"),
                File(directories.getSaveBindingsDirectory(), cartridge),
            )
        trees.forEach { tree ->
            if (!tree.exists()) return@forEach
            check(
                !java.nio.file.Files
                    .isSymbolicLink(tree.toPath()),
            ) {
                "Refusing to delete symlinked cartridge save tree"
            }
            check(tree.deleteRecursively() && !tree.exists()) {
                "Could not delete cartridge save data"
            }
        }
    }

    data class BoundSaveFile(
        val file: File,
        val kind: CartSaveArchive.Kind,
        val logicalName: String,
        val slot: String? = null,
    )

    data class BoundSaveGroup(
        val engineId: String,
        val stateVersion: Int?,
        val files: List<BoundSaveFile>,
    )

    /** Read the existing authority markers without activating a legacy migration. */
    fun inspectBoundSaves(
        game: Game,
        configurations: List<SystemCoreConfig>,
        includeMissing: Boolean = false,
    ): List<BoundSaveGroup> {
        val cartridge = id(game)
        val name = game.saveFileName()
        require(name.isNotBlank() && name.none { it in "/\\:" || it.isISOControl() })
        val groups = mutableListOf<BoundSaveGroup>()
        val scopes = configurations.map { SavesManager.saveRamScope(it.coreID) }.toSet() + "shared"
        for (scope in scopes) {
            val directory =
                boundDirectory(
                    cartridge,
                    "sram",
                    scope,
                    directories.getSavesDirectory(),
                    "sram/${key(scope)}",
                ) ?: continue
            val raw = boundFile(directory, "${name.substringBeforeLast('.')}.srm", includeMissing) ?: continue
            val isPs1 = game.systemId == SystemID.PSX.dbname
            if (isPs1 && raw.exists()) {
                if (raw.length() != PlayStationMemoryCard.SIZE.toLong()) continue
                if (!PlayStationMemoryCard.isRawCard(raw.readBytes())) continue
            }
            val kind = if (isPs1) CartSaveArchive.Kind.MEMORY_CARD else CartSaveArchive.Kind.GAME_SAVE
            groups += BoundSaveGroup(scope, null, listOf(BoundSaveFile(raw, kind, "sram")))
        }
        for (config in configurations.distinctBy { it.stateNamespace }) {
            val namespace = config.stateNamespace
            val stateDir =
                boundDirectory(
                    cartridge,
                    "states",
                    namespace,
                    directories.getStatesDirectory(),
                    key(namespace),
                ) ?: continue
            val previewDir =
                boundDirectory(
                    cartridge,
                    "previews",
                    namespace,
                    directories.getStatesPreviewDirectory(),
                    key(namespace),
                )
            val files = mutableListOf<BoundSaveFile>()
            for (slot in 0..StatesManager.MAX_STATES) {
                val key = if (slot == 0) "auto" else slot.toString()
                val fileName = if (slot == 0) "$name.state" else "$name.slot$slot"
                val state = boundFile(stateDir, fileName, includeMissing) ?: continue
                val kind = if (slot == 0) CartSaveArchive.Kind.AUTOSAVE else CartSaveArchive.Kind.MANUAL_STATE
                files += BoundSaveFile(state, kind, "state-$key", key)
                boundFile(stateDir, "$fileName.metadata", includeMissing)?.let {
                    files += BoundSaveFile(it, CartSaveArchive.Kind.STATE_METADATA, "metadata-$key", key)
                }
                if (slot != 0 && previewDir != null) {
                    boundFile(previewDir, "$fileName.jpg", includeMissing)?.let {
                        files += BoundSaveFile(it, CartSaveArchive.Kind.STATE_PREVIEW, "preview-$key", key)
                    }
                }
            }
            if (files.isNotEmpty()) groups += BoundSaveGroup(config.coreID.coreName, config.statesVersion, files)
        }
        return groups
    }

    private fun boundDirectory(
        cartridge: String,
        family: String,
        namespace: String,
        root: File,
        relativeDirectory: String,
    ): File? {
        val markerRoot = directories.getSaveBindingsDirectory().canonicalFile
        val marker = File(markerRoot, "$cartridge/$family/${key(namespace)}.active")
        if (marker.canonicalFile != marker || !marker.isFile || marker.length() !in 1..1024) return null
        if (File(marker.path + ".bak").exists() || File(marker.path + ".new").exists()) return null
        if (!marker.readText().startsWith("savebinding-v1:$cartridge:")) return null
        val target = File(root.canonicalFile, "cartridges/$cartridge/$relativeDirectory")
        if (target.canonicalFile != target || !target.isDirectory) return null
        return target
    }

    private fun boundFile(
        directory: File,
        name: String,
        includeMissing: Boolean,
    ): File? {
        val candidate = File(directory, name)
        return candidate.takeIf {
            it.canonicalFile == it &&
                (it.isFile && it.length() > 0 || includeMissing && !it.exists()) &&
                !File(it.path + ".bak").exists() &&
                !File(it.path + ".new").exists()
        }
    }

    private suspend fun bind(
        game: Game,
        family: String,
        scope: String,
        legacyDirectory: File,
        names: List<String>,
        target: File,
        byBasename: Boolean,
    ): File =
        withContext(Dispatchers.IO) {
            val cartridge = id(game)
            val namespace = key(scope)
            locks.getOrPut("$cartridge:$family:$namespace") { Mutex() }.withLock {
                val marker = File(directories.getSaveBindingsDirectory(), "$cartridge/$family/$namespace.active")
                val atomic = AtomicFile(marker)
                if (marker.isFile || File(marker.path + ".bak").isFile) {
                    val value = atomic.openRead().bufferedReader().use { it.readText() }
                    if (!value.startsWith("savebinding-v1:$cartridge:")) {
                        throw IOException("Invalid save binding manifest: original progress retained")
                    }
                    if (!target.isDirectory) {
                        throw IOException("Activated cartridge storage is missing; recovery is required")
                    }
                    return@withLock target
                }

                val sources = names.map { File(legacyDirectory, it) }.filter { it.isFile }
                val ownerIsUnique = mayImportLegacy(game, byBasename)
                if (sources.isNotEmpty() && !ownerIsUnique) {
                    Timber.w("Ambiguous legacy %s for cartridge %s: original retained", family, cartridge)
                }
                if (!target.isDirectory && !target.mkdirs()) {
                    throw IOException("Cannot create cartridge save directory: original progress retained")
                }
                if (ownerIsUnique) {
                    sources.forEach { copyVerifyOnce(it, File(target, it.name)) }
                }
                if (marker.parentFile?.isDirectory != true && marker.parentFile?.mkdirs() != true) {
                    throw IOException("Cannot create save binding manifest directory")
                }
                val stream = atomic.startWrite()
                try {
                    val status =
                        when {
                            sources.isEmpty() -> "fresh"
                            ownerIsUnique -> "verified-copy"
                            else -> "ambiguous-unassigned"
                        }
                    stream.write("savebinding-v1:$cartridge:$status".toByteArray(Charsets.UTF_8))
                    atomic.finishWrite(stream)
                } catch (error: Exception) {
                    atomic.failWrite(stream)
                    throw error
                }
                target
            }
        }

    private fun copyVerifyOnce(
        source: File,
        destination: File,
    ) {
        val initialDigest = digest(source)
        val initialSize = source.length()
        if (destination.exists()) {
            if (destination.length() != initialSize || digest(destination) != initialDigest) {
                throw IOException("Incomplete save copy conflicts with original; recovery is required")
            }
            return
        }
        val staging = File.createTempFile("binding-", ".pending", destination.parentFile)
        try {
            source.inputStream().use { input ->
                FileOutputStream(staging).use { output ->
                    input.copyTo(output)
                    output.fd.sync()
                }
            }
            if (staging.length() != initialSize || digest(staging) != initialDigest) {
                throw IOException("Unverified save copy: original progress retained")
            }
            if (digest(source) != initialDigest) {
                throw IOException("Original save changed during copy; migration not activated")
            }
            if (!staging.renameTo(destination)) {
                throw IOException("Unable to activate verified save copy")
            }
            if (digest(destination) != initialDigest) {
                throw IOException("Copied save verification failed; migration not activated")
            }
        } finally {
            staging.delete()
        }
    }

    private fun id(game: Game): String = UUID.fromString(game.cartridgeId).toString()

    private fun key(value: String): String = hash(value.toByteArray(Charsets.UTF_8))

    private fun digest(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val bytes = ByteArray(16 * 1024)
            while (true) {
                val size = input.read(bytes)
                if (size < 0) break
                md.update(bytes, 0, size)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun hash(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
