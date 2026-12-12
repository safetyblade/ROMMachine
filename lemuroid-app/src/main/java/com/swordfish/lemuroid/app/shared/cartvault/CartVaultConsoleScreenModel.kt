package com.swordfish.lemuroid.app.shared.cartvault

/*
 * B3-05d: pure presentation core for the CARTVAULT Console Manager screen,
 * over the B2-08 [CartVaultManager]. The core reads the manager's own
 * snapshot and accounting (usedBytes / remainingBytes / volumesFor /
 * contentFor) and turns them into rows, byte labels and capacity fractions;
 * it re-implements none of the manager's rules. Operation results surface
 * verbatim: an [ManagerResult.Rejected] reason is the exact text the screen
 * shows, and the archive-with-active-session refusal is the manager's own.
 *
 * Corruption recovery: when the [CartVaultStateStore] reports
 * `lastLoadRecovered`, the model carries the recovery banner — the screen
 * says the saved data could not be read and an empty vault is shown, and
 * nothing is overwritten until the user saves.
 */

/** Human byte label: exact bytes under 1 KB, one decimal above. */
object ByteFormat {
    fun format(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val units = listOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = "B"
        for (candidate in units) {
            if (value < 1024.0) break
            value /= 1024.0
            unit = candidate
        }
        return "${(value * 10).toLong() / 10.0} $unit"
    }
}

/** One volume's capacity bar: the fraction is computed here, in the pure core. */
data class VolumeBarModel(
    val volumeId: String,
    val usedBytes: Long,
    val capacityBytes: Long,
    val fraction: Double,
    val label: String,
)

data class ContentRowModel(
    val contentId: String,
    val title: String,
    val kindLabel: String,
    val sizeLabel: String,
    val recognitionLabel: String,
    /** Entitlement is an independent dimension from recognition (Elliot's ladder ruling). */
    val entitlementLabel: String? = null,
    /** Highest observed evidence rung, named for the ladder display; null when no ladder evidence. */
    val evidenceRungLabel: String? = null,
)

data class ConsoleRowModel(
    val consoleId: String,
    val displayName: String,
    val archived: Boolean,
    val activeSessionId: String?,
    val volumes: List<VolumeBarModel>,
    val contents: List<ContentRowModel>,
)

data class CartVaultScreenModel(
    val consoles: List<ConsoleRowModel>,
    val recoveredFromCorruption: Boolean,
    val recoveryBanner: String?,
    val lastResultText: String?,
    val firstUseNote: String?,
)

class CartVaultConsoleScreenCore(
    private val manager: CartVaultManager,
    private val recoveredFromCorruption: Boolean = false,
    private val evidence: Map<String, ContentEvidence> = emptyMap(),
    private val nowMillis: Long = 0L,
    private val staleAfterMillis: Long = Long.MAX_VALUE,
) {
    var lastResultText: String? = null
        private set

    private var firstUseNoteDismissed = false

    fun dismissFirstUseNote() {
        firstUseNoteDismissed = true
    }

    fun createConsole(
        profileId: String,
        identity: ConsoleIdentity,
        capacityBytes: Long? = null,
    ) {
        lastResultText = resultText(manager.createConsole(profileId, identity, capacityBytes))
    }

    fun renameConsole(
        profileId: String,
        consoleId: String,
        newName: String,
    ) {
        lastResultText = resultText(manager.renameConsole(profileId, consoleId, newName))
    }

    fun archiveConsole(
        profileId: String,
        consoleId: String,
    ) {
        lastResultText = resultText(manager.archiveConsole(profileId, consoleId))
    }

    fun assignVolume(
        profileId: String,
        volumeId: String,
        consoleId: String,
    ) {
        lastResultText = resultText(manager.assignVolume(profileId, volumeId, consoleId))
    }

    fun unassignVolume(
        profileId: String,
        volumeId: String,
    ) {
        lastResultText = resultText(manager.unassignVolume(profileId, volumeId))
    }

    fun model(profileId: String): CartVaultScreenModel {
        val consoles =
            manager.consolesFor(profileId).map { console ->
                val volumes = manager.volumesFor(profileId, console.identity.consoleId)
                ConsoleRowModel(
                    consoleId = console.identity.consoleId,
                    displayName = console.identity.displayName,
                    archived = console.archived,
                    activeSessionId = console.activeSessionId,
                    volumes =
                        volumes.map { volume ->
                            val used = manager.usedBytes(volume.volumeId)
                            VolumeBarModel(
                                volumeId = volume.volumeId,
                                usedBytes = used,
                                capacityBytes = volume.capacityBytes,
                                fraction =
                                    if (volume.capacityBytes > 0) {
                                        (used.toDouble() / volume.capacityBytes.toDouble()).coerceIn(0.0, 1.0)
                                    } else {
                                        0.0
                                    },
                                label =
                                    "${ByteFormat.format(used)} of ${ByteFormat.format(volume.capacityBytes)} used · " +
                                        "${ByteFormat.format(manager.remainingBytes(volume.volumeId) ?: 0)} free",
                            )
                        },
                    contents =
                        volumes.flatMap { volume ->
                            manager.contentFor(profileId, volume.volumeId).map { registered ->
                                contentRow(registered, profileId)
                            }
                        },
                )
            }
        return CartVaultScreenModel(
            consoles = consoles,
            recoveredFromCorruption = recoveredFromCorruption,
            recoveryBanner = if (recoveredFromCorruption) RECOVERY_BANNER else null,
            lastResultText = lastResultText,
            firstUseNote =
                if (firstUseNoteDismissed) {
                    null
                } else {
                    "Recognition and entitlement are shown separately: recognised content " +
                        "is not automatically a full game."
                },
        )
    }

    /**
     * Builds one content row. When ladder evidence exists for the content and
     * belongs to the viewing profile, the ladder decides both labels; another
     * profile's evidence is never used (cross-profile access stays denied at
     * the presentation layer too). Without ladder evidence the row falls back
     * to the B2-08 manager recognition, with no entitlement claim made.
     */
    private fun contentRow(
        registered: RegisteredContent,
        profileId: String,
    ): ContentRowModel {
        val ladderEvidence =
            evidence[registered.content.contentId]
                ?.takeIf { RecognitionEvidenceLadder.accessibleTo(it, profileId) }
        val presentation =
            ladderEvidence?.let { RecognitionEvidenceLadder.present(it, nowMillis, staleAfterMillis) }
        return ContentRowModel(
            contentId = registered.content.contentId,
            title = registered.content.title,
            kindLabel = registered.content.kind.name,
            sizeLabel = ByteFormat.format(registered.content.sizeBytes),
            recognitionLabel =
                presentation?.recognitionLabel
                    ?: if (registered.recognition == RecognitionStatus.RECOGNISED) {
                        "Recognised"
                    } else {
                        "Unverified"
                    },
            entitlementLabel = presentation?.entitlementLabel,
            evidenceRungLabel =
                presentation?.highestRung?.let { rung ->
                    "Evidence: ${rung.name.lowercase().replace('_', ' ')}"
                },
        )
    }

    private fun resultText(result: ManagerResult<*>): String? =
        when (result) {
            is ManagerResult.Ok -> null
            is ManagerResult.Rejected -> result.reason
        }

    companion object {
        const val RECOVERY_BANNER =
            "Saved console data could not be read, so an empty vault is shown. " +
                "Nothing was overwritten — saving new changes will replace the unreadable data."

        /** Loads through the store and carries its corruption-recovery flag into the screen. */
        fun fromStore(store: CartVaultStateStore): CartVaultConsoleScreenCore {
            val manager = store.load()
            return CartVaultConsoleScreenCore(manager, recoveredFromCorruption = store.lastLoadRecovered)
        }
    }
}
