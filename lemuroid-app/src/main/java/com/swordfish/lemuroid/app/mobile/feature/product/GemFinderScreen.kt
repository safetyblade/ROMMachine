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
import androidx.compose.material3.FilterChipDefaults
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
import com.swordfish.lemuroid.app.gemrating.GemDiscoveryFreshnessStore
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
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import com.swordfish.lemuroid.app.shared.setup.SystemExclusionState
import com.swordfish.lemuroid.app.shared.setup.SystemExclusionStore
import com.swordfish.lemuroid.lib.library.NativeGameSystems
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Offline curated GEM discovery (Stage 3C.01 + Commission 003 A3/B5):
 * - Three curated cartridges as the visual centrepiece with compact mode switcher.
 * - Discovery Preferences tucked behind a dedicated header control.
 * - ALL catalogue indexing, O(1) platform lookups, ranking, Surprise Me, Reroll, and
 *   freshness/preferences disk persistence run strictly off the Android main thread with
 *   structured job cancellation so realistic 20,000+ catalogues remain instant and ANR-free.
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
    CartdeckSafeSaveTheme {
        Surface(
            modifier = modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            GemFinderScreenContent(
                catalogue = catalogue,
                games = games,
                modifier = Modifier.fillMaxWidth(),
                onOpenCartridge = onOpenCartridge,
                onPlayPick = onPlayPick,
                onInspectRelease = onInspectRelease,
                onIdentifyCartridge = onIdentifyCartridge,
                initialMode = initialMode,
                juniorAllowedCartridgeIds = juniorAllowedCartridgeIds,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GemFinderScreenContent(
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
    var platformByRelease by remember(catalogue) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var installedByRelease by remember(catalogue, games) { mutableStateOf(emptyMap<String, Game>()) }
    var preferences by remember { mutableStateOf<GemDiscoveryPreferences?>(null) }
    var freshnessStore by remember(context) { mutableStateOf<GemDiscoveryFreshnessStore?>(null) }
    var session by remember(catalogue, games, ratingRevision) { mutableStateOf<GemCuratedSession?>(null) }
    var failed by remember(catalogue, games) { mutableStateOf(false) }
    var mode by remember { mutableStateOf(initialMode) }
    var share by remember { mutableStateOf(30) }
    var currentPool by remember { mutableStateOf<List<GemCuratedPick>>(emptyList()) }
    var batch by remember { mutableStateOf<GemCuratedBatch?>(null) }
    var surprising by remember { mutableStateOf(false) }
    var rerolling by remember { mutableStateOf(false) }
    var changingShare by remember { mutableStateOf(false) }
    var showPreferences by remember { mutableStateOf(false) }
    var surprise by remember { mutableStateOf<GemCuratedPick?>(null) }
    var message by remember { mutableStateOf("") }

    // Structured cancellation handles so rapid clicks never stack competing jobs (A3)
    var surpriseJob by remember { mutableStateOf<Job?>(null) }
    var rerollJob by remember { mutableStateOf<Job?>(null) }
    var prefJob by remember { mutableStateOf<Job?>(null) }

    fun changeShare(value: Int) {
        val prefs = preferences ?: return
        val clamped = value.coerceIn(20, 50)
        prefJob?.cancel()
        changingShare = true
        prefJob =
            coroutineScope.launch {
                try {
                    val saved = withContext(Dispatchers.IO) { prefs.saveWildcardPercent(clamped) }
                    if (saved) {
                        share = clamped
                        message = ""
                    } else {
                        message = "Wildcard preference could not be saved."
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } finally {
                    changingShare = false
                }
            }
    }

    fun triggerReroll() {
        val activeSession = session ?: return
        val pool = currentPool
        if (pool.isEmpty()) return
        rerollJob?.cancel()
        rerolling = true
        surprise = null
        message = ""
        rerollJob =
            coroutineScope.launch {
                try {
                    val next =
                        withContext(Dispatchers.Default) {
                            activeSession.draw(mode, pool)
                        }
                    val store = freshnessStore
                    if (store != null) {
                        withContext(Dispatchers.IO) {
                            runCatching { store.recordShown(mode, next.picks.map { it.workKey }) }
                        }
                    }
                    batch = next
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } finally {
                    rerolling = false
                }
            }
    }

    fun triggerSurpriseMe() {
        val data = input ?: return
        val prefs = preferences
        val currentMode = mode
        val excluded = exclusionState.excluded + NativeGameSystems.SUSPENDED
        val platformMap = platformByRelease
        val installedMap = installedByRelease
        val activeSession = session
        val poolSnapshot = currentPool

        surpriseJob?.cancel()
        surprising = true
        surprise = null
        message = ""
        surpriseJob =
            coroutineScope.launch {
                try {
                    val pick =
                        withContext(Dispatchers.Default) {
                            val scope =
                                when (currentMode) {
                                    GemDiscoveryMode.SHELF_FINDS -> GemDiscovery.Scope.MY_SHELF
                                    GemDiscoveryMode.HIDDEN_GEMS -> GemDiscovery.Scope.DISCOVER
                                    else -> GemDiscovery.Scope.FOR_YOU
                                }
                            val ratedPick =
                                if (data.ratings.isNotEmpty() && prefs != null) {
                                    // O(1) lookup via pre-indexed platformMap instead of O(N^2) linear scan!
                                    val candidates =
                                        data.candidates(scope).filterTo(HashSet()) { id ->
                                            val plat = platformMap[id]
                                            plat != null && plat !in excluded
                                        }
                                    val recent =
                                        withContext(Dispatchers.IO) {
                                            runCatching { prefs.recentIds().toSet() }.getOrDefault(emptySet())
                                        }
                                    val rec =
                                        GemRatingRecommender.surprise(
                                            data.catalogue,
                                            data.ratings,
                                            recent,
                                            candidates,
                                        )
                                    if (rec != null) {
                                        withContext(Dispatchers.IO) {
                                            runCatching { prefs.rememberSurprise(rec.game.releaseId) }
                                        }
                                        val owned = rec.game.releaseId in data.ownedIds
                                        GemCuratedPick(
                                            id = rec.game.releaseId,
                                            workKey = rec.game.verifiedWorkId ?: rec.game.releaseId,
                                            title = rec.game.title,
                                            platform = rec.game.platform,
                                            primaryGenre = rec.game.primaryGenre,
                                            owned = owned,
                                            installedGame = installedMap[rec.game.releaseId],
                                            releaseId = rec.game.releaseId,
                                            conciseReason = rec.reason,
                                            deckFitText = "",
                                            evidenceBadge = "Surprise Me · taste bridge",
                                            wildcard = true,
                                        )
                                    } else {
                                        null
                                    }
                                } else {
                                    null
                                }
                            // Truthful catalogue fallback when unrated or when taste bridge has no fresh match
                            ratedPick
                                ?: activeSession?.draw(currentMode, poolSnapshot)?.picks?.firstOrNull()?.copy(
                                    evidenceBadge = "Surprise Me · catalogue pick",
                                    wildcard = true,
                                )
                        }
                    if (pick != null) {
                        surprise = pick
                        val store = freshnessStore
                        if (store != null) {
                            withContext(Dispatchers.IO) {
                                runCatching { store.recordShown(currentMode, listOf(pick.workKey)) }
                            }
                        }
                    } else {
                        message = "No fresh surprise available for current console filters."
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    message = "Could not prepare a surprise."
                } finally {
                    surprising = false
                }
            }
    }

    // Load catalogue, preferences, freshness history, and O(1) platform index completely off-main
    var retry by remember { mutableStateOf(0) }
    LaunchedEffect(catalogue, games, ratingRevision, retry) {
        failed = false
        val timeout =
            launch {
                kotlinx.coroutines.delay(15000)
                if (input == null) failed = true
            }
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
                            catalogue.manifest.releases.filter { NativeGameSystems.active(it.systemId) },
                            records,
                            links,
                            shelf,
                            contributions.accepted,
                            GemQualityOverlay.load(context, catalogue),
                        )
                    val platformIndex =
                        HashMap<String, String>(prepared.catalogue.size).apply {
                            prepared.catalogue.forEach { put(it.releaseId, it.platform) }
                        }
                    val installed =
                        games.mapNotNull { game ->
                            links[game.cartridgeId]?.takeIf {
                                it in prepared.ownedIds && catalogue.index.find(it)?.systemId == game.systemId
                            }?.let { it to game }
                        }.groupBy({ it.first }, { it.second }).mapNotNull { (id, matches) ->
                            matches.singleOrNull()?.let { id to it }
                        }.toMap()
                    val fresh = GemDiscoveryFreshnessStore.open(context)
                    val curatedSession =
                        GemCuratedSession(
                            sessionSeed = fresh.nextSessionSeed(),
                            initialRecentlyShown = fresh.allRecentlyShown(),
                        )
                    LoadedGemState(
                        input = prepared,
                        platformIndex = platformIndex,
                        preferences = prefs,
                        wildcardPercent = prefs.wildcardPercent(),
                        installedByRelease = installed,
                        freshnessStore = fresh,
                        session = curatedSession,
                    )
                }
            }
        timeout.cancel()
        result.onSuccess { loaded ->
            failed = false
            input = loaded.input
            platformByRelease = loaded.platformIndex
            preferences = loaded.preferences
            installedByRelease = loaded.installedByRelease
            share = loaded.wildcardPercent
            freshnessStore = loaded.freshnessStore
            session = loaded.session
        }.onFailure { failed = true }
    }

    LaunchedEffect(input, session, mode, share, exclusionState.excluded, juniorAllowedCartridgeIds) {
        val data = input ?: return@LaunchedEffect
        val activeSession = session ?: return@LaunchedEffect
        surpriseJob?.cancel()
        rerollJob?.cancel()
        surprising = false
        rerolling = false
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
                            excludedSystems = exclusionState.excluded + NativeGameSystems.SUSPENDED,
                            juniorAllowedCartridgeIds = juniorAllowedCartridgeIds,
                        )
                    val drawn = activeSession.draw(mode, pool)
                    pool to drawn
                }
            }
        result.onSuccess { (pool, drawn) ->
            val store = freshnessStore
            if (store != null) {
                withContext(Dispatchers.IO) {
                    runCatching { store.recordShown(mode, drawn.picks.map { it.workKey }) }
                }
            }
            currentPool = pool
            batch = drawn
        }.onFailure { failed = true }
    }

    if (showPreferences) {
        AlertDialog(
            onDismissRequest = { showPreferences = false },
            title = { Text("Discovery preferences") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Adjust how often GEM mixes unexpected wildcard discoveries into your curated picks.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Wildcard mix", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    "$share% exploratory picks",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { changeShare(share - 5) },
                                    enabled = share > 20 && !changingShare && preferences != null,
                                ) { Text("Less") }
                                OutlinedButton(
                                    onClick = { changeShare(share + 5) },
                                    enabled = share < 50 && !changingShare && preferences != null,
                                ) { Text("More") }
                            }
                        }
                    }
                    if (input?.ratings.isNullOrEmpty()) {
                        Text(
                            "Rate games on your shelf to personalise recommendations further.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPreferences = false }) { Text("Done") }
            },
        )
    }

    val data = input
    val currentBatch = batch
    LazyColumn(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "gemfinder-compact-header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.cartdeck_feature_gemfinder),
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                        Text("GemFinder", style = MaterialTheme.typography.titleLarge)
                    }
                    TextButton(
                        onClick = { showPreferences = true },
                        enabled = preferences != null,
                    ) {
                        Text("Discovery preferences")
                    }
                }

                // Compact mode chips so the three curated cartridges sit immediately above the fold (B5)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (entry in GemDiscoveryMode.entries) {
                        val isSelected = mode == entry
                        FilterChip(
                            selected = isSelected,
                            onClick = { mode = entry },
                            enabled = !surprising && !rerolling,
                            modifier = Modifier.gemFocusTarget(),
                            colors =
                                FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                                ),
                            border =
                                FilterChipDefaults.filterChipBorder(
                                    enabled = !surprising && !rerolling,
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
                    androidx.compose.material3.TextButton(onClick = { retry++ }) { Text("Try again") }
                } else if (data == null || currentBatch == null) {
                    Text("Preparing three curated picks…", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(
                        text =
                            if (currentBatch.totalEligible == 0) {
                                "No eligible games in ${mode.label}"
                            } else {
                                "Curated picks in ${mode.label}"
                            },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = ::triggerReroll,
                            enabled =
                                !surprising && !rerolling && currentBatch.totalEligible > currentBatch.picks.size,
                            modifier = Modifier.weight(1f).gemFocusTarget(),
                        ) {
                            Text(if (rerolling) "Refreshing…" else "Reroll")
                        }
                        OutlinedButton(
                            onClick = ::triggerSurpriseMe,
                            enabled = !surprising && !rerolling,
                            modifier = Modifier.weight(1f).gemFocusTarget(),
                        ) {
                            Text(if (surprising) "Finding…" else "Surprise Me")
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
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Surprise Me",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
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

private data class LoadedGemState(
    val input: GemDiscovery.Input,
    val platformIndex: Map<String, String>,
    val preferences: GemDiscoveryPreferences,
    val wildcardPercent: Int,
    val installedByRelease: Map<String, Game>,
    val freshnessStore: GemDiscoveryFreshnessStore,
    val session: GemCuratedSession,
)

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
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (pick.installedGame != null) {
                CartridgeFront(
                    pick.installedGame,
                    modifier = Modifier.width(94.dp),
                    offline = true,
                    showWordmark = false,
                )
            } else {
                CatalogueCartridgeFront(pick.title, pick.platform, Modifier.width(94.dp))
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
                    maxLines = 2,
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
