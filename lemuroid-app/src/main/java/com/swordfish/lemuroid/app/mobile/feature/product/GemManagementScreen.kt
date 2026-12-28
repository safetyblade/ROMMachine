package com.swordfish.lemuroid.app.mobile.feature.product

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.gemrating.GemCatalogueVersions
import com.swordfish.lemuroid.app.gemrating.GemProfileBackup
import com.swordfish.lemuroid.app.gemrating.GemQualityOverlay
import com.swordfish.lemuroid.app.gemrating.GemRatingLocalStore
import com.swordfish.lemuroid.app.gemrating.GemSafeSaveComponent
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.CartdeckMenuRow
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun GemManagementScreen(
    onCatalogueChanged: () -> Unit,
    modifier: Modifier = Modifier,
    onRestoreBaseline: () -> Unit = {},
    achievementGames: List<Game> = emptyList(),
) {
    val context = LocalContext.current
    val versions = remember(context) { GemCatalogueVersions(context) }
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<GemCatalogueVersions.Status?>(null) }
    var qualityCount by remember { mutableStateOf<Int?>(null) }
    var evidenceStatus by remember { mutableStateOf<String?>(null) }
    var candidate by remember { mutableStateOf<GemCatalogueVersions.Candidate?>(null) }
    var backup by remember { mutableStateOf<GemProfileBackup.Preview?>(null) }
    var activityBackup by remember { mutableStateOf<GemProfileBackup.Activity?>(null) }
    val discIdentity = remember(context) { com.swordfish.lemuroid.app.gemrating.GemDiscIdentity(context) }
    var installedIdentity by remember { mutableStateOf(discIdentity.installedVersion()) }
    var rollback by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var replace by remember { mutableStateOf(false) }
    var preferences by remember { mutableStateOf(false) }
    var copy by remember { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }
    var achievementPrefs by remember {
        mutableStateOf<com.swordfish.lemuroid.app.gemrating.GemAchievementLedger.Snapshot?>(null)
    }

    fun <T> operation(
        failure: String,
        work: () -> T,
        success: (T) -> Unit,
    ) {
        if (busy) return
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching(work) }
            result.onSuccess(success).onFailure { message = failure }
            busy = false
        }
    }

    LaunchedEffect(refresh) {
        status = withContext(Dispatchers.IO) { runCatching { versions.status() }.getOrNull() }
        val loadedCatalogue = withContext(Dispatchers.IO) { runCatching { versions.load() }.getOrNull() }
        qualityCount =
            withContext(Dispatchers.IO) {
                loadedCatalogue?.let { cat -> runCatching { GemQualityOverlay.load(context, cat).size }.getOrNull() }
            }
        evidenceStatus =
            withContext(Dispatchers.IO) {
                val dir = java.io.File(context.filesDir, "cartdeck/gem-evidence-package")
                val manifestFile =
                    java.io.File(
                        dir,
                        com.swordfish.lemuroid.app.gemrating.GemEvidencePackageAdapter.MANIFEST_FILE,
                    )
                if (!dir.isDirectory || !manifestFile.isFile) {
                    "Not installed · games stay discoverable via catalogue and personal ratings"
                } else {
                    val knownReleases =
                        loadedCatalogue?.manifest?.releases
                            ?.map { it.releaseId to it.systemId }
                            ?.toSet()
                            .orEmpty()
                    val index =
                        com.swordfish.lemuroid.app.gemrating.GemReleaseIdentityIndex { releaseId, systemId ->
                            (releaseId to systemId) in knownReleases
                        }
                    val source =
                        com.swordfish.lemuroid.app.gemrating.GemEvidencePackageSource { name ->
                            val file = java.io.File(dir, name)
                            if (file.isFile) file.readBytes() else null
                        }
                    runCatching {
                        val pkg = com.swordfish.lemuroid.app.gemrating.GemEvidencePackageAdapter.load(source, index)
                        "Verified ${pkg.packageVersion} · ${pkg.evidence.size} critic records"
                    }.getOrElse { error ->
                        "Package refused (${error.message ?: "integrity check failed"})"
                    }
                }
            }
        achievementPrefs =
            withContext(Dispatchers.IO) {
                runCatching {
                    val owner = GemRatingLocalStore.open(context).session.profileId
                    com.swordfish.lemuroid.app.gemrating.GemAchievementLedger(context, owner).snapshot()
                }.getOrNull()
            }
    }

    val identityPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null && !busy) {
                busy = true
                scope.launch {
                    message =
                        runCatching { discIdentity.install(uri) }.fold(
                            { "Disc identity package verified and installed." },
                            { "Disc identity package rejected. Any installed package was retained." },
                        )
                    installedIdentity = discIdentity.installedVersion()
                    busy = false
                }
            }
        }

    val updatePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                operation(
                    "Update rejected or unreadable. Existing catalogue retained.",
                    { requireNotNull(context.contentResolver.openInputStream(uri)).use(versions::preview) },
                    { candidate = it },
                )
            }
        }

    val exportPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            if (uri != null) {
                operation(
                    "GEM export failed. Personal data retained.",
                    {
                        val store = GemRatingLocalStore.open(context)
                        val bytes = GemSafeSaveComponent.capture(store.repository, store.session).bytes
                        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                        runCatching {
                            requireNotNull(context.contentResolver.openInputStream(uri)).use {
                                GemProfileBackup.read(it).contentEquals(bytes)
                            }
                        }.getOrDefault(false)
                    },
                    {
                        message =
                            if (it) {
                                "GEM backup exported and verified."
                            } else {
                                "Written to provider; readback verification unavailable or failed."
                            }
                    },
                )
            }
        }

    val importPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                operation(
                    "Invalid or unreadable GEM backup. Existing data retained.",
                    {
                        val source =
                            requireNotNull(context.contentResolver.openInputStream(uri)).use {
                                GemProfileBackup.decode(GemProfileBackup.read(it))
                            }
                        val store = GemRatingLocalStore.open(context)
                        store.repository.previewRestore(store.session, source)
                    },
                    {
                        replace = false
                        preferences = false
                        copy = false
                        backup = it
                    },
                )
            }
        }

    val activityExportPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            if (uri != null) {
                operation(
                    "Activity backup could not be exported and verified.",
                    {
                        val player = GemRatingLocalStore.open(context).session.profileId
                        val bytes = GemProfileBackup.captureActivity(context, player)
                        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                        requireNotNull(context.contentResolver.openInputStream(uri)).use {
                            check(GemProfileBackup.read(it).contentEquals(bytes))
                        }
                    },
                    { message = "Activity and achievements backup verified." },
                )
            }
        }

    val activityImportPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                operation(
                    "Activity backup is unreadable or belongs to a different player.",
                    {
                        val player = GemRatingLocalStore.open(context).session.profileId
                        requireNotNull(context.contentResolver.openInputStream(uri)).use {
                            GemProfileBackup.readActivity(GemProfileBackup.read(it), player)
                        }
                    },
                    { activityBackup = it },
                )
            }
        }

    var advanced by remember { mutableStateOf(false) }
    val current = status
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Manage GEM", style = MaterialTheme.typography.titleLarge)
        achievementPrefs?.let { prefs ->
            Text("Achievements", style = MaterialTheme.typography.titleMedium)
            CartdeckMenuRow(
                title = { Text("Achievement notifications") },
                supporting = { Text(if (prefs.notifications) "On" else "Off") },
                enabled = !busy,
                onClick = {
                    operation(
                        "Could not save achievement preferences.",
                        {
                            val owner = GemRatingLocalStore.open(context).session.profileId
                            if (!prefs.notifications) {
                                com.swordfish.lemuroid.app.gemrating.GemAchievementReview.review(
                                    context,
                                    achievementGames,
                                )
                            }
                            com.swordfish.lemuroid.app.gemrating.GemAchievementLedger(context, owner)
                                .preferences(!prefs.notifications, prefs.reducedMotion)
                        },
                        { refresh++ },
                    )
                },
            )
            CartdeckMenuRow(
                title = { Text("Reduced achievement animation") },
                supporting = { Text(if (prefs.reducedMotion) "On" else "Off") },
                enabled = !busy,
                onClick = {
                    operation(
                        "Could not save achievement preferences.",
                        {
                            val owner = GemRatingLocalStore.open(context).session.profileId
                            com.swordfish.lemuroid.app.gemrating.GemAchievementLedger(context, owner)
                                .preferences(prefs.notifications, !prefs.reducedMotion)
                        },
                        { refresh++ },
                    )
                },
            )
        }
        Text("Catalogue", style = MaterialTheme.typography.titleMedium)
        Text(current?.loaded ?: "Checking catalogue…", style = MaterialTheme.typography.bodySmall)
        Text(
            when (val count = qualityCount) {
                null -> "Checking discovery intelligence…"
                0 -> "Discovery uses catalogue and personal ratings."
                else -> "Discovery intelligence active · $count source-backed candidate links"
            },
            style = MaterialTheme.typography.bodySmall,
        )
        evidenceStatus?.let { ev ->
            Text(
                "Evidence package: $ev",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Text("Disc identity database", style = MaterialTheme.typography.titleMedium)
        Text(
            installedIdentity?.let { "Installed · $it" } ?: "Not installed",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        if (installedIdentity != null) {
            Text("11 routed systems · Offline disc identification", style = MaterialTheme.typography.bodySmall)
        }
        if (message.isNotBlank()) Text(message)
        if (busy) Text("Operation in progress…")
        CartdeckMenuRow(
            title = {
                Text(
                    if (installedIdentity == null) "Import disc identity database" else "Re-import identity database",
                )
            },
            onClick = { if (!busy) identityPicker.launch(arrayOf("application/zip", "application/octet-stream")) },
        )
        CartdeckMenuRow(
            title = { Text("Advanced catalogue options") },
            onClick = { advanced = !advanced },
        )
        if (advanced) {
            Text("Catalogue", style = MaterialTheme.typography.titleMedium)
            Text("Active: ${current?.active ?: "Unknown"}")
            Text("Loaded: ${current?.loaded ?: "Checking"}")
            Text("Previous: ${current?.previous ?: "None"}")
            current?.warning?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            CartdeckMenuRow(
                title = { Text("Import approved catalogue update") },
                supporting = {
                    Text(if (current?.signingConfigured == true) "Signed local package" else "Signing not configured")
                },
                enabled = !busy && current?.signingConfigured == true,
                onClick = { updatePicker.launch(arrayOf("application/octet-stream", "*/*")) },
            )
            CartdeckMenuRow(
                title = { Text("Check online for catalogue update") },
                supporting = {
                    Text(if (current?.onlineConfigured == true) "Manual check only" else "Update source not configured")
                },
                enabled = !busy && current?.onlineConfigured == true,
                onClick = {
                    operation("No verified update available. Existing catalogue retained.", versions::fetchPreview) {
                        candidate = it
                    }
                },
            )
            CartdeckMenuRow(
                title = { Text("Roll back to previous catalogue") },
                supporting = { Text(current?.previous ?: "No previous version") },
                enabled = !busy && current?.previous != null,
                onClick = { rollback = true },
            )
            CartdeckMenuRow(
                title = { Text("Restore bundled catalogue file") },
                enabled = !busy,
                onClick = onRestoreBaseline,
            )
        }
        Text("Personal backup", style = MaterialTheme.typography.titleMedium)
        Text("Keep a copy of your ratings and preferences. Game saves are separate.")
        CartdeckMenuRow(
            title = { Text("Export GEM profile") },
            enabled = !busy,
            onClick = { exportPicker.launch("CARTDECK-profile.gembackup") },
        )
        CartdeckMenuRow(
            title = { Text("Import GEM profile") },
            enabled = !busy,
            onClick = { importPicker.launch(arrayOf("application/octet-stream", "application/json", "*/*")) },
        )
        CartdeckMenuRow(
            title = { Text("Export activity and achievements") },
            enabled = !busy,
            onClick = { activityExportPicker.launch("CARTDECK-activity.gembackup") },
        )
        CartdeckMenuRow(
            title = { Text("Restore activity and achievements") },
            enabled = !busy,
            onClick = { activityImportPicker.launch(arrayOf("application/octet-stream", "application/json", "*/*")) },
        )
        CartdeckMenuRow(
            title = { Text("Review previous local recovery copy") },
            enabled = !busy,
            onClick = {
                operation(
                    "No valid previous recovery copy available.",
                    {
                        val store = GemRatingLocalStore.open(context)
                        store.repository.previewRestore(store.session, requireNotNull(store.previousBackup()))
                    },
                    {
                        replace = false
                        preferences = false
                        copy = false
                        backup = it
                    },
                )
            },
        )
    }

    val update = candidate
    if (update != null) {
        AlertDialog(
            onDismissRequest = { candidate = null },
            title = { Text("Activate catalogue update") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(update.verified.catalogue.manifest.catalogueVersion)
                    Text("${update.added} added · ${update.retired} retired entries")
                    Text("Previous version retained. Ratings, links, cartridge identity and saves stay unchanged.")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        candidate = null
                        operation("Update activation failed. Previous data retained.", { versions.activate(update) }) {
                            message = "Active catalogue: $it"
                            refresh++
                            onCatalogueChanged()
                        }
                    },
                ) { Text("Activate") }
            },
            dismissButton = { TextButton(onClick = { candidate = null }) { Text("Cancel") } },
        )
    }

    if (rollback) {
        AlertDialog(
            onDismissRequest = { rollback = false },
            title = { Text("Restore previous catalogue?") },
            text = {
                Text("Only catalogue metadata changes. Your personal ratings, links and game saves stay intact.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        rollback = false
                        operation("Rollback failed. Existing data retained.", versions::rollback) {
                            message = "Active catalogue: $it"
                            refresh++
                            onCatalogueChanged()
                        }
                    },
                ) { Text("Roll back") }
            },
            dismissButton = { TextButton(onClick = { rollback = false }) { Text("Cancel") } },
        )
    }

    activityBackup?.let { archive ->
        AlertDialog(
            onDismissRequest = { activityBackup = null },
            title = { Text("Review activity restore") },
            text = {
                Column {
                    Text("${archive.receipts.size} session records · ${archive.achievements.earned.size} achievements")
                    Text(
                        "Add missing records. Keep your current records and notification preferences.",
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    activityBackup = null
                    operation(
                        "Restore did not finish. Reopen the backup to retry without duplicating sessions.",
                        {
                            val player = GemRatingLocalStore.open(context).session.profileId
                            GemProfileBackup.restoreActivity(context, player, archive)
                        },
                        {
                            message = "Restored activity and achievements · $it new sessions"
                            refresh++
                        },
                    )
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { activityBackup = null }) { Text("Cancel") } },
        )
    }

    val preview = backup
    if (preview != null) {
        val different = preview.local.profileId != preview.source.profileId
        AlertDialog(
            onDismissRequest = { backup = null },
            title = { Text("Review GEM restore") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("${preview.additions} new · ${preview.conflicts} conflicts · ${preview.unchanged} unchanged")
                    Text("Ratings map by exact cartridge UUID only. Unmatched records remain in your rating history.")
                    Text("Keep existing ratings by default, including previously cleared ratings.")
                    if (different) {
                        Checkbox(checked = copy, onCheckedChange = { copy = it })
                        Text("Copy this backup into my current player (different source player).")
                    }
                    Checkbox(checked = replace, onCheckedChange = { replace = it })
                    Text("Replace conflicting ratings, including cleared ratings.")
                    Checkbox(checked = preferences, onCheckedChange = { preferences = it })
                    Text("Restore discovery and shelf preferences.")
                    Text("A recovery copy is stored first. Restore merges records and never deletes local entries.")
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !different || copy,
                    onClick = {
                        backup = null
                        val replaceChoice = replace
                        val preferenceChoice = preferences
                        val copyChoice = copy
                        operation(
                            "Restore rejected or changed since preview. Reopen the backup.",
                            {
                                val store = GemRatingLocalStore.open(context)
                                store.repository.restore(
                                    store.session,
                                    preview,
                                    replaceChoice,
                                    preferenceChoice,
                                    copyChoice,
                                )
                            },
                            { message = "GEM profile restored. Existing game saves unchanged." },
                        )
                    },
                ) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { backup = null }) { Text("Cancel") } },
        )
    }
}
