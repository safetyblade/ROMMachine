package com.swordfish.lemuroid.app.shared.filemanager

import com.swordfish.lemuroid.lib.storage.ps3.Ps3Metadata
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * FM-01 content recognition (pure). Classification uses actual format evidence
 * and declared engine capability — never a filename guess presented as fact.
 *
 * Reuse, recorded per DELIVERABLE-FM-01:
 * - Game/archive extensions come from the engine capability table the host
 *   builds from `GameSystem.SYSTEMS` (`supportedExtensions` per system,
 *   retrograde-app-shared) — recognition claims a game only for an extension
 *   at least one supported system accepts.
 * - PlayStation memory-card evidence mirrors `PlayStationMemoryCard.isRawCard`
 *   (128 KiB raw image starting with the "MC" magic).
 * - Firmware/BIOS names come from the host's `BiosManager` candidate set.
 * - Save extensions mirror the native save formats handled by `lib/saves`
 *   (SRAM/state bindings) and the PREP-04 save-import format table shape.
 *
 * An outcome is one of: routable (a product surface can act on it),
 * recognised-but-not-installable (known type, no supported route), or
 * unsupported (with the exact reason). Unsupported content is NEVER labelled
 * installable.
 */
enum class ContentKind {
    GAME_FILE,
    GAME_DIRECTORY,
    EMULATOR_ARCHIVE,
    UPDATE_OR_DLC,
    FIRMWARE_BIOS,
    MEMORY_CARD_IMAGE,
    NATIVE_SAVE,
    IMPORTED_SAVE,
    CARTSAVE_ARCHIVE,
    CONFIG_FILE,
    PC_GAME_FOLDER,
    PC_EXECUTABLE,
}

enum class RecognitionDisposition {
    /** A product surface can act on this content now. */
    ROUTABLE,

    /** The type is known but no supported route exists (e.g. PC content without PC-FINAL). */
    RECOGNISED_NOT_ROUTABLE,

    /** Not recognised as any supported content. */
    UNSUPPORTED,
}

data class RecognitionResult(
    val kind: ContentKind?,
    val disposition: RecognitionDisposition,
    val detail: String,
    /** Candidate system ids for game content, from the capability table; empty when unknown. */
    val candidateSystemIds: List<String> = emptyList(),
)

/**
 * Engine capability the host supplies. [gameExtensions] maps a lowercase file
 * extension to the system ids whose engines accept it (from GameSystem).
 * [archiveExtensions] are archive extensions at least one engine accepts.
 * [biosFileNames] are exact firmware/BIOS file names (from BiosManager).
 * [pcContentPermitted] is true only where existing PC-FINAL functionality
 * permits PC folders/executables.
 */
data class RecognitionCapabilities(
    val gameExtensions: Map<String, List<String>>,
    val archiveExtensions: Set<String>,
    val biosFileNames: Set<String>,
    val saveExtensions: Set<String> = DEFAULT_SAVE_EXTENSIONS,
    val memoryCardExtensions: Set<String> = DEFAULT_MEMORY_CARD_EXTENSIONS,
    val pcContentPermitted: Boolean = false,
) {
    companion object {
        /** Native save extensions handled by lib/saves bindings (SRAM, EEPROM, flash, DS saves). */
        val DEFAULT_SAVE_EXTENSIONS: Set<String> = setOf("srm", "sav", "dsv", "eep", "fla", "sra", "ml2", "save", "sgm")

        /** Raw memory-card image extensions; content evidence (size + magic) is checked separately. */
        val DEFAULT_MEMORY_CARD_EXTENSIONS: Set<String> = setOf("mcr", "mcd", "mem", "vmc", "ps2", "gci", "vmu")

        /** PlayStation raw card: 128 KiB beginning with "MC" (PlayStationMemoryCard). */
        const val PSX_CARD_SIZE_BYTES: Long = 128L * 1024L
    }
}

data class RecognitionInput(
    val node: FileNode,
    /** Names of a directory's children; empty for files. Used for multi-file game and PC folders. */
    val childNames: List<String> = emptyList(),
    /** First bytes of a file when the provider could read them; empty when unavailable. */
    val header: ByteArray = ByteArray(0),
    /** Kind of the location the content was found in; drives native vs imported save wording. */
    val originKind: StorageKind = StorageKind.USER_SELECTED,
) {
    override fun equals(other: Any?): Boolean = other is RecognitionInput && node == other.node

    override fun hashCode(): Int = node.hashCode()
}

class ContentRecogniser(
    private val capabilities: RecognitionCapabilities,
) {
    fun recognise(input: RecognitionInput): RecognitionResult {
        val node = input.node
        if (node.isDirectory) return recogniseDirectory(input)
        val ext = node.extension
        val lowerName = node.name.lowercase()
        return when {
            ext == "cartsave" ->
                result(
                    ContentKind.CARTSAVE_ARCHIVE,
                    RecognitionDisposition.ROUTABLE,
                    "CARTDECK save archive candidate; SafeSave verifies its manifest and checksums.",
                )
            lowerName in capabilities.biosFileNames ->
                result(
                    ContentKind.FIRMWARE_BIOS,
                    RecognitionDisposition.ROUTABLE,
                    "Known firmware/BIOS file; routes to Firmware and BIOS.",
                )
            ext == "pkg" -> recognisePs3Package(input)
            ext == "pup" && input.header.size >= 8 &&
                input.header.copyOfRange(0, 5).toString(Charsets.US_ASCII) == "SCEUF" ->
                result(
                    ContentKind.FIRMWARE_BIOS,
                    RecognitionDisposition.ROUTABLE,
                    "PS3 PUP candidate; native setup validates it.",
                )
            xbox360AdditionalContent(input) != null ->
                result(
                    ContentKind.UPDATE_OR_DLC,
                    RecognitionDisposition.RECOGNISED_NOT_ROUTABLE,
                    checkNotNull(xbox360AdditionalContent(input)) + "; native installation adapter not available.",
                    listOf("xbox360"),
                )
            ext in capabilities.memoryCardExtensions || isPlayStationCard(input) || isNativeCardCandidate(input) ->
                result(
                    ContentKind.MEMORY_CARD_IMAGE,
                    RecognitionDisposition.ROUTABLE,
                    "Possible memory-card image; SafeSave must validate the selected engine and format.",
                )
            ext in capabilities.saveExtensions -> recogniseSave(input)
            ext == "exe" ->
                if (capabilities.pcContentPermitted) {
                    result(
                        ContentKind.PC_EXECUTABLE,
                        RecognitionDisposition.ROUTABLE,
                        "PC executable; routes to PC-FINAL.",
                    )
                } else {
                    result(
                        ContentKind.PC_EXECUTABLE,
                        RecognitionDisposition.RECOGNISED_NOT_ROUTABLE,
                        "PC executable, but PC-FINAL does not permit executables here.",
                    )
                }
            ext in capabilities.archiveExtensions ->
                result(
                    ContentKind.EMULATOR_ARCHIVE,
                    RecognitionDisposition.ROUTABLE,
                    "Archive accepted by at least one supported engine.",
                    systemsFor(ext),
                )
            ext in ARCHIVE_EXTENSIONS ->
                result(
                    ContentKind.EMULATOR_ARCHIVE,
                    RecognitionDisposition.RECOGNISED_NOT_ROUTABLE,
                    "Archive format no supported engine accepts.",
                )
            ext in capabilities.gameExtensions -> recogniseGameFile(input, ext)
            ext in CONFIG_EXTENSIONS ->
                result(ContentKind.CONFIG_FILE, RecognitionDisposition.ROUTABLE, "Configuration file.")
            else ->
                RecognitionResult(null, RecognitionDisposition.UNSUPPORTED, "Unsupported file type: .$ext")
        }
    }

    private fun recognisePs3Package(input: RecognitionInput): RecognitionResult {
        val title = Ps3Metadata.pkg(input.header, input.node.sizeBytes)
        return if (title != null) {
            result(
                ContentKind.GAME_FILE,
                RecognitionDisposition.ROUTABLE,
                "PS3 package header identifies $title. Native install determines acceptance.",
                listOf("ps3"),
            )
        } else {
            result(
                ContentKind.GAME_FILE,
                RecognitionDisposition.RECOGNISED_NOT_ROUTABLE,
                "Package header is unreadable or not a supported PS3 PKG.",
            )
        }
    }

    private fun xbox360AdditionalContent(input: RecognitionInput): String? {
        val header = input.header
        if (header.size < 0x3AD ||
            header.copyOfRange(0, 4).toString(Charsets.US_ASCII) !in setOf("CON ", "LIVE", "PIRS")
        ) {
            return null
        }
        val metadata = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
        if (metadata.getInt(0x3A9) != 0 || metadata.getInt(0x360) == 0) return null
        val kind =
            when (metadata.getInt(0x344)) {
                2 -> "DLC"
                0xB0000 -> "title update"
                else -> return null
            }
        return "Xbox 360 $kind candidate for %08X".format(metadata.getInt(0x360))
    }

    private fun recogniseGameFile(
        input: RecognitionInput,
        ext: String,
    ): RecognitionResult {
        val systems = systemsFor(ext)
        val parentSegments =
            input.node.path
                .lowercase()
                .split('/')
        return if (("updates" in parentSegments || "dlc" in parentSegments) && systems.isNotEmpty()) {
            result(
                ContentKind.UPDATE_OR_DLC,
                RecognitionDisposition.RECOGNISED_NOT_ROUTABLE,
                "Possible update/DLC based on folder context; engine metadata validation required.",
                systems,
            )
        } else {
            result(ContentKind.GAME_FILE, RecognitionDisposition.ROUTABLE, "Game file for a supported system.", systems)
        }
    }

    private fun recogniseSave(input: RecognitionInput): RecognitionResult =
        if (input.originKind == StorageKind.USER_SELECTED) {
            result(
                ContentKind.IMPORTED_SAVE,
                RecognitionDisposition.ROUTABLE,
                "Save file from user storage; routes to SafeSave import.",
            )
        } else {
            result(
                ContentKind.NATIVE_SAVE,
                RecognitionDisposition.ROUTABLE,
                "Native save in managed storage; routes to SafeSave.",
            )
        }

    private fun recogniseDirectory(input: RecognitionInput): RecognitionResult {
        val children = input.childNames.map { it.lowercase() }
        val childExtensions = children.map { it.substringAfterLast('.', "") }.toSet()
        val discDescriptor =
            childExtensions.any {
                it in DISC_DESCRIPTOR_EXTENSIONS &&
                    it in capabilities.gameExtensions.keys
            }
        val hasExecutable = "exe" in childExtensions
        return when {
            discDescriptor ->
                result(
                    ContentKind.GAME_DIRECTORY,
                    RecognitionDisposition.ROUTABLE,
                    "Multi-file game directory with a supported disc descriptor.",
                )
            hasExecutable && capabilities.pcContentPermitted ->
                result(
                    ContentKind.PC_GAME_FOLDER,
                    RecognitionDisposition.ROUTABLE,
                    "PC game folder; routes to PC-FINAL.",
                )
            hasExecutable ->
                result(
                    ContentKind.PC_GAME_FOLDER,
                    RecognitionDisposition.RECOGNISED_NOT_ROUTABLE,
                    "PC game folder, but PC-FINAL does not permit PC folders here.",
                )
            else ->
                RecognitionResult(
                    null,
                    RecognitionDisposition.UNSUPPORTED,
                    "Folder contains no recognised game content.",
                )
        }
    }

    private fun isPlayStationCard(input: RecognitionInput): Boolean {
        val header = input.header
        return input.node.sizeBytes == RecognitionCapabilities.PSX_CARD_SIZE_BYTES &&
            header.size >= 2 &&
            header[0] == 'M'.code.toByte() &&
            header[1] == 'C'.code.toByte()
    }

    private fun isNativeCardCandidate(input: RecognitionInput): Boolean {
        val name = input.node.name.lowercase()
        val header = input.header
        val ps2 = "Sony PS2 Memory Card Format ".encodeToByteArray()
        return (header.size >= ps2.size && header.copyOfRange(0, ps2.size).contentEquals(ps2)) ||
            (name.endsWith(".raw") && name.startsWith("memorycard")) ||
            (
                name.endsWith(".bin") && input.node.sizeBytes == 131072L &&
                    (name.contains("vmu") || name.matches(Regex(".*[._][a-d][12]\\.bin")))
            ) ||
            (
                header.size >= 0x348 && header.copyOfRange(0, 4).contentEquals("CON ".encodeToByteArray()) &&
                    header.copyOfRange(0x344, 0x348).contentEquals(byteArrayOf(0, 0, 0, 1))
            )
    }

    private fun systemsFor(extension: String): List<String> = capabilities.gameExtensions[extension].orEmpty()

    private fun result(
        kind: ContentKind,
        disposition: RecognitionDisposition,
        detail: String,
        systems: List<String> = emptyList(),
    ): RecognitionResult = RecognitionResult(kind, disposition, detail, systems)

    private companion object {
        val ARCHIVE_EXTENSIONS: Set<String> = setOf("zip", "7z", "rar")
        val CONFIG_EXTENSIONS: Set<String> = setOf("json", "xml", "ini", "cfg", "conf")
        val DISC_DESCRIPTOR_EXTENSIONS: Set<String> = setOf("cue", "m3u", "gdi", "ccd")
    }
}
