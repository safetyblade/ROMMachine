package com.swordfish.lemuroid.app.shared.cartvault

/*
 * B2-08 CARTVAULT console manager over PREP-03's [CartVaultStorage] models.
 *
 * Pure Kotlin manager layer: console profile CRUD, volume assignment with
 * capacity accounting, and an installed-content registry whose recognition
 * follows the CONSERVATIVE evidence standard — content is recognised only when
 * an explicit evidence record exists; filename or presence alone never counts.
 * (Elliot's recognition-evidence-standard policy question is still open; this
 * layer implements the conservative standard and does not loosen it.)
 *
 * Ownership isolation from PREP-03 is preserved throughout: every operation
 * names the acting profile, and a profile cannot see, assign or claim another
 * profile's consoles, volumes or content.
 */

/** A managed console: PREP-03 identity plus lifecycle and ownership. */
data class ManagedConsole(
    val identity: ConsoleIdentity,
    val ownerProfileId: String,
    val archived: Boolean = false,
    val activeSessionId: String? = null,
    /** Optional storage quota across all volumes assigned to this console. */
    val capacityBytes: Long? = null,
)

/** Explicit recognition evidence: who/what identified the content, and when. */
data class RecognitionEvidence(
    val contentId: String,
    val source: String,
    val identifier: String,
    val timestampMillis: Long,
)

/** Recognition status of installed content. */
enum class RecognitionStatus { RECOGNISED, UNVERIFIED }

/** Installed content plus its (possibly absent) recognition evidence. */
data class RegisteredContent(
    val content: InstalledContent,
    val evidence: RecognitionEvidence? = null,
) {
    /**
     * Conservative standard: recognised only with a complete explicit evidence
     * record for this exact content. Anything else stays UNVERIFIED.
     */
    val recognition: RecognitionStatus
        get() =
            if (evidence != null &&
                evidence.contentId == content.contentId &&
                evidence.source.isNotBlank() &&
                evidence.identifier.isNotBlank() &&
                evidence.timestampMillis >= 0
            ) {
                RecognitionStatus.RECOGNISED
            } else {
                RecognitionStatus.UNVERIFIED
            }
}

/** Result of a manager operation: conflicts are reported, never silently resolved. */
sealed interface ManagerResult<out T> {
    data class Ok<T>(
        val value: T,
    ) : ManagerResult<T>

    data class Rejected(
        val reason: String,
    ) : ManagerResult<Nothing>
}

/** The full manager state, as persisted by [CartVaultCodec]. */
data class CartVaultState(
    val consoles: List<ManagedConsole> = emptyList(),
    val volumes: List<StorageVolume> = emptyList(),
    val contents: List<RegisteredContent> = emptyList(),
)

class CartVaultManager(
    initial: CartVaultState = CartVaultState(),
) {
    private val consoles = initial.consoles.associateBy { it.identity.consoleId }.toMutableMap()
    private val volumes = initial.volumes.associateBy { it.volumeId }.toMutableMap()
    private val contents = initial.contents.associateBy { it.content.contentId }.toMutableMap()

    fun snapshot(): CartVaultState =
        CartVaultState(
            consoles = consoles.values.sortedBy { it.identity.consoleId },
            volumes = volumes.values.sortedBy { it.volumeId },
            contents = contents.values.sortedBy { it.content.contentId },
        )

    // -- Console CRUD -------------------------------------------------------

    fun createConsole(
        profileId: String,
        identity: ConsoleIdentity,
        capacityBytes: Long? = null,
    ): ManagerResult<ManagedConsole> {
        if (identity.consoleId.isBlank() || identity.persistentId.isBlank() || identity.displayName.isBlank()) {
            return ManagerResult.Rejected("Console id, persistent id and display name are required")
        }
        if (consoles.containsKey(identity.consoleId)) {
            return ManagerResult.Rejected("A console with id ${identity.consoleId} already exists")
        }
        if (consoles.values.any { it.identity.persistentId == identity.persistentId }) {
            return ManagerResult.Rejected("Persistent id ${identity.persistentId} is already claimed")
        }
        if (capacityBytes != null && capacityBytes < 0) {
            return ManagerResult.Rejected("Console capacity cannot be negative")
        }
        val console = ManagedConsole(identity, profileId, capacityBytes = capacityBytes)
        consoles[identity.consoleId] = console
        return ManagerResult.Ok(console)
    }

    fun renameConsole(
        profileId: String,
        consoleId: String,
        newName: String,
    ): ManagerResult<ManagedConsole> {
        val console = ownedConsole(profileId, consoleId) ?: return deniedOrMissing(consoleId)
        if (console.archived) return ManagerResult.Rejected("Archived consoles cannot be renamed")
        if (newName.isBlank()) return ManagerResult.Rejected("Display name cannot be blank")
        val renamed = console.copy(identity = console.identity.copy(displayName = newName))
        consoles[consoleId] = renamed
        return ManagerResult.Ok(renamed)
    }

    /** Archive is refused while a session is active; the conflict is reported. */
    fun archiveConsole(
        profileId: String,
        consoleId: String,
    ): ManagerResult<ManagedConsole> {
        val console = ownedConsole(profileId, consoleId) ?: return deniedOrMissing(consoleId)
        val session = console.activeSessionId
        if (session != null) {
            return ManagerResult.Rejected("Console $consoleId has an active session ($session)")
        }
        val archived = console.copy(archived = true)
        consoles[consoleId] = archived
        return ManagerResult.Ok(archived)
    }

    fun setActiveSession(
        profileId: String,
        consoleId: String,
        sessionId: String?,
    ): ManagerResult<ManagedConsole> {
        val console = ownedConsole(profileId, consoleId) ?: return deniedOrMissing(consoleId)
        if (console.archived) return ManagerResult.Rejected("Archived consoles cannot start sessions")
        val updated = console.copy(activeSessionId = sessionId)
        consoles[consoleId] = updated
        return ManagerResult.Ok(updated)
    }

    /** Consoles visible to a profile: only its own. */
    fun consolesFor(profileId: String): List<ManagedConsole> =
        consoles.values.filter { it.ownerProfileId == profileId }.sortedBy { it.identity.consoleId }

    // -- Volume assignment ----------------------------------------------------

    fun registerVolume(
        profileId: String,
        volume: StorageVolume,
    ): ManagerResult<StorageVolume> {
        if (volume.ownerProfileId != profileId) {
            return ManagerResult.Rejected("Volume ${volume.volumeId} is not owned by this profile")
        }
        if (volumes.containsKey(volume.volumeId)) {
            return ManagerResult.Rejected("Volume ${volume.volumeId} already exists")
        }
        volumes[volume.volumeId] = volume
        return ManagerResult.Ok(volume)
    }

    /**
     * Assign a volume to a console. A volume already assigned to a different
     * console is a reported conflict, never a silent move. When the console
     * has a storage quota, assigning a volume whose capacity would push the
     * console's total assigned capacity over quota is rejected with numbers.
     */
    fun assignVolume(
        profileId: String,
        volumeId: String,
        consoleId: String,
    ): ManagerResult<StorageVolume> {
        val volume = volumes[volumeId] ?: return ManagerResult.Rejected("Unknown volume $volumeId")
        if (!CartVaultAccess.canAccessVolume(profileId, volume)) {
            return ManagerResult.Rejected("Volume $volumeId is not owned by this profile")
        }
        val console = ownedConsole(profileId, consoleId) ?: return deniedOrMissing(consoleId)
        if (console.archived) return ManagerResult.Rejected("Archived consoles cannot take volumes")
        if (volume.consolePersistentId.isNotBlank() && volume.consolePersistentId != console.identity.persistentId) {
            return ManagerResult.Rejected(
                "Volume $volumeId is already assigned to console ${volume.consolePersistentId}",
            )
        }
        val quota = console.capacityBytes
        if (quota != null) {
            val assigned =
                volumes.values
                    .filter { it.consolePersistentId == console.identity.persistentId && it.volumeId != volumeId }
                    .sumOf { it.capacityBytes }
            if (assigned + volume.capacityBytes > quota) {
                return ManagerResult.Rejected(
                    "Assigning volume $volumeId (${volume.capacityBytes} bytes) would exceed console " +
                        "capacity: $assigned + ${volume.capacityBytes} > $quota bytes",
                )
            }
        }
        val assignedVolume = volume.copy(consolePersistentId = console.identity.persistentId)
        volumes[volumeId] = assignedVolume
        return ManagerResult.Ok(assignedVolume)
    }

    fun unassignVolume(
        profileId: String,
        volumeId: String,
    ): ManagerResult<StorageVolume> {
        val volume = volumes[volumeId] ?: return ManagerResult.Rejected("Unknown volume $volumeId")
        if (!CartVaultAccess.canAccessVolume(profileId, volume)) {
            return ManagerResult.Rejected("Volume $volumeId is not owned by this profile")
        }
        if (contents.values.any { it.content.volumeId == volumeId }) {
            return ManagerResult.Rejected("Volume $volumeId still holds installed content")
        }
        val unassigned = volume.copy(consolePersistentId = "")
        volumes[volumeId] = unassigned
        return ManagerResult.Ok(unassigned)
    }

    /** Volumes of one console, visible only to the owning profile. */
    fun volumesFor(
        profileId: String,
        consoleId: String,
    ): List<StorageVolume> {
        val console = ownedConsole(profileId, consoleId) ?: return emptyList()
        return volumes.values
            .filter { it.consolePersistentId == console.identity.persistentId }
            .sortedBy { it.volumeId }
    }

    fun usedBytes(volumeId: String): Long =
        contents.values.filter { it.content.volumeId == volumeId }.sumOf { it.content.sizeBytes }

    fun remainingBytes(volumeId: String): Long? {
        val volume = volumes[volumeId] ?: return null
        return volume.capacityBytes - usedBytes(volumeId)
    }

    // -- Installed-content registry --------------------------------------------

    /**
     * Install content on a volume. Capacity is accounted from PREP-03's model:
     * an over-capacity install is rejected with the numbers surfaced. DLC and
     * updates require a base game, exactly as PREP-03's store enforces.
     * Recognition evidence may be attached; without it the content registers
     * as UNVERIFIED.
     */
    fun installContent(
        profileId: String,
        content: InstalledContent,
        evidence: RecognitionEvidence? = null,
    ): ManagerResult<RegisteredContent> {
        val volume = volumes[content.volumeId] ?: return ManagerResult.Rejected("Unknown volume ${content.volumeId}")
        if (!CartVaultAccess.canAccessVolume(profileId, volume)) {
            return ManagerResult.Rejected("Volume ${content.volumeId} is not owned by this profile")
        }
        if (contents.containsKey(content.contentId)) {
            return ManagerResult.Rejected("Content ${content.contentId} is already installed")
        }
        if (content.sizeBytes < 0) return ManagerResult.Rejected("Content size cannot be negative")
        val used = usedBytes(content.volumeId)
        if (used + content.sizeBytes > volume.capacityBytes) {
            return ManagerResult.Rejected(
                "Installing ${content.contentId} (${content.sizeBytes} bytes) would exceed volume " +
                    "${volume.volumeId} capacity: $used + ${content.sizeBytes} > ${volume.capacityBytes} bytes",
            )
        }
        if (content.kind != ContentKind.GAME) {
            val base = content.baseGameId
            if (base == null || contents[base]?.content?.kind != ContentKind.GAME) {
                return ManagerResult.Rejected("${content.kind} requires an installed base game")
            }
        }
        if (evidence != null && evidence.contentId != content.contentId) {
            return ManagerResult.Rejected("Recognition evidence does not name this content")
        }
        val registered = RegisteredContent(content, evidence)
        contents[content.contentId] = registered
        return ManagerResult.Ok(registered)
    }

    /** Content on a volume, visible only to the volume's owning profile. */
    fun contentFor(
        profileId: String,
        volumeId: String,
    ): List<RegisteredContent> {
        val volume = volumes[volumeId] ?: return emptyList()
        if (!CartVaultAccess.canAccessVolume(profileId, volume)) return emptyList()
        return contents.values.filter { it.content.volumeId == volumeId }.sortedBy { it.content.contentId }
    }

    fun recognitionOf(
        profileId: String,
        contentId: String,
    ): RecognitionStatus? {
        val registered = contents[contentId] ?: return null
        val volume = volumes[registered.content.volumeId] ?: return null
        if (!CartVaultAccess.canAccessVolume(profileId, volume)) return null
        return registered.recognition
    }

    private fun ownedConsole(
        profileId: String,
        consoleId: String,
    ): ManagedConsole? = consoles[consoleId]?.takeIf { it.ownerProfileId == profileId }

    private fun deniedOrMissing(consoleId: String): ManagerResult.Rejected =
        ManagerResult.Rejected("Console $consoleId is not available to this profile")
}

/** Outcome of decoding persisted state. */
data class CartVaultDecodeResult(
    val state: CartVaultState,
    /** True when the stored text was corrupt and the safe empty fallback was used. */
    val recoveredFromCorruption: Boolean,
)

/**
 * Line-based persistence codec in the established properties-style pattern:
 * one record per line, `|` separated, fields percent-escaped. Any malformed
 * line makes the whole decode fall back to a safe empty state with the
 * recovery flag surfaced — partial corrupt state is never trusted.
 */
object CartVaultCodec {
    private const val HEADER = "cartvault-manager-v1"

    fun encode(state: CartVaultState): String {
        val lines = mutableListOf(HEADER)
        state.consoles.forEach { console ->
            lines +=
                listOf(
                    "console",
                    console.identity.consoleId,
                    console.identity.persistentId,
                    console.identity.displayName,
                    console.ownerProfileId,
                    console.archived.toString(),
                    console.activeSessionId.orEmpty(),
                    console.capacityBytes?.toString().orEmpty(),
                ).joinToString("|") { escape(it) }
        }
        state.volumes.forEach { volume ->
            lines +=
                listOf(
                    "volume",
                    volume.volumeId,
                    volume.consolePersistentId,
                    volume.kind.name,
                    volume.capacityBytes.toString(),
                    volume.ownerProfileId,
                ).joinToString("|") { escape(it) }
        }
        state.contents.forEach { registered ->
            val content = registered.content
            val evidence = registered.evidence
            lines +=
                listOf(
                    "content",
                    content.contentId,
                    content.volumeId,
                    content.kind.name,
                    content.title,
                    content.sizeBytes.toString(),
                    content.baseGameId.orEmpty(),
                    evidence?.source.orEmpty(),
                    evidence?.identifier.orEmpty(),
                    evidence?.timestampMillis?.toString().orEmpty(),
                ).joinToString("|") { escape(it) }
        }
        return lines.joinToString("\n")
    }

    fun decode(text: String): CartVaultDecodeResult {
        if (text.isBlank()) return CartVaultDecodeResult(CartVaultState(), recoveredFromCorruption = false)
        return runCatching {
            val lines = text.split("\n")
            require(lines.first() == HEADER) { "bad header" }
            val consoles = mutableListOf<ManagedConsole>()
            val volumes = mutableListOf<StorageVolume>()
            val contents = mutableListOf<RegisteredContent>()
            lines.drop(1).filter { it.isNotEmpty() }.forEach { line ->
                val fields = line.split("|").map { unescape(it) }
                when (fields.first()) {
                    "console" -> {
                        require(fields.size == 8) { "bad console line" }
                        consoles +=
                            ManagedConsole(
                                identity = ConsoleIdentity(fields[1], fields[2], fields[3]),
                                ownerProfileId = fields[4],
                                archived = fields[5].toBooleanStrict(),
                                activeSessionId = fields[6].ifEmpty { null },
                                capacityBytes = fields[7].ifEmpty { null }?.toLong(),
                            )
                    }
                    "volume" -> {
                        require(fields.size == 6) { "bad volume line" }
                        volumes +=
                            StorageVolume(
                                volumeId = fields[1],
                                consolePersistentId = fields[2],
                                kind = VolumeKind.valueOf(fields[3]),
                                capacityBytes = fields[4].toLong(),
                                ownerProfileId = fields[5],
                            )
                    }
                    "content" -> {
                        require(fields.size == 10) { "bad content line" }
                        val evidence =
                            if (fields[7].isEmpty() && fields[8].isEmpty() && fields[9].isEmpty()) {
                                null
                            } else {
                                RecognitionEvidence(fields[1], fields[7], fields[8], fields[9].toLong())
                            }
                        contents +=
                            RegisteredContent(
                                content =
                                    InstalledContent(
                                        contentId = fields[1],
                                        volumeId = fields[2],
                                        kind = ContentKind.valueOf(fields[3]),
                                        title = fields[4],
                                        sizeBytes = fields[5].toLong(),
                                        baseGameId = fields[6].ifEmpty { null },
                                    ),
                                evidence = evidence,
                            )
                    }
                    else -> error("unknown record")
                }
            }
            CartVaultDecodeResult(CartVaultState(consoles, volumes, contents), recoveredFromCorruption = false)
        }.getOrElse { CartVaultDecodeResult(CartVaultState(), recoveredFromCorruption = true) }
    }

    private fun escape(value: String): String = value.replace("%", "%25").replace("|", "%7C").replace("\n", "%0A")

    private fun unescape(value: String): String = value.replace("%0A", "\n").replace("%7C", "|").replace("%25", "%")
}

/**
 * Store over a simple string backing (the host supplies the actual file /
 * preferences persistence). A corrupt load surfaces [lastLoadRecovered] and
 * yields an empty manager rather than partial state.
 */
class CartVaultStateStore(
    private val backing: MutableMap<String, String>,
    private val key: String = "cartvault-manager-v1",
) {
    var lastLoadRecovered: Boolean = false
        private set

    fun load(): CartVaultManager {
        val stored = backing[key] ?: return CartVaultManager()
        val result = CartVaultCodec.decode(stored)
        lastLoadRecovered = result.recoveredFromCorruption
        return CartVaultManager(result.state)
    }

    fun save(manager: CartVaultManager) {
        backing[key] = CartVaultCodec.encode(manager.snapshot())
    }
}
