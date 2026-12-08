package com.swordfish.lemuroid.app.mobile.feature.product

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.gemrating.GemCataloguePackage
import com.swordfish.lemuroid.app.gemrating.GemCuratedBatch
import com.swordfish.lemuroid.app.gemrating.GemCuratedPick
import com.swordfish.lemuroid.app.gemrating.GemCuratedSession
import com.swordfish.lemuroid.app.gemrating.GemDiscovery
import com.swordfish.lemuroid.app.gemrating.GemDiscoveryMode
import com.swordfish.lemuroid.app.gemrating.GemDiscoveryPreferences
import com.swordfish.lemuroid.app.gemrating.GemFeatureContributions
import com.swordfish.lemuroid.app.gemrating.GemLocalCorrections
import com.swordfish.lemuroid.app.gemrating.GemQualityOverlay
import com.swordfish.lemuroid.app.gemrating.GemRatingLocalStore
import com.swordfish.lemuroid.app.gemrating.GemRatingRecommender
import com.swordfish.lemuroid.app.gemrating.GemShelfPresentation
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeFront
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CatalogueCartridgeFront
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartridgeSystemLabel
import com.swordfish.lemuroid.app.shared.setup.SystemExclusionState
import com.swordfish.lemuroid.app.shared.setup.SystemExclusionStore
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Offline curated GEM discovery (Stage 3C.01):
 * - Three curated games at a time with prominent Reroll rotation
 * - Differentiated pools for GEM Picks, Shelf Finds, Hidden Gems, and DeckFit
 * - Clean non-clipped mode controls, honest evidence framing, and direct Game Intelligence access
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GemFinderScreen(
    catalogue: GemCataloguePackage.Loaded,
    games: List<Game>,
    modifier: Modifier = Modifier,
    onOpenCartridge: (Game) -> Unit = {},
    onPlayPick: ((Game, Boolean) -> Unit)? = null,
    onInspectRelease: (String) -> Unit = {},
    onIdentifyCartridge: (Game) -> Unit = {},
    initialMode: GemDiscoveryMode = GemDiscoveryMode.GEM_PICKS,
    juniorAllowedCartridgeIds: Set<String>? = null,
) {
    val context = LocalContext.current.applicationContext
    val coroutineScope = rememberCoroutineScope()
    val ratingRevision = GemShelfPresentation.revision.collectAsState().value
    val exclusionState =
        remember(context) { SystemExclusionStore.open(context).observe() }
            .collectAsState(initial = SystemExclusionState())
            .value
    var input by remember(catalogue, games, ratingRevision) { mutableStateOf<GemDiscovery.Input?>(null) }
    var installedByRelease by remember(catalogue, games) { mutableStateOf(emptyMap<String, Game>()) }
    var preferences by remember { mutableStateOf<GemDiscoveryPreferences?>(null) }
    var failed by remember(catalogue, games) { mutableStateOf(false) }
    var mode by remember { mutableStateOf(initialMode) }
    var share by remember { mutableStateOf(30) }
    val freshnessStore =
        remember(context) {
            com.swordfish.lemuroid.app.gemrating.GemDiscoveryFreshnessStore.open(context)
        }
    val session =
        remember(catalogue, games, ratingRevision, freshnessStore) {
            GemCuratedSession(
                sessionSeed = freshnessStore.nextSessionSeed(),
                initialRecentlyShown = freshnessStore.allRecentlyShown(),
            )
        }
    var currentPool by remember { mutableStateOf<List<GemCuratedPick>>(emptyList()) }
    var batch by remember { mutableStateOf<GemCuratedBatch?>(null) }
    var surprising by remember { mutableStateOf(false) }
    var changingShare by remember { mutableStateOf(false) }
    var showPreferences by remember { mutableStateOf(false) }
    var surprise by remember { mutableStateOf<GemCuratedPick?>(null) }
    var message by remember { mutableStateOf("") }

    fun changeShare(value: Int) {
        val prefs = preferences ?: return
        if (changingShare || surprising) return
        changingShare = true
        coroutineScope.launch {
            val saved = withContext(Dispatchers.IO) { prefs.saveWildcardPercent(value) }
            if (saved) share = value else message = "Wildcard preference could not be saved."
            changingShare = false
        }
    }

    LaunchedEffect(catalogue, games, ratingRevision) {
        val result =
            withContext(Dispatchers.IO) {
                runCatching {
                    val store = GemRatingLocalStore.open(context)
                    val prefs = GemDiscoveryPreferences(context, store.session)
                    val records = store.repository.snapshot(store.session).records
                    val corrections = GemLocalCorrections(context)
                    val ids = (games.map { it.cartridgeId } + records.map { it.cartridgeId }).distinct()
                    val links = ids.mapNotNull { id -> corrections.read(id)?.let { id to it } }.toMap()
                    val shelf = games.map { GemDiscovery.ShelfEntry(it.cartridgeId, it.systemId, it.title) }
                    val contributions =
                        context.assets.open("gem/features/v1.json").use {
                            GemFeatureContributions.load(it, catalogue.manifest.releases)
                        }
                    val prepared =
                        GemDiscovery.prepare(
                            catalogue.manifest.releases,
                            records,
                            links,
                            shelf,
                            contributions.accepted,
                            GemQualityOverlay.load(context, catalogue),
                        )
                    val installed =
                        games.mapNotNull { game ->
                            links[game.cartridgeId]?.takeIf {
                                it in prepared.ownedIds && catalogue.index.find(it)?.systemId == game.systemId
                            }?.let { it to game }
                        }.groupBy({ it.first }, { it.second }).mapNotNull { (id, matches) ->
                            matches.singleOrNull()?.let { id to it }
                        }.toMap()
                    Triple(prepared, prefs to prefs.wildcardPercent(), installed)
                }
            }
        result.onSuccess {
            input = it.first
            preferences = it.second.first
            installedByRelease = it.third
            share = it.second.second
        }.onFailure { failed = true }
    }

    LaunchedEffect(input, mode, share, exclusionState.excluded, juniorAllowedCartridgeIds) {
        val data = input ?: return@LaunchedEffect
        batch = null
        surprise = null
        message = ""
        val result =
            withContext(Dispatchers.Default) {
                runCatching {
                    val pool =
                        GemCuratedSession.buildPool(
                            mode = mode,
                            input = data,
                            shelfGames = games,
                            installedByRelease = installedByRelease,
                            wildcardPercent = share,
                            excludedSystems = exclusionState.excluded,
                            juniorAllowedCartridgeIds = juniorAllowedCartridgeIds,
                        )
                    val drawn = session.draw(mode, pool)
                    freshnessStore.recordShown(mode, drawn.picks.map { it.workKey })
                    pool to drawn
                }
            }
        result.onSuccess { (pool, drawn) ->
            currentPool = pool
            batch = drawn
        }.onFailure { failed = true }
    }

    val data = input
    val currentBatch = batch
    LazyColumn(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "gemfinder-header") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.cartdeck_feature_gemfinder),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                    )
                    Text("GemFinder", style = MaterialTheme.typography.titleLarge)
                }

                // Clean wrapping mode selector so tabs never clip across narrow portraits or compact landscape.
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (entry in GemDiscoveryMode.entries) {
                        val isSelected = mode == entry
                        FilterChip(
                            selected = isSelected,
                            onClick = { mode = entry },
                            enabled = !surprising,
                            modifier = Modifier.gemFocusTarget(),
                            colors =
                                androidx.compose.material3.FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                                ),
                            border =
                                androidx.compose.material3.FilterChipDefaults.filterChipBorder(
                                    enabled = !surprising,
                                    selected = isSelected,
                                    selectedBorderColor = MaterialTheme.colorScheme.primary,
                                    selectedBorderWidth = 1.5.dp,
                                ),
                            label = { Text(entry.label, maxLines = 1, softWrap = false) },
                        )
                    }
                }

                if (failed) {
                    Text(
                        "Discovery unavailable. Existing ratings are retained.",
                        color = MaterialTheme.colorScheme.error,
                    )
                } else if (data == null || currentBatch == null) {
                    Text("Preparing three curated picks…", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(
                        when {
                            mode == GemDiscoveryMode.GEM_PICKS && data.ratings.isEmpty() ->
                                "Three fresh picks from across the catalogue. " +
                                    "Rate games to personalise your taste profile."
                            mode == GemDiscoveryMode.GEM_PICKS && data.ratings.size < 3 ->
                                "Three picks shaped by your early ratings and catalogue exploration."
                            else -> mode.subtitle
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )

                    // Prominent Reroll control with clean discovery phrasing (no database pool counters)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    val discoveryHeading =
                                        if (currentBatch.totalEligible == 0) {
                                            "No eligible games in ${mode.label}"
                                        } else {
                                            "Curated picks in ${mode.label}"
                                        }
                                    Text(
                                        discoveryHeading,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    val discoveryNote =
                                        when {
                                            currentBatch.totalEligible <= currentBatch.picks.size &&
                                                currentBatch.totalEligible > 0 ->
                                                "All eligible picks in this view are shown."
                                            currentBatch.cycleReset ->
                                                "Starting a fresh pass across ${mode.label}."
                                            else ->
                                                "Tap Reroll for three fresh discoveries."
                                        }
                                    Text(
                                        discoveryNote,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Button(
                                    onClick = {
                                        if (currentPool.isNotEmpty()) {
                                            surprise = null
                                            message = ""
                                            val next = session.draw(mode, currentPool)
                                            freshnessStore.recordShown(mode, next.picks.map { it.workKey })
                                            batch = next
                                        }
                                    },
                                    enabled = !surprising && currentBatch.totalEligible > currentBatch.picks.size,
                                    modifier = Modifier.gemFocusTarget(),
                                ) {
                                    Text("Reroll")
                                }
                            }

                            if (data.ratings.isNotEmpty()) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    TextButton(onClick = { showPreferences = !showPreferences }) {
                                        Text("Discovery preferences")
                                    }
                                    TextButton(
                                        onClick = {
                                            val prefs = preferences ?: return@TextButton
                                            val scope =
                                                when (mode) {
                                                    GemDiscoveryMode.SHELF_FINDS -> GemDiscovery.Scope.MY_SHELF
                                                    GemDiscoveryMode.HIDDEN_GEMS -> GemDiscovery.Scope.DISCOVER
                                                    else -> GemDiscovery.Scope.FOR_YOU
                                                }
                                            val candidates =
                                                data.candidates(scope).filterTo(mutableSetOf()) { id ->
                                                    val plat =
                                                        data.catalogue.firstOrNull { it.releaseId == id }?.platform
                                                    plat != null && plat !in exclusionState.excluded
                                                }
                                            surprising = true
                                            surprise = null
                                            message = ""
                                            coroutineScope.launch {
                                                val result =
                                                    runCatching {
                                                        val recent =
                                                            withContext(Dispatchers.IO) { prefs.recentIds().toSet() }
                                                        val pick =
                                                            withContext(Dispatchers.Default) {
                                                                GemRatingRecommender.surprise(
                                                                    data.catalogue,
                                                                    data.ratings,
                                                                    recent,
                                                                    candidates,
                                                                )
                                                            }
                                                        if (pick != null) {
                                                            withContext(Dispatchers.IO) {
                                                                check(prefs.rememberSurprise(pick.game.releaseId))
                                                            }
                                                        }
                                                        pick
                                                    }
                                                result.onSuccess { rec ->
                                                    surprise =
                                                        rec?.let {
                                                            val owned = it.game.releaseId in data.ownedIds
                                                            GemCuratedPick(
                                                                id = it.game.releaseId,
                                                                workKey = it.game.verifiedWorkId ?: it.game.releaseId,
                                                                title = it.game.title,
                                                                platform = it.game.platform,
                                                                primaryGenre = it.game.primaryGenre,
                                                                owned = owned,
                                                                installedGame = installedByRelease[it.game.releaseId],
                                                                releaseId = it.game.releaseId,
                                                                conciseReason = it.reason,
                                                                deckFitText = "",
                                                                evidenceBadge = "Surprise Me · local ratings",
                                                                wildcard = true,
                                                            )
                                                        }
                                                    message = if (rec == null) "No fresh meaningful surprise." else ""
                                                }.onFailure { message = "Could not prepare a surprise." }
                                                surprising = false
                                            }
                                        },
                                        enabled = !surprising && !changingShare && preferences != null,
                                        modifier = Modifier.gemFocusTarget(),
                                    ) {
                                        Text("Surprise Me")
                                    }
                                }
                                if (showPreferences) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text("Wildcards · $share%", style = MaterialTheme.typography.bodySmall)
                                        OutlinedButton(
                                            onClick = { changeShare(share - 5) },
                                            enabled = share > 20 && !surprising && !changingShare,
                                            modifier = Modifier.gemFocusTarget(),
                                        ) { Text("Less") }
                                        OutlinedButton(
                                            onClick = { changeShare(share + 5) },
                                            enabled = share < 50 && !surprising && !changingShare,
                                            modifier = Modifier.gemFocusTarget(),
                                        ) { Text("More") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!failed && data != null && currentBatch != null) {
            if (message.isNotBlank()) {
                item(key = "gemfinder-message") {
                    Text(message, style = MaterialTheme.typography.bodySmall)
                }
            }

            surprise?.let { pick ->
                item(key = "gemfinder-surprise") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Surprise Me", style = MaterialTheme.typography.titleMedium)
                        GemCuratedPickCard(
                            pick = pick,
                            onOpenCartridge = onOpenCartridge,
                            onInspectRelease = onInspectRelease,
                            onIdentifyCartridge = onIdentifyCartridge,
                            onPlayPick = onPlayPick,
                        )
                    }
                }
            }

            if (currentBatch.picks.isEmpty()) {
                item(key = "gemfinder-empty") {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                when (mode) {
                                    GemDiscoveryMode.SHELF_FINDS ->
                                        "No cartridges on your shelf yet."
                                    GemDiscoveryMode.HIDDEN_GEMS ->
                                        "No unowned hidden gems available with current filters."
                                    GemDiscoveryMode.DECKFIT ->
                                        "No touchscreen-rated picks match current system settings."
                                    GemDiscoveryMode.GEM_PICKS ->
                                        "No picks available yet. Rate more games or review excluded systems."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            } else {
                items(
                    currentBatch.picks,
                    key = { "${currentBatch.mode.name}:${currentBatch.rollNumber}:${it.id}" },
                ) { pick ->
                    GemCuratedPickCard(
                        pick = pick,
                        onOpenCartridge = onOpenCartridge,
                        onInspectRelease = onInspectRelease,
                        onIdentifyCartridge = onIdentifyCartridge,
                        onPlayPick = onPlayPick,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GemCuratedPickCard(
    pick: GemCuratedPick,
    onOpenCartridge: (Game) -> Unit,
    onInspectRelease: (String) -> Unit,
    onIdentifyCartridge: (Game) -> Unit,
    onPlayPick: ((Game, Boolean) -> Unit)?,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (pick.installedGame != null) {
                CartridgeFront(
                    pick.installedGame,
                    modifier = Modifier.width(86.dp),
                    offline = true,
                    showWordmark = false,
                )
            } else {
                CatalogueCartridgeFront(pick.title, pick.platform, Modifier.width(86.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    pick.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    cartridgeSystemLabel(pick.platform) + " · " + pick.evidenceBadge,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    pick.conciseReason,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (pick.deckFitText.isNotBlank()) {
                    Text(
                        pick.deckFitText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (pick.installedGame != null) {
                    GemRatingRow(pick.installedGame, deckFit = false, compact = true)
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (pick.installedGame != null) {
                        if (onPlayPick != null) {
                            OutlinedButton(
                                onClick = { onPlayPick(pick.installedGame, pick.wildcard) },
                                modifier = Modifier.gemFocusTarget(),
                            ) {
                                Text("Play")
                            }
                        }
                        TextButton(
                            onClick = { onOpenCartridge(pick.installedGame) },
                            modifier = Modifier.gemFocusTarget(),
                        ) {
                            Text("Open cartridge")
                        }
                    }
                    TextButton(
                        onClick = {
                            val releaseId = pick.releaseId
                            val installed = pick.installedGame
                            when {
                                releaseId != null -> onInspectRelease(releaseId)
                                installed != null -> onIdentifyCartridge(installed)
                            }
                        },
                        modifier = Modifier.gemFocusTarget(),
                    ) {
                        Text("Game Intelligence")
                    }
                }
            }
        }
    }
}
