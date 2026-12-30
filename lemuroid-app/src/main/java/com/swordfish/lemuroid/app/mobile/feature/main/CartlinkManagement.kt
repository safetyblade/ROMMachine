package com.swordfish.lemuroid.app.mobile.feature.main

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Preserved for backward source compatibility; CartlinkRegistry is the canonical registry authority.
internal enum class CartlinkExtension(val id: String, val title: String, val url: String) {
    POKEDECK(
        CartlinkRegistry.POKEDECK_ID,
        CartlinkRegistry.pokedeck.displayName,
        CartlinkRegistry.pokedeck.trustedOrigin,
    ),
}

private enum class LinkPage(val title: String) {
    HOME("My companions"),
    DIRECTORY("Community directory"),
    IMPORT("Import companion"),
    WEB("Community web manifests"),
    DATA("Community data packs"),
    INSTALLED("Installed companions"),
    ACCESS("Access and permissions"),
    CREATOR("CARTLINK Creator"),
}

@Composable
internal fun CartlinkManagement(
    authorise: suspend () -> Boolean,
    modifier: Modifier = Modifier,
    games: List<Game> = emptyList(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var choosing by remember { mutableStateOf<CartlinkCompanionSpec?>(null) }
    var opened by remember { mutableStateOf<Game?>(null) }
    var packs by remember { mutableStateOf(CartlinkPackStore.list(context)) }
    var webPlugins by remember { mutableStateOf(CartlinkWebStore.list(context)) }
    var enabled by remember { mutableStateOf(companionEnabled(context)) }
    var juniorAllowed by remember { mutableStateOf(juniorCompanionAllowed(context)) }

    val manager = CartlinkPackStore.allowed(context)
    var page by remember { mutableStateOf(LinkPage.HOME) }
    var filter by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<String?>(null) }
    var creatorTargets by remember { mutableStateOf(emptySet<String>()) }
    var creatorInput by remember { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf<String?>(null) }
    var generation by remember { mutableStateOf(0) }
    val assignments by androidx.compose.runtime.produceState(emptyMap<String, List<Game>>(), games, generation) {
        value =
            withContext(Dispatchers.IO) {
                games.mapNotNull { game ->
                    val file = CartlinkPreferencesStore.prefsFile(context, game)
                    if (file.isFile || settings(context, game).isFile) {
                        CartlinkPreferencesStore.load(context, game).assignedCompanionId?.let { it to game }
                    } else {
                        null
                    }
                }.groupBy({ it.first }, { it.second })
            }
    }
    val libraryScroll = rememberScrollState()
    val out =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            val data = exporting
            exporting = null
            if (uri != null && data != null && CartlinkPackStore.allowed(context)) {
                pending = true
                scope.launch {
                    message =
                        try {
                            withContext(Dispatchers.IO) {
                                requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use {
                                    it.write(data.toByteArray())
                                }
                            }
                            "Companion exported."
                        } catch (e: Exception) {
                            "Could not save the companion. Choose another location."
                        }
                    pending = false
                }
            }
        }

    fun export(
        raw: String,
        id: String,
    ) {
        exporting = raw
        out.launch("$id.json")
    }

    fun protectedAction(action: suspend () -> Unit) {
        if (pending) return
        pending = true
        scope.launch {
            try {
                if (authorise() && CartlinkPackStore.allowed(context)) action() else message = "Approval required"
            } finally {
                pending = false
            }
        }
    }

    fun fromPack(
        pack: CartlinkDataPack,
        edit: Boolean,
    ) {
        protectedAction {
            try {
                val data = withContext(Dispatchers.IO) { CartlinkPackStore.export(context, pack.id) }
                if (edit) {
                    creatorTargets = emptySet()
                    val revision = pack.version.substringAfterLast('.').toLongOrNull()
                    val next =
                        if (revision != null && revision in 0..999999999L && pack.version.length < 32) {
                            pack.version.dropLast(revision.toString().length) + (revision + 1)
                        } else {
                            pack.version.take(18) + "." + System.currentTimeMillis()
                        }
                    creatorInput = org.json.JSONObject(data).put("version", next).toString()
                    page = LinkPage.CREATOR
                } else {
                    export(data, pack.id)
                }
            } catch (e: Exception) {
                message = "Could not read the installed companion."
            }
        }
    }
    opened?.let { game ->
        Surface(modifier.fillMaxSize()) {
            Consult(
                game = game,
                close = { opened = null },
                fullScreen = true,
                closeLabel = "Done",
                pin = {
                    message = "Pinned to ${game.displayName()}"
                    opened = null
                },
            )
        }
        return
    }
    choosing?.let { spec ->
        var query by remember(spec) { mutableStateOf("") }
        val sorted =
            remember(games, spec, assignments) {
                games.sortedByDescending {
                    spec.compatibilityMatcher(it).kind == CartlinkMatchKind.RECOMMENDED
                }.partition { it in assignments[spec.id].orEmpty() }
                    .let { it.first + it.second }
            }
        BackHandler { choosing = null }
        Surface(modifier.fillMaxSize()) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { choosing = null }) { Text("Cancel") }
                    Text(
                        spec.displayName,
                        Modifier.padding(start = 12.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Text("Choose a cartridge to search and pin. This assigns the companion in place of any previous one.")
                if (games.isEmpty()) {
                    Text("Add a cartridge to your shelf first.")
                } else {
                    OutlinedTextField(
                        query,
                        { query = it },
                        singleLine = true,
                        label = { Text("Find a cartridge") },
                    )
                    val hits = sorted.filter { it.displayName().contains(query.trim(), ignoreCase = true) }
                    if (hits.isEmpty()) Text("No matching cartridges.")
                    LazyColumn {
                        items(hits) { game ->
                            OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                                choosing = null
                                if (activeProfileMayUseCompanion(context) &&
                                    CartlinkPackStore.allowed(context)
                                ) {
                                    val prefs = CartlinkPreferencesStore.load(context, game)
                                    if (prefs.assignedCompanionId != spec.id) {
                                        CartlinkPreferencesStore.save(
                                            context,
                                            game,
                                            prefs.withAssignedCompanion(spec.id),
                                        )
                                    }
                                    generation++
                                    opened = game
                                } else {
                                    message = "Enable CARTLINK access first."
                                }
                            }) {
                                Text(
                                    (if (game in assignments[spec.id].orEmpty())"✓ " else "") +
                                        game.displayName() + " · " + game.systemId.uppercase(),
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }
    var manifestUrl by remember { mutableStateOf("") }
    var reviewedManifest by remember { mutableStateOf<Pair<String, CartlinkWebManifest>?>(null) }
    val importWebManifest =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                pending = true
                reviewedManifest = null
                scope.launch {
                    try {
                        if (!CartlinkPackStore.allowed(context)) {
                            message = "Manager approval required."
                        } else {
                            val raw =
                                withContext(Dispatchers.IO) {
                                    requireNotNull(context.contentResolver.openInputStream(uri)).use { stream ->
                                        CartlinkPackStore.readBounded(stream)
                                    }
                                }
                            reviewedManifest = raw to CartlinkWebStore.parse(raw)
                            message = "Review the provider and approve installation."
                        }
                    } catch (e: Exception) {
                        message = "Manifest not loaded: ${e.message ?: "invalid manifest"}"
                    } finally {
                        pending = false
                    }
                }
            }
        }
    var reviewedPack by remember { mutableStateOf<Pair<String, CartlinkDataPack>?>(null) }
    val importPack =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                pending = true
                scope.launch {
                    try {
                        if (!authorise() || !CartlinkPackStore.allowed(context)) {
                            message = "Manager approval required."
                        } else {
                            reviewedPack = null
                            reviewedPack =
                                withContext(Dispatchers.IO) {
                                    val raw =
                                        requireNotNull(context.contentResolver.openInputStream(uri)).use {
                                            CartlinkPackStore.readBounded(it)
                                        }
                                    raw to CartlinkPackStore.parse(raw)
                                }
                            message = "Review data, origin and requested instruments."
                        }
                    } catch (e: Exception) {
                        message = "Pack not installed: ${e.message ?: "invalid pack"}"
                    } finally {
                        pending = false
                    }
                }
            }
        }

    fun navigate(
        next: LinkPage,
        id: String? = null,
    ) {
        message = ""
        if (next != LinkPage.CREATOR) {
            creatorInput = null
            creatorTargets = emptySet()
        }
        target = id
        reviewedPack = null
        reviewedManifest = null
        page = next
    }

    fun installed(name: String) {
        navigate(LinkPage.HOME)
        creatorInput = null
        filter = ""
        message = "$name installed. Open it to choose a cartridge."
        scope.launch { libraryScroll.scrollTo(0) }
    }
    if (page == LinkPage.CREATOR && manager) {
        CompanionCreator(modifier, games, creatorInput, creatorTargets, {
            creatorInput = null
            navigate(LinkPage.HOME)
        }, { raw, pack, ids ->
            navigate(LinkPage.DATA)
            creatorTargets = ids
            creatorInput = raw
            reviewedPack = raw to pack
        }, { raw, pack -> export(raw, pack.id) })
        return
    }

    fun returnFromReview() {
        if (page == LinkPage.DATA && creatorInput != null && reviewedPack?.first == creatorInput) {
            page = LinkPage.CREATOR
        } else {
            navigate(LinkPage.HOME)
        }
    }
    BackHandler(page != LinkPage.HOME) { if (!pending) returnFromReview() }
    val scroll = key(page) { if (page == LinkPage.HOME) libraryScroll else rememberScrollState() }
    androidx.compose.runtime.LaunchedEffect(message, reviewedPack, reviewedManifest) {
        if (message.isNotBlank() || reviewedPack != null || reviewedManifest != null)scroll.scrollTo(0)
    }
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Column(
            Modifier.verticalScroll(scroll).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (page != LinkPage.HOME) {
                OutlinedButton(
                    enabled = !pending,
                    onClick = { returnFromReview() },
                ) { Text(if (creatorInput != null && page == LinkPage.DATA) "‹ Creator" else "‹ My companions") }
                if (page != LinkPage.DIRECTORY) {
                    val title = if (creatorInput != null && page == LinkPage.DATA) "Review permissions" else page.title
                    Text(title, style = MaterialTheme.typography.headlineSmall)
                }
            }
            if (pending) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
            if (message.isNotEmpty())Text(message, color = MaterialTheme.colorScheme.primary)
            if (page == LinkPage.HOME) {
                Text("My companions", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Gameplay companions",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                val all =
                    remember(
                        packs,
                        webPlugins,
                    ) { CartlinkRegistry.companions + packs.map { it.spec() } + webPlugins.map { it.spec() } }
                OutlinedTextField(filter, {
                    filter = it.take(100)
                }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Find a companion or game") })
                if (!enabled) Text("In-game access is off. Open Access and permissions to enable it.")
                val matches =
                    all.filter { spec ->
                        val words =
                            listOf(spec.displayName, spec.summary) +
                                packs.find { it.id == spec.id }?.games.orEmpty() +
                                webPlugins.find { it.id == spec.id }?.games.orEmpty() +
                                assignments[spec.id].orEmpty().map { it.displayName() }
                        words.any { it.contains(filter.trim(), true) }
                    }
                if (matches.isEmpty()) Text("No matching companions. Try a different name or game.")
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
                    val count = (maxWidth.value / (185f * scale)).toInt().coerceIn(1, 3)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        matches.chunked(count).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { spec ->
                                    val pack = packs.find { it.id == spec.id }
                                    val web = webPlugins.find { it.id == spec.id }
                                    val origin =
                                        when {
                                            pack != null -> "Installed · Offline pack"
                                            web != null -> "Installed · Web"
                                            else -> "Built in"
                                        }
                                    val assigned = assignments[spec.id].orEmpty()
                                    val gamesText =
                                        (pack?.games ?: web?.games)?.take(3)?.joinToString() ?: spec.summary
                                    CompanionTile(
                                        spec,
                                        origin,
                                        gamesText,
                                        assigned,
                                        Modifier.weight(1f),
                                        !pending && enabled && manager,
                                        open = { protectedAction { choosing = spec } },
                                        manage =
                                            if (manager && (pack != null || web != null)) {
                                                { navigate(LinkPage.INSTALLED, spec.id) }
                                            } else {
                                                null
                                            },
                                    )
                                }
                                if (row.size < count) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
                if (manager) {
                    Text("Discover and create", style = MaterialTheme.typography.titleLarge)
                    LinkChoice("Community directory", "Explore reviewed releases bundled with this version.") {
                        navigate(LinkPage.DIRECTORY)
                    }
                    LinkChoice(
                        "CARTLINK Creator",
                        "Build or edit an offline dashboard.",
                    ) { protectedAction { navigate(LinkPage.CREATOR) } }
                }
                Text("Management", style = MaterialTheme.typography.titleLarge)
                if (manager) {
                    LinkChoice(
                        "Import companion",
                        "Choose a data pack or a web manifest to review.",
                    ) { navigate(LinkPage.IMPORT) }
                    LinkChoice(
                        "Installed companions",
                        "Edit, export, change permissions or remove.",
                    ) { navigate(LinkPage.INSTALLED) }
                }
                LinkChoice(
                    "Access and permissions",
                    if (enabled)"Game Menu access enabled" else "Game Menu access disabled",
                ) {
                    navigate(LinkPage.ACCESS)
                }
            }
            if (page == LinkPage.ACCESS) {
                Button(
                    enabled = !pending,
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = {
                        scope.launch {
                            if (authorise()) {
                                enabled = !enabled
                                setCompanionEnabled(context, enabled)
                            } else {
                                message = "Approval required"
                            }
                        }
                    },
                ) { Text(if (enabled) "Disable in-game access" else "Enable in-game access") }
                OutlinedButton(
                    enabled = !pending && enabled,
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = {
                        scope.launch {
                            if (authorise()) {
                                juniorAllowed = !juniorAllowed
                                setJuniorCompanionAllowed(context, juniorAllowed)
                                message =
                                    if (juniorAllowed) {
                                        "JUNIOR profiles may open embedded companions (no external browser links)."
                                    } else {
                                        "JUNIOR companion access disabled."
                                    }
                            } else {
                                message = "Approval required"
                            }
                        }
                    },
                ) {
                    Text(
                        if (juniorAllowed) {
                            "JUNIOR access: Allowed (embedded only)"
                        } else {
                            "JUNIOR access: Off (Manager controlled)"
                        },
                    )
                }
            }
            if (manager) {
                if (page == LinkPage.IMPORT) {
                    Text("Review each source and its requested permissions before installing.")
                    LinkChoice(
                        "Community data packs",
                        "Offline JSON companions and Creator exports.",
                    ) { navigate(LinkPage.DATA) }
                    LinkChoice(
                        "Community web manifests",
                        "Review a manifest file or HTTPS address.",
                    ) { navigate(LinkPage.WEB) }
                }
                if (page == LinkPage.DIRECTORY) {
                    key(packs, webPlugins) {
                        CartlinkDirectoryPanel(
                            authorise = authorise,
                            onInstalled = {
                                packs = CartlinkPackStore.list(context)
                                webPlugins = CartlinkWebStore.list(context)
                                installed("Reviewed companion")
                            },
                            enabled = !pending,
                        )
                    }
                }
                if (page == LinkPage.INSTALLED && packs.isEmpty() && webPlugins.isEmpty()) {
                    Text("No imported companions yet.")
                    Button(onClick = { navigate(LinkPage.IMPORT) }) { Text("Import companion") }
                }
                if (page == LinkPage.WEB) {
                    Text(
                        "Install from an HTTPS manifest hosted on a supported static host. " +
                            "These providers run third-party code; only approve sources you trust.",
                    )
                    OutlinedTextField(
                        value = manifestUrl,
                        onValueChange = {
                            manifestUrl = it.take(512)
                            reviewedManifest = null
                        },
                        label = { Text("Plugin manifest URL") },
                        singleLine = true,
                        enabled = !pending,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        enabled = !pending && manifestUrl.isNotBlank(),
                        onClick = {
                            pending = true
                            reviewedManifest = null
                            scope.launch {
                                try {
                                    if (!authorise() || !CartlinkPackStore.allowed(context)) {
                                        message = "Manager approval required."
                                    } else {
                                        val raw =
                                            withContext(Dispatchers.IO) {
                                                CartlinkWebStore.download(manifestUrl.trim())
                                            }
                                        reviewedManifest = raw to CartlinkWebStore.parse(raw)
                                        message = "Review the provider and approve installation."
                                    }
                                } catch (e: Exception) {
                                    message = "Manifest not loaded: ${e.message ?: "invalid manifest"}"
                                } finally {
                                    pending = false
                                }
                            }
                        },
                    ) { Text("Review web plugin") }
                    OutlinedButton(
                        enabled = !pending,
                        onClick = { importWebManifest.launch("application/json") },
                    ) { Text("Import web manifest file") }
                    reviewedManifest?.let { (raw, manifest) ->
                        var grants by remember(raw) { mutableStateOf(emptySet<String>()) }
                        InstrumentChoices(manifest.instruments, grants) { grants = it }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(manifest.name, style = MaterialTheme.typography.titleMedium)
                                Text("ID: ${manifest.id} · Version: ${manifest.version}")
                                Text("Origin: ${manifest.host}")
                                Text("Entry: ${manifest.entryUrl}")
                                Text("Games: ${manifest.games.joinToString()}")
                                Text("Capabilities: ${manifest.capabilities.sorted().joinToString()}")
                                Text("License: ${manifest.license}")
                                Text(
                                    "Online, same-origin access only. " +
                                        "No ROM/save access, persistent web storage or JUNIOR access.",
                                )
                                Button(enabled = !pending, onClick = {
                                    pending = true
                                    scope.launch {
                                        try {
                                            if (authorise() && CartlinkPackStore.allowed(context)) {
                                                val result =
                                                    withContext(Dispatchers.IO) {
                                                        CartlinkWebStore.install(context, raw, grants)
                                                    }
                                                webPlugins = CartlinkWebStore.list(context)
                                                reviewedManifest = null
                                                installed(result.name)
                                            } else {
                                                message = "Manager approval required."
                                            }
                                        } catch (e: Exception) {
                                            message = "Plugin not installed: ${e.message ?: "invalid manifest"}"
                                        } finally {
                                            pending = false
                                        }
                                    }
                                }) { Text("Approve and install") }
                                OutlinedButton(
                                    enabled = !pending,
                                    onClick = { reviewedManifest = null },
                                ) { Text("Cancel") }
                            }
                        }
                    }
                }
                if (page == LinkPage.INSTALLED) {
                    for (plugin in webPlugins.filter { target == null || it.id == target }) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(plugin.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${plugin.version} · ${plugin.host} · ${plugin.license}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                var approved by remember(plugin) { mutableStateOf(plugin.approved) }
                                InstrumentChoices(plugin.instruments, approved) { approved = it }
                                if (approved != plugin.approved) {
                                    Button(enabled = !pending, onClick = {
                                        scope.launch {
                                            if (authorise() && CartlinkPackStore.allowed(context)) {
                                                PublicTools.grant(context, plugin.id, plugin.instruments, approved)
                                                webPlugins = CartlinkWebStore.list(context)
                                                message = "Permissions updated. Reopen CARTLINK."
                                            }
                                        }
                                    }) { Text("Apply permissions") }
                                }
                                RemoveCompanion(plugin.name, "Remove web plugin", !pending) {
                                    pending = true
                                    scope.launch {
                                        try {
                                            if (authorise() && CartlinkPackStore.allowed(context)) {
                                                withContext(
                                                    Dispatchers.IO,
                                                ) { CartlinkWebStore.remove(context, plugin.id) }
                                                webPlugins = CartlinkWebStore.list(context)
                                                navigate(LinkPage.HOME)
                                                message = "Removed ${plugin.name}."
                                            } else {
                                                message = "Approval required"
                                            }
                                        } catch (e: Exception) {
                                            message = "Removal failed: ${e.message ?: "unknown error"}"
                                        } finally {
                                            pending = false
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (page == LinkPage.DATA) {
                    if (creatorInput == null) {
                        Text("Import a CARTLINK JSON pack. Data only; no external code or ROM access.")
                        OutlinedButton(
                            enabled = !pending,
                            onClick = { importPack.launch("application/json") },
                        ) { Text("Import plugin pack") }
                    }
                    reviewedPack?.let { (raw, next) ->
                        val old = packs.find { it.id == next.id }
                        val creating = creatorInput == raw
                        val selectedGames =
                            games.filter {
                                creating && it.cartridgeId in creatorTargets && it.displayName() in next.games
                            }
                        var assign by remember(raw) { mutableStateOf(enabled && selectedGames.isNotEmpty()) }
                        var grants by remember(raw) {
                            mutableStateOf(
                                if (creating) old?.approved.orEmpty().intersect(next.instruments) else emptySet(),
                            )
                        }
                        if (creating) {
                            Text(next.name, style = MaterialTheme.typography.titleLarge)
                            Text(next.license)
                            if (selectedGames.isNotEmpty()) {
                                Text(selectedGames.joinToString { it.displayName() })
                                Text("Assigning changes the active companion. Previous data stays intact.")
                                if (!enabled)Text("In-game access is off. Enable it before assigning.")
                                OutlinedButton(enabled = enabled && !pending, onClick = { assign = !assign }) {
                                    Text(if (assign) "✓ Install and assign" else "Install only")
                                }
                            }
                        } else {
                            Text(next.name + " · " + next.id + " · " + next.version)
                            Text(next.description + " · " + next.records.size + " records · " + next.license)
                            Text(
                                "Declared provider " + next.provider + " · " +
                                    next.revision + " · " + next.exported,
                            )
                            Text("Verify the source yourself. File imports are not authenticated.")
                        }
                        if (old != null) {
                            val ids = next.records.map { it.id }.toSet()
                            val removed = old.records.count { it.id !in ids }
                            Text(
                                "Replace ${old.version} · $removed removed entries. Previous version kept.",
                            )
                        }
                        InstrumentChoices(next.instruments, grants) { if (!pending) grants = it }
                        Button(enabled = !pending && (!creating || grants.containsAll(next.instruments)), onClick = {
                            pending = true
                            scope.launch {
                                try {
                                    require(authorise())
                                    packs =
                                        withContext(Dispatchers.IO) {
                                            CartlinkPackStore.install(context, raw, grants, old?.version)
                                            CartlinkPackStore.list(context)
                                        }
                                    val assigned =
                                        if (assign) {
                                            withContext(Dispatchers.IO) {
                                                selectedGames.count { game ->
                                                    runCatching {
                                                        assignCreatedCompanion(
                                                            context,
                                                            game,
                                                            next.id,
                                                        )
                                                    }.getOrDefault(false)
                                                }
                                            }
                                        } else {
                                            0
                                        }
                                    reviewedPack = null
                                    installed(next.name)
                                    if (assign) {
                                        generation++
                                        message =
                                            if (assigned == selectedGames.size) {
                                                "${next.name} installed and assigned to $assigned cartridge(s)."
                                            } else {
                                                "Check access · $assigned of ${selectedGames.size} assigned."
                                            }
                                    }
                                } catch (
                                    e: Exception,
                                ) {
                                    message = e.message ?: "Installation failed"
                                } finally {
                                    pending = false
                                }
                            }
                        }) { Text(if (old == null)"Approve and install pack" else "Approve replacement") }
                        if (creatorInput == raw) {
                            OutlinedButton(
                                enabled = !pending,
                                onClick = { page = LinkPage.CREATOR },
                            ) { Text("Continue editing") }
                        }
                        OutlinedButton(enabled = !pending, onClick = {
                            if (creatorInput == raw) page = LinkPage.CREATOR
                            reviewedPack = null
                            if (creatorInput != raw) creatorInput = null
                        }) { Text("Cancel pack") }
                    }
                }
                if (page == LinkPage.INSTALLED) {
                    for (pack in packs.filter { target == null || it.id == target }) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(pack.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${pack.version} · ${pack.records.size} records · ${pack.license}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        enabled = !pending,
                                        onClick = { fromPack(pack, true) },
                                    ) { Text("Edit") }
                                    OutlinedButton(
                                        enabled = !pending,
                                        onClick = { fromPack(pack, false) },
                                    ) { Text("Export") }
                                }
                                Text(
                                    if (pack.revision.isEmpty()) {
                                        "Legacy packs require a new ID when saving an edit."
                                    } else {
                                        "Change the version before replacing this pack."
                                    },
                                )
                                var approved by remember(pack) { mutableStateOf(pack.approved) }
                                InstrumentChoices(pack.instruments, approved) { approved = it }
                                if (approved != pack.approved) {
                                    Button(enabled = !pending, onClick = {
                                        scope.launch {
                                            if (authorise() && CartlinkPackStore.allowed(context)) {
                                                PublicTools.grant(context, pack.id, pack.instruments, approved)
                                                packs = CartlinkPackStore.list(context)
                                                message = "Permissions updated. Reopen CARTLINK."
                                            }
                                        }
                                    }) { Text("Apply permissions") }
                                }
                                OutlinedButton(enabled = !pending, onClick = {
                                    scope.launch {
                                        val prior =
                                            withContext(Dispatchers.IO) {
                                                CartlinkPackStore.previous(context, pack.id)
                                            }
                                        if (prior == null) {
                                            message = "No previous version"
                                        } else {
                                            page = LinkPage.DATA
                                            reviewedPack = prior to CartlinkPackStore.parse(prior)
                                        }
                                    }
                                }) { Text("Review previous version") }
                                RemoveCompanion(pack.name, "Remove pack", !pending) {
                                    pending = true
                                    scope.launch {
                                        try {
                                            if (authorise()) {
                                                withContext(
                                                    Dispatchers.IO,
                                                ) { CartlinkPackStore.remove(context, pack.id) }
                                                packs = CartlinkPackStore.list(context)
                                                navigate(LinkPage.HOME)
                                                message = "Removed ${pack.name}."
                                            } else {
                                                message = "Approval required"
                                            }
                                        } finally {
                                            pending = false
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun assignCreatedCompanion(
    context: android.content.Context,
    game: Game,
    id: String,
): Boolean {
    if (!activeProfileMayUseCompanion(context) || !CartlinkPackStore.allowed(context))return false
    val prefs = CartlinkPreferencesStore.load(context, game)
    if (prefs.assignedCompanionId != id) {
        CartlinkPreferencesStore.save(context, game, prefs.withAssignedCompanion(id))
    }
    return CartlinkPreferencesStore.load(context, game).assignedCompanionId == id
}

@Composable
private fun InstrumentChoices(
    declared: Set<String>,
    approved: Set<String>,
    change: (Set<String>) -> Unit,
) {
    if (declared.isEmpty())return
    Text("Native instruments · approve every item in a panel to run it")
    declared.sorted().forEach { type ->
        val granted = type in approved
        OutlinedButton(onClick = { change(if (granted)approved - type else approved + type) }) {
            Text((if (granted)"✓ Approved · " else "Allow · ") + type)
        }
    }
}

@Composable
private fun LinkChoice(
    title: String,
    description: String,
    open: () -> Unit,
) {
    Surface(
        onClick = open,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text("›", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun CompanionTile(
    spec: CartlinkCompanionSpec,
    origin: String,
    games: String,
    assigned: List<Game>,
    modifier: Modifier,
    enabled: Boolean,
    open: () -> Unit,
    manage: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier, shape = MaterialTheme.shapes.large, color = colors.surfaceVariant) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(painterResource(spec.iconRes), null, Modifier.size(26.dp), tint = colors.primary)
                Text(origin, style = MaterialTheme.typography.labelSmall)
            }
            Text(spec.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                games,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                minLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            val status =
                when (assigned.size) {
                    0 -> "Choose cartridge"
                    1 -> "✓ " + assigned.first().displayName()
                    else -> assigned.size.toString() + " cartridges"
                }
            Text(
                status,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            Button(
                onClick = open,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Text("Open " + spec.displayName, style = MaterialTheme.typography.labelMedium)
            }
            if (manage != null) {
                androidx.compose.material3.TextButton(
                    onClick = manage,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Manage") }
            }
        }
    }
}

@Composable
private fun RemoveCompanion(
    name: String,
    label: String,
    enabled: Boolean,
    remove: () -> Unit,
) {
    var confirm by remember(name) { mutableStateOf(false) }
    OutlinedButton(enabled = enabled, onClick = { confirm = true }) { Text(label) }
    if (confirm) {
        com.swordfish.lemuroid.app.shared.input.AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Remove $name?") },
            text = { Text("This removes the installed companion, its permissions and any previous pack copy.") },
            confirmButton = {
                Button(enabled = enabled, onClick = {
                    confirm = false
                    remove()
                }) { Text("Remove") }
            },
            dismissButton = { OutlinedButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}
