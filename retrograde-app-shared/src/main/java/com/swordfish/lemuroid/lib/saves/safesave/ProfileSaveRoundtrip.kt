package com.swordfish.lemuroid.lib.saves.safesave

import android.content.Context
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.mods.ModFiles
import com.swordfish.lemuroid.lib.saves.ProfileRuntimeSaves
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * Private same-owner candidate roundtrip. Call only inside the authenticated session and
 * game/SafeSave fence. No caller paths are accepted as restore destinations.
 */
class ProfileSaveRoundtrip(
    private val context: Context,
    private val runtime: ProfileRuntimeSaves,
    private val game: Game,
) {
    data class Preview internal constructor(
        val archiveHash: String,
        val targets: Map<String, String?>,
    )

    private val storage = runtime.storage
    private val engineVersion = "sha256:${runtime.engineSha256}"

    fun export(destination: File): CartSaveArchive.Manifest {
        storage.requireEngineVersion(runtime.engineSha256)
        val files = storage.inspect(game)
        require(files.isNotEmpty()) { "No supported artifacts found" }
        val artifacts = files.map { CartSaveArchive.artifact(it.kind, it.file, slot = it.slot) }
        val group =
            CartSaveArchive.Group(
                groupId = UUID.randomUUID().toString(),
                scope = CartSaveArchive.Scope.GAME,
                platformId = storage.systemId.dbname,
                engineId = storage.core.coreName,
                engineVersion = engineVersion,
                linkedCartridgeIds = listOf(storage.cartridgeId),
                artifacts = artifacts,
                ownerId = storage.playerId,
            )
        val date = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        date.timeZone = TimeZone.getTimeZone("UTC")
        val manifest =
            CartSaveArchive.Manifest(
                snapshotId = UUID.randomUUID().toString(),
                createdAtUtc = date.format(Date()),
                scope = CartSaveArchive.Scope.GAME,
                source = CartSaveArchive.Source(14, CartSaveArchive.Player(storage.playerId)),
                coverage =
                    CartSaveArchive.Coverage(
                        1,
                        1,
                        listOf(
                            CartSaveArchive.Exclusion(
                                storage.core.coreName,
                                "Native isolation and native directories unverified",
                            ),
                        ),
                    ),
                saveGroups = listOf(group),
            )
        val payloads = artifacts.zip(files).associate { it.first.artifactId to it.second.file }
        checkedGroup(manifest)
        CartSaveArchive.write(destination, manifest, payloads)
        return manifest
    }

    fun preview(archive: File): Preview {
        storage.requireEngineVersion(runtime.engineSha256)
        val hash = ModFiles.sha256(archive)
        val manifest = CartSaveArchive.inspect(archive)
        val group = checkedGroup(manifest)
        val targets =
            group.artifacts.associate { artifact ->
                val file = destination(artifact, false)
                require(!file.exists() || file.isFile)
                artifact.artifactId to file.takeIf(File::isFile)?.let(ModFiles::sha256)
            }
        check(hash == ModFiles.sha256(archive)) { "Backup changed during preview" }
        return Preview(hash, targets)
    }

    /** Explicit confirmation of exactly the previewed archive and destination state. */
    fun restore(
        archive: File,
        approved: Preview,
        stagingParent: File,
    ) {
        check(preview(archive) == approved) { "Backup or destination changed; review again" }
        val manifest = CartSaveArchive.inspect(archive)
        val group = checkedGroup(manifest)
        val stage = CartSaveArchive.extractVerified(archive, stagingParent, manifest)
        try {
            check(preview(archive) == approved) { "Backup or destination changed while staging" }
            val replacements =
                group.artifacts.map {
                    val source = File(stage, it.path)
                    if (it.saveKind == CartSaveArchive.Kind.MEMORY_CARD) storage.validateRamFile(source)
                    BoundSaveRestore.Replacement(destination(it, true), source, it)
                }
            BoundSaveRestore(context).restore(replacements)
        } finally {
            stage.deleteRecursively()
        }
    }

    private fun checkedGroup(manifest: CartSaveArchive.Manifest): CartSaveArchive.Group {
        require(manifest.scope == CartSaveArchive.Scope.GAME)
        require(manifest.source.player?.id == storage.playerId)
        val group = manifest.saveGroups.single()
        require(group.ownerId == storage.playerId && group.scope == CartSaveArchive.Scope.GAME)
        require(group.linkedCartridgeIds == listOf(storage.cartridgeId))
        require(group.platformId == storage.systemId.dbname && group.engineId == storage.core.coreName)
        require(group.engineVersion == engineVersion)
        val paths = group.artifacts.map { destination(it, false) }
        require(paths.distinct().size == paths.size)
        val states =
            group.artifacts.filter {
                it.saveKind == CartSaveArchive.Kind.AUTOSAVE || it.saveKind == CartSaveArchive.Kind.MANUAL_STATE
            }.map { it.slot }.toSet()
        val metadata = group.artifacts.filter { it.saveKind == CartSaveArchive.Kind.STATE_METADATA }.map { it.slot }
        require(metadata.toSet() == states) { "Each state needs its matching metadata" }
        require(
            group.artifacts.all {
                it.saveKind !in setOf(CartSaveArchive.Kind.STATE_METADATA, CartSaveArchive.Kind.STATE_PREVIEW) ||
                    it.slot in states
            },
        )
        return group
    }

    private fun destination(
        artifact: CartSaveArchive.Artifact,
        create: Boolean,
    ): File {
        require(artifact.relativePath == null)
        return storage.destination(game, artifact.saveKind, artifact.slot, create)
    }
}
