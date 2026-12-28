package com.swordfish.lemuroid.app.mobile.feature.shelf

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartdeckAppearancePreview

internal val LocalSectionFocus = staticCompositionLocalOf<MutableState<String?>?> { null }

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

@Composable
internal fun ShelfScopeDialog(
    all: List<ShelfSection>,
    baseline: ShelfAppearance,
    draft: ShelfAppearance,
    targets: Set<String>,
    dismiss: () -> Unit,
    edit: (Set<String>, ShelfAppearance?) -> Unit,
    inherit: (Set<String>) -> Unit,
) {
    val current = LocalSectionFocus.current?.value
    var chosen by remember {
        mutableStateOf(
            targets.ifEmpty {
                setOfNotNull(
                    current?.takeIf {
                            key ->
                        all.any { it.id == key }
                    } ?: all.firstOrNull()?.id,
                )
            },
        )
    }
    var source by remember { mutableStateOf<String?>(null) }
    val look = source?.let { baseline.forSection(it) } ?: draft
    AlertDialog(onDismissRequest = dismiss, title = { Text("Shelf designs") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Start with")
            FilterChip(source == null, { source = null }, { Text("Current draft") })
            all.forEach { s ->
                FilterChip(source == s.id, {
                    source = s.id
                }, { Text(s.title + if (s.id in baseline.sectionLooks)" · Custom" else " · Global") })
            }
            CompositionLocalProvider(LocalShelfMaterials provides shelfMaterials(look)) {
                CartdeckAppearancePreview(look)
            }
            Text("Apply to selected Shelves")
            Text("Choose one Shelf to edit or several to copy this look. Banners and games stay in place.")
            all.forEach { s ->
                FilterChip(s.id in chosen, {
                    chosen = if (s.id in chosen)chosen - s.id else chosen + s.id
                }, { Text(s.title + if (s.id == current)" · Current" else "") }, modifier = Modifier.fillMaxWidth())
            }
            TextButton(onClick = { edit(emptySet(), null) }) { Text("Use draft globally") }
            TextButton(enabled = chosen.isNotEmpty(), onClick = { inherit(chosen) }) { Text("Inherit global on Apply") }
        }
    }, confirmButton = {
        TextButton(enabled = chosen.isNotEmpty(), onClick = { edit(chosen, source?.let { look }) }) {
            Text("Edit selected (${chosen.size})")
        }
    }, dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } })
}

internal class StudioHistory {
    private val trail = mutableListOf<StudioDestination>()

    fun visit(
        from: StudioDestination,
        to: StudioDestination,
    ) {
        if (from == to)return
        if (to == StudioDestination.HOME) {
            trail.clear()
        } else if (to in trail) {
            trail.subList(trail.indexOf(to), trail.size).clear()
        } else {
            trail.add(from)
        }
    }

    fun back() = trail.removeLastOrNull()
}
