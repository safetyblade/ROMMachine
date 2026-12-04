package com.swordfish.lemuroid.app.mobile.feature.product

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.gemrating.GemDiscIdentity
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartridgeSystemLabel
import kotlinx.coroutines.delay
import org.json.JSONArray

/** Separate source-disc view avoids flooding the curated game catalogue with variant dumps. */
@Composable
internal fun GemDiscCatalogueScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val identity = remember(context) { GemDiscIdentity(context) }
    var query by rememberSaveable { mutableStateOf("") }
    var console by rememberSaveable { mutableStateOf<String?>(null) }
    var region by rememberSaveable { mutableStateOf("") }
    var limit by rememberSaveable { mutableStateOf(48) }
    var rows by remember { mutableStateOf(emptyList<GemDiscIdentity.Edition>()) }
    var searching by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val installed = identity.isInstalled()
    val canSearch = query.isNotBlank() || console != null || region.isNotBlank()

    LaunchedEffect(query, console, region, limit, installed) {
        searching = installed && canSearch
        failed = false
        rows = emptyList()
        if (!searching) return@LaunchedEffect
        delay(200)
        val result = runCatching { identity.browse(query, console, region, limit + 1) }
        rows = result.getOrDefault(emptyList())
        failed = result.isFailure
        searching = false
    }
    LazyColumn(
        modifier.fillMaxWidth().padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(
                "Disc editions",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text("Redump source records · offline · not a compatibility or ownership claim")
            if (!installed) {
                Text("Import the disc identity database in Manage GEM to explore editions.")
            } else {
                OutlinedTextField(
                    value = query,
                    onValueChange = {
                        query = it.take(160)
                        limit = 48
                    },
                    label = { Text("Title, serial, edition or revision") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = region,
                    onValueChange = {
                        region = it.take(16)
                        limit = 48
                    },
                    label = { Text("Region code · us, jp, xe, au") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = console == null,
                        onClick = {
                            console = null
                            limit = 48
                        },
                        label = { Text("All systems") },
                        modifier = Modifier.gemFocusTarget(),
                    )
                    identity.routedSystems().sortedBy { cartridgeSystemLabel(it) }.forEach { system ->
                        FilterChip(
                            selected = console == system,
                            onClick = {
                                console = system
                                limit = 48
                            },
                            label = { Text(cartridgeSystemLabel(system)) },
                            modifier = Modifier.gemFocusTarget(),
                        )
                    }
                }
                TextButton(
                    onClick = {
                        query = ""
                        region = ""
                        console = null
                        limit = 48
                    },
                    modifier = Modifier.gemFocusTarget(),
                ) { Text("Clear filters") }
                Text(
                    when {
                        !canSearch -> "Search or choose a console to browse source-disc editions."
                        searching -> "Searching installed identity database…"
                        failed -> "Disc metadata could not be read. Existing library unchanged."
                        rows.isEmpty() -> "No matching disc records."
                        else -> "${rows.take(limit).size}${if (rows.size > limit) "+" else ""} source-disc records"
                    },
                )
            }
        }
        items(rows.take(limit), key = { "${it.system}:${it.identityId}" }) { edition ->
            var details by remember(edition.identityId) { mutableStateOf(false) }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(edition.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        listOfNotNull(
                            cartridgeSystemLabel(edition.system),
                            arrayText(edition.regions),
                            edition.revision?.let { "Rev $it" },
                        )
                            .joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    arrayText(edition.edition)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    Text(
                        if (edition.reviewHold) "Source review required" else "Source status: ${edition.sourceStatus}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(
                        onClick = { details = !details },
                        modifier = Modifier.gemFocusTarget(),
                    ) { Text(if (details) "Hide details" else "Disc details") }
                    if (details) {
                        edition.alternateTitle?.takeIf { it.isNotBlank() }?.let { Text(it) }
                        edition.disc?.takeIf { it.isNotBlank() }?.let { Text("Disc $it") }
                        Text("Format: ${edition.media}")
                        arrayText(edition.languages)?.let { Text("Languages: $it") }
                        edition.serials?.takeIf { it.isNotBlank() }?.let { Text("Serials: $it") }
                        Text("Redump record: ${edition.identityId}")
                        Text("Source identity only; no installed cartridge or save association.")
                    }
                }
            }
        }
        if (rows.size > limit && limit < 240) {
            item {
                TextButton(onClick = { limit += 48 }, modifier = Modifier.gemFocusTarget()) {
                    Text("Show more editions")
                }
            }
        } else if (rows.size > limit) {
            item { Text("Refine the search to view additional records.") }
        }
    }
}

private fun arrayText(value: String?): String? =
    value?.let {
        runCatching {
            val array = JSONArray(it)
            (0 until array.length()).map { index -> array.optString(index) }
                .filter { entry -> entry.isNotBlank() }.distinct().joinToString(", ")
        }.getOrDefault(it)
    }?.takeIf { it.isNotBlank() }
