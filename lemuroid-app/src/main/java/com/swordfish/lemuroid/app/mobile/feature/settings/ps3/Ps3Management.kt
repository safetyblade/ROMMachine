package com.swordfish.lemuroid.app.mobile.feature.settings.ps3

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.swordfish.lemuroid.app.mobile.feature.console.ConsoleFirmwareSources
import com.swordfish.lemuroid.app.mobile.feature.console.ConsoleManagementHeader
import com.swordfish.lemuroid.app.mobile.feature.console.ConsoleManagementSection
import com.swordfish.lemuroid.app.mobile.feature.console.ConsoleOperationOutcome
import com.swordfish.lemuroid.app.mobile.feature.console.ConsoleOperationResultCard
import com.swordfish.lemuroid.app.mobile.feature.console.ConsoleReadinessState
import com.swordfish.lemuroid.app.mobile.feature.console.ConsoleSectionTabs
import com.swordfish.lemuroid.app.mobile.feature.console.ReadinessStatusPill
import com.swordfish.lemuroid.app.mobile.feature.console.StatusPill
import com.swordfish.lemuroid.app.mobile.feature.console.StatusTone
import com.swordfish.lemuroid.app.mobile.feature.console.openConsoleSupportReport
import com.swordfish.lemuroid.app.mobile.feature.console.ps3EngineDisplayName
import com.swordfish.lemuroid.app.mobile.feature.settings.bios.SetupStepCard
import com.swordfish.lemuroid.app.mobile.feature.settings.bios.StatusMetricRow
import com.swordfish.lemuroid.app.shared.cartvault.NativeConsoleInventory
import com.swordfish.lemuroid.app.shared.game.ExperimentalConsoles
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.game.ps3.Ps3Engine
import com.swordfish.lemuroid.app.shared.game.ps3.Ps3LaunchReceipt
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.storage.ps3.Ps3Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

internal data class Ps3EngineStatusSnapshot(
    val engineId: String,
    val displayName: String,
    val unavailableReason: String?,
    val firmwareStatus: String,
    val readinessState: ConsoleReadinessState,
    val evidenceSummary: String,
    val usageBytes: Long,
)

internal data class Ps3ManagementPreviewState(
    val initialSection: ConsoleManagementSection = ConsoleManagementSection.OVERVIEW,
    val experimentalEnabled: Boolean = true,
    val engineSnapshots: List<Ps3EngineStatusSnapshot> = emptyList(),
    val detectedShelfGames: Int = 0,
    val hddTitles: List<NativeConsoleInventory.Ps3Title> = emptyList(),
    val operationOutcome: ConsoleOperationOutcome? = null,
)

internal fun mapPs3FirmwareReadiness(
    unavailableReason: String?,
    firmwareStatus: String,
): ConsoleReadinessState =
    when {
        unavailableReason != null -> ConsoleReadinessState.UNAVAILABLE
        firmwareStatus == "Installed" -> ConsoleReadinessState.VERIFIED
        firmwareStatus.startsWith("Selected") -> ConsoleReadinessState.SELECTED
        firmwareStatus.startsWith("Update staged") -> ConsoleReadinessState.VALIDATING
        firmwareStatus.startsWith("Pending") -> ConsoleReadinessState.INSTALLING
        firmwareStatus.startsWith("Incomplete") -> ConsoleReadinessState.VERIFICATION_REQUIRED
        else -> ConsoleReadinessState.REQUIRED
    }

/**
 * Authoritative unified PlayStation 3 Console Management destination (FINISH-QA-02A & 02E).
 * Shared by CARTVAULT, Settings, BIOS Management, and standalone PS3 setup activity.
 * Always identifies both engines by their real names: ARMSX3 and RPCS3 Libretro.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Ps3Management(
    initialEngine: String = "armsx3",
    authorise: (suspend () -> Boolean)? = null,
    games: List<Game> = emptyList(),
    onOpenGuest: (Game) -> Unit = {},
    onOpenCartridge: (Game) -> Unit = onOpenGuest,
    onOpenSafeSave: (() -> Unit)? = null,
    onOpenStorageBrowser: (() -> Unit)? = null,
    onOpenShelf: (() -> Unit)? = null,
    onOpenHelp: ((String) -> Unit)? = null,
    initialSection: ConsoleManagementSection = ConsoleManagementSection.OVERVIEW,
    previewState: Ps3ManagementPreviewState? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var section by rememberSaveable {
        mutableStateOf(previewState?.initialSection ?: initialSection)
    }
    var engine by rememberSaveable { mutableStateOf(initialEngine) }
    val storage = remember(engine) { Ps3Storage(context.filesDir, engine) }
    var launchReportFeedback by remember(engine) { mutableStateOf<String?>(null) }
    var revision by remember { mutableStateOf(0) }
    var profiles by remember { mutableStateOf(emptyList<Ps3Storage.Profile>()) }
    var saves by remember { mutableStateOf(emptyList<Ps3Storage.Save>()) }
    var backups by remember { mutableStateOf(emptyList<Ps3Storage.Backup>()) }
    var hddTitles by remember(previewState) {
        mutableStateOf(previewState?.hddTitles ?: emptyList())
    }
    var engineSnapshots by remember(previewState) {
        mutableStateOf(
            previewState?.engineSnapshots ?: emptyList(),
        )
    }
    var experimentalEnabled by remember(previewState) {
        mutableStateOf(
            previewState?.experimentalEnabled
                ?: ExperimentalConsoles.allowed(context, SystemID.PLAYSTATION_3.dbname),
        )
    }
    var accessToggleBusy by remember { mutableStateOf(false) }
    var accessError by remember { mutableStateOf<String?>(null) }
    var outcome by remember(previewState) { mutableStateOf(previewState?.operationOutcome) }
    var busy by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var rename by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var exportName by remember { mutableStateOf<String?>(null) }
    var restoreName by remember { mutableStateOf<String?>(null) }
    val active = profiles.firstOrNull { it.selected }?.id

    fun recordOutcome(
        operationName: String,
        succeeded: Boolean,
        headline: String,
        detail: String,
        stage: String,
    ) {
        outcome =
            ConsoleOperationOutcome(
                operationId = UUID.randomUUID().toString().take(8),
                operationName = operationName,
                consoleName = "PlayStation 3",
                succeeded = succeeded,
                started = true,
                stage = stage,
                headline = headline,
                plainExplanation = detail,
                diagnosticReceipt = storage.firmwareEvidenceSummary(),
                canRetry = !succeeded,
            )
    }

    fun mutate(
        operationName: String,
        successHeadline: String,
        action: () -> Unit,
    ) {
        scope.launch {
            busy = true
            runCatching {
                withContext(Dispatchers.IO) {
                    check(
                        !GameProcessLock.isHeldByAnotherProcess(context),
                    ) { "Exit the running game before changing PS3 profiles, licences or saves." }
                    action()
                }
            }.fold(
                onSuccess = {
                    recordOutcome(
                        operationName = operationName,
                        succeeded = true,
                        headline = successHeadline,
                        detail = "Changes applied to ${ps3EngineDisplayName(engine)} storage only.",
                        stage = "COMPLETED",
                    )
                },
                onFailure = { error ->
                    recordOutcome(
                        operationName = operationName,
                        succeeded = false,
                        headline = "$operationName did not complete.",
                        detail = error.message ?: "Original PS3 data was retained.",
                        stage = "STORAGE_OPERATION",
                    )
                },
            )
            busy = false
            revision++
        }
    }

    val export =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            val name = exportName
            val user = active
            if (uri != null && name != null && user != null) {
                mutate("Export PS3 save", "PS3 save exported") {
                    context.contentResolver.openOutputStream(uri)?.let {
                        storage.export(user, name, it)
                    } ?: error("Export destination cannot be written.")
                }
            }
        }
    val restore =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val name = restoreName
            val user = active
            if (uri != null && name != null && user != null) {
                mutate("Restore PS3 save", "PS3 save restored") {
                    context.contentResolver.openInputStream(uri)?.let {
                        storage.restore(user, name, it, true)
                    } ?: error("Save backup cannot be opened.")
                }
            }
        }
    val licence =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val user = active
            if (uri != null && user != null) {
                mutate("Import PS3 RAP licence", "RAP licence imported") {
                    val name =
                        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                            ?: error("Licence filename is unavailable.")
                    val bytes =
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            val data = ByteArray(17)
                            var size = 0
                            while (size < data.size) {
                                val count = input.read(data, size, data.size - size)
                                if (count < 0) break
                                size += count
                            }
                            data.copyOf(size)
                        } ?: error("Licence cannot be opened.")
                    storage.importRap(user, name, bytes)
                }
            }
        }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) revision++
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(engine, revision, previewState) {
        if (previewState != null) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            profiles = storage.profiles()
            saves = profiles.firstOrNull { it.selected }?.let { storage.saves(it.id) }.orEmpty()
            backups = profiles.firstOrNull { it.selected }?.let { storage.savedBackups(it.id) }.orEmpty()
            hddTitles =
                runCatching { NativeConsoleInventory.ps3Titles(context.filesDir) }.getOrDefault(emptyList())
            engineSnapshots =
                listOf("armsx3", "rpcs3-libretro").map { id ->
                    val engineStorage = Ps3Storage(context.filesDir, id)
                    val fwStatus = engineStorage.firmwareStatus()
                    val unavail = Ps3Engine.readiness(context, id)
                    Ps3EngineStatusSnapshot(
                        engineId = id,
                        displayName = ps3EngineDisplayName(id),
                        unavailableReason = unavail,
                        firmwareStatus = fwStatus,
                        readinessState = mapPs3FirmwareReadiness(unavail, fwStatus),
                        evidenceSummary = engineStorage.firmwareEvidenceSummary(),
                        usageBytes = engineStorage.usage(),
                    )
                }
        }
    }

    val snapshots =
        if (engineSnapshots.isNotEmpty()) {
            engineSnapshots
        } else {
            listOf(
                Ps3EngineStatusSnapshot(
                    engineId = "armsx3",
                    displayName = "ARMSX3",
                    unavailableReason = null,
                    firmwareStatus = "Checking",
                    readinessState = ConsoleReadinessState.NOT_CHECKED,
                    evidenceSummary = "Checking status…",
                    usageBytes = 0L,
                ),
                Ps3EngineStatusSnapshot(
                    engineId = "rpcs3-libretro",
                    displayName = "RPCS3 Libretro",
                    unavailableReason = null,
                    firmwareStatus = "Checking",
                    readinessState = ConsoleReadinessState.NOT_CHECKED,
                    evidenceSummary = "Checking status…",
                    usageBytes = 0L,
                ),
            )
        }

    val selectedSnapshot = snapshots.firstOrNull { it.engineId == engine } ?: snapshots.first()
    val anyEngineAvailable = snapshots.any { it.unavailableReason == null }
    val anyEngineReady = snapshots.any { it.readinessState == ConsoleReadinessState.VERIFIED }
    val allEnginesReady = snapshots.all { it.readinessState == ConsoleReadinessState.VERIFIED }
    val ps3Games =
        remember(games) {
            games.filter { it.systemId == SystemID.PLAYSTATION_3.dbname }
        }
    val detectedGameCount = previewState?.detectedShelfGames ?: ps3Games.size

    fun launchIndependentFirmwareSetup(targetEngineId: String) {
        scope.launch {
            val allowed = authorise?.invoke() ?: true
            if (!allowed) {
                recordOutcome(
                    operationName = "Prepare PS3 firmware (${ps3EngineDisplayName(targetEngineId)})",
                    succeeded = false,
                    headline = "Manager authorisation required.",
                    detail = "Verify as a Manager profile to prepare PlayStation 3 firmware.",
                    stage = "AUTHORISATION",
                )
            } else {
                runCatching {
                    context.startActivity(
                        Intent()
                            .setClassName(context, Ps3Engine.ACTIVITY)
                            .putExtra("cartdeck.engine", targetEngineId)
                            .putExtra("cartdeck.setup", true),
                    )
                }.onFailure {
                    recordOutcome(
                        operationName = "Prepare PS3 firmware (${ps3EngineDisplayName(targetEngineId)})",
                        succeeded = false,
                        headline = "PS3 firmware setup activity is unavailable in this build.",
                        detail = "Check PS3 engine availability under Advanced.",
                        stage = "ENGINE_AVAILABILITY",
                    )
                }
            }
        }
    }

    val headerPills =
        listOf(
            StatusPill("Experimental", StatusTone.WARNING),
            StatusPill(
                if (experimentalEnabled) "Enabled" else "Disabled",
                if (experimentalEnabled) StatusTone.POSITIVE else StatusTone.NEUTRAL,
            ),
            StatusPill(
                if (anyEngineAvailable) "ARMSX3 & RPCS3 Libretro" else "Engines unavailable",
                if (anyEngineAvailable) StatusTone.INFO else StatusTone.ERROR,
            ),
            StatusPill(
                when {
                    allEnginesReady -> "Both engines verified"
                    anyEngineReady -> "1 engine verified"
                    else -> "Firmware setup required"
                },
                if (anyEngineReady) StatusTone.POSITIVE else StatusTone.WARNING,
            ),
        )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ConsoleManagementHeader(
            consoleName = "PlayStation 3",
            subtitle = "Unified ARMSX3 & RPCS3 Libretro management · One PS3UPDAT.PUP serves both engines",
            iconRes = com.swordfish.lemuroid.lib.R.drawable.game_system_ps3,
            statusPills = headerPills,
            onOpenHelp = onOpenHelp?.let { open -> { open("ps3_setup") } },
        )

        ConsoleSectionTabs(selected = section, onSelect = { section = it })

        outcome?.let { current ->
            ConsoleOperationResultCard(
                outcome = current,
                onRetry =
                    if (current.canRetry && !busy) {
                        { launchIndependentFirmwareSetup(engine) }
                    } else {
                        null
                    },
                onCheckEngineStatus = { section = ConsoleManagementSection.ADVANCED },
                onReturnToSetup =
                    if (section != ConsoleManagementSection.SETUP) {
                        { section = ConsoleManagementSection.SETUP }
                    } else {
                        null
                    },
                onReportProblem = {
                    openConsoleSupportReport(
                        context = context,
                        consoleName = "PlayStation 3",
                        engineName = ps3EngineDisplayName(engine),
                        operationName = current.operationName,
                        stage = current.stage,
                        technicalDetails = current.technicalDetails,
                        diagnosticReceipt = current.diagnosticReceipt,
                    )
                },
                onDismiss = { outcome = null },
            )
        }

        when (section) {
            ConsoleManagementSection.OVERVIEW -> {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Console status",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        StatusMetricRow("Classification", "Experimental", StatusTone.WARNING)
                        StatusMetricRow(
                            "Current access",
                            if (experimentalEnabled) "Enabled on this device" else "Disabled (Manager opt-in required)",
                            if (experimentalEnabled) StatusTone.POSITIVE else StatusTone.NEUTRAL,
                        )
                        snapshots.forEach { snap ->
                            StatusMetricRow(
                                label = "${snap.displayName} firmware",
                                value = snap.readinessState.label,
                                tone = snap.readinessState.tone,
                            )
                        }
                        StatusMetricRow(
                            "Detected PS3 games",
                            if (detectedGameCount == 0 && hddTitles.isEmpty()) {
                                "0 games detected"
                            } else {
                                "$detectedGameCount Shelf · ${hddTitles.size} HDD"
                            },
                            if (detectedGameCount > 0 || hddTitles.isNotEmpty()) {
                                StatusTone.POSITIVE
                            } else {
                                StatusTone.NEUTRAL
                            },
                        )
                        HorizontalDivider()
                        val nextRecommendation =
                            when {
                                !anyEngineAvailable -> "Check PS3 engine availability under Advanced."
                                !experimentalEnabled -> "Enable PlayStation 3 experimental access below."
                                !anyEngineReady ->
                                    "Open Setup to select PS3UPDAT.PUP and prepare ARMSX3 or RPCS3 Libretro."
                                !allEnginesReady ->
                                    "One PS3 engine is verified. Launch from Games or prepare the second engine " +
                                        "in Setup."
                                else ->
                                    "Both PS3 engines have verified firmware. Launch a title from Games or " +
                                        "Shelf to observe gameplay."
                            }
                        Text(
                            "Recommended next action: $nextRecommendation",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = {
                                    section =
                                        if (anyEngineReady) {
                                            ConsoleManagementSection.GAMES
                                        } else {
                                            ConsoleManagementSection.SETUP
                                        }
                                },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(if (anyEngineReady) "Open PS3 Games" else "Complete PS3 Setup")
                            }
                            OutlinedButton(
                                onClick = {
                                    if (!accessToggleBusy) {
                                        accessToggleBusy = true
                                        accessError = null
                                        scope.launch {
                                            try {
                                                val ok =
                                                    ExperimentalConsoles.change(
                                                        context,
                                                        SystemID.PLAYSTATION_3.dbname,
                                                        !experimentalEnabled,
                                                        authorise ?: { true },
                                                    )
                                                experimentalEnabled =
                                                    ExperimentalConsoles.allowed(
                                                        context,
                                                        SystemID.PLAYSTATION_3.dbname,
                                                    )
                                                if (!ok) {
                                                    accessError =
                                                        "Manager verification is required to change " +
                                                        "experimental access."
                                                }
                                            } finally {
                                                accessToggleBusy = false
                                            }
                                        }
                                    }
                                },
                                enabled = !accessToggleBusy,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(
                                    if (experimentalEnabled) {
                                        "Disable experimental access"
                                    } else {
                                        "Enable experimental access"
                                    },
                                )
                            }
                            if (onOpenShelf != null) {
                                TextButton(onClick = onOpenShelf, modifier = Modifier.heightIn(min = 44.dp)) {
                                    Text("Return to Shelf")
                                }
                            }
                        }
                        if (!accessError.isNullOrBlank()) {
                            Text(
                                accessError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            ConsoleManagementSection.SETUP -> {
                val fwSource = ConsoleFirmwareSources.PS3_SYSTEM_FIRMWARE
                SetupStepCard(
                    stepNumber = 1,
                    title = "Official PS3 system software (${fwSource.expectedFilename})",
                    status =
                        when {
                            allEnginesReady -> ConsoleReadinessState.VERIFIED
                            anyEngineReady -> ConsoleReadinessState.INSTALLED
                            else -> ConsoleReadinessState.REQUIRED
                        },
                    description = fwSource.guidance,
                    footnote = fwSource.validationNote,
                ) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fwSource.officialUrl)))
                            }.onFailure {
                                recordOutcome(
                                    operationName = "Open PlayStation Support",
                                    succeeded = false,
                                    headline = "Could not open browser.",
                                    detail = "Open PlayStation Support in your browser and download PS3UPDAT.PUP.",
                                    stage = "EXTERNAL_BROWSER",
                                )
                            }
                        },
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Text("Get official PS3UPDAT.PUP (PlayStation Support)")
                    }
                }

                snapshots.forEachIndexed { index, snap ->
                    SetupStepCard(
                        stepNumber = index + 2,
                        title = "${snap.displayName} firmware preparation",
                        status = snap.readinessState,
                        description =
                            snap.unavailableReason ?: buildString {
                                append("Status: ${snap.firmwareStatus}. ")
                                append(
                                    "Independent firmware preparation runs directly without launching a " +
                                        "commercial game.",
                                )
                            },
                        footnote =
                            "Storage: ${snap.usageBytes / 1048576} MiB · ${snap.evidenceSummary}",
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Button(
                                onClick = {
                                    engine = snap.engineId
                                    launchIndependentFirmwareSetup(snap.engineId)
                                },
                                enabled = snap.unavailableReason == null && !busy,
                                modifier = Modifier.heightIn(min = 44.dp),
                            ) {
                                Text(
                                    if (snap.readinessState == ConsoleReadinessState.VERIFIED) {
                                        "Verify / Replace ${snap.displayName} firmware"
                                    } else {
                                        "Prepare ${snap.displayName} firmware"
                                    },
                                )
                            }
                        }
                    }
                }

                SetupStepCard(
                    stepNumber = 4,
                    title = "Game detection & gameplay attempt",
                    status =
                        if (anyEngineReady && detectedGameCount > 0) {
                            ConsoleReadinessState.READY_TO_ATTEMPT_GAMEPLAY
                        } else {
                            ConsoleReadinessState.NOT_CHECKED
                        },
                    description =
                        "Firmware verification confirms required system modules only — it does not certify " +
                            "gameplay for every title. Launch from Games or Shelf to observe gameplay.",
                ) {
                    OutlinedButton(
                        onClick = { section = ConsoleManagementSection.GAMES },
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Text("Open PS3 Games")
                    }
                }
            }

            ConsoleManagementSection.GAMES -> {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "PlayStation 3 games",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "Shelf cartridges: $detectedGameCount · Installed HDD titles: ${hddTitles.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (ps3Games.isEmpty() && hddTitles.isEmpty()) {
                            Text(
                                "No PlayStation 3 cartridges detected yet. Add PS3 folders or disc packages to " +
                                    "your ROM library and refresh, then prepare firmware in Setup.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        } else {
                            ps3Games.take(12).forEach { game ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                                ) {
                                    Column(
                                        Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            game.displayName(),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                onClick = { onOpenGuest(game) },
                                                enabled = anyEngineReady && !busy,
                                                modifier = Modifier.heightIn(min = 44.dp),
                                            ) {
                                                Text("Play")
                                            }
                                            OutlinedButton(
                                                onClick = { onOpenCartridge(game) },
                                                modifier = Modifier.heightIn(min = 44.dp),
                                            ) {
                                                Text("Open Cartridge")
                                            }
                                        }
                                    }
                                }
                            }
                            if (hddTitles.isNotEmpty()) {
                                HorizontalDivider()
                                Text(
                                    "Installed PS3 HDD titles",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                hddTitles.take(12).forEach { title ->
                                    Text(
                                        "${title.title} (${title.id}) · ${ps3EngineDisplayName(title.engine)}",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (!anyEngineReady) {
                                Button(
                                    onClick = { section = ConsoleManagementSection.SETUP },
                                    modifier = Modifier.heightIn(min = 44.dp),
                                ) {
                                    Text("Complete PS3 Setup")
                                }
                            }
                            onOpenSafeSave?.let { open ->
                                OutlinedButton(onClick = open, modifier = Modifier.heightIn(min = 44.dp)) {
                                    Text("SafeSave · backup library")
                                }
                            }
                            onOpenShelf?.let { open ->
                                TextButton(onClick = open, modifier = Modifier.heightIn(min = 44.dp)) {
                                    Text("Return to Shelf")
                                }
                            }
                        }
                    }
                }
            }

            ConsoleManagementSection.ADVANCED -> {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Engine storage, licences & virtual users",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            snapshots.forEach { snap ->
                                val activeEngine = snap.engineId == engine
                                if (activeEngine) {
                                    Button(
                                        onClick = { engine = snap.engineId },
                                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                    ) {
                                        Text(snap.displayName)
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = { engine = snap.engineId },
                                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                    ) {
                                        Text(snap.displayName)
                                    }
                                }
                            }
                        }
                        StatusMetricRow(
                            "Selected engine",
                            selectedSnapshot.displayName,
                            StatusTone.INFO,
                        )
                        StatusMetricRow(
                            "Engine firmware",
                            selectedSnapshot.firmwareStatus,
                            selectedSnapshot.readinessState.tone,
                        )
                        StatusMetricRow(
                            "Engine storage",
                            "${selectedSnapshot.usageBytes / 1048576} MiB",
                            StatusTone.NEUTRAL,
                        )
                        Text(
                            selectedSnapshot.evidenceSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "Each engine retains independent firmware, virtual users, licences and saves. " +
                                "Switching engines never copies saves automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        HorizontalDivider()
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val diagnostic =
                                        withContext(Dispatchers.IO) { Ps3LaunchReceipt.read(storage.root, context) }
                                    if (diagnostic == null) {
                                        launchReportFeedback = "Launch a game with this engine first."
                                    } else {
                                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                                        if (clipboard == null) {
                                            launchReportFeedback = "Clipboard unavailable. Retry from this screen."
                                        } else {
                                            clipboard.setPrimaryClip(
                                                ClipData.newPlainText("PS3 launch report", diagnostic),
                                            )
                                            launchReportFeedback = "Last launch report copied."
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.heightIn(min = 44.dp),
                        ) {
                            Text("Copy last PS3 launch report")
                        }
                        Text(
                            launchReportFeedback ?: "Includes launches that ended before video started.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            OutlinedButton(
                                onClick = { licence.launch(arrayOf("*/*")) },
                                enabled = active != null && !busy,
                                modifier = Modifier.heightIn(min = 44.dp),
                            ) {
                                Text("Import RAP licence (16 bytes)")
                            }
                            onOpenStorageBrowser?.let { open ->
                                OutlinedButton(onClick = open, modifier = Modifier.heightIn(min = 44.dp)) {
                                    Text("Inspect PS3 storage")
                                }
                            }
                            TextButton(
                                onClick = {
                                    openConsoleSupportReport(
                                        context = context,
                                        consoleName = "PlayStation 3",
                                        engineName = selectedSnapshot.displayName,
                                        operationName = "PS3 diagnostics",
                                        stage = "ADVANCED_DIAGNOSTICS",
                                        technicalDetails =
                                            snapshots.joinToString("\n") { snap ->
                                                val status = snap.unavailableReason ?: snap.firmwareStatus
                                                "${snap.displayName}: $status · ${snap.evidenceSummary}"
                                            },
                                        diagnosticReceipt = selectedSnapshot.evidenceSummary,
                                    )
                                },
                                modifier = Modifier.heightIn(min = 44.dp),
                            ) {
                                Text("Report a Problem")
                            }
                        }
                        HorizontalDivider()
                        Text(
                            "PS3 virtual users (${selectedSnapshot.displayName})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        profiles.forEach { profile ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            "${profile.name} (User ${profile.id})",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        if (profile.selected) {
                                            ReadinessStatusPill("Active", StatusTone.POSITIVE)
                                        }
                                    }
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (!profile.selected) {
                                            TextButton(
                                                onClick = {
                                                    mutate("Select PS3 user", "Selected ${profile.name}") {
                                                        storage.select(profile.id)
                                                    }
                                                },
                                                enabled = !busy,
                                            ) { Text("Select") }
                                        }
                                        TextButton(
                                            onClick = {
                                                rename = profile.id
                                                text = profile.name
                                                editing = true
                                            },
                                            enabled = !busy,
                                        ) { Text("Rename") }
                                        if (profiles.size > 1) {
                                            TextButton(
                                                onClick = { deleting = profile.id to true },
                                                enabled = !busy,
                                            ) { Text("Remove") }
                                        }
                                    }
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                rename = null
                                text = ""
                                editing = true
                            },
                            enabled = !busy,
                            modifier = Modifier.heightIn(min = 44.dp),
                        ) { Text("Create PS3 user") }

                        HorizontalDivider()
                        Text(
                            "PS3 HDD save management (${selectedSnapshot.displayName})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (saves.isEmpty()) {
                            Text(
                                "No saves found for the selected engine and user.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        saves.forEach { save ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        "${save.title} · ${save.bytes} bytes",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        java.text.DateFormat.getDateTimeInstance().format(
                                            java.util.Date(save.modified),
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        TextButton(
                                            onClick = {
                                                exportName = save.name
                                                export.launch("${save.name}.zip")
                                            },
                                            enabled = !busy,
                                        ) { Text("Backup / Export") }
                                        TextButton(
                                            onClick = { restoreName = save.name },
                                            enabled = !busy,
                                        ) { Text("Restore / Import") }
                                        TextButton(
                                            onClick = { deleting = save.name to false },
                                            enabled = !busy,
                                        ) { Text("Delete") }
                                    }
                                }
                            }
                        }
                        backups.forEach { backup ->
                            TextButton(
                                onClick = { deleting = backup.directory to false },
                                enabled = !busy,
                            ) {
                                Text("Restore backup: ${backup.saveName}")
                            }
                        }
                        Text(
                            "PS3 save imports require complete PARAM.SFO and PARAM.PFD data. " +
                                "Account-bound saves may require their original user.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (editing) {
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(if (rename == null) "Create PS3 user" else "Rename PS3 user") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(64) },
                    label = { Text("Display name") },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val name = text
                        val id = rename
                        editing = false
                        mutate(
                            if (id == null) "Create PS3 user" else "Rename PS3 user",
                            "PS3 user updated",
                        ) {
                            if (id == null) storage.create(name) else storage.rename(id, name)
                        }
                    },
                    enabled = text.isNotBlank(),
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } },
        )
    }

    deleting?.let { (name, profile) ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = {
                Text(
                    when {
                        profile -> "Remove PS3 user?"
                        backups.any { it.directory == name } -> "Restore backup?"
                        else -> "Delete PS3 save?"
                    },
                )
            },
            text = {
                Text(
                    "The original data will be retained in an automatic backup. " +
                        "This affects only ${ps3EngineDisplayName(engine)}.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    mutate("Update PS3 storage", "PS3 storage updated") {
                        if (profile) {
                            storage.removeProfile(name, true)
                        } else if (backups.any { it.directory == name }) {
                            storage.restoreBackup(requireNotNull(active), name, true)
                        } else {
                            storage.deleteSave(requireNotNull(active), name, true)
                        }
                    }
                }) { Text("Confirm") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }

    restoreName?.let { name ->
        AlertDialog(
            onDismissRequest = { restoreName = null },
            title = { Text("Restore $name?") },
            text = {
                Text(
                    "Your current save is backed up before replacement. " +
                        "Import only a complete save for the selected PS3 user.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    restore.launch(arrayOf("application/zip", "application/octet-stream"))
                }) { Text("Choose backup") }
            },
            dismissButton = { TextButton(onClick = { restoreName = null }) { Text("Cancel") } },
        )
    }
}
