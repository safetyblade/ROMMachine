package com.swordfish.lemuroid.app.mobile.feature.main

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.webkit.WebMessage
import android.webkit.WebMessagePort
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.shared.game.CompanionObservation
import com.swordfish.lemuroid.app.shared.profile.ProfileKind
import com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.delay
import java.io.File
import java.util.UUID

internal const val PIN_TITLE = "cartlink.title"
internal const val PIN_BODY = "cartlink.body"
internal const val PIN_REF_JSON = "cartlink.ref.json"
internal const val CONSULT = "cartlink.consult"
internal const val CONSULT_SELECT = "cartlink.consult.select"

private fun policy(context: Context) = File(context.filesDir, "cartdeck/cartlink.disabled")

private fun juniorPolicy(context: Context) = File(context.filesDir, "cartdeck/cartlink.junior.enabled")

internal fun companionEnabled(context: Context) = !policy(context).exists()

internal fun setCompanionEnabled(
    context: Context,
    enabled: Boolean,
) {
    val file = policy(context)
    file.parentFile?.mkdirs()
    if (enabled) file.delete() else file.createNewFile()
}

internal fun juniorCompanionAllowed(context: Context) = juniorPolicy(context).exists()

internal fun setJuniorCompanionAllowed(
    context: Context,
    allowed: Boolean,
) {
    val file = juniorPolicy(context)
    file.parentFile?.mkdirs()
    if (allowed) file.createNewFile() else file.delete()
}

internal fun activeProfileMayUseCompanion(context: Context): Boolean {
    if (!companionEnabled(context)) return false
    val kind = ProfileRuntimeResolver.activeIdentity(context).kind
    return kind != ProfileKind.JUNIOR || juniorCompanionAllowed(context)
}

internal fun settings(
    context: Context,
    game: Game,
) = File(
    context.filesDir,
    "cartdeck/companions/" +
        UUID.nameUUIDFromBytes(
            (ProfileRuntimeResolver.activeIdentity(context).profileId + ":" + game.cartridgeId).toByteArray(),
        ),
)

internal fun legacyGeneration(
    context: Context,
    game: Game,
): Int? =
    runCatching {
        settings(context, game).readText().trim().toInt().takeIf { it in 1..9 }
    }.getOrNull()

internal fun generation(
    context: Context,
    game: Game,
): Int? =
    CartlinkPreferencesStore.load(context, game)
        .setting(CartlinkRegistry.POKEDECK_ID, "generation")
        ?.toIntOrNull()
        ?.takeIf { it in 1..9 }
        ?: legacyGeneration(context, game)

/** Only an exact recognised title is treated as a known edition; hacks stay unverified. */
internal fun inferredPokemonEdition(game: Game): String? {
    val title =
        game.displayName().lowercase()
            .replace("pokémon", "pokemon")
            .replace(Regex("\\s*\\((usa|europe|japan|world|australia|en|english)\\)\\s*$"), "")
            .trim().removeSuffix(" version").trim()
    val editions =
        mapOf(
            "pokemon red" to "red-blue", "pokemon blue" to "red-blue", "pokemon yellow" to "yellow",
            "pokemon gold" to "gold-silver", "pokemon silver" to "gold-silver", "pokemon crystal" to "crystal",
            "pokemon ruby" to "ruby-sapphire", "pokemon sapphire" to "ruby-sapphire", "pokemon emerald" to "emerald",
            "pokemon firered" to "firered-leafgreen", "pokemon fire red" to "firered-leafgreen",
            "pokemon leafgreen" to "firered-leafgreen", "pokemon leaf green" to "firered-leafgreen",
            "pokemon diamond" to "diamond-pearl", "pokemon pearl" to "diamond-pearl", "pokemon platinum" to "platinum",
            "pokemon heartgold" to "heartgold-soulsilver", "pokemon soulsilver" to "heartgold-soulsilver",
            "pokemon black" to "black-white", "pokemon white" to "black-white",
            "pokemon black 2" to "black-2-white-2", "pokemon white 2" to "black-2-white-2",
            "pokemon x" to "x-y", "pokemon y" to "x-y", "pokemon omega ruby" to "omega-ruby-alpha-sapphire",
            "pokemon alpha sapphire" to "omega-ruby-alpha-sapphire",
            "pokemon sun" to "sun-moon",
            "pokemon moon" to "sun-moon",
            "pokemon ultra sun" to "ultra-sun-ultra-moon", "pokemon ultra moon" to "ultra-sun-ultra-moon",
        )
    return editions[title]
}

internal fun pokemonVersion(game: Game): String? {
    if (inferredPokemonEdition(game) == null) return null
    return game.displayName().lowercase().substringBefore("(").trim().removeSuffix(" version")
        .substringAfter(" ").replace(" ", "").replace("black2", "black-2").replace("white2", "white-2")
        .replace("omegaruby", "omega-ruby").replace("alphasapphire", "alpha-sapphire")
        .replace("ultrasun", "ultra-sun").replace("ultramoon", "ultra-moon")
}

internal fun inferredGeneration(game: Game): Int? {
    val text = "${game.displayName()} ${game.title} ${game.fileName}".lowercase()
    return when {
        Regex("\\b(sun|moon|ultra sun|ultra moon)\\b").containsMatchIn(text) -> 7
        Regex("\\b(omega ruby|alpha sapphire|pokemon x|pokemon y|pokémon x|pokémon y)\\b").containsMatchIn(text) -> 6
        Regex("\\b(black 2|white 2|black|white)\\b").containsMatchIn(text) && game.systemId == "nds" -> 5
        Regex("\\b(diamond|pearl|platinum|heartgold|soulsilver)\\b").containsMatchIn(text) -> 4
        Regex("\\b(ruby|sapphire|emerald|firered|leafgreen|fire red|leaf green)\\b").containsMatchIn(text) -> 3
        Regex("\\b(gold|silver|crystal)\\b").containsMatchIn(text) && game.systemId in setOf("gb", "gbc") -> 2
        Regex("\\b(red|blue|yellow|green)\\b").containsMatchIn(text) && game.systemId in setOf("gb", "gbc") -> 1
        else -> null
    }
}

/**
 * Universal CARTLINK availability: governed strictly by Android API level and profile permissions,
 * never gated on game title matching. Title matching recommends companions without auto-activating.
 */
internal fun eligible(
    context: Context,
    @Suppress("UNUSED_PARAMETER") game: Game,
): Boolean = Build.VERSION.SDK_INT >= 24 && activeProfileMayUseCompanion(context)

internal typealias ReferenceCard = CartlinkReference

internal fun parseCard(
    raw: String,
    nonce: String,
): CartlinkReference? = CartlinkProtocol.parseMessage(raw, nonce, CartlinkRegistry.defaultCompanion())

internal fun isNetworkLikelyAvailable(context: Context): Boolean =
    runCatching {
        val cm =
            context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return@runCatching true
        val active = cm.activeNetwork ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(active) ?: return@runCatching false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(true)

/**
 * Cartridge management & detail CARTLINK configuration entry point.
 * Reflects explicit opt-in: unassigned cartridges clearly indicate no active companion.
 */
@Composable
internal fun CartridgeCompanion(game: Game) {
    val context = LocalContext.current
    if (!eligible(context, game)) return
    var prefs by remember(game.cartridgeId) { mutableStateOf(CartlinkPreferencesStore.load(context, game)) }
    var expanded by remember { mutableStateOf(false) }
    val assignedSpec = CartlinkRegistry.installedById(context, prefs.assignedCompanionId)
    val recommended =
        CartlinkRegistry.installedRecommendations(context, game).firstOrNull {
            it.second.kind == CartlinkMatchKind.RECOMMENDED
        }
    val gen = prefs.setting(CartlinkRegistry.POKEDECK_ID, "generation")?.toIntOrNull() ?: 0
    val ruleset = prefs.setting(CartlinkRegistry.POKEDECK_ID, "ruleset") ?: "standard"
    val rulesetLabel = ruleset.replaceFirstChar { it.uppercase() }
    val summary =
        when {
            assignedSpec?.id == CartlinkRegistry.POKEDECK_ID && gen > 0 ->
                "${assignedSpec.displayName} · Gen $gen · $rulesetLabel"
            assignedSpec != null -> "${assignedSpec.displayName} · Active"
            recommended != null -> "Off · ${recommended.first.displayName} suggested"
            else -> "No companion assigned"
        }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.cartdeck_brand_cartlink),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(8.dp))
            Text(
                "CARTLINK · $summary",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (expanded) {
            CartlinkCompanionSelector(
                game = game,
                prefs = prefs,
                onPrefsChanged = { updated ->
                    prefs = updated
                    CartlinkPreferencesStore.save(context, game, updated)
                },
                onOpenCompanion = null,
            )
        }
    }
}

/**
 * Shared companion selector and per-cartridge assignment/settings UI.
 * Enforces explicit opt-in: recommendations suggest relevant companions without activating them.
 */
@Composable
internal fun CartlinkCompanionSelector(
    game: Game,
    prefs: CartlinkCartridgePrefs,
    onPrefsChanged: (CartlinkCartridgePrefs) -> Unit,
    onOpenCompanion: ((CartlinkCompanionSpec) -> Unit)?,
    hasPinnedReference: Boolean = false,
    onUnlockReference: (() -> Unit)? = null,
    onUnpinReference: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val junior = ProfileRuntimeResolver.activeIdentity(context).kind == ProfileKind.JUNIOR
    val recommendations =
        remember(game.cartridgeId, game.title, game.customName, junior) {
            CartlinkRegistry.installedRecommendations(context, game).filter { (spec, _) ->
                !junior || spec.juniorAllowed
            }
        }
    val assignedId = prefs.assignedCompanionId
    val selectedGen = prefs.setting(CartlinkRegistry.POKEDECK_ID, "generation")?.toIntOrNull() ?: 0
    val selectedRuleset = prefs.setting(CartlinkRegistry.POKEDECK_ID, "ruleset") ?: "standard"

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    painter = painterResource(R.drawable.cartdeck_brand_cartlink),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        "CARTLINK companions",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (assignedId == null) {
                            "No companion is active for ${game.displayName()}. Choose one below to turn it on."
                        } else {
                            "Manage companion settings and shortcut visibility for ${game.displayName()}."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (assignedId != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "In-game shortcut",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "Show the quick CARTLINK button during gameplay",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = prefs.effectiveShortcutVisible,
                        onCheckedChange = { visible ->
                            onPrefsChanged(prefs.copy(shortcutVisible = visible))
                        },
                    )
                }
                if (hasPinnedReference && (onUnlockReference != null || onUnpinReference != null)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (onUnlockReference != null) {
                            OutlinedButton(
                                onClick = onUnlockReference,
                                modifier = Modifier.heightIn(min = 40.dp),
                            ) { Text("Show pinned card", maxLines = 1, softWrap = false) }
                        }
                        if (onUnpinReference != null) {
                            TextButton(
                                onClick = onUnpinReference,
                                modifier = Modifier.heightIn(min = 40.dp),
                            ) { Text("Unpin", maxLines = 1, softWrap = false) }
                        }
                    }
                }
                HorizontalDivider()
            }

            recommendations.forEach { (spec, rec) ->
                val isAssigned = assignedId == spec.id
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border =
                        BorderStroke(
                            if (isAssigned) 2.dp else 1.dp,
                            if (isAssigned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        ),
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                painter = painterResource(spec.iconRes),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    spec.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    when {
                                        isAssigned -> "Assigned · Active"
                                        rec.kind == CartlinkMatchKind.RECOMMENDED -> "${rec.reason} · Not active"
                                        else -> rec.reason
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color =
                                        if (isAssigned || rec.kind == CartlinkMatchKind.RECOMMENDED) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                )
                            }
                            if (onOpenCompanion != null) {
                                Button(
                                    onClick = {
                                        if (!isAssigned) {
                                            onPrefsChanged(prefs.withAssignedCompanion(spec.id))
                                        }
                                        onOpenCompanion(spec)
                                    },
                                    modifier = Modifier.heightIn(min = 40.dp),
                                ) { Text(if (isAssigned) "Open" else "Enable & open", maxLines = 1, softWrap = false) }
                            }
                        }
                        Text(
                            spec.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!isAssigned) {
                                OutlinedButton(
                                    onClick = { onPrefsChanged(prefs.withAssignedCompanion(spec.id)) },
                                    modifier = Modifier.heightIn(min = 40.dp).testTag("cartlink-assign-${spec.id}"),
                                ) { Text("Assign to cartridge", maxLines = 1, softWrap = false) }
                            } else {
                                OutlinedButton(
                                    onClick = { onPrefsChanged(prefs.withoutAssignment()) },
                                    modifier = Modifier.heightIn(min = 40.dp),
                                ) { Text("Remove assignment", maxLines = 1, softWrap = false) }
                            }
                        }

                        if (spec.id == CartlinkRegistry.POKEDECK_ID && isAssigned && !junior) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Share last saved party")
                                    Text(
                                        "Supported exact editions only. Not live battle data.",
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                                Switch(
                                    checked = prefs.setting(spec.id, "saved-party") == "true",
                                    onCheckedChange = { enabled ->
                                        onPrefsChanged(
                                            prefs.withSetting(spec.id, "saved-party", if (enabled) "true" else null),
                                        )
                                    },
                                )
                            }
                        }
                        if (spec.id == CartlinkRegistry.POKEDECK_ID && isAssigned && !junior) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Detect current battle")
                                    Text(
                                        "Optional · supported GBA editions. Manual search remains available.",
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                                Switch(
                                    checked = prefs.setting(spec.id, "live-battle") == "true",
                                    onCheckedChange = { enabled ->
                                        onPrefsChanged(
                                            prefs.withSetting(spec.id, "live-battle", if (enabled) "true" else null)
                                                .let {
                                                    if (enabled) {
                                                        it
                                                    } else {
                                                        it.withSetting(spec.id, "follow-encounter", null)
                                                    }
                                                },
                                        )
                                    },
                                )
                            }
                        }
                        if (spec.id == CartlinkRegistry.POKEDECK_ID && isAssigned && !junior) {
                            val detectionEnabled = prefs.setting(spec.id, "live-battle") == "true"
                            val follow = detectionEnabled && prefs.setting(spec.id, "follow-encounter") == "true"
                            Text("Display mode", style = MaterialTheme.typography.labelMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = !follow,
                                    onClick = { onPrefsChanged(prefs.withSetting(spec.id, "follow-encounter", null)) },
                                    label = { Text("Manual") },
                                )
                                FilterChip(
                                    selected = follow,
                                    enabled = detectionEnabled,
                                    onClick = {
                                        onPrefsChanged(prefs.withSetting(spec.id, "follow-encounter", "true"))
                                    },
                                    label = { Text("Follow Encounter") },
                                )
                            }
                            Text(
                                "Automatic card is separate. Manual pins are never replaced.",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        if (CartlinkCapability.GENERATION_RULESET in spec.capabilities) {
                            HorizontalDivider()
                            Text(
                                "Generation & ruleset",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                (0..9).forEach { number ->
                                    FilterChip(
                                        selected = selectedGen == number,
                                        onClick = {
                                            val base = if (isAssigned) prefs else prefs.withAssignedCompanion(spec.id)
                                            val next =
                                                base.withSetting(
                                                    spec.id,
                                                    "generation",
                                                    if (number == 0) null else number.toString(),
                                                )
                                            onPrefsChanged(next)
                                        },
                                        label = { Text(if (number == 0) "Auto" else "Gen $number", maxLines = 1) },
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                listOf("standard" to "Standard", "modern" to "Modern", "classic" to "Classic").forEach {
                                        (id, label) ->
                                    FilterChip(
                                        selected = selectedRuleset == id,
                                        onClick = {
                                            val base = if (isAssigned) prefs else prefs.withAssignedCompanion(spec.id)
                                            val next = base.withSetting(spec.id, "ruleset", id)
                                            onPrefsChanged(next)
                                        },
                                        label = { Text(label, maxLines = 1) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Shared interactive companion workspace supporting:
 * - Explicit opt-in setup when no companion is assigned to the cartridge
 * - Live companion Panel & Full-Screen modes without destroying the WebView or losing search state
 * - Reliable WebMessageChannel handshake + structured PokeDeck reference enrichment
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun Consult(
    game: Game,
    close: () -> Unit,
    pin: (CartlinkReference) -> Unit,
    fullScreen: Boolean = false,
    onToggleFullScreen: ((Boolean) -> Unit)? = null,
    initialShowSelector: Boolean = false,
    hasPinnedReference: Boolean = false,
    onUnlockReference: (() -> Unit)? = null,
    onUnpinReference: (() -> Unit)? = null,
    onPrefsUpdated: ((CartlinkCartridgePrefs) -> Unit)? = null,
    savedPartySnapshot: String? = null,
    liveBattleSnapshot: String? = null,
    closeLabel: String = "Resume",
) {
    val context = LocalContext.current
    val isJunior = remember { ProfileRuntimeResolver.activeIdentity(context).kind == ProfileKind.JUNIOR }
    var prefs by remember(game.cartridgeId) { mutableStateOf(CartlinkPreferencesStore.load(context, game)) }
    val assignedInitial =
        remember(game.cartridgeId, isJunior) {
            CartlinkPreferencesStore.activeCompanion(context, game)?.takeIf { !isJunior || it.juniorAllowed }
        }
    val workspaceKey = settings(context, game).name
    val nativePins =
        remember(workspaceKey) {
            MountedCompanion.find(workspaceKey) ?: CompanionState().apply { bindWorkspace(context, game, workspaceKey) }
        }
    // Hide all suppresses even the shortcut. Reopening the companion explicitly restores it.
    LaunchedEffect(workspaceKey, nativePins) {
        if (nativePins.fullyHidden) {
            nativePins.fullyHidden = false
            nativePins.hidden = false
        }
    }
    var replaceNext by remember(workspaceKey) { mutableStateOf(false) }
    var pinFailure by remember(workspaceKey) { mutableStateOf<String?>(null) }
    var findRecord by remember(workspaceKey) { mutableStateOf(false) }

    fun saveNative(ref: CartlinkReference): Boolean {
        val saved =
            settings(context, game).name == workspaceKey && eligible(context, game) &&
                CartlinkPreferencesStore.activeCompanion(context, game)?.id == ref.companionId &&
                nativePins.commitPin(ref, replaceNext)
        if (saved) {
            pinFailure = null
            replaceNext = false
        } else {
            pinFailure = "Pin failed"
        }
        return saved
    }

    var pageSearch by remember(workspaceKey) { mutableStateOf(true) }
    var targetPokemon by remember(workspaceKey) { mutableStateOf<String?>(null) }
    var activeSpec by remember(game.cartridgeId) { mutableStateOf(assignedInitial) }
    val practice =
        remember(workspaceKey, activeSpec?.id, nativePins.pinCount) {
            if (activeSpec?.id == CartlinkRegistry.FIGHTDEX_ID) {
                val saved = CompanionState().apply { bindWorkspace(context, game, workspaceKey) }
                (listOfNotNull(saved.reference) + saved.otherPins()).filter {
                    it.interactiveCard?.let(CartlinkCardContract::parse) is CartlinkCard.Playlist
                }
            } else {
                emptyList()
            }
        }
    var editingPlaylist by remember(workspaceKey) {
        mutableStateOf(context.getSharedPreferences("cartlink", 0).getBoolean("browse-$workspaceKey", false))
    }
    LaunchedEffect(workspaceKey) {
        context.getSharedPreferences("cartlink", 0).edit().remove("browse-$workspaceKey").apply()
    }
    var advancedPokemon by remember(workspaceKey) { mutableStateOf(false) }
    var showSelector by remember(game.cartridgeId, initialShowSelector) {
        mutableStateOf(initialShowSelector || assignedInitial == null)
    }
    var attempt by remember { mutableStateOf(0) }

    BackHandler {
        when {
            findRecord -> findRecord = false
            showSelector && activeSpec != null && !initialShowSelector -> showSelector = false
            editingPlaylist && practice.isNotEmpty() -> editingPlaylist = false
            advancedPokemon && activeSpec?.id == CartlinkRegistry.POKEDECK_ID -> advancedPokemon = false
            fullScreen && onToggleFullScreen != null -> onToggleFullScreen(false)
            else -> close()
        }
    }

    val currentSpec = activeSpec
    val manualGen =
        currentSpec?.let { spec ->
            prefs.setting(spec.id, "generation")?.toIntOrNull()?.takeIf { it in 1..9 }
        }
    val resolvedGen = manualGen ?: inferredGeneration(game)
    val ruleset = currentSpec?.let { prefs.setting(it.id, "ruleset") }

    Column(Modifier.fillMaxSize()) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    painter = painterResource(currentSpec?.iconRes ?: R.drawable.cartdeck_brand_cartlink),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = if (showSelector) "CARTLINK" else (currentSpec?.displayName ?: "CARTLINK"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (currentSpec != null) {
                    TextButton(
                        onClick = { showSelector = !showSelector },
                        modifier = Modifier.heightIn(min = 40.dp),
                    ) { Text(if (showSelector) "Back" else "Settings", maxLines = 1, softWrap = false) }
                }
                if (onToggleFullScreen != null && !showSelector && currentSpec != null) {
                    TextButton(
                        onClick = { onToggleFullScreen(!fullScreen) },
                        modifier = Modifier.heightIn(min = 40.dp),
                    ) { Text(if (fullScreen) "Panel" else "Full screen", maxLines = 1, softWrap = false) }
                }
                TextButton(
                    onClick = close,
                    modifier = Modifier.heightIn(min = 40.dp),
                ) { Text(closeLabel, maxLines = 1, softWrap = false) }
            }
        }
        HorizontalDivider()

        if (!showSelector && currentSpec != null) {
            PinHeader(
                workspaceKey,
                currentSpec.id,
                nativePins,
                replaceNext,
                { replaceNext = !replaceNext },
                if (currentSpec.id == CartlinkRegistry.FIGHTDEX_ID) {
                    {
                        editingPlaylist = true
                        findRecord = !findRecord
                    }
                } else {
                    null
                },
                pinFailure,
            )
        }
        if (showSelector || currentSpec == null) {
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CartlinkCompanionSelector(
                    game = game,
                    prefs = prefs,
                    onPrefsChanged = { updated ->
                        prefs = updated
                        CartlinkPreferencesStore.save(context, game, updated)
                        activeSpec = CartlinkRegistry.installedById(context, updated.assignedCompanionId)
                        onPrefsUpdated?.invoke(updated)
                    },
                    onOpenCompanion = { chosen ->
                        if (prefs.assignedCompanionId != chosen.id) {
                            val updated = prefs.withAssignedCompanion(chosen.id)
                            prefs = updated
                            CartlinkPreferencesStore.save(context, game, updated)
                            onPrefsUpdated?.invoke(updated)
                        }
                        activeSpec = chosen
                        showSelector = false
                    },
                    hasPinnedReference = hasPinnedReference,
                    onUnlockReference = onUnlockReference,
                    onUnpinReference = onUnpinReference,
                )
            }
        } else if (isJunior && !currentSpec.juniorAllowed) {
            Text("This companion is unavailable for the active profile.", modifier = Modifier.padding(12.dp))
        } else if (currentSpec.id == CartlinkRegistry.FIGHTDEX_ID && !editingPlaylist && practice.isNotEmpty()) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Training playlists", style = MaterialTheme.typography.titleLarge)
                Button(onClick = { editingPlaylist = true }) { Text("Browse moves · create or edit playlists") }
                practice.forEach { ref ->
                    val playlist =
                        CartlinkCardContract.parse(
                            requireNotNull(ref.interactiveCard),
                        ) as CartlinkCard.Playlist
                    HorizontalDivider()
                    Text(ref.title, style = MaterialTheme.typography.titleMedium)
                    playlist.entries.forEachIndexed { i, entry ->
                        val step = entry.combo.steps.first()
                        Text("${i + 1}   " + step.note.removeSuffix(" (${step.input})") + "  ·  ×${entry.target}")
                    }
                    OutlinedButton(onClick = {
                        if (settings(context, game).name == workspaceKey && eligible(context, game) &&
                            CartlinkPreferencesStore.activeCompanion(context, game)?.id ==
                            CartlinkRegistry.FIGHTDEX_ID &&
                            saveNative(ref)
                        ) {
                            pin(ref)
                        }
                    }) { Text("Resume practice") }
                }
            }
        } else if (currentSpec.id == CartlinkRegistry.POKEDECK_ID && !advancedPokemon) {
            CartlinkPokemonBrowser(
                workspace = workspaceKey,
                generation = resolvedGen,
                modifier = Modifier.fillMaxWidth().weight(1f),
                save = { reference ->
                    val permitted =
                        eligible(context, game) &&
                            activeProfileMayUseCompanion(context) &&
                            CartlinkPreferencesStore.activeCompanion(context, game)?.id == currentSpec.id
                    val saved =
                        permitted &&
                            runCatching {
                                saveNative(reference)
                            }.getOrDefault(false)
                    if (saved) pin(reference)
                    saved
                },
                edition = inferredPokemonEdition(game)?.takeIf { resolvedGen == inferredGeneration(game) },
                version = pokemonVersion(game)?.takeIf { resolvedGen == inferredGeneration(game) },
                advanced = {
                    targetPokemon = it
                    pageSearch = it == null
                    advancedPokemon = true
                },
            )
        } else if (currentSpec.id.startsWith("pack-")) {
            val pack = remember(currentSpec.id) { CartlinkPackStore.find(context, currentSpec.id) }
            if (pack == null) {
                Text("This data pack is no longer installed.", modifier = Modifier.padding(12.dp))
            } else {
                CartlinkPackPanel(pack, workspaceKey) { if (saveNative(it)) pin(it) }
            }
        } else {
            // Key ONLY on (currentSpec.id, resolvedGen, ruleset, attempt) — NEVER on `fullScreen`!
            // Expanding Panel <-> Full screen preserves WebView navigation and search state.
            key(currentSpec.id, resolvedGen, ruleset, attempt, pageSearch, workspaceKey) {
                val searchMode = CartlinkSearchProtocol.mode(currentSpec.id, pageSearch)
                val inPage = searchMode.inPage && !(currentSpec.id == CartlinkRegistry.FIGHTDEX_ID && findRecord)
                val nonce = remember { UUID.randomUUID().toString() }
                val origin = remember(currentSpec) { currentSpec.originUri }
                val edition =
                    remember(game.cartridgeId, game.displayName(), manualGen) {
                        if (manualGen == null || manualGen == inferredGeneration(game)) {
                            inferredPokemonEdition(game)
                        } else {
                            null
                        }
                    }
                val workspace = settings(context, game).name
                val target =
                    remember(origin, resolvedGen, ruleset, nonce, edition, workspace) {
                        Uri.parse(currentSpec.entryUrl).buildUpon()
                            .apply {
                                if (currentSpec.id == CartlinkRegistry.FIGHTDEX_ID) {
                                    appendQueryParameter("library", "1")
                                }
                                if (currentSpec.id == CartlinkRegistry.POKEDECK_ID) {
                                    appendPath("cartlink-reference.html")
                                    appendQueryParameter("workspace", workspace)
                                    edition?.let { appendQueryParameter("edition", it) }
                                }
                            }
                            .appendQueryParameter("cartlink", "1")
                            .appendQueryParameter("embed", "1")
                            .apply {
                                if (currentSpec.id == CartlinkRegistry.POKEDECK_ID) {
                                    appendQueryParameter("gen", resolvedGen?.toString() ?: "auto")
                                    if (!ruleset.isNullOrBlank()) appendQueryParameter("ruleset", ruleset)
                                }
                            }
                            .fragment(nonce)
                            .build()
                    }
                val catalogue = CartlinkCatalogue.contains(currentSpec.id)
                val requiresSearch =
                    catalogue || currentSpec.externalWeb ||
                        currentSpec.id == CartlinkRegistry.FIGHTDEX_ID
                val offline = remember(attempt) { !catalogue && !isNetworkLikelyAvailable(context) }
                var failed by remember { mutableStateOf(offline) }
                var errorDetail by remember {
                    mutableStateOf(
                        if (catalogue) {
                            "Offline reference unavailable. Retry or restore the app update."
                        } else if (offline) {
                            "You appear to be offline. " +
                                "Your game stays paused until you reconnect or resume."
                        } else {
                            "${currentSpec.displayName} could not connect. " +
                                "Check your connection or try again."
                        },
                    )
                }
                val resources =
                    remember(currentSpec) {
                        CompanionResources(
                            primaryHost = origin.host.orEmpty(),
                            corsOrigin = currentSpec.trustedOrigin.trimEnd('/'),
                            restrictedExternal = currentSpec.externalWeb,
                        )
                    }
                var ready by remember { mutableStateOf(false) }
                var pageLoaded by remember { mutableStateOf(false) }
                var browser by remember { mutableStateOf<WebView?>(null) }
                var observation by remember { mutableStateOf<CompanionObservation?>(null) }
                val handshake = remember { CartlinkHandshake<WebMessagePort> { runCatching { it.close() } } }
                var port by remember { mutableStateOf<WebMessagePort?>(null) }
                var searchKinds by remember { mutableStateOf<List<CartlinkSearchKind>>(emptyList()) }
                var searchKind by remember { mutableStateOf("") }
                var searchQuery by remember { mutableStateOf("") }
                var searchOffset by remember { mutableStateOf(0) }
                var sequence by remember { mutableStateOf(0) }
                var pending by remember { mutableStateOf<CartlinkSearchProtocol.Request?>(null) }
                var reading by remember { mutableStateOf(false) }
                val focus = androidx.compose.ui.platform.LocalFocusManager.current
                val ime = WindowInsets.ime
                val density = androidx.compose.ui.platform.LocalDensity.current
                val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
                // Hardware Back can reach the activity while the embedded search field owns the IME.
                var webEditing by remember { mutableStateOf(false) }
                BackHandler(enabled = reading && !inPage) { reading = false }
                BackHandler(
                    enabled =
                        ime.getBottom(density) > 0 ||
                            webEditing && currentSpec.id == CartlinkRegistry.FIGHTDEX_ID,
                ) {
                    webEditing = false
                    keyboard?.hide()
                    browser?.clearFocus()
                    focus.clearFocus()
                }
                var searchResults by remember { mutableStateOf<CartlinkSearchEvent.Results?>(null) }
                var searchRetry by remember { mutableStateOf(0) }

                fun invalidateResults() {
                    pending = null
                    searchResults = null
                    reading = false
                    searchRetry++
                }

                fun sendSearch() {
                    val channel = port ?: return
                    if (!ready || failed || searchKind.isBlank()) return
                    val query = CartlinkSearchProtocol.lookup(currentSpec.id, searchKind, searchQuery)
                    val request = CartlinkSearchProtocol.Request(++sequence, query, searchKind, searchOffset)
                    pending = request
                    searchResults = null
                    runCatching {
                        channel.postMessage(
                            WebMessage(
                                CartlinkSearchProtocol.search(
                                    nonce,
                                    request.id,
                                    request.query,
                                    searchKind,
                                    searchOffset,
                                ),
                            ),
                        )
                    }.onFailure { failed = true }
                }

                LaunchedEffect(pending) {
                    val request = pending ?: return@LaunchedEffect
                    delay(20_000)
                    if (pending === request) {
                        searchResults = request.timeout()
                        pending = null
                    }
                }

                LaunchedEffect(ready, searchKinds, searchKind, searchQuery, searchOffset, searchRetry, inPage) {
                    if (inPage || !ready || searchKinds.isEmpty()) return@LaunchedEffect
                    delay(220)
                    sendSearch()
                }

                fun sendHandshake(view: WebView) {
                    if (ready || failed || browser !== view) return
                    val channels = view.createWebMessageChannel()
                    if (!handshake.offer(channels[0])) {
                        channels.forEach { it.close() }
                        return
                    }
                    val receipts = CartlinkDelivery(context, workspace, currentSpec.id, nonce)
                    val builtIn = CartlinkRegistry.byId(currentSpec.id) != null
                    val persistentSearch = currentSpec.id == CartlinkRegistry.FIGHTDEX_ID
                    val messages = CartlinkBurst(160)
                    val pins = CartlinkBurst(24)
                    var remaining = 160
                    var remainingPins = 24
                    channels[0].setWebMessageCallback(
                        object : WebMessagePort.WebMessageCallback() {
                            override fun onMessage(
                                sender: WebMessagePort,
                                message: WebMessage,
                            ) {
                                if (browser !== view || failed) return
                                val payload = message.data ?: return
                                val acknowledged =
                                    payload == "ready/2/$nonce" ||
                                        (currentSpec.id == CartlinkRegistry.POKEDECK_ID && payload == "ready/1/$nonce")
                                if (!handshake.accept(channels[0], acknowledged)) return
                                val now = android.os.SystemClock.elapsedRealtime()
                                val allowed = if (persistentSearch) messages.accept(now) else --remaining >= 0
                                if (!allowed || settings(context, game).name != workspace ||
                                    !activeProfileMayUseCompanion(context)
                                ) {
                                    errorDetail = "The CARTLINK session ended. Resume and reopen the companion."
                                    failed = true
                                    sender.close()
                                    return
                                }

                                fun send(data: String) {
                                    runCatching { sender.postMessage(WebMessage(data)) }
                                }

                                fun reject(reason: String) {
                                    pinFailure = "Pin failed"
                                    if (builtIn) send(receipts.status("rejected", reason))
                                    android.widget.Toast.makeText(
                                        context,
                                        reason,
                                        android.widget.Toast.LENGTH_LONG,
                                    ).show()
                                }
                                if (!ready) {
                                    if (acknowledged) {
                                        port = channels[0]
                                        ready = true
                                        observation?.ready()
                                        if (payload == "ready/2/$nonce") {
                                            runCatching {
                                                if (searchMode.negotiate) {
                                                    sender.postMessage(
                                                        WebMessage(CartlinkSearchProtocol.initialise(nonce)),
                                                    )
                                                }
                                                if (builtIn) receipts.previous()?.let(::send)
                                            }
                                        }
                                    }
                                    return
                                }
                                if (!activeProfileMayUseCompanion(context) ||
                                    (currentSpec.externalWeb && !CartlinkWebStore.isInstalled(context, currentSpec.id))
                                ) {
                                    return
                                }
                                if (isJunior && !currentSpec.juniorAllowed) return
                                if (!currentSpec.externalWeb &&
                                    (
                                        currentSpec.id == CartlinkRegistry.POKEDECK_ID ||
                                            currentSpec.id == CartlinkRegistry.FIGHTDEX_ID || catalogue
                                    )
                                ) {
                                    val contextReply =
                                        CartlinkContextProtocol.reply(
                                            payload, nonce, currentSpec.id, game.systemId,
                                            game.title, game.displayName(), edition, resolvedGen,
                                            manualGen != null, ruleset,
                                            if (!isJunior && currentSpec.id == CartlinkRegistry.POKEDECK_ID &&
                                                prefs.assignedCompanionId == currentSpec.id &&
                                                prefs.setting(currentSpec.id, "saved-party") == "true"
                                            ) {
                                                savedPartySnapshot
                                            } else {
                                                null
                                            },
                                            if (!isJunior && currentSpec.id == CartlinkRegistry.POKEDECK_ID &&
                                                prefs.assignedCompanionId == currentSpec.id &&
                                                prefs.setting(currentSpec.id, "live-battle") == "true"
                                            ) {
                                                liveBattleSnapshot
                                            } else {
                                                null
                                            },
                                            fileName = game.fileName,
                                        )
                                    if (contextReply != null) {
                                        runCatching { sender.postMessage(WebMessage(contextReply)) }
                                        return
                                    }
                                }
                                if (currentSpec.id == CartlinkRegistry.FIGHTDEX_ID &&
                                    CartlinkPreferencesStore.activeCompanion(context, game)?.id == currentSpec.id &&
                                    receipts.library(payload, ::send)
                                ) {
                                    return
                                }
                                when (val event = CartlinkSearchProtocol.parse(payload, nonce)) {
                                    is CartlinkSearchEvent.State -> {
                                        searchKinds = event.kinds
                                        val selected =
                                            targetPokemon?.takeIf {
                                                currentSpec.id == CartlinkRegistry.POKEDECK_ID && !inPage
                                            }
                                        searchKind = if (selected != null) "pokemon" else event.kind
                                        searchQuery = selected ?: event.query
                                        searchOffset = 0
                                        invalidateResults()
                                        return
                                    }
                                    is CartlinkSearchEvent.Results -> {
                                        if (pending?.matches(event) == true) {
                                            pending = null
                                            searchResults = event
                                            if (
                                                currentSpec.id == CartlinkRegistry.POKEDECK_ID &&
                                                targetPokemon != null
                                            ) {
                                                val chosen = event.results.firstOrNull { it.id == targetPokemon }
                                                targetPokemon = null
                                                if (chosen != null) {
                                                    sender.postMessage(
                                                        WebMessage(
                                                            CartlinkSearchProtocol.open(nonce, event.kind, chosen.id),
                                                        ),
                                                    )
                                                    reading = true
                                                }
                                            }
                                        }
                                        return
                                    }
                                    null -> Unit
                                }
                                val liveSpec =
                                    if (currentSpec.externalWeb) {
                                        CartlinkWebStore.find(context, currentSpec.id)?.spec()
                                            ?.takeIf { it.trustedOrigin == currentSpec.trustedOrigin }
                                            ?: return reject("Provider approval changed.")
                                    } else {
                                        currentSpec
                                    }
                                val parsed =
                                    CartlinkProtocol.parseMessage(
                                        raw = payload,
                                        nonce = nonce,
                                        spec = liveSpec,
                                        profileAllowed = activeProfileMayUseCompanion(context),
                                    ) ?: return reject("Card invalid or too large. Reopen the record.")
                                if (requiresSearch &&
                                    (parsed.protocolVersion != 2 || searchKinds.isEmpty())
                                ) {
                                    return reject("Search is not connected. Reopen CARTLINK.")
                                }
                                val allowPin = if (persistentSearch) pins.accept(now) else --remainingPins >= 0
                                if (!allowPin) return reject("Pin limit reached. Reopen CARTLINK.")
                                if (!eligible(context, game) ||
                                    CartlinkPreferencesStore.activeCompanion(context, game)?.id != currentSpec.id
                                ) {
                                    return reject("Assign this companion to the active cartridge before pinning.")
                                }
                                if (builtIn) send(receipts.status("accepted", parsed.title))
                                val enriched =
                                    PokeDeckReferenceEnricher.enrich(
                                        reference = parsed,
                                        spec = currentSpec,
                                        resources = resources,
                                    )
                                val stored = runCatching { saveNative(enriched) }.getOrDefault(false)
                                if (!stored) return reject("Could not save this pin. Check device storage.")
                                if (builtIn) {
                                    receipts.saved(enriched)
                                    send(receipts.status("persisted", enriched.title))
                                }
                                android.widget.Toast.makeText(
                                    context,
                                    "Pinned · " + enriched.title,
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                                pin(enriched)
                            }
                        },
                    )
                    view.postWebMessage(
                        WebMessage("cartlink/1/$nonce", arrayOf(channels[1])),
                        origin,
                    )
                }

                // Retry handshake gently if deferred companion scripts register after onPageFinished.
                LaunchedEffect(pageLoaded, ready, failed) {
                    if (!pageLoaded || ready || failed) return@LaunchedEffect
                    val retries = listOf(400L, 1200L, 2500L)
                    for (waitMs in retries) {
                        delay(waitMs)
                        if (ready || failed) break
                        browser?.let { sendHandshake(it) }
                    }
                }

                DisposableEffect(failed) {
                    onDispose {
                        handshake.dispose()
                        port = null
                        browser?.apply {
                            stopLoading()
                            destroy()
                            observation?.disposed()
                        }
                        browser = null
                    }
                }

                LaunchedEffect(nonce, failed) {
                    if (failed) return@LaunchedEffect
                    delay(25_000)
                    if (!ready || (requiresSearch && searchKinds.isEmpty())) {
                        errorDetail =
                            "${currentSpec.displayName} did not complete the CARTLINK connection. Retry or resume."
                        failed = true
                    }
                }

                if (failed) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            "${currentSpec.displayName} unavailable",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            errorDetail,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { attempt++ }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text("Retry")
                            }
                            if (currentSpec.id == CartlinkRegistry.POKEDECK_ID) {
                                TextButton(onClick = { advancedPokemon = false }) { Text("Quick search") }
                            }
                            if (!isJunior && !currentSpec.externalWeb && !catalogue) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, origin)) }
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) { Text("Open in browser") }
                            }
                        }
                    }
                } else {
                    if (!ready) {
                        Text(
                            "Loading ${currentSpec.displayName}…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                    if (currentSpec.id == CartlinkRegistry.POKEDECK_ID) {
                        TextButton(onClick = { advancedPokemon = false }) { Text("Back to quick Pokémon search") }
                        if (ready && !reading) {
                            TextButton(onClick = { pageSearch = !pageSearch }) {
                                Text(if (inPage) "Use Android search" else "Search in PokéDeck")
                            }
                        }
                    }
                    if (!inPage && ready && searchKinds.isNotEmpty() && reading) {
                        TextButton(onClick = { reading = false }) { Text("Back to search results") }
                    } else if (!inPage && ready && searchKinds.isNotEmpty()) {
                        Column(
                            modifier =
                                Modifier.fillMaxWidth().layout { measurable, constraints ->
                                    // Keep the reference reachable with the keyboard open.
                                    val child =
                                        measurable.measure(
                                            constraints.copy(maxHeight = constraints.maxHeight / 2),
                                        )
                                    layout(child.width, child.height) { child.placeRelative(0, 0) }
                                }.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = {
                                    searchQuery = it.take(100).filterNot { ch -> ch.isISOControl() }
                                    searchOffset = 0
                                    invalidateResults()
                                },
                                label = { Text("Search companion") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                searchKinds.forEach { kind ->
                                    FilterChip(
                                        selected = kind.id == searchKind,
                                        onClick = {
                                            searchKind = kind.id
                                            searchOffset = 0
                                            invalidateResults()
                                        },
                                        label = { Text(kind.label) },
                                    )
                                }
                            }
                            val result = searchResults
                            if (CartlinkSearchProtocol.showResults(currentSpec.id, searchQuery)) {
                                if (result == null) {
                                    Text("Searching…", style = MaterialTheme.typography.bodySmall)
                                } else if (result.error.isNotBlank()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            result.error,
                                            Modifier.weight(1f),
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                        TextButton(onClick = { invalidateResults() }) { Text("Retry") }
                                    }
                                } else {
                                    Text(
                                        if (result.total == 0) {
                                            "No matching records"
                                        } else {
                                            "${result.offset + 1}–${result.offset + result.results.size} " +
                                                "of ${result.total} matches"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        if (searchOffset > 0) {
                                            TextButton(onClick = {
                                                invalidateResults()
                                                searchOffset = (searchOffset - 12).coerceAtLeast(0)
                                            }) { Text("Previous") }
                                        }
                                        result.results.forEach { hit ->
                                            OutlinedButton(
                                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                                onClick = {
                                                    runCatching {
                                                        requireNotNull(port).postMessage(
                                                            WebMessage(
                                                                CartlinkSearchProtocol.open(nonce, searchKind, hit.id),
                                                            ),
                                                        )
                                                    }.onSuccess {
                                                        focus.clearFocus()
                                                        reading = true
                                                    }.onFailure { failed = true }
                                                },
                                            ) { Text(hit.title) }
                                        }
                                        if (result.offset + 12 < result.total && result.offset < 10_000) {
                                            TextButton(onClick = {
                                                invalidateResults()
                                                searchOffset = (searchOffset + 12).coerceAtMost(10_000)
                                            }) { Text("More") }
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                    AndroidView(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        factory = { ctx ->
                            observation = CompanionObservation(currentSpec.id).also { CompanionObservation.latest = it }
                            WebView(ctx).apply {
                                setOnFocusChangeListener { _, focused -> webEditing = focused }
                                browser = this
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = !currentSpec.externalWeb && !catalogue
                                settings.allowFileAccessFromFileURLs = false
                                settings.allowUniversalAccessFromFileURLs = false
                                if (currentSpec.externalWeb || catalogue) {
                                    settings.javaScriptCanOpenWindowsAutomatically = false
                                    settings.setSupportMultipleWindows(false)
                                    settings.setGeolocationEnabled(false)
                                    settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
                                    setDownloadListener { _, _, _, _, _ -> }
                                }
                                android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                                webViewClient =
                                    object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(
                                            view: WebView,
                                            request: WebResourceRequest,
                                        ): Boolean {
                                            // Permit same-origin SPA navigation inside the trusted companion only.
                                            val uri = request.url ?: return true
                                            return catalogue || currentSpec.externalWeb ||
                                                !CartlinkRegistry.isTrustedOrigin(currentSpec, uri)
                                        }

                                        @Deprecated("Legacy WebView")
                                        override fun shouldOverrideUrlLoading(
                                            view: WebView,
                                            url: String,
                                        ): Boolean {
                                            val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return true
                                            return catalogue || currentSpec.externalWeb ||
                                                !CartlinkRegistry.isTrustedOrigin(currentSpec, uri)
                                        }

                                        override fun shouldInterceptRequest(
                                            view: WebView,
                                            request: WebResourceRequest,
                                        ): WebResourceResponse? {
                                            val uri = request.url
                                            val allowed =
                                                CartlinkRegistry.isPermittedResource(
                                                    spec = currentSpec,
                                                    uri = uri,
                                                    method = request.method ?: "GET",
                                                    isMainFrame = request.isForMainFrame,
                                                )
                                            if (allowed &&
                                                (
                                                    !currentSpec.externalWeb ||
                                                        CartlinkWebStore.isInstalled(context, currentSpec.id)
                                                )
                                            ) {
                                                if (catalogue) {
                                                    return CartlinkCatalogue.resource(
                                                        ctx, currentSpec, uri, request.isForMainFrame,
                                                    )
                                                }
                                                return resources.fetch(uri)
                                            }
                                            return WebResourceResponse(
                                                "text/plain",
                                                "UTF-8",
                                                403,
                                                "Blocked",
                                                emptyMap(),
                                                "".byteInputStream(),
                                            )
                                        }

                                        override fun onRenderProcessGone(
                                            view: WebView,
                                            detail: android.webkit.RenderProcessGoneDetail,
                                        ): Boolean {
                                            if (browser !== view) return true
                                            browser = null
                                            port = null
                                            handshake.dispose()
                                            ready = false
                                            failed = true
                                            val reason = if (detail.didCrash()) "stopped" else "was closed by Android"
                                            errorDetail = "${currentSpec.displayName} $reason. Retry."
                                            android.util.Log.w("CARTLINK", "${currentSpec.id} renderer $reason")
                                            (view.parent as? android.view.ViewGroup)?.removeView(view)
                                            view.destroy()
                                            observation?.disposed()
                                            return true
                                        }

                                        override fun onReceivedError(
                                            view: WebView,
                                            request: WebResourceRequest,
                                            error: android.webkit.WebResourceError,
                                        ) {
                                            if (request.isForMainFrame && browser === view) {
                                                errorDetail =
                                                    "${currentSpec.displayName} could not load. " +
                                                    "Check your connection or try again."
                                                failed = true
                                            }
                                        }

                                        override fun onReceivedHttpError(
                                            view: WebView,
                                            request: WebResourceRequest,
                                            errorResponse: WebResourceResponse,
                                        ) {
                                            if (request.isForMainFrame && browser === view) {
                                                errorDetail = "${currentSpec.displayName} reference could not load " +
                                                    "(HTTP ${errorResponse.statusCode}). Retry or resume."
                                                failed = true
                                            }
                                        }

                                        override fun onPageFinished(
                                            view: WebView,
                                            url: String,
                                        ) {
                                            val parsedUrl = runCatching { Uri.parse(url) }.getOrNull()
                                            val trusted =
                                                parsedUrl != null &&
                                                    CartlinkRegistry.isTrustedOrigin(currentSpec, parsedUrl)
                                            if (browser !== view || failed || !trusted) return
                                            pageLoaded = true
                                            if (!ready) sendHandshake(view)
                                        }
                                    }
                                loadUrl(target.toString())
                            }
                        },
                    )
                }
            }
        }
    }
}
