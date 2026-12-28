/*
 * GameLibrary.kt
 *
 * Copyright (C) 2017 Retrograde Project
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package com.swordfish.lemuroid.lib.library

import android.net.Uri
import androidx.room.withTransaction
import com.swordfish.lemuroid.lib.bios.BiosManager
import com.swordfish.lemuroid.lib.library.covers.CustomCoverManager
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.DataFile
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.metadata.GameMetadata
import com.swordfish.lemuroid.lib.library.metadata.GameMetadataProvider
import com.swordfish.lemuroid.lib.storage.BaseStorageFile
import com.swordfish.lemuroid.lib.storage.GroupedStorageFiles
import com.swordfish.lemuroid.lib.storage.RomFiles
import com.swordfish.lemuroid.lib.storage.StorageFile
import com.swordfish.lemuroid.lib.storage.StorageProvider
import com.swordfish.lemuroid.lib.storage.StorageProviderRegistry
import com.swordfish.lemuroid.lib.storage.local.ArchiveEntryUri
import com.swordfish.lemuroid.lib.storage.local.ArchiveReader
import com.swordfish.lemuroid.lib.storage.scanner.NextGenDiscIdentity
import com.swordfish.lemuroid.lib.storage.scanner.SerialScanner
import dagger.Lazy
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.mapNotNull
import timber.log.Timber

class LemuroidLibrary(
    private val retrogradedb: RetrogradeDatabase,
    private val storageProviderRegistry: Lazy<StorageProviderRegistry>,
    private val gameMetadataProvider: Lazy<GameMetadataProvider>,
    private val biosManager: BiosManager,
    private val customCoverManager: CustomCoverManager,
) {
    data class IndexSummary(
        val added: Int,
        val removed: Int,
        val skipped: Int,
        val discProblems: Int = 0,
        val relocations: List<CartridgeSourceMatch.Relocation> = emptyList(),
        val unrecognizedSevenZip: Int = 0,
        val excludedByPolicy: Int = 0,
        val deferredArchives: String = "",
        val unclassified: Int = 0,
        val localReview: List<Pair<String, String>> = emptyList(),
        val incompleteSources: Map<String, String> = emptyMap(),
        val evidence: Map<Pair<String, String>, List<String>> = emptyMap(),
    )

    /**
     * A scan is authoritative ONLY after every enabled provider and directory was
     * enumerated successfully. In particular, never prune on an IO/SAF failure
     * or coroutine cancellation: prior games and saves must remain discoverable.
     */
    suspend fun indexLibrary(
        onProgress: (Int) -> Unit = {},
        onPhase: (String) -> Unit = {},
    ): IndexSummary = indexLibraryWithAdmission({ true }, onProgress, onPhase)

    /** Admission applies only to genuinely new automatic discoveries, never identity recovery. */
    suspend fun indexLibraryWithAdmission(
        automaticImportAllowed: (String) -> Boolean,
        onProgress: (Int) -> Unit = {},
        onPhase: (String) -> Unit = {},
    ): IndexSummary {
        onPhase("prepare")
        val previousGames = retrogradedb.gameDao().selectShelfGames().first()
        // Two quick refreshes (or a backwards wall-clock adjustment) must not
        // reuse an index marker and leave removed games on the shelf.
        val startedAtMs = maxOf(System.currentTimeMillis(), (previousGames.maxOfOrNull { it.lastIndexedAt } ?: 0L) + 1)
        val before = previousGames.map { it.systemId to it.fileUri }.toSet()
        val knownByUri = previousGames.associateBy { it.fileUri }
        val review = mutableListOf<Pair<String, String>>()
        val incompleteSources = mutableMapOf<String, String>()
        val oldParts = retrogradedb.dataFileDao().selectAll().groupBy { it.gameId }
        val incompleteOwners = mutableSetOf<Int>()
        val evidence = mutableMapOf<Pair<String, String>, MutableList<String>>()
        val staged = mutableListOf<Pair<StorageProvider, ScanEntry>>()
        val deferred = mutableMapOf<String, Int>()
        val deferredSources = mutableSetOf<String>()
        val metadata = gameMetadataProvider.get()
        onPhase("permission_enumeration")
        for (provider in storageProviderRegistry.get().enabledProviders) {
            provider.listBaseStorageFiles().collect { files ->
                onPhase("archive_expansion")
                val expanded =
                    files.flatMap { source ->
                        currentCoroutineContext().ensureActive()
                        try {
                            provider.expandArchiveEntries(source)
                        } catch (e: Exception) {
                            currentCoroutineContext().ensureActive()
                            if (!ArchiveReader.isArchiveName(
                                    source.name,
                                )
                            ) {
                                throw e
                            }
                            val reason =
                                when (e) {
                                    is ArchiveReader.Failure -> e.stage
                                    is SecurityException -> "document access"
                                    is java.io.FileNotFoundException -> "source unavailable"
                                    is java.util.zip.ZipException -> "archive integrity or structure"
                                    is java.io.IOException -> "archive read failed · check access and retry"
                                    is IllegalArgumentException -> "member validation"
                                    else -> throw e
                                }
                            review += source.name to "Archive deferred · $reason"
                            deferredSources += ArchiveEntryUri.source(source.uri).toString()
                            deferred[reason] = (deferred[reason] ?: 0) + 1
                            emptyList()
                        }
                    }
                onPhase("disc_identification")
                val grouped = StorageFilesMerger.mergeDataFiles(provider, expanded)
                for (file in grouped) {
                    currentCoroutineContext().ensureActive()
                    // Bound metadata memory; overflow fails before touching Room.
                    check(staged.size < 100_000) { "Library scan staging limit exceeded" }
                    val existing =
                        knownByUri[file.primaryFile.uri.toString()]?.let { ScanEntry.GameFile(file, it) }
                            ?: fetchEntriesFromDatabase(file)
                    val entry =
                        if (existing is ScanEntry.File) {
                            buildEntryFromMetadata(file, provider, metadata, startedAtMs, onPhase)
                        } else {
                            existing
                        }
                    val primary = file.primaryFile
                    val uri = primary.uri.toString()
                    val old = knownByUri[uri]
                    if (primary.extension.lowercase() in setOf("cue", "gdi")) {
                        // Keep the last complete track identities across a retry, even after a refresh.
                        if (old != null && entry is ScanEntry.GameFile) {
                            val present = file.dataFiles.map { it.uri.toString() }.toSet()
                            if (oldParts[old.id].orEmpty().any { it.fileUri !in present && it.fileUri != uri }) {
                                incompleteOwners += old.id
                                incompleteSources[uri] = primary.name
                                review += primary.name to "Incomplete disc · restore tracks or review removal"
                            }
                        } else if (entry is ScanEntry.File && entry.incomplete) {
                            incompleteSources[uri] = primary.name
                        }
                    }
                    staged += provider to entry
                    onProgress(staged.size)
                }
                onPhase("permission_enumeration")
            }
        }
        val entries = staged.map { it.second }
        val skipped = entries.count { it is ScanEntry.File }
        val unrecognizedSevenZip =
            entries.count {
                it is ScanEntry.File && !it.incomplete &&
                    it.file.primaryFile.extension.equals("7z", ignoreCase = true)
            }
        val discProblems = entries.count { it is ScanEntry.File && it.incomplete }
        currentCoroutineContext().ensureActive()
        onPhase("validate")
        val uris =
            entries.map { entry ->
                when (entry) {
                    is ScanEntry.File -> entry.file.primaryFile.uri.toString()
                    is ScanEntry.GameFile -> entry.file.primaryFile.uri.toString()
                }
            }
        require(uris.size == uris.toSet().size) { "Duplicate source in scan" }
        // BIOS imports retain their existing engine-owned paths. Complete all
        // provider reads before the library transaction; never delete on failure.
        onPhase("bios_import")
        for ((provider, entry) in staged) {
            if (entry is ScanEntry.File) {
                currentCoroutineContext().ensureActive()
                val candidate = handleUnknownFiles(provider, entry.file.allFiles(), startedAtMs)
                val file = entry.file.primaryFile
                val reason =
                    when {
                        entry.incomplete -> "Disc family incomplete or invalid · check descriptor and tracks"
                        candidate -> "Firmware candidate · check console readiness"
                        file.extension in setOf("pup", "firm", "bios", "skprx", "suprx", "rco", "self") ->
                            "Dependency candidate · check firmware or system modules"
                        file.extension in setOf("srm", "sav", "vmu", "vms", "mcr", "ps2", "dsv", "state", "ss0") ->
                            "Save candidate · inspect in SafeSave"
                        file.extension in setOf("ips", "ups", "bps", "xdelta", "vcdiff", "ppf", "xdelta3", "xml") ->
                            "Modification candidate · inspect with the installer"
                        file.extension in setOf("zip", "7z", "rar", "vpk", "pkg", "cia") ->
                            "Installation package candidate · inspect contents before use"
                        file.extension in
                            setOf("raw", "wav", "img", "ccd", "sub", "mds", "mdf", "nrg", "cso", "rvz", "gcz") ->
                            "Unidentified disc · check tracks and console folder"
                        file.extension.lowercase() in setOf("iso", "bin", "chd", "cue", "gdi", "m3u") ->
                            "Unidentified disc · check console folder and format"
                        else -> "No supported cartridge match · check file type"
                    }
                val item = file.name to reason
                review += item
                val members = entry.file.allFiles().map { it.uri.toString() + "|" + it.size }.sorted()
                val proof = listOf(item, members, knownByUri[file.uri.toString()]?.cartridgeId)
                evidence.getOrPut(item) { mutableListOf() }.add(
                    java.util.UUID.nameUUIDFromBytes(proof.toString().toByteArray()).toString(),
                )
            }
        }
        currentCoroutineContext().ensureActive()
        onPhase("database")
        var excludedDiscoveries = 0
        val relocations =
            retrogradedb.withTransaction {
                // Re-read player metadata at commit time, so edits made during
                // slow provider enumeration cannot be replaced by stale copies.
                val current = retrogradedb.gameDao().selectShelfGames().first()
                val ledger = retrogradedb.retiredCartridgeDao().selectAll()
                val activeIds = current.mapTo(mutableSetOf()) { it.cartridgeId }
                val disputed = ledger.filter { it.cartridgeId in activeIds }
                val heldIds = disputed.mapTo(mutableSetOf()) { it.cartridgeId }
                val frozen = current.filter { it.cartridgeId in heldIds }
                frozen.forEach { review += it.fileName to "Protected ownership · review in Game Library" }
                val currentByUri = current.associateBy { it.fileUri }
                val removed =
                    frozen.map { it.fileUri }.toSet() +
                        ledger.filter {
                            it.removedFiles != null || it.cartridgeId in heldIds
                        }.map { it.fileUri }.toSet()
                val games =
                    entries.filterIsInstance<ScanEntry.GameFile>().filterNot { candidate ->
                        val uri = candidate.game.fileUri
                        uri in removed ||
                            removed.any { old ->
                                old.substringAfter('#', "") == uri.substringAfter('#', "") &&
                                    CartridgeSourceMatch.sameDocument(
                                        old.substringBefore('#'),
                                        uri.substringBefore('#'),
                                    )
                            }
                    }
                val refreshed =
                    games.map {
                        buildScanEntry(
                            it.file,
                            currentByUri[it.game.fileUri]
                                ?: retrogradedb.gameDao().selectByFileUri(it.game.fileUri) ?: it.game,
                        )
                    }
                        .filterIsInstance<ScanEntry.GameFile>()
                val existing = refreshed.filter { it.game.id != 0 }
                val added = refreshed.filter { it.game.id == 0 }
                val explicitUris = games.filter { it.explicitAdmission }.map { it.game.fileUri }.toSet()
                val knownIds =
                    current.map { it.cartridgeId }.toSet() +
                        retrogradedb.retiredCartridgeDao().selectAll().map { it.cartridgeId }
                val declinedCandidates =
                    added.filter {
                        it.game.fileUri !in explicitUris && it.game.cartridgeId !in knownIds &&
                            !automaticImportAllowed(it.game.systemId)
                    }.map { it.game.cartridgeId }.toSet()
                handleExistingEntries(existing.filterNot { it.game.id in incompleteOwners }, startedAtMs)
                handleNewGames(added, startedAtMs)
                // Enumeration succeeded. Only the failed containers are opaque. Exclude their
                // prior owners from both relocation and retirement without marking them as scanned.
                val protectedIds = deferredOwners(deferredSources, current) + frozen.map { it.id } + incompleteOwners
                val moves = reconcileVerifiedSourceChanges(current, startedAtMs, protectedIds)
                onPhase("retired_identity_recovery")
                val recovered = reconcileVerifiedRetiredCartridges(current, startedAtMs)
                // Reconciliation needs all arrivals to establish uniqueness. Discard only
                // newly staged identities that still exist after verified relocation/recovery,
                // inside this same transaction. No committed cartridge, source or save is deleted.
                if (declinedCandidates.isNotEmpty()) {
                    val recoveredIds = (moves + recovered).map { it.cartridgeId }.toSet()
                    val declined =
                        retrogradedb.gameDao().selectShelfGames().first().filter {
                            it.cartridgeId in declinedCandidates && it.cartridgeId !in recoveredIds
                        }
                    retrogradedb.gameDao().delete(declined)
                    declined.forEach { review += it.fileName to "Automatic import disabled · ${it.systemId}" }
                    excludedDiscoveries = declined.size
                }
                onPhase("database_cleanup")
                retireAndRemoveDeletedGames(startedAtMs, protectedIds)
                removeDeletedDataFiles(startedAtMs, protectedIds)
                moves + recovered
            }
        onPhase("bios_cleanup")
        if (deferred.isEmpty()) removeDeletedBios(startedAtMs)
        val after =
            retrogradedb.gameDao().selectShelfGames().first()
                .map { it.systemId to it.fileUri }.toSet()
        Timber.i("Library indexing completed in: ${System.currentTimeMillis() - startedAtMs} ms")
        return IndexSummary(
            added = (after - before).size,
            removed = (before - after).size,
            skipped = skipped + excludedDiscoveries + deferred.values.sum(),
            localReview = review, incompleteSources = incompleteSources, evidence = evidence,
            unclassified = skipped - discProblems - unrecognizedSevenZip,
            deferredArchives = deferred.entries.joinToString { "${it.value} × ${it.key}" },
            discProblems = discProblems + incompleteOwners.size,
            unrecognizedSevenZip = unrecognizedSevenZip,
            excludedByPolicy = excludedDiscoveries,
            relocations = relocations,
        )
    }

    private suspend fun reconcileVerifiedSourceChanges(
        before: List<Game>,
        scannedAt: Long,
        protectedIds: Set<Int>,
    ): List<CartridgeSourceMatch.Relocation> {
        val now = retrogradedb.gameDao().selectShelfGames().first()
        val relocations =
            CartridgeSourceMatch.uniqueRelocations(
                before,
                now,
                scannedAt,
            ).filterNot { it.gameId in protectedIds }
        if (relocations.isEmpty()) return emptyList()
        val byOldId = before.associateBy { it.id }
        val byUri = now.associateBy { it.fileUri }
        val accepted = mutableListOf<CartridgeSourceMatch.Relocation>()
        relocations.forEach { match ->
            val original = byOldId[match.gameId] ?: return@forEach
            val candidate = byUri[match.currentUri] ?: return@forEach
            if (candidate.cartridgeId == original.cartridgeId) return@forEach
            retrogradedb.withTransaction {
                // Preserve original Room integer ID, UUID, art, favourites and aliases;
                // re-parent current disc files before removing the transient new record.
                retrogradedb.dataFileDao().transferToExistingGame(candidate.id, original.id)
                retrogradedb.gameDao().delete(listOf(candidate))
                retrogradedb.gameDao().update(
                    original.copy(
                        fileUri = candidate.fileUri,
                        fileName = candidate.fileName,
                        lastIndexedAt = scannedAt,
                    ),
                )
            }
            accepted += match
        }
        return accepted
    }

    private suspend fun reconcileVerifiedRetiredCartridges(
        before: List<Game>,
        scannedAt: Long,
    ): List<CartridgeSourceMatch.Relocation> {
        val retired = retrogradedb.retiredCartridgeDao().selectAll().filter { it.removedFiles == null }
        if (retired.isEmpty()) return emptyList()
        val scanned = retrogradedb.gameDao().selectShelfGames().first()
        val matches = CartridgeSourceMatch.uniqueRetiredMatches(retired, before, scanned, scannedAt)
        // Do not reactivate a retired UUID if it is already held by a live row.
        // Ambiguous arrivals stay new, and the original record remains recoverable.
        val activeIds = scanned.map { it.cartridgeId }.toSet()
        val accepted = mutableListOf<CartridgeSourceMatch.Relocation>()
        for ((old, candidate) in matches) {
            if (old.cartridgeId in activeIds) continue
            retrogradedb.gameDao().update(old.restore(candidate))
            retrogradedb.retiredCartridgeDao().delete(listOf(old))
            accepted +=
                CartridgeSourceMatch.Relocation(
                    old.formerGameId,
                    old.cartridgeId,
                    old.systemId,
                    old.fileUri,
                    candidate.fileUri,
                )
        }
        return accepted
    }

    private fun fetchEntriesFromDatabase(storageFile: GroupedStorageFiles): ScanEntry {
        Timber.d("Retrieving scan entry for uri: ${storageFile.primaryFile}")
        val game = retrogradedb.gameDao().selectByFileUri(storageFile.primaryFile.uri.toString())
        return buildScanEntry(storageFile, game)
    }

    private fun buildScanEntry(
        storageFile: GroupedStorageFiles,
        game: Game?,
    ): ScanEntry {
        return if (game != null) {
            ScanEntry.GameFile(storageFile, game)
        } else {
            ScanEntry.File(storageFile)
        }
    }

    private fun handleExistingEntries(
        entries: List<ScanEntry.GameFile>,
        startedAtMs: Long,
    ) {
        updateGames(entries, startedAtMs)
        updateDataFiles(entries, startedAtMs)
    }

    private fun updateGames(
        entries: List<ScanEntry.GameFile>,
        startedAtMs: Long,
    ) {
        val updatedGames =
            entries
                .map { entry ->
                    // SAF document IDs can remain stable when a file is renamed.
                    // Keep the database ID (and all player metadata/save identity),
                    // but launch the current filename. ZIP entries retain their
                    // internal ROM name instead of becoming the archive filename.
                    val primary = entry.file.primaryFile
                    val fileName = if (primary.extension == "zip") entry.game.fileName else primary.name
                    entry.game.copy(fileName = fileName, lastIndexedAt = startedAtMs)
                }

        updatedGames
            .forEach { Timber.d("Updating game: $it") }

        retrogradedb.gameDao().update(updatedGames)
    }

    private fun updateDataFiles(
        entries: List<ScanEntry.GameFile>,
        startedAtMs: Long,
    ) {
        val dataFiles =
            entries.flatMap { (storageFile, game) ->
                storageFile.dataFiles.map { convertIntoDataFile(game.id, it, startedAtMs) }
            }

        dataFiles
            .forEach { Timber.d("Updating data file: $it") }

        retrogradedb.dataFileDao().insert(dataFiles)
    }

    private fun convertIntoDataFile(
        gameId: Int,
        baseStorageFile: BaseStorageFile,
        startedAtMs: Long,
    ): DataFile {
        return DataFile(
            gameId = gameId,
            fileUri = baseStorageFile.uri.toString(),
            fileName = baseStorageFile.name,
            lastIndexedAt = startedAtMs,
            path = baseStorageFile.path,
        )
    }

    private fun handleNewGames(
        pairs: List<ScanEntry.GameFile>,
        startedAtMs: Long,
    ) {
        val games =
            pairs
                .map { it.game }

        games.forEach { Timber.d("Insert: $it") }

        val gameIds = retrogradedb.gameDao().insert(games)
        val dataFiles =
            pairs
                .map { it.file.dataFiles }
                .zip(gameIds)
                .flatMap { (files, gameId) ->
                    files.map {
                        convertIntoDataFile(gameId.toInt(), it, startedAtMs)
                    }
                }

        retrogradedb.dataFileDao().insert(dataFiles)
    }

    private fun handleUnknownFiles(
        provider: StorageProvider,
        files: List<BaseStorageFile>,
        startedAtMs: Long,
    ): Boolean {
        var candidate = false
        files.forEach { baseStorageFile ->
            val storageFile = safeStorageFile(provider, baseStorageFile)
            if (storageFile != null && biosManager.isBiosCandidate(storageFile)) {
                candidate = true
                // Opening all unknown game files here leaked descriptors on
                // every refresh and could abort large Android SAF scans.
                // BIOS import is the only consumer, and its stream is owned
                // and closed at this call site, including on exceptions.
                provider.getInputStream(storageFile.uri)?.use { inputStream ->
                    biosManager.tryAddBiosAfter(storageFile, inputStream, startedAtMs)
                }
            }
        }
        return candidate
    }

    private suspend fun buildEntryFromMetadata(
        groupedStorageFile: GroupedStorageFiles,
        provider: StorageProvider,
        metadataProvider: GameMetadataProvider,
        startedAtMs: Long,
        onPhase: (String) -> Unit,
    ): ScanEntry {
        onPhase("disc_identification")
        // New imports must retain the full GDI family. Existing entries use the
        // existing-record branch and survive a temporarily missing companion.
        val names = groupedStorageFile.allFiles().map { it.name }.toSet()
        for (cue in groupedStorageFile.allFiles().filter { it.extension.equals("cue", true) }) {
            val requested = StorageFilesMerger.cueFileNames(provider, cue)
            if (requested == null ||
                requested.any {
                    DiscReferences.resolve(it, names) == null
                }
            ) {
                return ScanEntry.File(groupedStorageFile, incomplete = true)
            }
        }
        for (playlist in groupedStorageFile.allFiles().filter { it.extension.equals("m3u", ignoreCase = true) }) {
            if (playlist.size !in 1..DiscPlaylist.MAX_BYTES) {
                return ScanEntry.File(
                    groupedStorageFile,
                    incomplete = true,
                )
            }
            val text =
                provider.getInputStream(playlist.uri)?.use { it.bufferedReader().readText() }
                    ?: throw java.io.IOException("Cannot read disc playlist ${playlist.name}")
            if (!DiscPlaylist.containsAllDiscs(
                    text,
                    names,
                )
            ) {
                return ScanEntry.File(groupedStorageFile, incomplete = true)
            }
        }
        for (descriptor in groupedStorageFile.allFiles().filter { it.extension.equals("gdi", ignoreCase = true) }) {
            if (descriptor.size !in 1..65536) return ScanEntry.File(groupedStorageFile, incomplete = true)
            val text =
                provider.getInputStream(descriptor.uri)?.use { it.bufferedReader().readText() }
                    ?: throw java.io.IOException("Cannot read GDI descriptor ${descriptor.name}")
            val identity = NextGenDiscIdentity.probe(descriptor.name, gdiText = text, availableTrackNames = names)
            if (identity.platform != NextGenDiscIdentity.Platform.DREAMCAST) {
                return ScanEntry.File(
                    groupedStorageFile,
                    incomplete = true,
                )
            }
        }
        // Descriptor identity owns the cartridge. Do not let an arbitrary track's
        // database filename override a positively identified Dreamcast disc/playlist.
        val primary = groupedStorageFile.primaryFile

        fun isDreamcast(file: BaseStorageFile): Boolean {
            val parsed = safeStorageFile(provider, file) ?: return false
            if (file.extension != "cue") return parsed.systemID == SystemID.DREAMCAST
            if (parsed.systemID != null && parsed.systemID != SystemID.DREAMCAST) return false
            val requested = StorageFilesMerger.cueFileNames(provider, file) ?: return false
            val matched = requested.mapNotNull { DiscReferences.resolve(it, names) }
            var boot = false
            val dataTracks =
                groupedStorageFile.dataFiles
                    .filter { it.name in matched && it.extension in setOf("bin", "raw") }.take(3)
            for (track in dataTracks) {
                val header =
                    provider.getInputStream(track.uri)?.use { input ->
                        val bytes = ByteArray(352840)
                        var count = 0
                        while (count < bytes.size) {
                            val read = input.read(bytes, count, bytes.size - count)
                            if (read <= 0) break
                            count += read
                        }
                        bytes.copyOf(count)
                    } ?: throw java.io.IOException("Cannot read disc track")
                // Positive legacy evidence beats a misplaced Dreamcast folder.
                val legacy =
                    SerialScanner.extractInfo(
                        track.name,
                        java.io.ByteArrayInputStream(header),
                    ).systemID
                if (legacy != null && legacy != SystemID.DREAMCAST) return false
                boot = boot || NextGenDiscIdentity.hasDreamcastBootSector(header)
            }
            return parsed.systemID == SystemID.DREAMCAST || boot
        }

        val dreamcast =
            when (primary.extension) {
                "cue" -> isDreamcast(primary)
                "m3u" -> {
                    val text = provider.getInputStream(primary.uri)?.use { it.bufferedReader().readText() }.orEmpty()
                    val requested = DiscPlaylist.parse(text).orEmpty()
                    requested.isNotEmpty() &&
                        requested.all { name ->
                            val actual = DiscReferences.resolve(name, names)
                            groupedStorageFile.dataFiles.firstOrNull { it.name == actual }?.let(::isDreamcast) == true
                        }
                }
                else -> false
            }
        if (primary.extension == "cci" && GameSystem.all().any { it.id == SystemID.NINTENDO_3DS }) {
            val signature =
                provider.getInputStream(primary.uri)?.use { stream ->
                    val header = ByteArray(0x104)
                    var offset = 0
                    while (offset < header.size) {
                        val n = stream.read(header, offset, header.size - offset)
                        if (n <= 0) break
                        offset += n
                    }
                    String(header, 0x100, 4, Charsets.US_ASCII)
                } ?: throw java.io.IOException("Cannot inspect CCI header")
            if (signature != "NCSD") return ScanEntry.File(groupedStorageFile)
            val parsed = safeStorageFile(provider, primary) ?: return ScanEntry.File(groupedStorageFile)
            val identified = parsed.copy(systemID = SystemID.NINTENDO_3DS)
            val metadata = metadataProvider.retrieveMetadata(identified)
            val game = convertGameMetadataToGame(groupedStorageFile, identified, metadata, startedAtMs)
            return buildScanEntry(groupedStorageFile, game)
        }
        if (dreamcast && GameSystem.all().any { it.id == SystemID.DREAMCAST }) {
            val parsed = safeStorageFile(provider, primary) ?: return ScanEntry.File(groupedStorageFile)
            val identified = parsed.copy(systemID = SystemID.DREAMCAST)
            onPhase("metadata")
            val metadata = metadataProvider.retrieveMetadata(identified)
            val game = convertGameMetadataToGame(groupedStorageFile, identified, metadata, startedAtMs)
            return buildScanEntry(groupedStorageFile, game)
        }
        val game =
            sortedFilesForScanning(groupedStorageFile).asFlow()
                .mapNotNull { safeStorageFile(provider, it) }
                .mapNotNull { storageFile ->
                    onPhase("metadata")
                    val metadata = metadataProvider.retrieveMetadata(storageFile)
                    convertGameMetadataToGame(groupedStorageFile, storageFile, metadata, startedAtMs)
                }
                .firstOrNull()

        return buildScanEntry(groupedStorageFile, game)
    }

    private fun safeStorageFile(
        provider: StorageProvider,
        baseStorageFile: BaseStorageFile,
    ): StorageFile? {
        // A file read/parse failure makes enumeration incomplete. Do not
        // silently skip it and then delete its previously indexed game.
        return provider.getStorageFile(baseStorageFile)
    }

    private fun removeDeletedBios(startedAtMs: Long) {
        biosManager.deleteBiosBefore(startedAtMs)
    }

    private fun sortedFilesForScanning(groupedStorageFile: GroupedStorageFiles): List<BaseStorageFile> {
        val files = groupedStorageFile.dataFiles.sortedBy { it.name }
        return if (groupedStorageFile.primaryFile.extension.lowercase(java.util.Locale.US) in setOf("gdi", "m3u")) {
            listOf(groupedStorageFile.primaryFile) + files
        } else {
            files + listOf(groupedStorageFile.primaryFile)
        }
    }

    private fun convertGameMetadataToGame(
        groupedStorageFile: GroupedStorageFiles,
        storageFile: StorageFile,
        gameMetadata: GameMetadata?,
        lastIndexedAt: Long,
    ): Game? {
        if (gameMetadata == null) {
            return null
        }

        if (!NativeGameSystems.active(gameMetadata.system!!)) return null
        val gameSystem = GameSystem.findById(gameMetadata.system!!)

        // If the databased matched a data file (as with bin/cue) we force link the primary filename
        val fileName =
            if (groupedStorageFile.dataFiles.isNotEmpty()) {
                groupedStorageFile.primaryFile.name
            } else {
                storageFile.name
            }

        return Game(
            fileName = fileName,
            fileUri = groupedStorageFile.primaryFile.uri.toString(),
            title = gameMetadata.name ?: groupedStorageFile.primaryFile.name,
            systemId = gameSystem.id.dbname,
            developer = gameMetadata.developer,
            coverFrontUrl = gameMetadata.thumbnail,
            lastIndexedAt = lastIndexedAt,
        )
    }

    private fun deferredOwners(
        sources: Set<String>,
        current: List<Game>,
    ): Set<Int> {
        if (sources.isEmpty()) return emptySet()
        val documents = sources.mapNotNull(CartridgeSourceMatch::documentIdentity).toSet()

        fun unavailable(uri: String): Boolean {
            val container = ArchiveEntryUri.source(Uri.parse(uri)).toString()
            return container in sources ||
                (documents.isNotEmpty() && CartridgeSourceMatch.documentIdentity(container) in documents)
        }

        val owners = mutableSetOf<Int>()
        current.forEach { if (unavailable(it.fileUri)) owners += it.id }
        retrogradedb.dataFileDao().selectAll().forEach { if (unavailable(it.fileUri)) owners += it.gameId }
        return owners
    }

    private fun removeDeletedDataFiles(
        startedAtMs: Long,
        protectedIds: Set<Int>,
    ) {
        Timber.d("Deleting data files from db before: $startedAtMs")
        val dataFiles =
            retrogradedb.dataFileDao().selectByLastIndexedAtLessThan(startedAtMs).filterNot {
                it.gameId in protectedIds || it.path == "cartvault-installed"
            }
        retrogradedb.dataFileDao().delete(dataFiles)
    }

    private fun retireAndRemoveDeletedGames(
        startedAtMs: Long,
        protectedIds: Set<Int>,
    ) {
        val games =
            retrogradedb.gameDao().selectByLastIndexedAtLessThan(startedAtMs)
                .filterNot {
                    it.id in protectedIds || it.fileUri.contains("/cartvault-installed/${it.cartridgeId}/") ||
                        com.swordfish.lemuroid.lib.game.rii.Riivolution.installed(it) ||
                        (
                            it.fileName.startsWith("edition-${it.cartridgeId}.") &&
                                it.fileUri.contains("/cartpatch/${it.cartridgeId}/")
                        ) ||
                        it.systemId == SystemID.PLAYSTATION_VITA.dbname &&
                        it.fileUri.startsWith("cartdeck-vita://title/")
                }
        if (games.isEmpty()) return
        // This happens inside the same Room transaction as scan cleanup.
        // Lost ROM access never makes player identity or frozen aliases vanish.
        retrogradedb.retiredCartridgeDao().insert(
            games.map { com.swordfish.lemuroid.lib.library.db.entity.RetiredCartridge.fromGame(it, startedAtMs) },
        )
        // Retired records are not launchable; no file or save data is deleted.
        retrogradedb.gameDao().delete(games)
    }

    fun getGameFiles(
        game: Game,
        dataFiles: List<DataFile>,
        allowVirtualFiles: Boolean,
    ): RomFiles {
        val provider = storageProviderRegistry.get()
        return provider.getProvider(game).getGameRomFiles(game, dataFiles, allowVirtualFiles)
    }

    private sealed class ScanEntry {
        data class GameFile(
            val file: GroupedStorageFiles,
            val game: Game,
            val explicitAdmission: Boolean = false,
        ) : ScanEntry()

        data class File(val file: GroupedStorageFiles, val incomplete: Boolean = false) : ScanEntry()
    }

    companion object {
        // We batch database updates to avoid unnecessary UI updates.
        const val MAX_BUFFER_SIZE = 200
        const val MAX_TIME = 5000
    }
}
