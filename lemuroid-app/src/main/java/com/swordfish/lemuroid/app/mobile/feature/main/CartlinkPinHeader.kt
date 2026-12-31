package com.swordfish.lemuroid.app.mobile.feature.main

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.input.DropdownMenu
import java.lang.ref.WeakReference

// The expanded companion may be hosted by another Activity in the same game process.
// Retain no Activity or WebView. Disposed shells must never receive new commands.
internal object MountedCompanion {
    private var active: WeakReference<CompanionState>? = null
    private var key: String? = null

    fun attach(
        workspace: String,
        state: CompanionState,
    ) {
        key = workspace
        active = WeakReference(state)
    }

    fun detach(state: CompanionState) {
        if (active?.get() === state) active = null
    }

    fun find(workspace: String) = active?.get()?.takeIf { key == workspace }
}

@Composable
internal fun PinHeader(
    workspace: String,
    companion: String,
    state: CompanionState,
    replace: Boolean,
    toggleReplace: () -> Unit,
    browse: (() -> Unit)?,
    failure: String?,
) {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val placement = context.getSharedPreferences("reference-$workspace-${config.orientation}-$companion", 0)
    val level = context.getSharedPreferences("reference-$workspace-$companion-level", 0)
    val card = state.reference?.takeIf { it.companionId == companion }
    val hidden = state.hidden || state.fullyHidden
    val mounted = MountedCompanion.find(workspace) === state
    val revision = state.layoutRevision
    val compact = level.getBoolean("compact", placement.getBoolean("compact", false))
    val micro = level.getBoolean("micro", placement.getBoolean("micro", false))
    val dock = placement.getBoolean("dock", false)
    val current =
        when {
            compact && micro -> "Micro"
            compact -> "Mini"
            dock && config.screenWidthDp >= 660 && config.screenWidthDp > config.screenHeightDp -> "Docked"
            else -> "Floating"
        }
    var menu by remember(companion, revision) { mutableStateOf(false) }
    val placementLabel = state.appliedPlacement?.takeIf { mounted && !hidden } ?: current
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val status =
            when {
                failure != null -> failure
                card == null -> "No pin"
                !mounted -> "Saved"
                hidden -> "Hidden"
                else -> "Visible"
            }
        Text("$status · $placementLabel", style = MaterialTheme.typography.labelMedium)
        TextButton(onClick = { menu = true }) { Text(if (replace) "Replacing…" else "Pin options") }
        if (browse != null) TextButton(onClick = browse) { Text("Find & pin") }
        if (card != null && mounted) {
            TextButton(onClick = {
                state.hidden = !hidden
                state.fullyHidden = false
            }) { Text(if (hidden)"Show" else "Hide") }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (card != null) {
                Text(card.title, Modifier.padding(12.dp), style = MaterialTheme.typography.titleSmall)
                DropdownMenuItem(text = {
                    Text(
                        if (replace)"Cancel replacement" else "Replace with next pin",
                    )
                }, onClick = {
                    toggleReplace()
                    menu = false
                })
                DropdownMenuItem(text = { Text("Remove current pin") }, onClick = {
                    state.removeCurrentPin()
                    if (replace)toggleReplace()
                    menu = false
                })
            } else {
                Text("Select a record and choose Pin.", Modifier.padding(12.dp))
            }
            for (name in listOf("Floating", "Docked", "Mini", "Micro")) {
                DropdownMenuItem(text = { Text(if (name == current)"✓ $name" else name) }, onClick = {
                    val small = name == "Mini" || name == "Micro"
                    level.edit().putBoolean("compact", small).putBoolean("micro", name == "Micro").apply()
                    placement.edit().putBoolean("dock", name == "Docked").putString("edge", "").apply()
                    state.layoutRevision++
                    menu = false
                })
            }
        }
    }
}
