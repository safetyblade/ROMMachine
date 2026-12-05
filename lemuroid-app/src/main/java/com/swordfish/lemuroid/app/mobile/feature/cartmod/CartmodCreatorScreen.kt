package com.swordfish.lemuroid.app.mobile.feature.cartmod

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.gemrating.GemDiscIdentity
import com.swordfish.lemuroid.app.mobile.feature.product.DiscIdentityLookup
import com.swordfish.lemuroid.lib.library.db.entity.Game

/** Creative product boundary; Maker's runtime and editor are not enabled yet. */
@Composable
internal fun CartmodCreatorScreen(
    games: List<Game>,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val identity = remember(context) { GemDiscIdentity(context) }
    val supported =
        remember(games, identity) {
            val routes = identity.routedSystems()
            games.filter { it.systemId in routes }
        }
    var choosing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Game?>(null) }
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Create and modify games", style = MaterialTheme.typography.titleLarge)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("CARTMOD Maker", style = MaterialTheme.typography.titleMedium)
                Text("In development · GBC and GBA")
                Text("The game editor and ROM export are not available yet.")
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Game modification", style = MaterialTheme.typography.titleMedium)
                Text("In development")
                if (identity.isInstalled() && supported.isNotEmpty()) {
                    TextButton(onClick = { choosing = true }) { Text("Choose a source cartridge") }
                    selected?.let {
                        Text(it.displayName())
                        DiscIdentityLookup(it, allowAlternateMedia = false)
                    }
                }
            }
        }
    }
    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text("Source cartridge") },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(supported) { game ->
                        TextButton(onClick = {
                            selected = game
                            choosing = false
                        }) { Text(game.displayName()) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosing = false }) { Text("Cancel") } },
        )
    }
}
