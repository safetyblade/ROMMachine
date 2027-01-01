package com.swordfish.lemuroid.app.mobile.feature.settings.bios

import android.app.Activity
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.swordfish.lemuroid.app.mobile.feature.console.ConsoleFirmwareSources
import com.swordfish.lemuroid.app.mobile.feature.console.ConsoleManagementHeader
import com.swordfish.lemuroid.app.mobile.feature.console.ConsoleManagementSection
import com.swordfish.lemuroid.app.mobile.feature.console.ConsoleOperationOutcome
import com.swordfish.lemuroid.app.mobile.feature.console.ConsoleOperationParser
import com.swordfish.lemuroid.app.mobile.feature.console.ConsoleOperationProgressCard
import com.swordfish.lemuroid.app.mobile.feature.console.ConsoleOperationResultCard
import com.swordfish.lemuroid.app.mobile.feature.console.ConsoleReadinessState
import com.swordfish.lemuroid.app.mobile.feature.console.ReadinessStatusPill
import com.swordfish.lemuroid.app.mobile.feature.console.StatusPill
import com.swordfish.lemuroid.app.mobile.feature.console.StatusTone
import com.swordfish.lemuroid.app.mobile.feature.console.openConsoleSupportReport
import com.swordfish.lemuroid.app.shared.game.vita.VitaInstalledCatalogue
import com.swordfish.lemuroid.app.shared.game.vita.VitaLaunchContract
import com.swordfish.lemuroid.app.shared.game.vita.VitaReadiness
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

internal enum class VitaCatalogueStatus(
    val label: String,
    val tone: StatusTone,
) {
    NOT_YET_CHECKED("Not yet checked", StatusTone.NEUTRAL),
    CHECKING("Checking installed games", StatusTone.INFO),
    EMPTY("No installed games found", StatusTone.NEUTRAL),
    POPULATED("Installed games found", StatusTone.POSITIVE),
    REFRESH_FAILED("Previous refresh failed", StatusTone.ERROR),
    ENGINE_UNAVAILABLE("Engine unavailable", StatusTone.ERROR),
    SETUP_INCOMPLETE("Setup incomplete", StatusTone.WARNING),
}

/**
 * Deterministic preview/fixture state for UI verification and screenshot tests.
 * Never used in production calls where real Vita3K readiness and catalogue stores apply.
 */
internal data class VitaManagementPreviewState(
    val initialSection: ConsoleManagementSection = ConsoleManagementSection.OVERVIEW,
    val engineUnavailableReason: String? = null,
    val firmwareObserved: Boolean? = null,
    val fontsObserved: Boolean? = null,
    val evidenceSummary: String = "No native installation receipt.",
    val activeOperationName: String? = null,
    val activeStageLabel: String? = null,
    val activeProgressDetail: String? = null,
    val activeProgress: Float? = null,
    val operationOutcome: ConsoleOperationOutcome? = null,
    val nativeTitles: List<VitaInstalledCatalogue.Title>? = null,
    val refreshFailed: Boolean = false,
    val lastRefreshLabel: String? = null,
    val freeStorageMiB: Long = 8192L,
    val needsLicense: Boolean = false,
)

private enum class VitaComponentTarget(
    val operationLabel: String,
    val operationExtra: String?,
) {
    MAIN_FIRMWARE("Install PS Vita main firmware (PSVUPDAT.PUP)", VitaLaunchContract.FIRMWARE),
    SYSTEM_FONTS("Install PS Vita system fonts (PSP2UPDAT.PUP)", VitaLaunchContract.FIRMWARE),
    VERIFY_READINESS("Verify PS Vita firmware and fonts", null),
    INSTALL_GAME("Install PS Vita game package", VitaLaunchContract.GAME),
    IMPORT_LICENSE("Import PS Vita licence", VitaLaunchContract.LICENSE),
    REFRESH_TITLES("Refresh installed PS Vita games", null),
}

/**
 * Authoritative unified PlayStation Vita Console Management destination (FINISH-QA-02A–02D).
 * Provides four clearly separated sections (Overview, Setup, Games, Advanced) so players never
 * get redirected to general BIOS Management to complete setup.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VitaManagement(
    authorise: suspend () -> Boolean,
    onCatalogueChanged: suspend (Boolean) -> Unit,
    contentManagement: Boolean = true,
    titleDatabase: com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase? = null,
    onOpenFirmware: (() -> Unit)? = null,
    games: List<Game> = emptyList(),
    actionsEnabled: Boolean = true,
    onOpenGuest: (Game) -> Unit = {},
    onOpenCartridge: (Game) -> Unit = onOpenGuest,
    onOpenStorageBrowser: (() -> Unit)? = null,
    onOpenSafeSave: (() -> Unit)? = null,
    onOpenShelf: (() -> Unit)? = null,
    onOpenHelp: ((String) -> Unit)? = null,
    initialSection: ConsoleManagementSection = ConsoleManagementSection.OVERVIEW,
    previewState: VitaManagementPreviewState? = null,
    initialDataTitle: String? = null,
    library: @Composable (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var section by rememberSaveable {
        mutableStateOf(
            if (initialDataTitle != null) {
                ConsoleManagementSection.GAMES
            } else {
                previewState?.initialSection ?: initialSection
            },
        )
    }
    var dataPage by rememberSaveable { mutableStateOf(initialDataTitle != null) }
    var activeTarget by rememberSaveable { mutableStateOf<VitaComponentTarget?>(null) }
    var lastAttemptedTarget by rememberSaveable { mutableStateOf<VitaComponentTarget?>(null) }
    var busy by rememberSaveable { mutableStateOf(previewState?.activeOperationName != null) }
    var activeStage by rememberSaveable {
        mutableStateOf(previewState?.activeStageLabel ?: "Preparing")
    }
    var activeDetail by rememberSaveable {
        mutableStateOf(previewState?.activeProgressDetail ?: "")
    }
    var setJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var siblings by remember { mutableStateOf(emptyList<VitaDocument>()) }
    var completedPackage by remember { mutableStateOf(false) }
    var selectedTitle by remember { mutableStateOf<String?>(null) }
    var folderError by remember { mutableStateOf("") }
    var retryPackage by rememberSaveable { mutableStateOf<String?>(null) }
    var needsLicense by rememberSaveable { mutableStateOf(previewState?.needsLicense ?: false) }
    var pendingUri by rememberSaveable { mutableStateOf<String?>(null) }
    var inspection by rememberSaveable { mutableStateOf<String?>(null) }
    var authorisedForPending by rememberSaveable { mutableStateOf(false) }
    var lastOutcome by remember(previewState) { mutableStateOf(previewState?.operationOutcome) }
    var refreshFailed by rememberSaveable { mutableStateOf(previewState?.refreshFailed ?: false) }
    var lastRefreshTime by rememberSaveable { mutableStateOf(previewState?.lastRefreshLabel) }
    var firmwareLastResult by rememberSaveable { mutableStateOf<String?>(null) }
    var fontsLastResult by rememberSaveable { mutableStateOf<String?>(null) }
    var nativeTitles by remember(previewState) {
        mutableStateOf(previewState?.nativeTitles ?: VitaInstalledCatalogue.read(context))
    }
    var stateRevision by remember { mutableStateOf(0) }

    val unavailable =
        remember(previewState, stateRevision) {
            if (previewState != null) {
                previewState.engineUnavailableReason
            } else {
                VitaReadiness.runtimeUnavailable(context)
            }
        }
    val readinessState =
        remember(previewState, stateRevision) {
            if (previewState != null) {
                VitaReadiness.Components(previewState.firmwareObserved, previewState.fontsObserved)
            } else {
                VitaReadiness.components(context)
            }
        }
    val evidenceSummary =
        remember(previewState, stateRevision) {
            previewState?.evidenceSummary ?: VitaReadiness.firmwareEvidenceSummary(context)
        }
    val freeStorageMiB =
        remember(previewState, stateRevision) {
            previewState?.freeStorageMiB ?: (context.filesDir.usableSpace / 1048576L)
        }

    val host =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val target = activeTarget ?: VitaComponentTarget.VERIFY_READINESS
            val explicit = target == VitaComponentTarget.INSTALL_GAME
            scope.launch {
                try {
                    val rawReceipt = result.data?.getStringExtra(VitaLaunchContract.EXTRA_RECEIPT)
                    val succeeded = result.resultCode == Activity.RESULT_OK
                    if (target == VitaComponentTarget.INSTALL_GAME || succeeded) {
                        needsLicense = result.data?.getBooleanExtra(VitaLaunchContract.NEEDS_LICENSE, false) == true
                    }
                    stateRevision++
                    val latestEvidence = VitaReadiness.firmwareEvidenceSummary(context)
                    var parsedOutcome =
                        ConsoleOperationParser.parseVitaOutcome(
                            operationName = target.operationLabel,
                            operationId = UUID.randomUUID().toString().take(8),
                            succeeded = succeeded,
                            rawReceipt = rawReceipt,
                            evidenceSummary = latestEvidence,
                        )
                    when (target) {
                        VitaComponentTarget.MAIN_FIRMWARE ->
                            firmwareLastResult =
                                if (succeeded) "Main firmware package processed." else parsedOutcome.headline
                        VitaComponentTarget.SYSTEM_FONTS ->
                            fontsLastResult =
                                if (succeeded) "System font package processed." else parsedOutcome.headline
                        VitaComponentTarget.REFRESH_TITLES -> {
                            if (succeeded) {
                                refreshFailed = false
                                lastRefreshTime =
                                    java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
                                        .format(java.util.Date())
                            } else {
                                refreshFailed = true
                            }
                        }
                        else -> Unit
                    }
                    if (succeeded && contentManagement && !needsLicense) {
                        activeStage = "Reconciling Shelf"
                        activeDetail = "Updating installed PlayStation Vita titles…"
                        onCatalogueChanged(explicit)
                        nativeTitles = VitaInstalledCatalogue.read(context)
                        if (target == VitaComponentTarget.INSTALL_GAME) {
                            retryPackage = null
                            selectedTitle = result.data?.getStringExtra(VitaLaunchContract.EXTRA_TITLE_ID)
                            completedPackage = true
                            parsedOutcome =
                                parsedOutcome.copy(
                                    completionNote =
                                        if (siblings.isEmpty()) {
                                            "Application installed. Keep the installer until you’ve tested Play. " +
                                                "Use Additional Data if the port requires resources."
                                        } else {
                                            "Application installed. Review the accompanying files below before playing."
                                        },
                                )
                        } else if (target == VitaComponentTarget.IMPORT_LICENSE && retryPackage != null) {
                            parsedOutcome =
                                parsedOutcome.copy(
                                    recommendedNextAction = "Retry the selected game package to verify this licence.",
                                )
                        }
                    }
                    lastOutcome = parsedOutcome
                } catch (error: Exception) {
                    if (target == VitaComponentTarget.REFRESH_TITLES) refreshFailed = true
                    lastOutcome =
                        ConsoleOperationOutcome(
                            operationId = UUID.randomUUID().toString().take(8),
                            operationName = target.operationLabel,
                            consoleName = "PlayStation Vita",
                            succeeded = false,
                            started = true,
                            stage = "SHELF_RECONCILIATION",
                            headline = "Vita operation returned, but Shelf reconciliation failed.",
                            plainExplanation =
                                "Existing cartridge records and source files have been retained. " +
                                    "Retry refresh to synchronise your installed Vita titles.",
                            technicalDetails = "${error.javaClass.simpleName}: ${error.message.orEmpty()}",
                            diagnosticReceipt = VitaReadiness.firmwareEvidenceSummary(context),
                            canRetry = true,
                            canCheckEngineStatus = true,
                        )
                } finally {
                    busy = false
                    activeTarget = null
                    authorisedForPending = false
                    stateRevision++
                }
            }
        }

    fun launchHost(
        target: VitaComponentTarget,
        uri: Uri?,
    ) {
        val intent = Intent().setClassName(context, VitaLaunchContract.ACTIVITY)
        if (target.operationExtra == null) {
            intent.putExtra(VitaLaunchContract.EXTRA_DISCOVER, true)
        } else {
            intent.putExtra(VitaLaunchContract.EXTRA_OPERATION, target.operationExtra)
            intent.data = uri
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        activeStage = if (target.operationExtra == null) "Verifying" else "Installing"
        activeDetail = target.operationLabel
        try {
            host.launch(intent)
            if (target == VitaComponentTarget.INSTALL_GAME) retryPackage = uri?.toString()
        } catch (_: android.content.ActivityNotFoundException) {
            lastOutcome =
                ConsoleOperationOutcome(
                    operationId = UUID.randomUUID().toString().take(8),
                    operationName = target.operationLabel,
                    consoleName = "PlayStation Vita",
                    succeeded = false,
                    started = false,
                    stage = "ENGINE_AVAILABILITY",
                    headline = "PlayStation Vita installer is unavailable in this build.",
                    plainExplanation =
                        "The Vita3K host activity could not be opened. Check engine availability under Advanced.",
                    recommendedNextAction = "Review engine status under Advanced or report this build issue.",
                    technicalDetails = "ActivityNotFoundException: ${VitaLaunchContract.ACTIVITY}",
                    diagnosticReceipt = evidenceSummary,
                    canRetry = false,
                    canCheckEngineStatus = true,
                )
            busy = false
            activeTarget = null
            authorisedForPending = false
        }
    }

    fun reviewSelection(uri: Uri?) {
        val target = activeTarget
        if (uri == null || target == null) {
            busy = false
            activeTarget = null
            authorisedForPending = false
            lastOutcome =
                ConsoleOperationOutcome(
                    operationId = UUID.randomUUID().toString().take(8),
                    operationName = target?.operationLabel ?: "PlayStation Vita file selection",
                    consoleName = "PlayStation Vita",
                    succeeded = false,
                    cancelled = true,
                    started = false,
                    stage = "FILE_SELECTION",
                    headline = "File selection cancelled",
                    plainExplanation = "No files were modified.",
                    completionNote = "Installation did not start.",
                    recommendedNextAction = "Select a file when ready to continue.",
                )
        } else {
            activeStage = "Validating"
            activeDetail = "Inspecting selected file header and storage requirements…"
            scope.launch {
                if (authorise()) {
                    val result =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                inspectVitaSelection(
                                    context,
                                    uri,
                                    requireNotNull(target.operationExtra),
                                )
                            }
                        }
                    result.fold(
                        onSuccess = { summary ->
                            authorisedForPending = true
                            pendingUri = uri.toString()
                            inspection = summary
                        },
                        onFailure = { error ->
                            lastOutcome =
                                ConsoleOperationOutcome(
                                    operationId = UUID.randomUUID().toString().take(8),
                                    operationName = target.operationLabel,
                                    consoleName = "PlayStation Vita",
                                    succeeded = false,
                                    started = true,
                                    stage = "PREFLIGHT_VALIDATION",
                                    headline = "Selected file did not pass validation.",
                                    plainExplanation =
                                        error.message
                                            ?: "The selected file could not be verified before installation.",
                                    completionNote = "Native installation did not start.",
                                    recommendedNextAction = "Select a valid official package and try again.",
                                    technicalDetails =
                                        "${error.javaClass.simpleName}: ${error.message.orEmpty()}",
                                    diagnosticReceipt = evidenceSummary,
                                    canRetry = true,
                                )
                            busy = false
                            activeTarget = null
                            authorisedForPending = false
                        },
                    )
                } else {
                    lastOutcome =
                        ConsoleOperationOutcome(
                            operationId = UUID.randomUUID().toString().take(8),
                            operationName = target.operationLabel,
                            consoleName = "PlayStation Vita",
                            succeeded = false,
                            started = false,
                            stage = "AUTHORISATION",
                            headline = "Manager authorisation required.",
                            plainExplanation =
                                "Verify as a Manager profile to install or change Vita system files.",
                            completionNote = "Operation did not start.",
                            canRetry = true,
                        )
                    busy = false
                    activeTarget = null
                    authorisedForPending = false
                }
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), ::reviewSelection)
    val packagePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { files ->
            if (files.isEmpty()) {
                reviewSelection(null)
            } else {
                setJob =
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                require(files.size <= 32) { "Select one game and up to 31 data archives." }
                                inspectInstallSet(
                                    context,
                                    files.map { uri ->
                                        val name =
                                            androidx.documentfile.provider.DocumentFile.fromSingleUri(
                                                context,
                                                uri,
                                            )?.name
                                        VitaDocument(requireNotNull(name) { "Cannot read filename." }, uri)
                                    },
                                ) { activeDetail = it }
                            }
                        }.onSuccess { (game, archives) ->
                            siblings = archives
                            reviewSelection(game.uri)
                        }.onFailure {
                            folderError =
                                when (it) {
                                    is kotlinx.coroutines.CancellationException -> "Inspection cancelled."
                                    is java.io.IOException -> "Check archive integrity, free space and file access."
                                    is SecurityException -> "Select the package again to restore access."
                                    else -> it.message ?: "Select one Vita package."
                                }
                            busy = false
                            activeTarget = null
                        }
                    }
            }
        }
    val folderPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri == null) {
                busy = false
                activeTarget = null
            } else {
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { vitaFolder(context, uri) } }
                        .onSuccess { (vpk, archives) ->
                            siblings = archives
                            reviewSelection(vpk.uri)
                        }.onFailure {
                            folderError = it.message ?: "Cannot access this folder. Select the VPK separately."
                            busy = false
                            activeTarget = null
                        }
                }
            }
        }

    fun startOperation(
        target: VitaComponentTarget,
        folder: Boolean = false,
    ) {
        if (busy || unavailable != null) return
        busy = true
        activeTarget = target
        lastAttemptedTarget = target
        authorisedForPending = false
        lastOutcome = null
        activeStage = if (target.operationExtra == null) "Authorising" else "Selecting file"
        activeDetail = target.operationLabel
        if (target.operationExtra != null) {
            if (target == VitaComponentTarget.INSTALL_GAME) {
                siblings = emptyList()
                completedPackage = false
                selectedTitle = null
                folderError = ""
            }
            when {
                folder -> folderPicker.launch(null)
                target == VitaComponentTarget.INSTALL_GAME -> packagePicker.launch(arrayOf("*/*"))
                else -> picker.launch(arrayOf("*/*"))
            }
        } else {
            scope.launch {
                if (authorise()) {
                    launchHost(target, null)
                } else {
                    busy = false
                    activeTarget = null
                    lastOutcome =
                        ConsoleOperationOutcome(
                            operationId = UUID.randomUUID().toString().take(8),
                            operationName = target.operationLabel,
                            consoleName = "PlayStation Vita",
                            succeeded = false,
                            started = false,
                            stage = "AUTHORISATION",
                            headline = "Manager authorisation required.",
                            plainExplanation = "Ask a Manager to authorise this Vita check.",
                            completionNote = "Verification did not start.",
                            canRetry = true,
                        )
                }
            }
        }
    }

    fun openExternalUrl(
        url: String,
        fallbackMessage: String,
    ) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure {
                lastOutcome =
                    ConsoleOperationOutcome(
                        operationId = UUID.randomUUID().toString().take(8),
                        operationName = "Open official acquisition guide",
                        consoleName = "PlayStation Vita",
                        succeeded = false,
                        started = false,
                        stage = "EXTERNAL_BROWSER",
                        headline = "Could not open browser.",
                        plainExplanation = fallbackMessage,
                        recommendedNextAction = "Visit $url in your device browser.",
                    )
            }
    }

    inspection?.let { summary ->
        val currentTarget = activeTarget ?: VitaComponentTarget.MAIN_FIRMWARE

        fun cancelSelection() {
            inspection = null
            pendingUri = null
            activeTarget = null
            busy = false
            authorisedForPending = false
            lastOutcome =
                ConsoleOperationOutcome(
                    operationId = UUID.randomUUID().toString().take(8),
                    operationName = currentTarget.operationLabel,
                    consoleName = "PlayStation Vita",
                    succeeded = false,
                    cancelled = true,
                    started = false,
                    stage = "REVIEW_CANCELLED",
                    headline = "Installation cancelled",
                    plainExplanation = "Cancelled before changes were made to PlayStation Vita storage.",
                    completionNote = "No files were installed.",
                )
        }
        AlertDialog(
            onDismissRequest = ::cancelSelection,
            title = { Text("Review PlayStation Vita installation") },
            text = {
                Text(
                    summary +
                        if (currentTarget == VitaComponentTarget.INSTALL_GAME && siblings.isNotEmpty()) {
                            "\nGame data · Review after installation\n" + siblings.joinToString("\n") { it.name }
                        } else {
                            ""
                        },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val selected = pendingUri
                    val alreadyAuthorised = authorisedForPending
                    inspection = null
                    pendingUri = null
                    authorisedForPending = false
                    if (selected == null) {
                        cancelSelection()
                    } else {
                        scope.launch {
                            if (alreadyAuthorised || authorise()) {
                                try {
                                    launchHost(currentTarget, Uri.parse(selected))
                                } catch (_: Exception) {
                                    cancelSelection()
                                }
                            } else {
                                cancelSelection()
                            }
                        }
                    }
                }) { Text("Install") }
            },
            dismissButton = {
                TextButton(onClick = ::cancelSelection) { Text("Cancel") }
            },
        )
    }

    val firmwareReadiness =
        when {
            unavailable != null -> ConsoleReadinessState.UNAVAILABLE
            busy && activeTarget == VitaComponentTarget.MAIN_FIRMWARE -> ConsoleReadinessState.INSTALLING
            readinessState.firmware == true -> ConsoleReadinessState.VERIFIED
            readinessState.firmware == false -> ConsoleReadinessState.REQUIRED
            else -> ConsoleReadinessState.VERIFICATION_REQUIRED
        }
    val fontsReadiness =
        when {
            unavailable != null -> ConsoleReadinessState.UNAVAILABLE
            busy && activeTarget == VitaComponentTarget.SYSTEM_FONTS -> ConsoleReadinessState.INSTALLING
            readinessState.fonts == true -> ConsoleReadinessState.VERIFIED
            readinessState.fonts == false -> ConsoleReadinessState.REQUIRED
            else -> ConsoleReadinessState.VERIFICATION_REQUIRED
        }
    val setupReady = unavailable == null && readinessState.ready
    val hasNativeReceipt = !evidenceSummary.contains("No native installation receipt", ignoreCase = true)

    val catalogueStatus =
        when {
            unavailable != null -> VitaCatalogueStatus.ENGINE_UNAVAILABLE
            busy && activeTarget == VitaComponentTarget.REFRESH_TITLES -> VitaCatalogueStatus.CHECKING
            refreshFailed -> VitaCatalogueStatus.REFRESH_FAILED
            !setupReady -> VitaCatalogueStatus.SETUP_INCOMPLETE
            nativeTitles == null -> VitaCatalogueStatus.NOT_YET_CHECKED
            nativeTitles.orEmpty().isEmpty() -> VitaCatalogueStatus.EMPTY
            else -> VitaCatalogueStatus.POPULATED
        }

    val installedCountLabel =
        when (catalogueStatus) {
            VitaCatalogueStatus.ENGINE_UNAVAILABLE -> "Engine unavailable"
            VitaCatalogueStatus.CHECKING -> "Checking installed games…"
            VitaCatalogueStatus.REFRESH_FAILED ->
                if (nativeTitles != null) {
                    "Previous refresh failed · ${nativeTitles?.size} retained"
                } else {
                    "Previous refresh failed"
                }
            VitaCatalogueStatus.SETUP_INCOMPLETE ->
                if (nativeTitles != null) {
                    "Setup incomplete · ${nativeTitles?.size} previously found"
                } else {
                    "Setup incomplete"
                }
            VitaCatalogueStatus.NOT_YET_CHECKED -> "Not yet checked"
            VitaCatalogueStatus.EMPTY -> "0 installed games"
            VitaCatalogueStatus.POPULATED ->
                if (nativeTitles?.size == 1) "1 installed game" else "${nativeTitles?.size ?: 0} installed games"
        }

    val completedSteps =
        listOf(
            unavailable == null,
            readinessState.firmware == true,
            readinessState.fonts == true,
            setupReady && hasNativeReceipt,
            !nativeTitles.isNullOrEmpty(),
            false,
        ).count { it }

    val lastLock = lastOutcome?.stage == "STORAGE_LOCK" && lastOutcome?.succeeded == false && !busy
    val headerPills =
        listOf(
            StatusPill("Supported console", StatusTone.POSITIVE),
            StatusPill(
                if (lastLock || unavailable != null) {
                    "Needs attention"
                } else if (setupReady) {
                    "Ready to try"
                } else {
                    "Setup incomplete"
                },
                if (setupReady && !lastLock && unavailable == null) StatusTone.POSITIVE else StatusTone.WARNING,
            ),
        )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (busy && setJob?.isActive == true) {
            TextButton(
                onClick = { setJob?.cancel() },
            ) { Text("Cancel package inspection") }
        }
        ConsoleManagementHeader(
            consoleName = "PlayStation Vita",
            subtitle =
                unavailable
                    ?: if (setupReady) installedCountLabel else "Setup progress · $completedSteps/6",
            iconRes = com.swordfish.lemuroid.lib.R.drawable.game_system_vita,
            statusPills = headerPills,
            onOpenHelp = onOpenHelp?.let { open -> { open("vita_setup") } },
        )

        if (lastLock) {
            Text("The last operation could not access storage. Close running Vita games before trying again.")
            com.swordfish.lemuroid.app.mobile.feature.help.TopicHelp("vita_storage_lock", "Resolve storage lock")
        }
        if (!setupReady && unavailable == null) {
            Text(
                "Verify firmware and fonts before installing games.",
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !busy && actionsEnabled, onClick = {
                dataPage = false
                section = if (setupReady) ConsoleManagementSection.GAMES else ConsoleManagementSection.SETUP
                if (setupReady) startOperation(VitaComponentTarget.INSTALL_GAME)
            }) {
                if (setupReady) {
                    Column {
                        Text("Install Game or Port")
                        Text("Choose file", style = MaterialTheme.typography.labelSmall)
                    }
                } else {
                    Text("Complete Setup")
                }
            }
            if (setupReady) {
                TextButton(enabled = !busy && actionsEnabled, onClick = {
                    dataPage = false
                    section = ConsoleManagementSection.GAMES
                    startOperation(VitaComponentTarget.INSTALL_GAME, true)
                }) { Text("Choose folder") }
            }
        }
        var showTools by rememberSaveable { mutableStateOf(false) }
        TextButton(onClick = {
            showTools = !showTools
        }) { Text(if (showTools) "Hide console tools" else "Setup, storage and overview") }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                ConsoleManagementSection.GAMES to "Installed Games",
                ConsoleManagementSection.GAMES to "Additional Data",
                ConsoleManagementSection.ADVANCED to "Storage Management",
                ConsoleManagementSection.SETUP to "Firmware and Dependencies",
                ConsoleManagementSection.OVERVIEW to "Overview",
            ).forEachIndexed { index, (destination, label) ->
                if (index >= 2 && !showTools) return@forEachIndexed
                val data = index == 1
                androidx.compose.material3.FilterChip(
                    selected = section == destination && dataPage == data,
                    enabled = !busy,
                    onClick = {
                        dataPage = data
                        section = destination
                    },
                    label = { Text(label) },
                )
            }
        }

        if (busy || previewState?.activeOperationName != null) {
            ConsoleOperationProgressCard(
                operationName = previewState?.activeOperationName ?: activeTarget?.operationLabel ?: "Vita operation",
                stageLabel = previewState?.activeStageLabel ?: activeStage,
                detail =
                    (previewState?.activeProgressDetail ?: activeDetail).ifBlank {
                        "Keep CARTDECK open while PlayStation Vita completes this step."
                    },
                progress = previewState?.activeProgress,
            )
        }

        lastOutcome?.let { outcome ->
            var details by remember(outcome) { mutableStateOf(false) }
            if (outcome.succeeded) {
                TextButton(onClick = { details = !details }) {
                    Text("${outcome.operationName} · Complete · " + if (details) "Hide receipt" else "View receipt")
                }
                if (!details) return@let
            }
            ConsoleOperationResultCard(
                outcome = outcome,
                onRetry =
                    if (outcome.canRetry && !busy && unavailable == null) {
                        {
                            val target = lastAttemptedTarget ?: VitaComponentTarget.VERIFY_READINESS
                            startOperation(target)
                        }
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
                        consoleName = "PlayStation Vita",
                        engineName = "Vita3K",
                        operationName = outcome.operationName,
                        stage = outcome.stage,
                        technicalDetails = outcome.technicalDetails,
                        diagnosticReceipt = outcome.diagnosticReceipt,
                    )
                },
                onDismiss = { lastOutcome = null },
            )
        }

        when (section) {
            ConsoleManagementSection.OVERVIEW -> {
                VitaOverviewSection(
                    unavailable = unavailable,
                    firmwareReadiness = firmwareReadiness,
                    fontsReadiness = fontsReadiness,
                    hasNativeReceipt = hasNativeReceipt,
                    setupReady = setupReady,
                    completedSteps = completedSteps,
                    onOpenSetup = { section = ConsoleManagementSection.SETUP },
                    onOpenGames = { section = ConsoleManagementSection.GAMES },
                    onOpenAdvanced = { section = ConsoleManagementSection.ADVANCED },
                    onOpenShelf = onOpenShelf,
                )
            }

            ConsoleManagementSection.SETUP -> {
                VitaDependencyManager(authorise, !busy && actionsEnabled) { stateRevision++ }
                VitaSetupSection(
                    unavailable = unavailable,
                    firmwareReadiness = firmwareReadiness,
                    fontsReadiness = fontsReadiness,
                    firmwareLastResult = firmwareLastResult,
                    fontsLastResult = fontsLastResult,
                    evidenceSummary = evidenceSummary,
                    hasNativeReceipt = hasNativeReceipt,
                    setupReady = setupReady,
                    installedTitleCount = nativeTitles?.size,
                    busy = busy,
                    onOpenFirmwareGuide = {
                        openExternalUrl(
                            ConsoleFirmwareSources.VITA_MAIN_FIRMWARE.officialUrl,
                            "Open PlayStation Support in your browser and download official PS Vita system " +
                                "software (PSVUPDAT.PUP).",
                        )
                    },
                    onSelectFirmware = { startOperation(VitaComponentTarget.MAIN_FIRMWARE) },
                    onOpenFontsGuide = {
                        openExternalUrl(
                            ConsoleFirmwareSources.VITA_FONT_PACKAGE.officialUrl,
                            "Open the Vita3K quickstart guide in your browser for the official PS Vita font " +
                                "package (PSP2UPDAT.PUP).",
                        )
                    },
                    onSelectFonts = { startOperation(VitaComponentTarget.SYSTEM_FONTS) },
                    onVerifyReadiness = { startOperation(VitaComponentTarget.VERIFY_READINESS) },
                    onOpenGames = { section = ConsoleManagementSection.GAMES },
                    onOpenShelf = onOpenShelf,
                )
            }

            ConsoleManagementSection.GAMES -> {
                if (dataPage) {
                    VitaResourceBrowser(
                        nativeTitles.orEmpty(),
                        initialDataTitle,
                        !busy && actionsEnabled,
                        authorise,
                        onRefresh = { startOperation(VitaComponentTarget.REFRESH_TITLES) },
                        onChanged = {
                            onCatalogueChanged(false)
                            stateRevision++
                        },
                    )
                } else {
                    VitaGamesSection(
                        freeStorageMiB = freeStorageMiB,
                        unavailable = unavailable,
                        setupReady = setupReady,
                        busy = busy,
                        actionsEnabled = actionsEnabled,
                        catalogueStatus = catalogueStatus,
                        nativeTitles = nativeTitles,
                        lastRefreshTime = lastRefreshTime,
                        games = games,
                        needsLicense = needsLicense,
                        hasRetryPackage = retryPackage != null,
                        manageTitle = { id ->
                            if (titleDatabase != null) {
                                androidx.compose.runtime.key(id) {
                                    var expanded by remember { mutableStateOf(false) }
                                    TextButton(onClick = { expanded = !expanded }) {
                                        Text(if (expanded) "Close management" else "Manage Game")
                                    }
                                    if (expanded) {
                                        Text("Title ID · $id", style = MaterialTheme.typography.labelSmall)
                                        VitaTitleActions(
                                            id,
                                            titleDatabase,
                                            authorise,
                                            !busy && actionsEnabled,
                                            stateRevision,
                                            dataContent = { enabled ->
                                                VitaDataAction(id, authorise, enabled) {
                                                    onCatalogueChanged(false)
                                                    stateRevision++
                                                }
                                            },
                                            onManageSaves = onOpenSafeSave,
                                        ) {
                                            nativeTitles = VitaInstalledCatalogue.read(context)
                                            if (it && selectedTitle == id) selectedTitle = null
                                            onCatalogueChanged(!it)
                                            stateRevision++
                                        }
                                    }
                                }
                            }
                        },
                        supplementary = {
                            if (folderError.isNotEmpty()) Text(folderError)
                            if (completedPackage && (siblings.isNotEmpty() || selectedTitle != null)) {
                                Text("Next steps", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (siblings.isEmpty()) {
                                        "Add resources only if the port instructions require them."
                                    } else {
                                        "Review ${siblings.size} accompanying files and confirm their destination."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                if (selectedTitle == com.swordfish.lemuroid.app.shared.game.vita.VitaGameData.GTA) {
                                    VitaDependencyManager(
                                        authorise,
                                        !busy && actionsEnabled,
                                        selectedTitle,
                                    ) { stateRevision++ }
                                }
                                if (selectedTitle == null) {
                                    nativeTitles.orEmpty().forEach { title ->
                                        TextButton(
                                            onClick = { selectedTitle = title.id },
                                        ) { Text("${title.name} · ${title.id}") }
                                    }
                                } else {
                                    TextButton(onClick = {
                                        selectedTitle = null
                                    }) {
                                        Text(
                                            "Change title · " +
                                                nativeTitles?.firstOrNull {
                                                    it.id == selectedTitle
                                                }?.name.orEmpty(),
                                        )
                                    }
                                    selectedTitle?.let { id ->
                                        androidx.compose.runtime.key(id) {
                                            VitaDataAction(id, authorise, !busy && actionsEnabled, siblings) {
                                                onCatalogueChanged(false)
                                                stateRevision++
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        onRefreshTitles = { startOperation(VitaComponentTarget.REFRESH_TITLES) },
                        onImportLicense = { startOperation(VitaComponentTarget.IMPORT_LICENSE) },
                        onRetryPackage = {
                            val selected = retryPackage ?: return@VitaGamesSection
                            busy = true
                            activeTarget = VitaComponentTarget.INSTALL_GAME
                            scope.launch {
                                try {
                                    if (authorise()) {
                                        val uri = Uri.parse(selected)
                                        val summary =
                                            withContext(Dispatchers.IO) {
                                                inspectVitaSelection(context, uri, VitaLaunchContract.GAME)
                                            }
                                        authorisedForPending = true
                                        pendingUri = selected
                                        inspection = summary
                                    } else {
                                        busy = false
                                        activeTarget = null
                                    }
                                } catch (_: Exception) {
                                    retryPackage = null
                                    busy = false
                                    activeTarget = null
                                    lastOutcome =
                                        ConsoleOperationOutcome(
                                            operationId = UUID.randomUUID().toString().take(8),
                                            operationName = VitaComponentTarget.INSTALL_GAME.operationLabel,
                                            consoleName = "PlayStation Vita",
                                            succeeded = false,
                                            started = false,
                                            stage = "DOCUMENT_ACCESS",
                                            headline = "Select the game package again.",
                                            plainExplanation =
                                                "Android file access expired for the previously selected package.",
                                            canRetry = true,
                                        )
                                }
                            }
                        },
                        onCompleteSetup = { section = ConsoleManagementSection.SETUP },
                        onOpenGuest = onOpenGuest,
                        onOpenCartridge = onOpenCartridge,
                        onOpenSafeSave = onOpenSafeSave,
                        onOpenStorageBrowser = onOpenStorageBrowser,
                        onOpenShelf = onOpenShelf,
                    )
                    library(!busy && setupReady)
                }
            }

            ConsoleManagementSection.ADVANCED -> {
                VitaAdvancedSection(
                    unavailable = unavailable,
                    evidenceSummary = evidenceSummary,
                    freeStorageMiB = freeStorageMiB,
                    busy = busy,
                    onImportLicense = { startOperation(VitaComponentTarget.IMPORT_LICENSE) },
                    onVerifyReadiness = { startOperation(VitaComponentTarget.VERIFY_READINESS) },
                    onOpenStorageBrowser = onOpenStorageBrowser,
                    onOpenSafeSave = onOpenSafeSave,
                    onOpenBiosOverview = onOpenFirmware,
                    onOpenHelp = onOpenHelp?.let { open -> { open("vita_storage_lock") } },
                    onReportProblem = {
                        openConsoleSupportReport(
                            context = context,
                            consoleName = "PlayStation Vita",
                            engineName = "Vita3K",
                            operationName = "Vita diagnostics",
                            stage = lastOutcome?.stage ?: "ADVANCED_DIAGNOSTICS",
                            technicalDetails =
                                buildString {
                                    appendLine("Engine status: ${unavailable ?: "Vita3K available"}")
                                    appendLine("Console classification: Supported")
                                    appendLine("Firmware: ${firmwareReadiness.label}")
                                    appendLine("Fonts: ${fontsReadiness.label}")
                                    appendLine("Catalogue status: ${catalogueStatus.label}")
                                    appendLine("Free storage: $freeStorageMiB MiB")
                                    lastOutcome?.technicalDetails?.takeIf { it.isNotBlank() }?.let {
                                        appendLine()
                                        appendLine(it)
                                    }
                                }.trim(),
                            diagnosticReceipt = evidenceSummary,
                        )
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VitaOverviewSection(
    unavailable: String?,
    firmwareReadiness: ConsoleReadinessState,
    fontsReadiness: ConsoleReadinessState,
    hasNativeReceipt: Boolean,
    setupReady: Boolean,
    completedSteps: Int,
    onOpenSetup: () -> Unit,
    onOpenGames: () -> Unit,
    onOpenAdvanced: () -> Unit,
    onOpenShelf: (() -> Unit)?,
) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusMetricRow("Firmware", firmwareReadiness.label, firmwareReadiness.tone)
            StatusMetricRow("Fonts", fontsReadiness.label, fontsReadiness.tone)
            if (!setupReady && unavailable == null && hasNativeReceipt) {
                Text("Already installed? Refresh installed games to check this device.")
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!setupReady) {
                    TextButton(onClick = onOpenSetup) { Text("Complete Setup ($completedSteps/6)") }
                }
                TextButton(onClick = onOpenGames) { Text(if (setupReady) "View library" else "Check installed games") }
                TextButton(onClick = onOpenAdvanced) { Text("Diagnostics") }
                if (onOpenShelf != null) TextButton(onClick = onOpenShelf) { Text("Return to Shelf") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VitaSetupSection(
    unavailable: String?,
    firmwareReadiness: ConsoleReadinessState,
    fontsReadiness: ConsoleReadinessState,
    firmwareLastResult: String?,
    fontsLastResult: String?,
    evidenceSummary: String,
    hasNativeReceipt: Boolean,
    setupReady: Boolean,
    installedTitleCount: Int?,
    busy: Boolean,
    onOpenFirmwareGuide: () -> Unit,
    onSelectFirmware: () -> Unit,
    onOpenFontsGuide: () -> Unit,
    onSelectFonts: () -> Unit,
    onVerifyReadiness: () -> Unit,
    onOpenGames: () -> Unit,
    onOpenShelf: (() -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (unavailable == null) {
            val next =
                when {
                    setupReady -> "System files are ready. Continue to your games." to onOpenGames
                    firmwareReadiness == ConsoleReadinessState.VERIFICATION_REQUIRED ||
                        fontsReadiness == ConsoleReadinessState.VERIFICATION_REQUIRED ->
                        "Check for existing system files before selecting installation packages." to onVerifyReadiness
                    firmwareReadiness != ConsoleReadinessState.VERIFIED ->
                        "Select the official main firmware file (PSVUPDAT.PUP)." to onSelectFirmware
                    fontsReadiness != ConsoleReadinessState.VERIFIED ->
                        "Select the official system font package (PSP2UPDAT.PUP)." to onSelectFonts
                    else -> "Verify the installed system files." to onVerifyReadiness
                }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Continue setup", style = MaterialTheme.typography.titleMedium)
                    Text(next.first)
                    Button(onClick = next.second, enabled = !busy) {
                        Text(if (setupReady) "Go to games" else "Next step")
                    }
                }
            }
        }
        // Step 1: Embedded Vita3K engine
        SetupStepCard(
            stepNumber = 1,
            title = "Embedded Vita3K engine",
            status = if (unavailable == null) ConsoleReadinessState.VERIFIED else ConsoleReadinessState.UNAVAILABLE,
            description =
                unavailable
                    ?: (
                        "Embedded Vita3K ARM64 runtime is packaged inside CARTDECK. " +
                            "Proprietary system files are never bundled."
                    ),
        )

        // Step 2: Main system firmware (PSVUPDAT.PUP)
        val fwSource = ConsoleFirmwareSources.VITA_MAIN_FIRMWARE
        SetupStepCard(
            stepNumber = 2,
            title = "Main system firmware (${fwSource.expectedFilename})",
            status = firmwareReadiness,
            description = fwSource.guidance,
            footnote =
                buildString {
                    append(fwSource.validationNote)
                    if (!firmwareLastResult.isNullOrBlank()) append("\nLast result: $firmwareLastResult")
                },
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Button(
                    onClick = onSelectFirmware,
                    enabled = !busy && unavailable == null,
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text(
                        if (firmwareReadiness == ConsoleReadinessState.VERIFIED) {
                            "Replace firmware"
                        } else {
                            "Select firmware"
                        },
                    )
                }
                OutlinedButton(
                    onClick = onOpenFirmwareGuide,
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text("Get PSVUPDAT.PUP (PlayStation Support)")
                }
            }
        }

        // Step 3: Separate System font package (PSP2UPDAT.PUP)
        val fontSource = ConsoleFirmwareSources.VITA_FONT_PACKAGE
        SetupStepCard(
            stepNumber = 3,
            title = "System fonts (${fontSource.expectedFilename})",
            status = fontsReadiness,
            description = fontSource.guidance,
            footnote =
                buildString {
                    append(fontSource.validationNote)
                    if (!fontsLastResult.isNullOrBlank()) append("\nLast result: $fontsLastResult")
                },
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Button(
                    onClick = onSelectFonts,
                    enabled = !busy && unavailable == null,
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text(
                        if (fontsReadiness == ConsoleReadinessState.VERIFIED) {
                            "Replace fonts"
                        } else {
                            "Select fonts"
                        },
                    )
                }
                OutlinedButton(
                    onClick = onOpenFontsGuide,
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text("Get PSP2UPDAT.PUP (Official font guide)")
                }
            }
        }

        // Step 4: Readiness verification
        val verifyStatus =
            when {
                unavailable != null -> ConsoleReadinessState.UNAVAILABLE
                setupReady && hasNativeReceipt -> ConsoleReadinessState.VERIFIED
                setupReady -> ConsoleReadinessState.INSTALLED
                else -> ConsoleReadinessState.VERIFICATION_REQUIRED
            }
        SetupStepCard(
            stepNumber = 4,
            title = "Readiness verification",
            status = verifyStatus,
            description =
                if (hasNativeReceipt) {
                    "Checks that both main system firmware and fonts are ready."
                } else {
                    "Installation not confirmed yet. Run verification after installing both packages — " +
                        "existing files will not be deleted."
                },
            footnote = if (hasNativeReceipt) "Status: $evidenceSummary" else "Status: Installation not confirmed.",
        ) {
            OutlinedButton(
                onClick = onVerifyReadiness,
                enabled = !busy && unavailable == null,
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                Text("Verify firmware & fonts")
            }
        }

        // Step 5: Game installation
        SetupStepCard(
            stepNumber = 5,
            title = "Install a game",
            status =
                when {
                    !installedTitleCount.let { it == null || it == 0 } -> ConsoleReadinessState.VERIFIED
                    setupReady -> ConsoleReadinessState.READY_TO_ATTEMPT_GAMEPLAY
                    else -> ConsoleReadinessState.REQUIRED
                },
            description =
                if (setupReady) {
                    "System files are verified. Open the Games tab to install VPK, ZIP or PKG games."
                } else {
                    "Install and verify both main firmware (PSVUPDAT.PUP) and system fonts (PSP2UPDAT.PUP) " +
                        "before installing games."
                },
        ) {
            Button(
                onClick = onOpenGames,
                enabled = !busy,
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                Text("Open Vita Games")
            }
        }

        // Step 6: Play a game
        SetupStepCard(
            stepNumber = 6,
            title = "Play a game",
            status =
                if (setupReady && (installedTitleCount ?: 0) > 0) {
                    ConsoleReadinessState.READY_TO_ATTEMPT_GAMEPLAY
                } else {
                    ConsoleReadinessState.NOT_CHECKED
                },
            description =
                "Firmware verification does not guarantee individual game compatibility. " +
                    "Launch an installed game from Games or Shelf.",
        ) {
            if (onOpenShelf != null) {
                OutlinedButton(
                    onClick = onOpenShelf,
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text("Open Shelf")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VitaGamesSection(
    freeStorageMiB: Long,
    unavailable: String?,
    setupReady: Boolean,
    busy: Boolean,
    actionsEnabled: Boolean,
    catalogueStatus: VitaCatalogueStatus,
    nativeTitles: List<VitaInstalledCatalogue.Title>?,
    lastRefreshTime: String?,
    games: List<Game>,
    needsLicense: Boolean,
    hasRetryPackage: Boolean,
    manageTitle: @Composable (String) -> Unit,
    supplementary: @Composable () -> Unit,
    onRefreshTitles: () -> Unit,
    onImportLicense: () -> Unit,
    onRetryPackage: () -> Unit,
    onCompleteSetup: () -> Unit,
    onOpenGuest: (Game) -> Unit,
    onOpenCartridge: (Game) -> Unit,
    onOpenSafeSave: (() -> Unit)?,
    onOpenStorageBrowser: (() -> Unit)?,
    onOpenShelf: (() -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        supplementary()
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onImportLicense, enabled = !busy && unavailable == null) {
                Text(if (needsLicense) "Select matching licence" else "Import licence")
            }
            if (hasRetryPackage && setupReady && !needsLicense && !busy) {
                OutlinedButton(onClick = onRetryPackage) { Text("Retry selected package") }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Library",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    ReadinessStatusPill(label = catalogueStatus.label, tone = catalogueStatus.tone)
                }
                when (catalogueStatus) {
                    VitaCatalogueStatus.ENGINE_UNAVAILABLE ->
                        Text(
                            "The Vita3K engine is unavailable on this device or build, so installed titles " +
                                "cannot be inspected.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    VitaCatalogueStatus.CHECKING ->
                        Text(
                            "Checking Vita3K storage for installed titles…",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    VitaCatalogueStatus.REFRESH_FAILED -> {
                        Text(
                            "The latest installed-title refresh failed. Previously discovered titles have not " +
                                "been removed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        if (nativeTitles != null) {
                            Text(
                                "Retained from last successful refresh" +
                                    "${lastRefreshTime?.let { " ($it)" }.orEmpty()}: " +
                                    "${nativeTitles.size} installed game(s).",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                    VitaCatalogueStatus.SETUP_INCOMPLETE -> {
                        Text(
                            "Complete firmware and font verification in Setup to refresh and launch PlayStation " +
                                "Vita games.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (nativeTitles != null) {
                            Text(
                                "Previously recorded titles retained: ${nativeTitles.size}.",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                    VitaCatalogueStatus.NOT_YET_CHECKED ->
                        Text(
                            "Installed games have not been checked yet. Run Refresh to inspect Vita3K storage.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    VitaCatalogueStatus.EMPTY ->
                        Text(
                            "No installed games found in Vita3K storage. Install a VPK, ZIP or PKG above.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    VitaCatalogueStatus.POPULATED ->
                        Text(
                            "${nativeTitles?.size ?: 0} installed game(s)" +
                                "${lastRefreshTime?.let { " · Last refreshed $it" }.orEmpty()}.",
                            style = MaterialTheme.typography.labelMedium,
                        )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedButton(
                        onClick = onRefreshTitles,
                        enabled = !busy && unavailable == null,
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        val refreshLabel =
                            if (catalogueStatus == VitaCatalogueStatus.REFRESH_FAILED) {
                                "Retry refresh"
                            } else {
                                "Refresh installed Vita games"
                            }
                        Text(refreshLabel)
                    }
                    if (!setupReady) {
                        TextButton(
                            onClick = onCompleteSetup,
                            modifier = Modifier.heightIn(min = 44.dp),
                        ) {
                            Text("Complete Setup")
                        }
                    }
                }
                val titlesToDisplay = nativeTitles.orEmpty()
                if (titlesToDisplay.isNotEmpty()) {
                    val context = LocalContext.current
                    val byId =
                        remember(games) {
                            games.associateBy { VitaLaunchContract.titleId(it.systemId, it.fileUri) }
                        }
                    var limit by remember(titlesToDisplay) { mutableStateOf(12) }
                    titlesToDisplay.take(limit).forEach { title ->
                        val game = byId[title.id]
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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    val fallback =
                                        painterResource(com.swordfish.lemuroid.lib.R.drawable.game_system_vita)
                                    val icon =
                                        File(
                                            context.filesDir,
                                            "cartdeck/vita-owner/vita/ux0/app/${title.id}/sce_sys/icon0.png",
                                        )
                                    AsyncImage(
                                        model = icon,
                                        contentDescription = null,
                                        placeholder = fallback,
                                        error = fallback,
                                        modifier = Modifier.size(48.dp),
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            title.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            if (game != null) "On Shelf" else "Installed",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                manageTitle(title.id)
                                if (game != null) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { onOpenGuest(game) },
                                            enabled = actionsEnabled && setupReady && !busy,
                                            modifier = Modifier.heightIn(min = 44.dp),
                                        ) {
                                            Text("Play")
                                        }
                                        OutlinedButton(
                                            onClick = { onOpenCartridge(game) },
                                            enabled = actionsEnabled,
                                            modifier = Modifier.heightIn(min = 44.dp),
                                        ) {
                                            Text("Open Cartridge")
                                        }
                                    }
                                } else {
                                    Text(
                                        "Installed in Vita3K · Refresh to reconcile Shelf cartridge.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    if (limit < titlesToDisplay.size) {
                        TextButton(onClick = { limit += 12 }) { Text("Show more games") }
                    }
                }
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            onOpenSafeSave?.let { open ->
                OutlinedButton(onClick = open, modifier = Modifier.heightIn(min = 44.dp)) {
                    Text("SafeSave · Vita saves")
                }
            }
            onOpenStorageBrowser?.let { open ->
                OutlinedButton(onClick = open, modifier = Modifier.heightIn(min = 44.dp)) {
                    Text("Storage · $freeStorageMiB MiB free")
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VitaAdvancedSection(
    unavailable: String?,
    evidenceSummary: String,
    freeStorageMiB: Long,
    busy: Boolean,
    onImportLicense: () -> Unit,
    onVerifyReadiness: () -> Unit,
    onOpenStorageBrowser: (() -> Unit)?,
    onOpenSafeSave: (() -> Unit)?,
    onOpenBiosOverview: (() -> Unit)?,
    onOpenHelp: (() -> Unit)?,
    onReportProblem: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            var expanded by rememberSaveable { mutableStateOf(false) }
            Text("Vita storage · $freeStorageMiB MiB free", style = MaterialTheme.typography.titleMedium)
            unavailable?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Hide diagnostics" else "Engine & storage diagnostics")
            }
            if (expanded) {
                StatusMetricRow(
                    "Engine binary",
                    unavailable ?: "Embedded Vita3K (libVita3K.so) verified",
                    if (unavailable == null) StatusTone.POSITIVE else StatusTone.ERROR,
                )
                StatusMetricRow(
                    "Storage root",
                    "Isolated CARTDECK Vita storage ($freeStorageMiB MiB free)",
                    StatusTone.INFO,
                )
                Text(
                    "Native receipt: $evidenceSummary",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "Recovery preserves installed games, saves and licences.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider()
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedButton(
                    onClick = onVerifyReadiness,
                    enabled = !busy && unavailable == null,
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text("Re-check Vita engine status")
                }
                OutlinedButton(
                    onClick = onImportLicense,
                    enabled = !busy && unavailable == null,
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text("Import licence (RIF/BIN)")
                }
                onOpenStorageBrowser?.let { open ->
                    OutlinedButton(onClick = open, modifier = Modifier.heightIn(min = 44.dp)) {
                        Text("Inspect Vita storage")
                    }
                }
                onOpenSafeSave?.let { open ->
                    OutlinedButton(onClick = open, modifier = Modifier.heightIn(min = 44.dp)) {
                        Text("SafeSave backups")
                    }
                }
                onOpenBiosOverview?.let { open ->
                    TextButton(onClick = open, modifier = Modifier.heightIn(min = 44.dp)) {
                        Text("All BIOS & system files")
                    }
                }
                onOpenHelp?.let { open ->
                    TextButton(onClick = open, modifier = Modifier.heightIn(min = 44.dp)) {
                        Text("Troubleshooting guide")
                    }
                }
                TextButton(onClick = onReportProblem, modifier = Modifier.heightIn(min = 44.dp)) {
                    Text("Report a Problem")
                }
            }
        }
    }
}

@Composable
internal fun StatusMetricRow(
    label: String,
    value: String,
    tone: StatusTone,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
        )
        ReadinessStatusPill(label = value, tone = tone)
    }
}

@Composable
internal fun SetupStepCard(
    stepNumber: Int,
    title: String,
    status: ConsoleReadinessState,
    description: String,
    footnote: String? = null,
    actions: @Composable (() -> Unit)? = null,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$stepNumber. $title",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                ReadinessStatusPill(label = status.label, tone = status.tone)
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            actions?.invoke()
            if (!footnote.isNullOrBlank()) {
                var expanded by remember(stepNumber, footnote) { mutableStateOf(false) }
                TextButton(
                    onClick = { expanded = !expanded },
                ) { Text(if (expanded) "Hide details" else "Step $stepNumber details") }
                if (expanded) {
                    Text(
                        text = footnote,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun inspectVitaSelection(
    context: android.content.Context,
    uri: Uri,
    operation: String,
): String {
    require(uri.scheme == "content") { "Select a local document." }
    val columns = android.provider.OpenableColumns.DISPLAY_NAME to android.provider.OpenableColumns.SIZE
    val (name, size) =
        context.contentResolver.query(uri, arrayOf(columns.first, columns.second), null, null, null)
            ?.use { cursor ->
                require(cursor.moveToFirst()) { "Selected file unavailable." }
                requireNotNull(cursor.getString(0)) to if (cursor.isNull(1)) null else cursor.getLong(1)
            } ?: error("Selected file metadata unavailable.")
    val extension = name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
    val accepted =
        when (operation) {
            VitaLaunchContract.GAME -> setOf("vpk", "zip", "pkg")
            VitaLaunchContract.FIRMWARE -> setOf("pup")
            VitaLaunchContract.LICENSE -> setOf("rif", "bin")
            else -> error("Unsupported installation operation.")
        }
    require(extension in accepted) { "Unsupported file type. Select ${accepted.sorted().joinToString()}." }
    val limit = 16L * 1024 * 1024 * 1024
    val reserve = 256L * 1024 * 1024
    if (size != null && size >= 0) {
        require(size in 1..limit) { "Selected file is empty or exceeds the staging limit." }
        val copies = if (operation == VitaLaunchContract.GAME) 2 else 1
        require(size * copies <= context.cacheDir.usableSpace - reserve) { "Insufficient storage to stage this file." }
    }
    val header = ByteArray(5)
    val count =
        requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            var read = 0
            while (read < header.size) {
                val next = input.read(header, read, header.size - read)
                if (next <= 0) break
                read += next
            }
            read
        }
    require(count >= 4) { "Selected file is incomplete." }
    when (extension) {
        "vpk", "zip" ->
            require(header[0] == 0x50.toByte() && header[1] == 0x4b.toByte()) {
                "Selected archive does not have a ZIP signature."
            }
        "pkg" ->
            require(
                header[0] == 0x7f.toByte() &&
                    header[1] == 0x50.toByte() &&
                    header[2] == 0x4b.toByte() &&
                    header[3] == 0x47.toByte(),
            ) {
                "Selected file does not have a PlayStation PKG signature."
            }
        "pup" ->
            require(
                count == 5 &&
                    header.contentEquals(byteArrayOf(0x53, 0x43, 0x45, 0x55, 0x46)),
            ) {
                "Selected file is not a valid PlayStation PUP firmware archive."
            }
    }
    return buildString {
        appendLine(name)
        appendLine("Type: ${extension.uppercase(java.util.Locale.ROOT)}")
        appendLine("Size: ${size?.takeIf { it >= 0 }?.let { "$it bytes" } ?: "Unknown"}")
        appendLine("Available storage · ${context.filesDir.usableSpace / 1048576} MiB")
        if (extension == "pkg") appendLine("We’ll check for a matching licence before installing.")
        append("Native installation validates content before admission to Shelf.")
    }
}

@Composable
private fun VitaResourceBrowser(
    titles: List<VitaInstalledCatalogue.Title>,
    initialDataTitle: String?,
    enabled: Boolean,
    authorise: suspend () -> Boolean,
    onRefresh: () -> Unit,
    onChanged: suspend () -> Unit,
) {
    var chosen by rememberSaveable { mutableStateOf(initialDataTitle) }
    var query by rememberSaveable { mutableStateOf("") }
    val current = titles.firstOrNull { it.id == chosen }
    if (current != null) {
        androidx.activity.compose.BackHandler { chosen = null }
        TextButton(onClick = { chosen = null }) { Text("‹ All titles") }
        Text(current.name, style = MaterialTheme.typography.titleMedium)
        Text(
            "Use the location specified by the port author. Check the destination before installing.",
            style = MaterialTheme.typography.bodySmall,
        )
        androidx.compose.runtime.key(current.id) {
            VitaDataAction(current.id, authorise, enabled, onInstalled = onChanged)
        }
    } else if (titles.isEmpty()) {
        Text("Install a game first or refresh the Vita library.")
        TextButton(onClick = onRefresh, enabled = enabled) { Text("Refresh games") }
    } else {
        androidx.compose.material3.OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Find an installed title") },
        )
        val matches = titles.filter { it.name.contains(query, true) || it.id.contains(query, true) }
        if (matches.isEmpty()) Text("No titles match this search.")
        var limit by remember(query) { mutableStateOf(12) }
        matches.take(limit).forEach { title ->
            OutlinedButton(
                onClick = { chosen = title.id },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(title.name + " · " + title.id)
            }
        }
        if (matches.size > limit) TextButton(onClick = { limit += 12 }) { Text("Show more") }
    }
}
