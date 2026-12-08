package com.swordfish.lemuroid.app.mobile.feature.product

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.mods.ModFiles
import com.swordfish.lemuroid.lib.saves.CartridgeSaveBinding
import com.swordfish.lemuroid.lib.saves.PlayStationMemoryCard
import com.swordfish.lemuroid.lib.saves.safesave.Armsx2FileCards
import com.swordfish.lemuroid.lib.saves.safesave.CartSaveArchive
import java.io.File
import java.util.Locale
import java.util.zip.ZipFile

internal enum class PickedSaveKind {
    CARTSAVE_ARCHIVE,
    NATIVE_SAVE,
    PLAY_SAVE_GROUP_ZIP,
    UNSUPPORTED,
}

internal data class PickedSaveInspection(
    val uri: Uri,
    val displayName: String,
    val byteLength: Long,
    val kind: PickedSaveKind,
    val compatibleTargets: List<NativeSaveTarget>,
    val formatSummary: String,
    val advisoryNote: String? = null,
)

internal data class ResumeStateConflict(
    val hasAutosave: Boolean,
    val hasManualStates: Boolean,
    val autosaveBytes: Long,
    val activeCoreLabel: String,
)

/**
 * Stage 3B.04 file-first save inspector: inspects any user-selected save file BEFORE asking the
 * player to pick a cartridge, narrowing destinations to genuinely compatible consoles and games
 * while checking for automatic resume states that could mask a newly imported battery save.
 */
internal object UniversalSaveInspector {
    private val gbaBatterySizes = setOf(512L, 8_192L, 32_768L, 65_536L, 131_072L)
    private val gbaRtcFooterSizes = setOf(65_552L, 131_088L)
    private val rawSaveExtensions = setOf("sav", "srm", "eep", "fla", "dsv", "mcr", "mcd", "ps2", "bin")

    fun resolveDisplayName(
        context: Context,
        uri: Uri,
    ): String {
        val queried =
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            }.getOrNull()
        if (!queried.isNullOrBlank()) return queried
        val segment = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')
        return segment?.takeIf { it.isNotBlank() } ?: "selected-save"
    }

    fun inspectPickedSaveFile(
        context: Context,
        uri: Uri,
    ): PickedSaveInspection {
        val displayName = resolveDisplayName(context, uri)
        val ext = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val maxLimit = NativeSaveTarget.entries.maxOf { it.limit }
        val stage = File.createTempFile("safesave-pick-", ".tmp", context.cacheDir.canonicalFile)
        try {
            val stream =
                context.contentResolver.openInputStream(uri)
                    ?: return PickedSaveInspection(
                        uri = uri,
                        displayName = displayName,
                        byteLength = 0L,
                        kind = PickedSaveKind.UNSUPPORTED,
                        compatibleTargets = emptyList(),
                        formatSummary = "File could not be opened",
                        advisoryNote = "The storage provider refused read access to $displayName.",
                    )
            stream.use { ModFiles.copyBounded(it, stage, maxLimit) }
            val bytes = stage.length()
            if (bytes <= 0L) {
                return PickedSaveInspection(
                    uri = uri,
                    displayName = displayName,
                    byteLength = 0L,
                    kind = PickedSaveKind.UNSUPPORTED,
                    compatibleTargets = emptyList(),
                    formatSummary = "Empty file (0 bytes)",
                    advisoryNote = "This file contains no save data.",
                )
            }

            // 1. Check ZIP-based containers (.cartsave archive or Play! save group ZIP)
            if (isZipHeader(stage)) {
                val zipEntries =
                    runCatching {
                        ZipFile(stage).use { zip ->
                            zip.entries().asSequence().map { it.name.lowercase(Locale.ROOT) }.toSet()
                        }
                    }.getOrDefault(emptySet())
                if (zipEntries.any { it == "manifest.json" || it.endsWith("/manifest.json") }) {
                    return PickedSaveInspection(
                        uri = uri,
                        displayName = displayName,
                        byteLength = bytes,
                        kind = PickedSaveKind.CARTSAVE_ARCHIVE,
                        compatibleTargets = emptyList(),
                        formatSummary = "SafeSave archive (.cartsave · ${formatSize(bytes)})",
                    )
                }
                if (zipEntries.any { it == "icon.sys" || it.endsWith("/icon.sys") }) {
                    return PickedSaveInspection(
                        uri = uri,
                        displayName = displayName,
                        byteLength = bytes,
                        kind = PickedSaveKind.PLAY_SAVE_GROUP_ZIP,
                        compatibleTargets = emptyList(),
                        formatSummary = "Play! PS2 save directory ZIP (${formatSize(bytes)})",
                    )
                }
                return PickedSaveInspection(
                    uri = uri,
                    displayName = displayName,
                    byteLength = bytes,
                    kind = PickedSaveKind.UNSUPPORTED,
                    compatibleTargets = emptyList(),
                    formatSummary = "ZIP archive (${formatSize(bytes)}) is not a .cartsave backup",
                    advisoryNote =
                        "Extract the raw .sav, .srm or memory card file from this ZIP first, or use " +
                            "Native console storage for engine-native folder bundles.",
                )
            }

            // 2. Check formatted PS1 memory card (128 KB with explicit "MC" header)
            if (bytes == PlayStationMemoryCard.SIZE.toLong() &&
                PlayStationMemoryCard.isRawCard(stage.readBytes())
            ) {
                return PickedSaveInspection(
                    uri = uri,
                    displayName = displayName,
                    byteLength = bytes,
                    kind = PickedSaveKind.NATIVE_SAVE,
                    compatibleTargets = listOf(NativeSaveTarget.PS1_STANDARD, NativeSaveTarget.PS1_MODERN),
                    formatSummary = "PlayStation 1 memory card (${formatSize(bytes)})",
                )
            }

            // 3. Check formatted PS2 ARMSX2 memory card
            if (Armsx2FileCards.isFormattedCard(stage)) {
                return PickedSaveInspection(
                    uri = uri,
                    displayName = displayName,
                    byteLength = bytes,
                    kind = PickedSaveKind.NATIVE_SAVE,
                    compatibleTargets = listOf(NativeSaveTarget.PS2_SLOT1, NativeSaveTarget.PS2_SLOT2),
                    formatSummary = "PlayStation 2 ARMSX2 memory card (${formatSize(bytes)})",
                )
            }

            // 4. Detect common GBA .sav files with a 16-byte VBA/mGBA RTC footer
            if (bytes in gbaRtcFooterSizes && ext in setOf("sav", "srm")) {
                return PickedSaveInspection(
                    uri = uri,
                    displayName = displayName,
                    byteLength = bytes,
                    kind = PickedSaveKind.UNSUPPORTED,
                    compatibleTargets = emptyList(),
                    formatSummary = "GBA save with 16-byte RTC footer ($bytes bytes)",
                    advisoryNote =
                        "Standard GBA battery saves must be 512 B, 8 KB, 32 KB, 64 KB or 128 KB without an " +
                            "extra 16-byte RTC trailer. Export a raw 64 KB or 128 KB .sav/.srm file and retry.",
                )
            }

            // 5. Raw battery / SRAM saves (GBA + other libretro SRAM systems)
            val targets = mutableListOf<NativeSaveTarget>()
            if (bytes in gbaBatterySizes) {
                targets += NativeSaveTarget.GBA
            }
            NativeSaveTarget.entries
                .filter { it.requiresExistingSize && bytes <= it.limit && it.validates(stage) }
                .forEach { targets += it }

            if (targets.isNotEmpty() && (bytes in gbaBatterySizes || ext in rawSaveExtensions)) {
                val summary =
                    if (NativeSaveTarget.GBA in targets) {
                        "Raw battery save (${formatSize(bytes)}) — compatible with GBA and matching SRAM consoles"
                    } else {
                        "Raw console SRAM (${formatSize(bytes)}) — matches consoles with an existing save of equal size"
                    }
                return PickedSaveInspection(
                    uri = uri,
                    displayName = displayName,
                    byteLength = bytes,
                    kind = PickedSaveKind.NATIVE_SAVE,
                    compatibleTargets = targets,
                    formatSummary = summary,
                    advisoryNote =
                        if (NativeSaveTarget.GBA in targets) {
                            "GBA cartridges can import directly even before first launch; other consoles require " +
                                "an existing in-game save of identical length."
                        } else {
                            "Select the matching cartridge below. Only cartridges with an existing save of " +
                                "identical byte length will accept raw SRAM."
                        },
                )
            }

            return PickedSaveInspection(
                uri = uri,
                displayName = displayName,
                byteLength = bytes,
                kind = PickedSaveKind.UNSUPPORTED,
                compatibleTargets = emptyList(),
                formatSummary = "Unrecognised save format ($displayName · ${formatSize(bytes)})",
                advisoryNote =
                    "Supported direct imports include .cartsave backups, GBA battery saves (.sav/.srm), " +
                        "PS1/PS2 memory cards, and matching console SRAM. For Switch/3DS/Wii/PS3/PC bundles, " +
                        "use Native console storage.",
            )
        } finally {
            stage.delete()
        }
    }

    fun inspectResumeStateConflict(
        binding: CartridgeSaveBinding,
        game: Game,
    ): ResumeStateConflict {
        val system = GameSystem.all().firstOrNull { it.id.dbname == game.systemId }
        val groups =
            runCatching {
                binding.inspectBoundSaves(game, system?.systemCoreConfigs.orEmpty(), includeMissing = false)
            }.getOrDefault(emptyList())
        val allFiles = groups.flatMap { it.files }
        val autosaves = allFiles.filter { it.kind == CartSaveArchive.Kind.AUTOSAVE && it.file.isFile }
        val manuals = allFiles.filter { it.kind == CartSaveArchive.Kind.MANUAL_STATE && it.file.isFile }
        val coreLabel =
            when (system?.id) {
                SystemID.GBA -> "mGBA (libretro)"
                SystemID.PSX -> "PCSX ReARMed"
                SystemID.PLAYSTATION_2 -> "ARMSX2 / Play!"
                else -> system?.id?.dbname?.uppercase(Locale.ROOT) ?: game.systemId.uppercase(Locale.ROOT)
            }
        return ResumeStateConflict(
            hasAutosave = autosaves.isNotEmpty(),
            hasManualStates = manuals.isNotEmpty(),
            autosaveBytes = autosaves.sumOf { it.file.length() },
            activeCoreLabel = coreLabel,
        )
    }

    private fun isZipHeader(file: File): Boolean =
        runCatching {
            file.inputStream().use { input ->
                val header = ByteArray(4)
                input.read(header) == 4 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte() &&
                    (header[2] == 0x03.toByte() || header[2] == 0x05.toByte())
            }
        }.getOrDefault(false)

    private fun formatSize(bytes: Long): String =
        when {
            bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
}
