package com.swordfish.lemuroid.app.mobile.feature.product

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import com.swordfish.lemuroid.app.shared.input.DropdownMenu

/** GEM website management and user-initiated browser search. */
@Composable
internal fun GemWebsiteSearchScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = remember(context) { GemWebsiteStore(context) }
    androidx.compose.runtime.key(store.player) { WebsiteSearchContent(modifier, store) }
}

@Composable
private fun WebsiteSearchContent(
    modifier: Modifier,
    store: GemWebsiteStore,
) {
    val context = LocalContext.current
    var scope by rememberSaveable { mutableStateOf(WebsiteScope.ALL) }
    var system by rememberSaveable { mutableStateOf("") }
    var consoles by remember { mutableStateOf(false) }
    val initial = remember(store) { runCatching { store.read() } }
    var sources by remember(store) { mutableStateOf(initial.getOrDefault(emptyList())) }
    var query by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }

    fun save(next: List<GemWebsiteSource>): Boolean {
        if (initial.isFailure) return false
        return runCatching { store.write(next) }.getOrDefault(false).also { saved ->
            if (saved) {
                sources = next
                message = ""
            } else {
                message = "Could not save websites. Existing sources are retained."
            }
        }
    }

    fun openWebUrl(url: String) {
        message =
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                .fold({ "" }, { "No browser available to open this website." })
    }

    fun open(
        source: GemWebsiteSource,
        term: String,
    ) {
        val url = source.searchUri(term)
        if (url == null) {
            message = "Enter a search term or correct the website address."
            return
        }
        openWebUrl(url.toASCIIString())
    }

    fun submit(
        target: WebsiteScope = scope,
        selected: List<GemWebsiteSource> = sources,
    ) {
        val uri = websiteQuery(query, system, target, selected)
        if (uri != null) {
            openWebUrl(uri.toASCIIString())
        } else {
            message =
                when {
                    query.isBlank() -> "Enter a game or topic to search."
                    target == WebsiteScope.SAVED && selected.none { it.enabled } ->
                        "Add or enable a website in My Sources."
                    else -> "Shorten the search or choose one website. Check its search address."
                }
        }
    }
    if (editorOpen && initial.isSuccess) {
        val existing = sources.firstOrNull { it.id == editId }
        GemWebsiteEditor(
            modifier = modifier,
            existing = existing,
            onCancel = { editorOpen = false },
            onTest = { open(it, "example game") },
            onSave = { source ->
                val duplicate =
                    sources.any {
                        val sameName = it.name.equals(source.name, ignoreCase = true)
                        val saved = it.normalized()
                        val sameAddress =
                            saved.home.equals(source.home, ignoreCase = true) && saved.template == source.template
                        it.id != source.id && (sameName || sameAddress)
                    }
                if (duplicate) {
                    "A website with this name or address already exists."
                } else {
                    val next =
                        if (existing == null) {
                            sources + source
                        } else {
                            sources.map { if (it.id == source.id) source else it }
                        }
                    if (save(next)) {
                        editorOpen = false
                        null
                    } else {
                        "Could not save. Existing websites are retained."
                    }
                }
            },
        )
        return
    }
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Search websites", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                message = ""
            },
            modifier =
                Modifier.fillMaxWidth().onPreviewKeyEvent {
                    if (it.key == Key.Enter || it.key == Key.NumPadEnter) {
                        if (it.type == KeyEventType.KeyUp)submit()
                        true
                    } else {
                        false
                    }
                },
            keyboardOptions =
                androidx.compose.foundation.text.KeyboardOptions(
                    imeAction = androidx.compose.ui.text.input.ImeAction.Search,
                ),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { submit() }),
            label = { Text("Search games, mods or homebrew") },
            singleLine = true,
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            WebsiteScope.entries.forEach { option ->
                androidx.compose.material3.FilterChip(scope == option, {
                    scope = option
                    message = ""
                }, { Text(option.label) }, Modifier.testTag("scope_" + option.name))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                androidx.compose.material3.OutlinedButton(onClick = {
                    consoles = true
                }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(system.ifEmpty { "Any console" })
                }
                DropdownMenu(consoles, { consoles = false }) {
                    val options =
                        com.swordfish.lemuroid.lib.library.SystemID.entries.map {
                            com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartridgeSystemLabel(it.dbname)
                        }.distinct().sorted()
                    (listOf("") + options).forEach {
                            name ->
                        DropdownMenuItem(text = { Text(name.ifEmpty { "Any console" }) }, onClick = {
                            system = name
                            consoles = false
                            message = ""
                        })
                    }
                }
            }
            androidx.compose.material3.Button(onClick = {
                submit()
            }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Search") }
        }
        Text(
            "Opens your browser. Site searches use Google unless a website has its own search address.",
            style = MaterialTheme.typography.bodySmall,
        )
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "My Sources",
                Modifier.weight(1f).testTag("websites_saved"),
                style = MaterialTheme.typography.titleLarge,
            )
            TextButton(onClick = {
                editId = null
                editorOpen = true
            }, enabled = initial.isSuccess && sources.size < 100) { Text("Add website") }
        }
        if (initial.isFailure) {
            Text(
                "Saved websites could not be read. Existing data is retained.",
                color = MaterialTheme.colorScheme.error,
            )
        } else {
            if (sources.isEmpty()) Text("Add a website to get started.")
            sources.groupBy { it.category.ifBlank { "Websites" } }.forEach { (category, list) ->
                Text(category, style = MaterialTheme.typography.titleMedium)
                list.forEach { source ->
                    val index = sources.indexOfFirst { it.id == source.id }
                    var menuOpen by remember(source.id) { mutableStateOf(false) }
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(source.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    source.hostname() + if (source.enabled) "" else " · Disabled",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            TextButton(
                                onClick = { open(source.copy(template = ""), "") },
                                enabled = source.enabled,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) { Text("Open") }
                            Box {
                                IconButton(onClick = { menuOpen = true }) {
                                    Icon(
                                        painterResource(R.drawable.cartdeck_action_more),
                                        contentDescription = "Manage ${source.name}",
                                    )
                                }
                                DropdownMenu(
                                    expanded = menuOpen,
                                    onDismissRequest = { menuOpen = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Edit") },
                                        onClick = {
                                            menuOpen = false
                                            editId = source.id
                                            editorOpen = true
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (source.enabled) "Disable" else "Enable") },
                                        onClick = {
                                            menuOpen = false
                                            save(
                                                sources.map {
                                                    if (it.id == source.id) it.copy(enabled = !it.enabled) else it
                                                },
                                            )
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Move up") },
                                        enabled = index > 0,
                                        onClick = {
                                            menuOpen = false
                                            save(sources.toMutableList().apply { add(index - 1, removeAt(index)) })
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Move down") },
                                        enabled = index < sources.lastIndex,
                                        onClick = {
                                            menuOpen = false
                                            save(sources.toMutableList().apply { add(index + 1, removeAt(index)) })
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Remove") },
                                        onClick = {
                                            menuOpen = false
                                            deleteId = source.id
                                        },
                                    )
                                }
                            }
                        }
                        TextButton(
                            onClick = {
                                submit(WebsiteScope.SAVED, listOf(source))
                            },
                            enabled = source.enabled,
                            modifier =
                                Modifier.fillMaxWidth().heightIn(
                                    min = 48.dp,
                                ),
                        ) { Text("Search " + source.name) }
                    }
                }
            }
        }
        androidx.compose.material3.HorizontalDivider()
        Text("Curated homebrew", style = MaterialTheme.typography.titleMedium)
        Text(
            "Explore homebrew from established creator communities. No sites are added to My Sources.",
            style = MaterialTheme.typography.bodySmall,
        )
        TextButton(
            onClick = {
                submit(WebsiteScope.HOMEBREW)
            },
            enabled = websiteQuery(query, system, WebsiteScope.HOMEBREW, emptyList()) != null,
            modifier = Modifier.heightIn(min = 48.dp),
        ) { Text("Search curated sites") }
        Text(
            "External, site-restricted web search. Individual games, downloads and compatibility are not verified.",
            style = MaterialTheme.typography.bodySmall,
        )
        HomebrewDirectory.links.forEach { link ->
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(link.name, style = MaterialTheme.typography.titleMedium)
                        Text(link.consoles, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(
                        onClick = { openWebUrl(link.url) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("Browse") }
                }
            }
        }
    }
    deleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text("Remove website?") },
            text = { Text(sources.firstOrNull { it.id == id }?.name.orEmpty()) },
            confirmButton = {
                TextButton(onClick = {
                    if (save(sources.filterNot { it.id == id })) deleteId = null
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun GemWebsiteEditor(
    modifier: Modifier,
    existing: GemWebsiteSource?,
    onCancel: () -> Unit,
    onTest: (GemWebsiteSource) -> Unit,
    onSave: (GemWebsiteSource) -> String?,
) {
    val draftId = rememberSaveable(existing?.id) { existing?.id ?: java.util.UUID.randomUUID().toString() }
    var name by rememberSaveable(draftId) { mutableStateOf(existing?.name.orEmpty()) }
    var home by rememberSaveable(draftId) { mutableStateOf(existing?.home.orEmpty()) }
    var category by rememberSaveable(draftId) { mutableStateOf(existing?.category.orEmpty()) }
    var template by rememberSaveable(draftId) { mutableStateOf(existing?.template.orEmpty()) }
    var error by rememberSaveable(draftId) { mutableStateOf("") }
    val draft =
        GemWebsiteSource(
            draftId,
            name.trim(),
            home.trim(),
            category.trim(),
            template.trim(),
            existing?.enabled ?: true,
        ).normalized()
    androidx.activity.compose.BackHandler(onBack = onCancel)
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(if (existing == null) "Add website" else "Edit website", style = MaterialTheme.typography.titleLarge)
        Text(
            "Give the site a name and enter its public HTTPS address. Add a search address " +
                "to send a game title to the site in your browser.",
        )
        OutlinedTextField(name, { name = it.take(80) }, label = { Text("Name") }, singleLine = true)
        OutlinedTextField(
            home,
            { home = it.take(2000) },
            label = { Text("Website address") },
            placeholder = { Text("https://example.com") },
            singleLine = true,
        )
        OutlinedTextField(category, { category = it.take(60) }, label = { Text("Category") }, singleLine = true)
        OutlinedTextField(
            template,
            { template = it.take(2000) },
            label = { Text("Search address (optional)") },
            supportingText = { Text("Example: https://example.com/search?q={query}") },
            singleLine = true,
        )
        draft.searchUri("example game")?.let { Text("Preview: " + it.toASCIIString()) }
        TextButton(
            enabled = draft.validationError() == null,
            onClick = { onTest(draft) },
        ) { Text("Test website") }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = onCancel) { Text("Cancel") }
            androidx.compose.material3.Button(onClick = {
                error = draft.validationError() ?: onSave(draft).orEmpty()
            }) { Text("Save") }
        }
    }
}
