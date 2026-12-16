/*
 * LocalGameLibraryProvider.kt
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

package com.swordfish.lemuroid.lib.storage.local

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.leanback.preference.LeanbackPreferenceFragment
import com.swordfish.lemuroid.lib.R
import com.swordfish.lemuroid.lib.library.db.entity.DataFile
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
import com.swordfish.lemuroid.lib.storage.BaseStorageFile
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import com.swordfish.lemuroid.lib.storage.RomFiles
import com.swordfish.lemuroid.lib.storage.StorageFile
import com.swordfish.lemuroid.lib.storage.StorageProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import java.io.File
import java.io.InputStream

class LocalStorageProvider(
    private val context: Context,
    private val directoriesManager: DirectoriesManager,
) : StorageProvider {
    override val id: String = "local"

    override val name: String = context.getString(R.string.local_storage)

    override val uriSchemes = listOf("file")

    override val prefsFragmentClass: Class<LeanbackPreferenceFragment>? = null

    override val enabledByDefault = true

    override fun listBaseStorageFiles(): Flow<List<BaseStorageFile>> =
        flow {
            walkDirectory(getExternalFolder() ?: directoriesManager.getInternalRomsDirectory()).collect { emit(it) }
        }

    override fun getStorageFile(baseStorageFile: BaseStorageFile): StorageFile? {
        return DocumentFileParser.parseDocumentFile(context, baseStorageFile)
    }

    override fun expandArchiveEntries(baseStorageFile: BaseStorageFile): List<BaseStorageFile> =
        DocumentFileParser.expandArchiveEntries(context, baseStorageFile)

    private fun getExternalFolder(): File? {
        val prefString = context.getString(R.string.pref_key_legacy_external_folder)
        val preferenceManager = SharedPreferencesHelper.getLegacySharedPreferences(context)
        return preferenceManager.getString(prefString, null)?.let { File(it) }
    }

    private fun walkDirectory(rootDirectory: File): Flow<List<BaseStorageFile>> =
        flow {
            val directories = mutableListOf(rootDirectory)

            while (directories.isNotEmpty()) {
                val directory = directories.removeAt(0)
                val entries =
                    directory.listFiles()
                        ?: error("ROM directory cannot be listed: ${directory.absolutePath}")
                val groups =
                    entries.filterNot { it.name.startsWith(".") }
                        .groupBy { it.isDirectory }

                val newDirectories = groups[true] ?: listOf()
                val newFiles = groups[false] ?: listOf()

                directories.addAll(newDirectories)
                emit((newFiles.map { BaseStorageFile(it.name, it.length(), it.toUri(), it.path) }))
            }
        }

    private fun getDataFile(
        dataFile: DataFile,
        game: Game,
    ): File {
        val uri = Uri.parse(dataFile.fileUri)
        val entryName = ArchiveReader.entryName(uri, dataFile.fileName)
        if (entryName != null) {
            val directory =
                GameCacheUtils.getCacheFileForGame(LOCAL_STORAGE_CACHE_SUBFOLDER, context, game).parentFile!!
            return ArchiveReader.stageEntry(context, uri, entryName, File(directory, dataFile.fileName))
        }
        return File(ArchiveEntryUri.source(uri).path ?: throw IllegalStateException("Data file path is missing"))
    }

    private fun getGameRom(game: Game): File {
        val uri = Uri.parse(game.fileUri)
        val sourceUri = ArchiveEntryUri.source(uri)
        val originalFile = File(sourceUri.path ?: throw IllegalStateException("Game path is missing"))
        val entryName = ArchiveReader.entryName(uri, game.fileName)
        if (entryName != null) {
            val cacheFile = GameCacheUtils.getCacheFileForGame(LOCAL_STORAGE_CACHE_SUBFOLDER, context, game)
            return ArchiveReader.stageEntry(context, uri, entryName, cacheFile)
        }
        return originalFile
    }

    override fun getGameRomFiles(
        game: Game,
        dataFiles: List<DataFile>,
        allowVirtualFiles: Boolean,
    ): RomFiles {
        val cacheFile = GameCacheUtils.getCacheFileForGame(LOCAL_STORAGE_CACHE_SUBFOLDER, context, game)
        if (game.fileName.substringAfterLast('.', "").lowercase(java.util.Locale.US) in setOf("gdi", "cue", "m3u")) {
            val members = listOf(game.fileName to game.fileUri) + dataFiles.map { it.fileName to it.fileUri }
            val archiveMemberGroups =
                members.mapNotNull { (name, uriText) ->
                    val uri = Uri.parse(uriText)
                    val entryName = ArchiveReader.entryName(uri, name)
                    entryName?.let { Triple(name, uri, it) }
                }.groupBy { ArchiveEntryUri.source(it.second) }
            val archiveMemberSizes = mutableMapOf<String, Long>()
            archiveMemberGroups.forEach { (sourceUri, group) ->
                val sizes = ArchiveReader.memberSizes(context, sourceUri, group.map { it.third }.toSet())
                group.forEach { (name, _, entryName) ->
                    archiveMemberSizes["$sourceUri|$entryName"] = sizes[entryName] ?: 0L
                }
            }
            val sources =
                members.associate { (name, uriText) ->
                    val uri = Uri.parse(uriText)
                    val entryName = ArchiveReader.entryName(uri, name)
                    if (entryName != null) {
                        val metadata = ArchiveReader.sourceMetadata(context, uri)
                        val expectedSize = archiveMemberSizes["${ArchiveEntryUri.source(uri)}|$entryName"] ?: 0L
                        name to
                            DiscFamilyStager.Source(
                                size = expectedSize,
                                modifiedAt = metadata.modifiedAt,
                                sourceBytes = metadata.size,
                            ) {
                                ArchiveReader.openEntry(context, uri, entryName)
                            }
                    } else {
                        val path =
                            ArchiveEntryUri.source(uri).path
                                ?: throw IllegalStateException("Disc member path is missing")
                        val file = File(path)
                        name to
                            DiscFamilyStager.Source(file.length(), file.lastModified(), file.length()) {
                                file.inputStream()
                            }
                    }
                }
            return RomFiles.Standard(DiscFamilyStager.stage(game.fileName, sources, cacheFile.parentFile!!))
        }

        val primaryEntry = ArchiveReader.entryName(Uri.parse(game.fileUri), game.fileName)
        val primary =
            if (primaryEntry != null) {
                ArchiveReader.stageEntry(context, Uri.parse(game.fileUri), primaryEntry, cacheFile)
            } else {
                getGameRom(game)
            }
        return RomFiles.Standard(listOf(primary) + dataFiles.map { getDataFile(it, game) })
    }

    override fun getInputStream(uri: Uri): InputStream {
        val entryName = ArchiveEntryUri.entry(uri)
        return if (entryName != null) {
            ArchiveReader.openEntry(context, uri, entryName)
        } else {
            File(ArchiveEntryUri.source(uri).path ?: throw IllegalStateException("File path is missing")).inputStream()
        }
    }

    override fun getInputStream(baseStorageFile: BaseStorageFile): InputStream {
        val entryName = ArchiveReader.entryName(baseStorageFile.uri, baseStorageFile.name)
        return if (entryName != null) {
            ArchiveReader.openEntry(context, baseStorageFile.uri, entryName)
        } else {
            getInputStream(baseStorageFile.uri)
        }
    }

    companion object {
        const val LOCAL_STORAGE_CACHE_SUBFOLDER = "local-storage-games"
    }
}
