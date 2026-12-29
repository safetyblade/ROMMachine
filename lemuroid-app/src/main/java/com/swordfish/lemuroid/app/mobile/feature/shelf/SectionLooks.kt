package com.swordfish.lemuroid.app.mobile.feature.shelf

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartdeckAppearancePreview

internal val LocalSectionFocus = staticCompositionLocalOf<MutableState<String?>?> { null }

// Apply only edited fields to the latest layout so a concurrent rearrangement is preserved.
internal fun ShelfLayout.withStudioDesign(
    look: ShelfAppearance,
    banners: Map<String, ShelfBanner?>,
) = copy(
    appearance = look,
    sections = sections.map { if (it.id in banners) it.copy(banner = banners[it.id]) else it },
)

internal fun ShelfAppearance.scoped(
    ids: Set<String>,
    draft: ShelfAppearance?,
): ShelfAppearance {
    val next = sectionLooks.toMutableMap()
    for (id in ids) {
        if (draft == null) {
            next.remove(id)
        } else {
            next[id] = draft.copy(sectionLooks = emptyMap(), profiles = emptyList(), activeProfileId = null)
        }
    }
    return copy(sectionLooks = next)
}

internal fun ShelfAppearance.forSection(id: String): ShelfAppearance =
    sectionLooks[id]?.copy(highContrast = highContrast, reducedMotion = reducedMotion) ?: this

@Composable
internal fun SectionSurface(
    a: ShelfAppearance,
    id: String,
    content: @Composable (ShelfAppearance) -> Unit,
) {
    if (id !in a.sectionLooks) {
        content(a)
        return
    }
    val look = remember(a, id) { a.forSection(id) }
    CompositionLocalProvider(LocalShelfAppearance provides look, LocalShelfMaterials provides shelfMaterials(look)) {
        androidx.compose.foundation.layout.Box {
            ShelfRoomBackdrop(look)
            content(look)
        }
    }
}

internal enum class ShelfPart(val label: String) {
    ROOM("Shelf and colours"),
    ART("Background and details"),
    CART("Cartridge and material"),
    LIGHT("Lighting"),
    MOTION("Motion and atmosphere"),
    TYPE("Typography"),
}

internal fun ShelfAppearance.copyParts(
    from: ShelfAppearance,
    parts: Set<ShelfPart>,
): ShelfAppearance {
    if (parts.size == ShelfPart.entries.size) return from
    if (parts.isEmpty()) return this
    val keys = mutableSetOf<String>()

    fun domain(d: CreatorDomain) {
        creatorDomainRoles[d].orEmpty().forEach { keys.add(it.first) }
        Adjustment.entries.filter { it.group == d }.forEach { keys.add(it.key) }
    }
    if (ShelfPart.ROOM in parts) domain(CreatorDomain.SHELF)
    if (ShelfPart.LIGHT in parts) domain(CreatorDomain.LIGHTING)
    if (ShelfPart.CART in parts) {
        domain(CreatorDomain.CARTRIDGES)
        domain(CreatorDomain.MATERIALS)
    }
    if (ShelfPart.MOTION in parts) domain(CreatorDomain.MOTION)
    keys.removeAll(setOf(Adjustment.Source.key, Adjustment.Origin.key, Adjustment.Character.key))
    val palette = (custom - keys + from.custom.filterKeys { it in keys }).toMutableMap()
    curatedDesignId?.let { palette[Adjustment.Origin.key] = it.motionKey().toLong() }
    val animation = MotionStyle(from)
    if (ShelfPart.MOTION in parts) {
        palette[Adjustment.Atmosphere.key] = animation.sky.toLong()
        palette[Adjustment.Direction.key] = animation.direction.toLong()
        palette[Adjustment.Flow.key] = animation.flow.toLong()
        palette[Adjustment.World.key] = animation.world.toLong()
    }
    val material = MotionStyle(if (ShelfPart.CART in parts) from else this)
    palette[Adjustment.Sheen.key] = material.finish.toLong()
    palette[Adjustment.Trace.key] = (material.trace * 100).toLong()
    palette[Adjustment.Pulse.key] = (if (ShelfPart.LIGHT in parts) animation else MotionStyle(this)).rail.toLong()
    val art = if (ShelfPart.ART in parts) from else this
    return copy(
        custom = palette,
        curatedDesignId = null,
        activeProfileId = null,
        patternId = art.patternId,
        stampId = art.stampId,
        decal = art.decal,
        finishId = art.finishId,
        cartridgeStyle = if (ShelfPart.CART in parts) from.cartridgeStyle else cartridgeStyle,
        lighting = if (ShelfPart.LIGHT in parts) from.lighting else lighting,
        lettering = if (ShelfPart.TYPE in parts) from.lettering else lettering,
    )
}

@Composable
internal fun ShelfScopePanel(
    all: List<ShelfSection>,
    baseline: ShelfAppearance,
    draft: ShelfAppearance,
    targets: Set<String>,
    previewScope: (Set<String>) -> Unit,
    dismiss: () -> Unit,
    edit: (Set<String>, ShelfAppearance?) -> Unit,
    inherit: (Set<String>) -> Unit,
) {
    val current = LocalSectionFocus.current?.value
    val ids = all.map { it.id }
    var primary by remember(
        ids,
    ) { mutableStateOf(targets.firstOrNull() ?: current?.takeIf { it in ids } ?: ids.first()) }
    var chosen by remember(ids) { mutableStateOf(targets.ifEmpty { setOf(primary) }) }
    var source by remember { mutableStateOf<String?>(null) }
    var useDraft by remember { mutableStateOf(targets.isNotEmpty()) }
    var parts by remember { mutableStateOf(ShelfPart.entries.toSet()) }
    val target = all.first { it.id == primary }
    val base = baseline.forSection(primary)
    val look =
        when {
            useDraft -> draft
            source == null -> base
            else -> base.copyParts(baseline.forSection(requireNotNull(source)), parts)
        }
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
        Column(
            Modifier.weight(1f).clipToBounds().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                "Editing · " + target.title +
                    if (primary in baseline.sectionLooks) " · Independent" else " · Inherited",
            )
            TextButton(onClick = { edit(emptySet(), baseline) }) { Text("Edit global appearance") }
            WorkshopTabs(ids, primary, { key -> all.first { it.id == key }.title }) {
                primary = it
                chosen = setOf(it)
                previewScope(chosen)
                source = null
                useDraft = false
            }
            if (all.size > 1) {
                Text("Also apply to")
                all.filter { it.id != primary }.forEach { section ->
                    FilterChip(section.id in chosen, {
                        chosen = if (section.id in chosen) chosen - section.id else chosen + section.id
                        previewScope(chosen)
                    }, { Text("Include · " + section.title) }, modifier = Modifier.fillMaxWidth())
                }
            }
            CompositionLocalProvider(
                LocalShelfAppearance provides look,
                LocalShelfMaterials provides shelfMaterials(look),
            ) {
                CartdeckAppearancePreview(look, height = 124.dp)
            }
            Text("Start with")
            FilterChip(!useDraft && source == null, {
                useDraft = false
                source = null
            }, { Text("Saved appearance") })
            FilterChip(useDraft, {
                useDraft = true
                source = null
            }, { Text("Studio draft") })
            Text("Copy from another Shelf")
            all.filter { it.id != primary }.forEach { section ->
                FilterChip(source == section.id, {
                    source = section.id
                    useDraft = false
                }, { Text("Copy · " + section.title) })
            }
            if (source != null) {
                Text("Copy selected components into " + target.title)
                ShelfPart.entries.forEach { part ->
                    FilterChip(part in parts, {
                        parts = if (part in parts) parts - part else parts + part
                    }, { Text(part.label) })
                }
            }
            Text("Only these Shelves change · " + all.filter { it.id in chosen }.joinToString { it.title })
            TextButton(onClick = { inherit(chosen) }) { Text("Restore global inheritance now") }
            TextButton(onClick = { edit(emptySet(), null) }) { Text("Edit Studio draft globally") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = dismiss) { Text("Cancel") }
            Button(onClick = { edit(chosen, look) }, enabled = source == null || parts.isNotEmpty()) {
                Text("Edit selected (${chosen.size})")
            }
        }
    }
}

internal class StudioHistory {
    private data class Stop(val page: StudioDestination, val domain: CreatorDomain?)

    private val trail = mutableListOf<Stop>()
    val previousDomain get() = trail.lastOrNull()?.domain

    fun visit(
        from: StudioDestination,
        to: StudioDestination,
        fromDomain: CreatorDomain? = null,
        toDomain: CreatorDomain? = null,
    ) {
        val current = Stop(from, fromDomain.takeIf { from == StudioDestination.CREATOR })
        val next = Stop(to, toDomain.takeIf { to == StudioDestination.CREATOR })
        when {
            to == StudioDestination.HOME -> trail.clear()
            current == next -> return
            else -> {
                trail.remove(current)
                trail.remove(next)
                trail.add(current)
            }
        }
    }

    fun back() = trail.removeLastOrNull()?.page
}
