package com.swordfish.lemuroid.app.mobile.feature.product

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.swordfish.lemuroid.app.gemrating.GemDiscIdentity
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.launch

@Composable
internal fun DiscIdentityLookup(
    game: Game,
    allowAlternateMedia: Boolean = true,
) {
    val context = LocalContext.current
    val store = remember(context) { GemDiscIdentity(context) }
    val scope = rememberCoroutineScope()
    var pending by remember(game.cartridgeId) { mutableStateOf(false) }
    var report by remember(game.cartridgeId) { mutableStateOf<String?>(null) }
    if (game.systemId !in store.routedSystems() || !store.isInstalled()) return

    fun identify(lookup: suspend () -> GemDiscIdentity.Match) {
        if (pending) return
        pending = true
        scope.launch {
            report =
                when (val result = runCatching { lookup() }.getOrNull()) {
                    is GemDiscIdentity.Match.Confirmed -> "Verified source disc · ${result.disc.title}"
                    is GemDiscIdentity.Match.Review ->
                        "Source disc needs review · ${result.candidates.size} matches"
                    else -> "No verified source-disc match"
                }
            pending = false
        }
    }
    val tracks =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) identify { store.resolveDocuments(game.systemId, uris) }
        }
    val decrypted =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) identify { store.resolveDocuments(game.systemId, listOf(uri), decrypted = true) }
        }
    TextButton(enabled = !pending, onClick = { identify { store.resolveRaw(game) } }) {
        Text(if (pending) "Checking disc…" else "Identify source disc")
    }
    if (allowAlternateMedia && game.systemId in GemDiscIdentity.TRACK_SYSTEMS) {
        TextButton(enabled = !pending, onClick = { tracks.launch(arrayOf("*/*")) }) {
            Text("Identify from all numbered tracks")
        }
    }
    if (allowAlternateMedia && game.systemId == "ps3") {
        TextButton(enabled = !pending, onClick = { decrypted.launch(arrayOf("*/*")) }) {
            Text("Identify decrypted PS3 disc")
        }
    }
    report?.let { Text(it) }
}
