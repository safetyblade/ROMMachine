package com.swordfish.lemuroid.app.mobile.feature.shelf

import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

internal fun List<ShelfSection>.findShelfCell(id: String): ShelfCell? =
    firstNotNullOfOrNull { section -> section.cells.firstOrNull { it.id == id } }

enum class CartridgeFacing { SPINE, FRONT }

/** Presentation state only. Never use cells as ROM, game or save records. */
data class ShelfCell(
    val id: String = UUID.randomUUID().toString(),
    val gameKey: String? = null,
    val titleHint: String = "",
    val emptyRow: Boolean = false,
    val facing: CartridgeFacing = CartridgeFacing.SPINE,
) {
    fun span(columns: Int): Int = if (gameKey != null && facing == CartridgeFacing.FRONT) minOf(3, columns) else 1
}

data class ShelfBanner(
    val enabled: Boolean = true,
    val icon: String = "★",
    val accent: String = "Theme",
    val image: String? = null,
    val compact: Boolean = true,
    val pattern: String = "none",
    val artId: String? = null,
    val effect: Int = 0,
)

data class ShelfSection(
    val id: String,
    val title: String,
    val cells: List<ShelfCell> = emptyList(),
    val banner: ShelfBanner? = null,
    val presentation: CartridgeFacing? = null,
)

/** Sort mode changes only shelf presentation; not ROM identity or saved game data. */
enum class ShelfArrangeMode { TITLE_A_TO_Z, CONSOLE_THEN_TITLE }

/** A named colour-only profile. Never a game, ROM, library or save record. */
data class NamedAppearance(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val baseEdition: String,
    val custom: Map<String, Long> = emptyMap(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val patternId: String = CartdeckSurfaceDesign.PATTERN_NONE,
    val stampId: String = CartdeckSurfaceDesign.STAMP_NONE,
    val decal: CartdeckPersonalDecal? = null,
    val lighting: CartdeckLighting = CartdeckLighting(),
    val lettering: WorkshopType = WorkshopType(),
    val finishId: String = CartdeckSurfaceDesign.FINISH_NONE,
    val handheldStyle: String? = null,
    val cartridgeStyle: String? = null,
    val playerBanner: String? = null,
    val carty: String? = null,
    val sectionStyle: ShelfBanner? = null,
)

enum class ClipPanelMode(val title: String) {
    NATIVE("Native"),
    BLACK("Plain black"),
    SOLID("Solid colour"),
    DYNAMIC("Dynamic"),
    PULSE("Pulse rails"),
    ORBIT("Orbit"),
    METER("Level meter"),
    MATRIX("Dot matrix"),
    WAVES("Waveform"),
    RADAR("Radar"),
    GRID("Neon grid"),
    SPARK("Starfield"),
    ;

    val animated: Boolean get() = this != NATIVE && this != BLACK && this != SOLID
}

data class ClipPanel(
    val mode: ClipPanelMode = ClipPanelMode.NATIVE,
    val colour: Long = 0xFF184A56L,
    val colours: Map<String, Long> = emptyMap(),
)

/**
 * V1 edition/custom fields remain the applied palette and continue to be
 * readable from existing shelf-layout-v1.json installs. The optional V2
 * profiles are stored in that SAME AtomicFile, so applying and saving names
 * is a single transaction and never touches the cartridge positions.
 */
data class ShelfAppearance(
    val edition: String = "original",
    val custom: Map<String, Long> = emptyMap(),
    val highContrast: Boolean = false,
    val reducedMotion: Boolean = false,
    val profiles: List<NamedAppearance> = emptyList(),
    val activeProfileId: String? = null,
    val curatedDesignId: String? = null,
    val patternId: String = CartdeckSurfaceDesign.PATTERN_NONE,
    val stampId: String = CartdeckSurfaceDesign.STAMP_NONE,
    val decal: CartdeckPersonalDecal? = null,
    val lighting: CartdeckLighting = CartdeckLighting(),
    val lettering: WorkshopType = WorkshopType(),
    val finishId: String = CartdeckSurfaceDesign.FINISH_NONE,
    val handheldStyle: String? = null,
    val cartridgeStyle: String? = null,
    val bannerId: String = "signature",
    val sectionLooks: Map<String, ShelfAppearance> = emptyMap(),
    val clipPanel: ClipPanel = ClipPanel(),
) {
    fun choosePreset(id: String): ShelfAppearance {
        if (id in listOf("original", "pink", "green")) {
            return copy(
                edition = id,
                custom = emptyMap(),
                activeProfileId = null,
                curatedDesignId = null,
                patternId = CartdeckSurfaceDesign.PATTERN_NONE,
                stampId = CartdeckSurfaceDesign.STAMP_NONE,
                handheldStyle = null,
                finishId = CartdeckSurfaceDesign.FINISH_NONE, cartridgeStyle = null,
                decal = null,
                lighting = CartdeckLighting(), lettering = WorkshopType(),
            )
        }
        return CartdeckCuratedDesigns.apply(this, id)
    }

    fun selectProfile(id: String): ShelfAppearance {
        val profile = profiles.first { it.id == id }
        return copy(
            edition = profile.baseEdition,
            custom = profile.custom,
            activeProfileId = id,
            curatedDesignId = null,
            patternId = profile.patternId,
            stampId = profile.stampId,
            handheldStyle = profile.handheldStyle,
            finishId = profile.finishId, cartridgeStyle = profile.cartridgeStyle,
            decal = profile.decal,
            lighting = profile.lighting, lettering = profile.lettering, bannerId = profile.playerBanner ?: bannerId,
        )
    }

    fun removeProfile(id: String): ShelfAppearance =
        copy(
            profiles = profiles.filterNot { it.id == id },
            activeProfileId = if (activeProfileId == id) null else activeProfileId,
        )

    fun saveNewProfile(
        name: String,
        now: Long = System.currentTimeMillis(),
    ): ShelfAppearance {
        val title = name.trim()
        require(title.isNotEmpty() && title.length <= 60)
        val profile =
            NamedAppearance(
                name = title,
                baseEdition = edition,
                custom = custom,
                patternId = patternId,
                stampId = stampId,
                handheldStyle = handheldStyle,
                finishId = finishId, cartridgeStyle = cartridgeStyle,
                decal = decal,
                lighting = lighting, lettering = lettering,
                playerBanner = bannerId, createdAt = now,
                updatedAt = now,
            )
        return copy(profiles = profiles + profile, activeProfileId = profile.id, curatedDesignId = null)
    }

    fun renameProfile(
        id: String,
        name: String,
    ): ShelfAppearance {
        val title = name.trim()
        require(title.isNotEmpty() && title.length <= 60)
        return copy(profiles = profiles.map { if (it.id == id) it.copy(name = title) else it })
    }

    fun duplicateProfile(
        id: String,
        now: Long = System.currentTimeMillis(),
    ): ShelfAppearance {
        val source = profiles.first { it.id == id }
        val duplicate =
            source.copy(
                id = UUID.randomUUID().toString(),
                name = (source.name.take(50) + " Copy"),
                createdAt = now,
                updatedAt = now,
            )
        return copy(
            profiles = profiles + duplicate,
            edition = duplicate.baseEdition,
            custom = duplicate.custom,
            activeProfileId = duplicate.id,
            curatedDesignId = null,
            patternId = duplicate.patternId,
            stampId = duplicate.stampId,
            handheldStyle = duplicate.handheldStyle,
            finishId = duplicate.finishId, cartridgeStyle = duplicate.cartridgeStyle,
            decal = duplicate.decal,
            lighting = duplicate.lighting, lettering = duplicate.lettering,
        )
    }
}

data class ShelfLayout(
    val version: Int = 1,
    val revision: Long = 0,
    val sections: List<ShelfSection> = listOf(ShelfSection(UNSORTED, "Unsorted")),
    val appearance: ShelfAppearance = CartdeckCuratedDesigns.defaultAppearance(),
) {
    companion object {
        const val UNSORTED = "unsorted"
    }

    fun validate(): ShelfLayout {
        require(version == 1) { "Unsupported shelf format $version" }
        require(sections.any { it.id == UNSORTED })
        require(sections.map { it.id }.distinct().size == sections.size)
        require(sections.all { it.title.isNotBlank() && it.title.length <= 80 })
        require(appearance.edition in listOf("original", "pink", "green"))
        require(CartdeckSurfaceDesign.validPattern(appearance.patternId))
        require(CartdeckSurfaceDesign.validStamp(appearance.stampId))
        require(CartdeckSurfaceDesign.validFinish(appearance.finishId))
        appearance.sectionLooks.forEach { (id, look) ->
            require(id.isNotBlank() && look.sectionLooks.isEmpty() && look.profiles.isEmpty())
            ShelfLayout(appearance = look).validate()
        }
        appearance.decal?.validate()
        appearance.lighting.validate()
        require(
            appearance.profiles.all {
                CartdeckSurfaceDesign.validPattern(it.patternId) &&
                    CartdeckSurfaceDesign.validStamp(it.stampId) &&
                    CartdeckSurfaceDesign.validFinish(it.finishId) &&
                    (it.decal == null || runCatching { it.decal.validate() }.isSuccess) &&
                    runCatching { it.lighting.validate() }.isSuccess
            },
        )
        require(
            appearance.curatedDesignId == null ||
                CartdeckCuratedDesigns.byId(appearance.curatedDesignId) != null,
        ) { "Unknown curated design" }
        require(appearance.activeProfileId == null || appearance.curatedDesignId == null)
        require(appearance.profiles.map { it.id }.distinct().size == appearance.profiles.size)
        require(
            appearance.profiles.all {
                it.name.isNotBlank() && it.name.length <= 60 &&
                    it.baseEdition in listOf("original", "pink", "green")
            },
        )
        require(
            appearance.activeProfileId == null ||
                appearance.profiles.any { it.id == appearance.activeProfileId },
        )
        val capacity = sections.sumOf { it.cells.size } * 4 / 3 + 1
        val cellIds = HashSet<String>(capacity)
        val gameKeys = HashSet<String>(capacity)
        for (section in sections) {
            for (cell in section.cells) {
                require(cellIds.add(cell.id))
                cell.gameKey?.let { require(!cell.emptyRow && gameKeys.add(it)) }
            }
        }
        return this
    }

    /**
     * The normal UI reconciliation retains missing items while indexing is running.
     * Only a completely successful folder scan may remove obsolete game-linked cells.
     * User-created vacant slots/empty rows are never pruned or moved by that cleanup.
     */
    fun reconcile(
        games: Map<String, String>,
        removeMissing: Boolean = false,
        retainedUnavailableKeys: Set<String> = emptySet(),
    ): ShelfLayout {
        val capacity = sections.sumOf { it.cells.size } * 4 / 3 + 1
        val existing = HashSet<String>(capacity)
        for (section in sections) section.cells.mapNotNullTo(existing) { it.gameKey }
        // Most refreshes add nothing. Only build the collision index on the first addition.
        val usedCellIds by lazy(LazyThreadSafetyMode.NONE) {
            val ids = HashSet<String>(capacity)
            for (section in sections) section.cells.mapTo(ids) { it.id }
            ids
        }
        val additions =
            games.mapNotNull { (key, title) ->
                if (key in existing) return@mapNotNull null
                // A retired slot keeps its original cell ID. When another ROM
                // uses the old URI, allocate a different ID for the new cell.
                val base = "game:$key"
                var candidate = base
                var suffix = 1
                while (!usedCellIds.add(candidate)) {
                    candidate = "$base:$suffix"
                    suffix++
                }
                ShelfCell(id = candidate, gameKey = key, titleHint = title)
            }
        return copy(
            sections =
                sections.map { section ->
                    val extra = if (section.id == UNSORTED) additions else emptyList()
                    val cells = ArrayList<ShelfCell>(section.cells.size + extra.size)
                    for (cell in section.cells) {
                        val key = cell.gameKey
                        if (removeMissing && key != null && key !in games && key !in retainedUnavailableKeys) continue
                        val title = games[key] ?: cell.titleHint
                        cells.add(if (title == cell.titleHint) cell else cell.copy(titleHint = title))
                    }
                    cells.addAll(extra)
                    section.copy(cells = cells)
                },
        ).validate()
    }

    /**
     * Display-only projection of the indexed library.
     *
     * A retired cartridge can remain in the persisted layout while Room
     * verifies a scan or holds recovery metadata. Do not display its old cell
     * as "Unavailable" or count it towards shelf-row width. Explicit user
     * vacancies and empty rows remain exactly where the user placed them.
     * This never writes the layout, deletes a ROM, or changes save identity.
     */
    fun visibleSections(activeGameKeys: Set<String>): List<ShelfSection> =
        sections.map { section ->
            section.copy(
                cells =
                    section.cells.filter { cell ->
                        cell.gameKey == null || cell.gameKey in activeGameKeys
                    }.map { cell ->
                        if (section.presentation != null && cell.gameKey != null) {
                            cell.copy(
                                facing = section.presentation,
                            )
                        } else {
                            cell
                        }
                    },
            )
        }

    fun flipCartridge(key: String): ShelfLayout {
        val section = sections.firstOrNull { it.cells.any { cell -> cell.gameKey == key } } ?: return this
        val cell = section.cells.first { it.gameKey == key }
        return setFacing(
            cell.id,
            if ((section.presentation ?: cell.facing) == CartridgeFacing.FRONT) {
                CartridgeFacing.SPINE
            } else {
                CartridgeFacing.FRONT
            },
        )
    }

    fun setFacing(
        cellId: String,
        facing: CartridgeFacing,
    ): ShelfLayout {
        val cell = sections.flatMap { it.cells }.first { it.id == cellId }
        require(cell.gameKey != null) { "Only cartridges have a facing" }
        return copy(
            sections =
                sections.map { section ->
                    if (section.cells.none { it.id == cellId }) {
                        section
                    } else {
                        section.copy(
                            presentation = null,
                            cells = section.cells.map { if (it.id == cellId) it.copy(facing = facing) else it },
                        )
                    }
                },
        ).validate()
    }

    fun createSection(title: String): ShelfLayout =
        copy(sections = sections + ShelfSection(UUID.randomUUID().toString(), checkedTitle(title))).validate()

    fun renameSection(
        id: String,
        title: String,
    ): ShelfLayout =
        copy(sections = sections.map { if (it.id == id) it.copy(title = checkedTitle(title)) else it }).validate()

    fun moveSection(
        id: String,
        delta: Int,
    ): ShelfLayout {
        val list = sections.toMutableList()
        val index = list.indexOfFirst { it.id == id }
        require(index >= 0)
        val target = (index + delta).coerceIn(list.indices)
        list.add(target, list.removeAt(index))
        return copy(sections = list).validate()
    }

    fun deleteSection(id: String): ShelfLayout {
        require(id != UNSORTED) { "Unsorted is the safe home for rehomed cartridges" }
        val removed = sections.first { it.id == id }
        return copy(
            sections =
                sections.filterNot { it.id == id }.map {
                    if (it.id == UNSORTED) it.copy(cells = it.cells + removed.cells) else it
                },
        ).validate()
    }

    fun insertSpace(
        sectionId: String,
        beforeCellId: String? = null,
        row: Boolean = false,
    ): ShelfLayout =
        copy(
            sections =
                sections.map { section ->
                    if (section.id != sectionId) {
                        section
                    } else {
                        val list = section.cells.toMutableList()
                        val target = beforeCellId?.let { id -> list.indexOfFirst { it.id == id } } ?: list.size
                        require(target >= 0)
                        list.add(target, ShelfCell(emptyRow = row))
                        section.copy(cells = list)
                    }
                },
        ).validate()

    /** Drop on a vacancy swaps it with the source; gaps never collapse accidentally. */
    fun moveCell(
        cellId: String,
        sectionId: String,
        beforeCellId: String? = null,
        swapSpace: Boolean = true,
    ): ShelfLayout {
        val sourceSection = sections.first { section -> section.cells.any { it.id == cellId } }
        val source = sourceSection.cells.first { it.id == cellId }
        require(sections.any { it.id == sectionId })
        if (cellId == beforeCellId) return this
        val destination = sections.first { it.id == sectionId }.cells.firstOrNull { it.id == beforeCellId }
        if (swapSpace && destination != null && destination.gameKey == null && !destination.emptyRow) {
            return copy(
                sections =
                    sections.map { section ->
                        section.copy(
                            cells =
                                section.cells.map { cell ->
                                    when (cell.id) {
                                        source.id -> destination
                                        destination.id -> source
                                        else -> cell
                                    }
                                },
                        )
                    },
            ).validate()
        }
        val without = sections.map { it.copy(cells = it.cells.filterNot { cell -> cell.id == cellId }) }
        return copy(
            sections =
                without.map { section ->
                    if (section.id != sectionId) {
                        section
                    } else {
                        val list = section.cells.toMutableList()
                        val target = beforeCellId?.let { id -> list.indexOfFirst { it.id == id } } ?: list.size
                        require(target >= 0)
                        list.add(target, source)
                        section.copy(cells = list)
                    }
                },
        ).validate()
    }

    /** Explicitly close every shelf gap/blank row, preserving original game and section order. */
    fun removeAllSpaces(): ShelfLayout =
        copy(
            sections =
                sections.map { section ->
                    section.copy(cells = section.cells.filter { it.gameKey != null })
                },
        ).validate()

    /** Deterministic in-section reordering. Game keys, cells and sections are retained. */
    fun autoArrange(
        mode: ShelfArrangeMode,
        systemsByGameKey: Map<String, String> = emptyMap(),
    ): ShelfLayout {
        val compact = removeAllSpaces()
        val byTitle =
            compareBy<ShelfCell>(
                { it.titleHint.trim().lowercase(Locale.ROOT) },
                { it.gameKey.orEmpty() },
            )
        val comparator =
            when (mode) {
                ShelfArrangeMode.TITLE_A_TO_Z -> byTitle
                ShelfArrangeMode.CONSOLE_THEN_TITLE ->
                    compareBy<ShelfCell> {
                        systemsByGameKey[it.gameKey.orEmpty()].orEmpty().lowercase(Locale.ROOT)
                    }.then(byTitle)
            }
        return compact.copy(
            sections = compact.sections.map { it.copy(cells = it.cells.sortedWith(comparator)) },
        ).validate()
    }

    fun removeSpace(cellId: String): ShelfLayout {
        val cell = sections.flatMap { it.cells }.first { it.id == cellId }
        require(cell.gameKey == null) { "Cartridges cannot be deleted through shelf editing" }
        return copy(
            sections =
                sections.map {
                    it.copy(
                        cells =
                            it.cells.filterNot {
                                    cell ->
                                cell.id == cellId
                            },
                    )
                },
        ).validate()
    }

    private fun checkedTitle(title: String): String = title.trim().also { require(it.isNotEmpty() && it.length <= 80) }
}

/** Reserved presentation key for an unavailable cartridge, never a launchable URI. */
fun retiredShelfKey(cartridgeId: String): String = "retired:$cartridgeId"

/** Stable through Room ID churn. This hashes identity; it never rewrites the source URI. */
fun shelfGameKey(
    system: String,
    fileUri: String,
): String {
    val digest =
        MessageDigest.getInstance("SHA-256")
            .digest((system + "\u0000" + fileUri).toByteArray(Charsets.UTF_8))
    val hex = "0123456789abcdef"
    return buildString(digest.size * 2) {
        for (byte in digest) {
            val value = byte.toInt() and 255
            append(hex[value ushr 4])
            append(hex[value and 15])
        }
    }
}

/** Explicit empty rows remain full rows at every screen width. */
data class ShelfRow(
    val key: String,
    val sectionId: String,
    val cells: List<ShelfCell>,
    val intentionalEmpty: Boolean = false,
)

fun ShelfSection.rows(columns: Int): List<ShelfRow> {
    require(columns >= 1)
    val rows = mutableListOf<ShelfRow>()
    val pending = mutableListOf<ShelfCell>()
    var used = 0

    fun flush() {
        if (pending.isNotEmpty()) {
            rows += ShelfRow("$id:${pending.first().id}", id, pending.toList())
            pending.clear()
            used = 0
        }
    }
    cells.forEach { cell ->
        if (cell.emptyRow) {
            flush()
            rows += ShelfRow("$id:${cell.id}", id, listOf(cell), intentionalEmpty = true)
        } else {
            val span = cell.span(columns)
            if (used + span > columns) flush()
            pending += cell
            used += span
            if (used == columns) flush()
        }
    }
    flush()
    return rows
}

/** Legacy palettes share colour roles. A modular handheld must leave the room and cartridge untouched. */
internal val padKeys by lazy {
    (Studio06.hardware.first().third.keys + (detailLabels.keys - "cartDetailInk")).associateWith {
        "pad" + it.replaceFirstChar(Char::uppercaseChar)
    }
}

internal fun ShelfAppearance.forHandheld(): ShelfAppearance {
    val overrides = padKeys.mapNotNull { (name, key) -> custom[key]?.let { name to it } }.toMap()
    val prefix = handheldStyle?.removeSuffix("-handheld")
    if (prefix == null && overrides.isEmpty())return this
    return copy(
        custom = custom + overrides,
        handheldStyle = null,
        patternId =
            prefix?.let {
                "$it-pattern"
            } ?: patternId,
        stampId = prefix?.let { "$it-stamp" } ?: stampId,
        finishId = prefix?.let { "$it-finish" } ?: finishId,
    )
}
