package com.swordfish.lemuroid.app.vita

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.provider.OpenableColumns
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.swordfish.lemuroid.BuildConfig
import com.swordfish.lemuroid.app.mobile.feature.game.ControlsOrientation
import com.swordfish.lemuroid.app.mobile.feature.game.GripArcProfileStore
import com.swordfish.lemuroid.app.mobile.feature.game.PivotArcSettingsStore
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.ControllerSettingsActivity
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.DisplaySettingsScreen
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuAction
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuAppearanceLink
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuCapabilities
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuLink
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuPanel
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuTheme
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameplayMenuHostKind
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameplayMenuHostProfiles
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.LibretroGameplayAudioSettings
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.NativeControllerMappingSession
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.RestartGameLink
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.SharedGameMenuHome
import com.swordfish.lemuroid.app.mobile.feature.main.CompanionState
import com.swordfish.lemuroid.app.mobile.feature.main.Consult
import com.swordfish.lemuroid.app.mobile.feature.main.eligible
import com.swordfish.lemuroid.app.mobile.feature.main.settings
import com.swordfish.lemuroid.app.mobile.feature.product.CartdeckSafeSaveTheme
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartdeckEditionPreset
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartdeckAppearance
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartdeckEdition
import com.swordfish.lemuroid.app.shared.cartvault.GameplayCapture
import com.swordfish.lemuroid.app.shared.game.BaseGameActivity
import com.swordfish.lemuroid.app.shared.game.CartdeckLoadingScreen
import com.swordfish.lemuroid.app.shared.game.EngineShutdownDeadline
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.game.GameSessionCheckpoint
import com.swordfish.lemuroid.app.shared.game.GameplayAudio
import com.swordfish.lemuroid.app.shared.game.GameplayAudioFocus
import com.swordfish.lemuroid.app.shared.game.GameplayAudioSettings
import com.swordfish.lemuroid.app.shared.game.LibretroEngineReport
import com.swordfish.lemuroid.app.shared.game.SessionDiagnostics
import com.swordfish.lemuroid.app.shared.game.VitaControlContract
import com.swordfish.lemuroid.app.shared.game.VitaPadContacts
import com.swordfish.lemuroid.app.shared.game.vita.VitaDependencies
import com.swordfish.lemuroid.app.shared.game.vita.VitaGameData
import com.swordfish.lemuroid.app.shared.game.vita.VitaInstalledCatalogue
import com.swordfish.lemuroid.app.shared.game.vita.VitaLaunchContract
import com.swordfish.lemuroid.app.shared.game.vita.VitaLifecyclePolicy
import com.swordfish.lemuroid.app.shared.game.vita.VitaPresentationSettings
import com.swordfish.lemuroid.app.shared.game.vita.VitaReadiness
import com.swordfish.lemuroid.app.shared.game.vita.VitaRearPadView
import com.swordfish.lemuroid.app.shared.game.vita.VitaStartup
import com.swordfish.lemuroid.app.shared.game.vita.VitaTitleFiles
import com.swordfish.lemuroid.app.shared.input.AdaptiveGuest
import com.swordfish.lemuroid.app.shared.input.ControllerHardwareProfile
import com.swordfish.lemuroid.app.shared.input.GameplayControllerPresence
import com.swordfish.lemuroid.app.shared.input.InputDeviceManager
import com.swordfish.lemuroid.app.shared.input.PhysicalControllerInput
import com.swordfish.lemuroid.app.shared.profile.ProfileKind
import com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
import com.swordfish.touchinput.radial.settings.TouchControllerID
import dagger.Lazy
import dev.prestwich.cartdeck.vita.sdl.SDLActivity
import dev.prestwich.cartdeck.vita.sdl.SDLControllerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vita3k.emulator.Emulator
import org.vita3k.emulator.NativeLib
import org.vita3k.emulator.data.FirmwareInstallState
import org.vita3k.emulator.data.InstallCallback
import org.vita3k.emulator.overlay.CartdeckControlArt
import java.io.File

/** Gate and real Vita3K renderer share one private process and game/save lease. */
class VitaRuntimeGateActivity : ComponentActivity() {
    private val started = SystemClock.elapsedRealtime()
    private var operationStatus by mutableStateOf("Preparing PlayStation Vita…")
    private var canCancel by mutableStateOf(true)
    private var needsLicense = false

    @Volatile private var diagnosticStage = "PREPARATION"
    private var installedId: String? = null
    private val installPhase = java.util.concurrent.atomic.AtomicInteger(0)

    private fun requestOperationCancellation() {
        if (installPhase.compareAndSet(0, 1)) {
            operationStatus = "Cancelling preparation…"
            canCancel = false
        } else if (installPhase.get() == 2) {
            operationStatus = "Native installation is active. Finishing safely; do not close the app."
        }
    }

    private fun ensurePreparing() {
        if (installPhase.get() == 1) throw VitaInstallRejected("Installation cancelled before native changes.")
    }

    private fun beginNativeOperation() {
        if (!installPhase.compareAndSet(0, 2)) {
            throw VitaInstallRejected("Installation cancelled before native changes.")
        }
        runOnUiThread {
            canCancel = false
            operationStatus = "Native operation in progress…"
        }
    }

    private val game: Game? by lazy { intent.getSerializableExtra("cartdeck.game") as? Game }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (intent.getBooleanExtra(VitaLaunchContract.EXTRA_DISCOVER, false) ||
            intent.hasExtra(VitaLaunchContract.EXTRA_OPERATION)
        ) {
            setContent {
                com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme(
                    com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore.readSavedAppearance(
                        this@VitaRuntimeGateActivity,
                    ),
                ) {
                    CartdeckSafeSaveTheme {
                        androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
                            Column(
                                Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp),
                            ) {
                                Text("PlayStation Vita", style = MaterialTheme.typography.headlineSmall)
                                Text(operationStatus)
                                androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                                if (canCancel) {
                                    androidx.compose.material3.OutlinedButton(
                                        onClick = ::requestOperationCancellation,
                                    ) {
                                        Text("Cancel preparation")
                                    }
                                } else {
                                    Text("Keep CARTDECK open until the operation finishes.")
                                }
                            }
                        }
                    }
                }
            }
            onBackPressedDispatcher.addCallback(
                this,
                object : OnBackPressedCallback(true) {
                    override fun handleOnBackPressed() = requestOperationCancellation()
                },
            )
            discover(savedInstanceState == null)
            return
        }
        setContent {
            com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme(
                com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore.readSavedAppearance(
                    this@VitaRuntimeGateActivity,
                ),
            ) {
                CartdeckSafeSaveTheme {
                    androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
                        CartdeckLoadingScreen(
                            message = operationStatus,
                            title = game?.displayName(),
                            operationKind = "PlayStation Vita",
                        )
                    }
                }
            }
        }
        if (savedInstanceState != null) {
            fail("Vita session interrupted. Return to Shelf and reopen the cartridge.")
            return
        }
        val deadline =
            lifecycleScope.launch {
                kotlinx.coroutines.delay(90_000L)
                fail(
                    "Vita preparation timed out at $diagnosticStage. Check firmware and games in CARTVAULT.",
                )
            }
        lifecycleScope.launch {
            val result =
                runCatching {
                    withContext(Dispatchers.IO) {
                        check(BuildConfig.VITA_HOST_ENABLED && android.os.Build.VERSION.SDK_INT >= 28) {
                            "PlayStation Vita requires Android 9 or newer with the Vita engine enabled."
                        }
                        val selected = requireNotNull(game) { "No Vita cartridge was provided for launch." }
                        val titleId =
                            requireNotNull(VitaLaunchContract.titleId(selected.systemId, selected.fileUri)) {
                                "This cartridge is missing a valid Vita Title ID. Reinstall it in CARTVAULT."
                            }
                        check(intent.getStringExtra(VitaLaunchContract.EXTRA_TITLE_ID) == titleId) {
                            "Launch request did not match the selected Vita cartridge."
                        }
                        check(ProfileRuntimeResolver.canPlay(this@VitaRuntimeGateActivity, selected)) {
                            "This cartridge is not approved for the active player profile."
                        }
                        GameProcessLock.acquireExclusive(this@VitaRuntimeGateActivity)
                        VitaTitleFiles.recover(filesDir.canonicalFile)
                        check(
                            GameSessionCheckpoint(this@VitaRuntimeGateActivity)
                                .current()?.getProperty("cartridgeId") == selected.cartridgeId,
                        ) {
                            "Session checkpoint mismatch. Return to Shelf and reopen the cartridge."
                        }
                        // APK upgrades invalidate cached observations. Verify the actual
                        // installed components instead; native recovery protection still applies.
                        runOnUiThread { operationStatus = "Checking firmware and fonts…" }
                        check(initialiseNative()) {
                            "Could not initialise the Vita engine. " +
                                "Verify firmware setup in CARTVAULT → PlayStation Vita → Setup."
                        }
                        diagnosticStage = "GAME_DATA_RECOVERY"
                        VitaGameData.recover(filesDir.canonicalFile, titleId)
                        diagnosticStage = "INSTALLED_TITLE"
                        runOnUiThread { operationStatus = "Checking the installed game…" }
                        val titles = readNativeTitles()
                        VitaInstalledCatalogue.publish(this@VitaRuntimeGateActivity, titles)
                        check(titles.any { it.id == titleId }) {
                            "Title $titleId is not installed in Vita storage. Reinstall it in CARTVAULT."
                        }
                        val nativeRoot = File(NativeLib.getCurrentEmulatorPath()).canonicalFile
                        diagnosticStage = "GUEST_DEPENDENCIES"
                        val checkpoint = GameSessionCheckpoint(this@VitaRuntimeGateActivity)
                        val name = titles.first { it.id == titleId }.name
                        val health = VitaGameData.setupStatus(nativeRoot, titleId, name)
                        val data =
                            when {
                                health.dataReadable -> "readable"
                                health.dataRequired -> "missing_or_invalid"
                                else -> "undeclared"
                            }
                        val missing = health.requirements.count { !it.available }
                        val tail = "title=$titleId app=${health.installed} ux0=resolved data=$data missing=$missing"
                        checkpoint.observe("VITA_GUEST_DEPENDENCIES", mapOf("diagnosticTail" to tail))
                        VitaDependencies.prepare(nativeRoot, titleId)
                        checkpoint.observe(
                            "VITA_PORT_PREFLIGHT",
                            mapOf("diagnosticTail" to "$tail preflight=completed"),
                        )
                        if (titleId == VitaGameData.DOUBLE_DRAGON) {
                            VitaGameData.verify(nativeRoot, titleId)
                        }
                        titleId
                    }
                }
            deadline.cancel()
            if (isFinishing || isDestroyed) return@launch
            result.fold(
                onSuccess = { titleId ->
                    operationStatus = "Starting the Vita engine…"
                    GameSessionCheckpoint(this@VitaRuntimeGateActivity).observe("VITA_ENGINE_INITIALIZED")
                    val appearance = ShelfStore.readSavedAppearance(this@VitaRuntimeGateActivity)
                    val edition = cartdeckEditionPreset(appearance.edition)
                    val palette =
                        resolveCartdeckAppearance(appearance, resolveCartdeckEdition(edition)).controllerPalette
                    val colours =
                        intArrayOf(
                            palette.bezel.toArgb(),
                            palette.button.toArgb(),
                            palette.trim.toArgb(),
                            palette.accent.toArgb(),
                            palette.onButton.toArgb(),
                            palette.focus.toArgb(),
                        )
                    startActivityForResult(
                        Intent(this@VitaRuntimeGateActivity, VitaGameplayActivity::class.java)
                            .putExtra(Emulator.EXTRA_TITLE_ID, titleId)
                            .putExtra(Emulator.EXTRA_GAME_TITLE, game?.displayName())
                            .putExtra("cartdeck.game", game)
                            .putExtra("cartdeck.vita.palette", colours),
                        REQUEST_RUNTIME,
                    )
                },
                onFailure = { error ->
                    val detail = error.message?.takeIf { it.isNotBlank() }
                    fail(
                        detail
                            ?: "Vita setup or installed-title verification failed. Your files are retained.",
                    )
                },
            )
        }
    }

    private fun initialiseNative(): Boolean {
        diagnosticStage = "ENGINE_AVAILABILITY"
        VitaReadiness.runtimeUnavailable(this)?.let { throw VitaInstallRejected(it) }
        diagnosticStage = "STORAGE_ROOT"
        val root = File(filesDir, "cartdeck/vita-owner").canonicalFile
        check(root.toPath().startsWith(filesDir.canonicalFile.toPath()))
        check(root.isDirectory || root.mkdirs()) { "Cannot create Vita storage." }
        diagnosticStage = "NATIVE_LIBRARY"
        val checkpoint = GameSessionCheckpoint(this)
        checkpoint.current()?.getProperty("session")?.let { session ->
            checkpoint.observe("VITA_NATIVE_LIBRARY", expectedSession = session)
            val binary = File(applicationInfo.nativeLibraryDir, "libVita3K.so")
            lifecycleScope.launch(Dispatchers.IO) {
                val digest = LibretroEngineReport.sha256(binary)
                val manifest =
                    runCatching {
                        assets.open("cartdeck/vita3k.properties").use { stream ->
                            java.util.Properties().apply {
                                load(stream)
                                setProperty("core.sha256", getProperty("library.libVita3K.so.sha256", ""))
                            }
                        }
                    }.getOrNull()
                val revision = LibretroEngineReport.verifiedRevision(digest, manifest)
                checkpoint.observe(
                    fields =
                        mapOf(
                            "selectedEngineSHA256" to (digest ?: "NOT_CAPTURED"),
                            "selectedEngineVersion" to (revision?.let { "Vita3K $it" } ?: "NOT_CAPTURED"),
                        ),
                    expectedSession = session,
                )
            }
        }
        System.loadLibrary("Vita3K")
        diagnosticStage = "SDL_ENVIRONMENT"
        SDLActivity.nativeSetenv("SDL_ANDROID_ALLOW_RECREATE_ACTIVITY", "0")
        diagnosticStage = "NATIVE_INITIALISATION"
        check(!NativeLib.isInitialized()) { "Previous Vita process is still initialised. Close and reopen CARTDECK." }
        check(NativeLib.init(root.absolutePath)) {
            "Vita3K initialisation rejected the storage or device configuration."
        }
        diagnosticStage = "NATIVE_STORAGE_PATH"
        check(File(NativeLib.getCurrentEmulatorPath()).canonicalFile == File(root, "vita").canonicalFile) {
            "Native storage path does not match CARTDECK. Existing storage was not redirected."
        }
        diagnosticStage = "READINESS_CHECK"
        val ready = FirmwareInstallState.fromMask(NativeLib.getFirmwareInstallStateMask())
        VitaReadiness.recordFirmwareObservation(this, ready.hasMainFirmware, ready.hasFontPackage)
        return ready.hasRequiredComponents && !VitaReadiness.firmwareRecoveryRequired(this)
    }

    private fun readNativeTitles(): List<VitaInstalledCatalogue.Title> {
        NativeLib.refreshAppsList()
        return NativeLib.getAppListDetailed().map { VitaInstalledCatalogue.Title(it.titleId, it.title) }
    }

    private fun discover(fresh: Boolean) {
        lifecycleScope.launch {
            val result =
                withContext(Dispatchers.IO) {
                    runCatching {
                        diagnosticStage = "REQUEST_VALIDATION"
                        check(fresh) { "Interrupted operation. Reopen Vita setup." }
                        check(
                            ProfileRuntimeResolver.activeIdentity(this@VitaRuntimeGateActivity).kind ==
                                ProfileKind.MANAGER,
                        ) { "Manager authorisation required." }
                        diagnosticStage = "STORAGE_LOCK"
                        val operation = intent.getStringExtra(VitaLaunchContract.EXTRA_OPERATION)
                        val operationKind =
                            when (operation) {
                                VitaLaunchContract.FIRMWARE ->
                                    com.swordfish.lemuroid.app.shared.game.StorageOperationKind.FIRMWARE_INSTALL
                                VitaLaunchContract.GAME,
                                VitaLaunchContract.LICENSE,
                                -> com.swordfish.lemuroid.app.shared.game.StorageOperationKind.GAME_INSTALL
                                else ->
                                    com.swordfish.lemuroid.app.shared.game.StorageOperationKind.CATALOGUE_DISCOVERY
                            }
                        var receipt = "Installed Vita games updated."
                        val leaseOutcome =
                            GameProcessLock.withMaintenanceLease(
                                appContext = this@VitaRuntimeGateActivity,
                                operation = operationKind,
                            ) {
                                ensurePreparing()
                                VitaTitleFiles.recover(filesDir.canonicalFile)
                                val ready = initialiseNative()
                                val removed = intent.getStringExtra(VitaLaunchContract.EXTRA_VERIFY_REMOVED)
                                if (removed != null && !ready) {
                                    throw VitaInstallRejected(
                                        "Restore firmware before verifying removal.",
                                    )
                                }
                                val before =
                                    if (operation == VitaLaunchContract.GAME && ready) {
                                        runCatching { readNativeTitles().map { it.id }.toSet() }.getOrNull()
                                    } else {
                                        null
                                    }
                                if (operation != null) {
                                    if (operation == VitaLaunchContract.GAME && !ready) {
                                        throw VitaInstallRejected("Install required firmware and fonts first.")
                                    }
                                    receipt = install(operation)
                                } else {
                                    beginNativeOperation()
                                }
                                diagnosticStage = "READINESS_CHECK"
                                val currentReady =
                                    FirmwareInstallState.fromMask(
                                        NativeLib.getFirmwareInstallStateMask(),
                                    )
                                VitaReadiness.recordFirmwareObservation(
                                    this@VitaRuntimeGateActivity,
                                    currentReady.hasMainFirmware,
                                    currentReady.hasFontPackage,
                                )
                                val recoveryRequired =
                                    VitaReadiness.firmwareRecoveryRequired(this@VitaRuntimeGateActivity)
                                if (currentReady.hasRequiredComponents && !recoveryRequired) {
                                    diagnosticStage = "CATALOGUE_REFRESH"
                                    val titles = readNativeTitles()
                                    VitaInstalledCatalogue.publish(this@VitaRuntimeGateActivity, titles)
                                    if (removed != null) {
                                        val root = File(NativeLib.getCurrentEmulatorPath()).canonicalFile
                                        if (VitaLaunchContract.installedTitleUri(removed) == null ||
                                            titles.any { it.id == removed } || File(root, "ux0/app/$removed").exists()
                                        ) {
                                            throw VitaInstallRejected(
                                                "Title still present. Refresh installed games and retry.",
                                            )
                                        }
                                        receipt = "Removal verified in Vita3K and storage."
                                    }
                                    if (operation == VitaLaunchContract.GAME && !needsLicense) {
                                        val added = titles.filter { before != null && it.id !in before }
                                        val title =
                                            titles.singleOrNull { it.id == installedId } ?: added.singleOrNull()
                                                ?: throw VitaInstallRejected(
                                                    "Refresh Vita Games to identify the installed title.",
                                                )
                                        installedId = title.id
                                        val nativeRoot = File(NativeLib.getCurrentEmulatorPath()).canonicalFile
                                        val conflicts = VitaGameData.restoreLocal(filesDir.canonicalFile, title.id)
                                        val status = VitaGameData.verify(nativeRoot, title.id)
                                        receipt = "${title.name} · $status"
                                        if (conflicts > 0) receipt += " $conflicts local files retained separately."
                                    }
                                } else {
                                    val suffix =
                                        if (recoveryRequired) {
                                            " Previous firmware installation requires recovery. " +
                                                "Reinstall official firmware and fonts."
                                        } else {
                                            " Required firmware or fonts still missing."
                                        }
                                    receipt += suffix
                                }
                            }
                        when (leaseOutcome) {
                            com.swordfish.lemuroid.app.shared.game.MaintenanceLeaseOutcome.ACQUIRED -> Unit
                            com.swordfish.lemuroid.app.shared.game.MaintenanceLeaseOutcome.SAFESAVE_BUSY ->
                                error("SafeSave is currently active. Finish the save operation and retry.")
                            com.swordfish.lemuroid.app.shared.game.MaintenanceLeaseOutcome.GAME_OR_OPERATION_ACTIVE ->
                                error("Another game or storage operation is active.")
                        }
                        receipt
                    }
                }
            val message =
                result.getOrElse { failure ->
                    android.util.Log.e("CartdeckVita", "Operation failed at $diagnosticStage", failure)
                    val reason =
                        when (failure) {
                            is VitaInstallRejected -> failure.message.orEmpty()
                            is SecurityException -> "File or storage access denied. Select the document again."
                            is java.util.zip.ZipException -> "Damaged ZIP or VPK. Check the original package."
                            is java.io.IOException ->
                                "Storage read or write failed. Check available space and file access."
                            is LinkageError ->
                                "Native Vita library or JNI entry point unavailable. Check the installed APK."
                            else -> "Operation stopped at $diagnosticStage (${failure.javaClass.simpleName})."
                        }
                    "[$diagnosticStage] $reason Existing cartridge records and source files retained."
                }
            installPhase.set(3)
            setResult(
                if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED,
                Intent().putExtra(VitaLaunchContract.EXTRA_RECEIPT, message)
                    .putExtra(VitaLaunchContract.EXTRA_TITLE_ID, installedId)
                    .putExtra(VitaLaunchContract.NEEDS_LICENSE, needsLicense),
            )
            finish()
        }
    }

    private fun install(operation: String): String {
        diagnosticStage = "DOCUMENT_ACCESS"
        val uri = intent.data ?: throw VitaInstallRejected("No document selected.")
        if (uri.scheme != "content") throw VitaInstallRejected("Select a document through Android's file picker.")
        val name =
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: throw VitaInstallRejected("Document name unavailable. Select the file again.")
        val extension = name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
        val accepted =
            when (operation) {
                VitaLaunchContract.FIRMWARE -> setOf("pup")
                VitaLaunchContract.GAME -> setOf("vpk", "zip", "pkg")
                VitaLaunchContract.LICENSE -> setOf("rif", "bin")
                else -> error("Unknown operation")
            }
        if (extension !in accepted) {
            throw VitaInstallRejected("Unsupported file type. Select ${accepted.sorted().joinToString()} content.")
        }
        diagnosticStage = "PACKAGE_STAGING"
        val staged = File.createTempFile("vita-import-", ".$extension", cacheDir)
        try {
            val source =
                contentResolver.openInputStream(uri)
                    ?: throw VitaInstallRejected("Cannot read selected document. Select it again.")
            source.use { input ->
                staged.outputStream().use { output ->
                    val buffer = ByteArray(128 * 1024)
                    var total = 0L
                    while (true) {
                        ensurePreparing()
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        val previous = total
                        total += count
                        if (previous == 0L || previous.shr(24) != total.shr(24)) {
                            val mb = total.shr(20)
                            runOnUiThread { operationStatus = "Preparing package · $mb MiB copied" }
                        }
                        if (total > 16L * 1024 * 1024 * 1024) {
                            throw VitaInstallRejected("Selected package exceeds the supported staging limit.")
                        }
                        if (cacheDir.usableSpace <= 256L * 1024 * 1024 + count) {
                            throw VitaInstallRejected("Insufficient free storage to stage the selected package.")
                        }
                        output.write(buffer, 0, count)
                    }
                    if (total == 0L) throw VitaInstallRejected("Selected package is empty.")
                    output.fd.sync()
                }
            }
            val callback =
                object : InstallCallback {
                    override fun onProgress(
                        percent: Int,
                        status: String,
                    ) {
                        runOnUiThread {
                            if (!isFinishing) {
                                operationStatus = "Installing Vita content: $percent% — $status"
                            }
                        }
                    }
                }
            return when (operation) {
                VitaLaunchContract.FIRMWARE -> {
                    diagnosticStage = "PUP_FORMAT"
                    val header = ByteArray(5)
                    if (staged.length() < 128L) {
                        throw VitaInstallRejected("PUP file is truncated. Download the official package again.")
                    }
                    java.io.DataInputStream(staged.inputStream()).use { it.readFully(header) }
                    if (header.decodeToString() != "SCEUF") {
                        throw VitaInstallRejected("Not a recognised PUP container. Download the official Vita package.")
                    }
                    diagnosticStage = "NATIVE_FIRMWARE_INSTALL"
                    beginNativeOperation()
                    VitaReadiness.beginFirmwareEvidence(this, staged, name, NativeLib.getAppVersion())
                    var mask: Int? = null
                    try {
                        val version = NativeLib.installFirmware(staged.absolutePath, callback)
                        val nativeMask = NativeLib.getFirmwareInstallStateMask()
                        mask = nativeMask
                        val observed = FirmwareInstallState.fromMask(nativeMask)
                        VitaReadiness.recordFirmwareObservation(this, observed.hasMainFirmware, observed.hasFontPackage)
                        val components = "Firmware=${observed.hasMainFirmware}; fonts=${observed.hasFontPackage}."
                        if (version.isBlank()) {
                            throw VitaInstallRejected(
                                "Vita3K returned no firmware version. $components Check the package and native log.",
                            )
                        }
                        VitaReadiness.finishFirmwareEvidence(this, version, true, nativeMask)
                        "Vita firmware installer returned a version. $components"
                    } catch (error: Throwable) {
                        runCatching {
                            VitaReadiness.finishFirmwareEvidence(this, error.javaClass.simpleName, false, mask)
                        }
                        throw error
                    }
                }
                VitaLaunchContract.LICENSE -> {
                    diagnosticStage = "NATIVE_LICENCE_IMPORT"
                    beginNativeOperation()
                    if (!NativeLib.copyLicense(staged.absolutePath)) {
                        throw VitaInstallRejected(
                            "Vita3K rejected the licence. Select the matching legitimate licence.",
                        )
                    }
                    "Vita license imported."
                }
                else -> {
                    val available = filesDir.usableSpace - 256L * 1024 * 1024
                    if (extension != "pkg") {
                        java.util.zip.ZipFile(staged).use { zip ->
                            var remaining = available
                            val entries = zip.entries()
                            while (entries.hasMoreElements()) {
                                ensurePreparing()
                                val entry = entries.nextElement()
                                if (entry.name.removeSuffix("/").split('/').any {
                                        it.isBlank() || it == ".." || it == "." || '\\' in it || ':' in it
                                    }
                                ) {
                                    throw VitaInstallRejected(
                                        "Unsafe archive path. Choose a clean application package.",
                                    )
                                }
                                if (entry.size !in 0..remaining) {
                                    throw VitaInstallRejected(
                                        "Not enough storage for the expanded game. Free space and retry.",
                                    )
                                }
                                remaining -= entry.size
                            }
                        }
                    } else if (available < staged.length()) {
                        throw VitaInstallRejected("Free space for the installed game and retry.")
                    }
                    diagnosticStage = "NATIVE_GAME_INSTALL"
                    val expected = intent.getStringExtra(VitaLaunchContract.EXTRA_REPLACE)
                    if (extension != "pkg") {
                        VitaTitleFiles.archiveIssue(staged)?.let { throw VitaInstallRejected(it) }
                    }
                    val packageId = VitaTitleFiles.packageId(staged, extension == "pkg")
                    if (expected != null && packageId != expected) {
                        throw VitaInstallRejected("Select the original package for $expected. No files changed.")
                    }

                    fun installTitle(): Boolean =
                        if (extension == "pkg") {
                            val license = NativeLib.findPkgZrif(staged.absolutePath)
                            if (license.isBlank()) {
                                needsLicense = true
                                throw VitaInstallRejected(
                                    "Import the matching PKG license first, then retry installation.",
                                )
                            }
                            if (expected == null) beginNativeOperation()
                            NativeLib.installPkg(staged.absolutePath, license, callback)
                        } else {
                            if (expected == null) beginNativeOperation()
                            NativeLib.installArchive(staged.absolutePath, callback, false)
                        }
                    val installed =
                        if (expected == null) {
                            installTitle()
                        } else {
                            beginNativeOperation()
                            VitaTitleFiles.replace(filesDir.canonicalFile, expected, ::installTitle)
                        }
                    if (!installed) {
                        throw VitaInstallRejected(
                            when {
                                extension == "pkg" -> "PKG rejected. Check file integrity and matching licence."
                                packageId == null -> "Check param.sfo, eboot.bin and dump format."
                                else -> "Vita3K rejected $packageId. Check dump format, licence and available space."
                            },
                        )
                    }
                    installedId = packageId
                    "Vita package processed."
                }
            }
        } finally {
            staged.delete()
        }
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
    ) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_RUNTIME) return
        runCatching { VitaDependencies.clearSession(File(filesDir.canonicalFile, "cartdeck/vita-owner/vita")) }
        if (resultCode != Activity.RESULT_OK) {
            fail(data?.getStringExtra("cartdeck.failure") ?: "Vita stopped before a verified native session exit.")
            return
        }
        setResult(
            Activity.RESULT_OK,
            Intent()
                .putExtra("cartdeck.reopen", data?.getBooleanExtra("cartdeck.reopen", false) == true)
                .putExtra(BaseGameActivity.PLAY_GAME_RESULT_GAME, game)
                .putExtra(
                    BaseGameActivity.PLAY_GAME_RESULT_LEANBACK,
                    intent.getBooleanExtra("cartdeck.leanback", false),
                )
                .putExtra(BaseGameActivity.PLAY_GAME_RESULT_SESSION_DURATION, SystemClock.elapsedRealtime() - started),
        )
        finish()
    }

    private fun fail(message: String) {
        com.swordfish.lemuroid.app.shared.game.SessionDiagnostics.persistFailureReport(
            this,
            com.swordfish.lemuroid.app.shared.game.SessionDiagnostics.failureReport(
                context = this,
                title = game?.displayName() ?: "PlayStation Vita",
                system = "PlayStation Vita",
                requestedEngine = "Vita3K",
                failureReason = message,
                launchStage = "VITA_RUNTIME_GATE_$diagnosticStage",
                diagnostic = message,
                game = game,
            ),
        )
        GameSessionCheckpoint(this).shutdown("FAILURE_EXIT")
        setResult(
            BaseGameActivity.RESULT_ERROR,
            Intent().putExtra(BaseGameActivity.PLAY_GAME_RESULT_ERROR, message)
                .putExtra(BaseGameActivity.PLAY_GAME_RESULT_GAME, game),
        )
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing && installPhase.get() != 2) Process.killProcess(Process.myPid())
    }

    private class VitaInstallRejected(message: String) : IllegalStateException(message)

    companion object {
        private const val REQUEST_RUNTIME = 912
    }
}

/** Inherit the pinned SDL renderer and JNI callbacks, not a mock frontend. */
class VitaGameplayActivity : Emulator(), AdaptiveGuest {
    override val guestOwnsDirections: Boolean get() = !cartdeckMenuOpen
    private val gameplayCapture by lazy {
        GameplayCapture(
            this,
            lifecycleScope,
            { intent.getSerializableExtra("cartdeck.game") as? Game },
            { cartdeckGuestSurface() },
            { firstFrame && !quitRequested },
        )
    }

    private var palette: IntArray? = null
    private val handler = Handler(Looper.getMainLooper())
    private val pressedControllerKeys = mutableMapOf<Pair<Int, Int>, android.view.KeyEvent>()
    private val controllerManager by lazy {
        InputDeviceManager(this, Lazy { SharedPreferencesHelper.getSharedPreferences(this) })
    }
    private val cartridgeId by lazy {
        (intent.getSerializableExtra("cartdeck.game") as? Game)?.cartridgeId
    }

    private val companion = CompanionState()
    private val shortcuts by lazy {
        NativeControllerMappingSession(
            this,
            lifecycleScope,
            TouchControllerID.PSX_DUALSHOCK,
            cartridgeId,
            console = "vita",
        ) {
            arcPresence.port(it.id)
        }
    }

    private fun applyCartdeckOrientation() {
        val selected = intent.getSerializableExtra("cartdeck.game") as? Game
        val preference =
            selected?.let { GripArcProfileStore(this).orientationOverride(it) }
                ?: PivotArcSettingsStore(this).read().orientation
        val orientation =
            when (preference) {
                ControlsOrientation.AUTOMATIC -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
                ControlsOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                ControlsOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        com.swordfish.lemuroid.app.shared.input.AdaptiveControllers.orientation(this, orientation)
    }

    // SDL's guest window is landscape; it must not override the player's host orientation.
    override fun setOrientationBis(
        w: Int,
        h: Int,
        resizable: Boolean,
        hint: String?,
    ) {
        runOnUiThread { if (!isFinishing && !isDestroyed) applyCartdeckOrientation() }
    }

    private val audioStore by lazy { GameplayAudioSettings(this) }
    private var audioSelection = GameplayAudio()
    private val audioFocus by lazy { GameplayAudioFocus(this, ::applyAudioGain) }

    private fun applyAudioGain() {
        val gain = audioFocus.effectivePercent(audioSelection)
        val accepted = runCatching { NativeLib.cartdeckSetAudioGain(gain) }.getOrDefault(false)
        SessionDiagnostics.audio(applicationContext, gain, accepted)
    }

    private var mappingJob: kotlinx.coroutines.Job? = null
    private var bindings: (
        (android.view.InputDevice?) ->
        Map<com.swordfish.lemuroid.app.shared.input.InputKey, com.swordfish.lemuroid.app.shared.input.RetroKey>
    )? = null

    private fun translated(
        event: android.view.KeyEvent,
        key: Int,
    ): android.view.KeyEvent =
        android.view.KeyEvent(
            event.downTime,
            event.eventTime,
            event.action,
            key,
            event.repeatCount,
            event.metaState,
            event.deviceId,
            event.scanCode,
            event.flags,
            event.source,
        )

    private var rearPad: VitaRearPadView? = null
    private var arcControls: VitaArcControls? = null

    // Only an explicit recovery choice can grant native artwork/touch ownership.
    private var arcFallback = false
    private var arcInstallFailed = false
    private var arcResumed = false
    private var arcRearBounds: android.graphics.Rect? = null
    private var arcPhysicalDevice: Int? = null
    private var arcNativeRunning = false
    private var arcInputWasVisible = false
    private val arcPresence by lazy { GameplayControllerPresence(this, maxPorts = 1) }

    private fun refreshArcControls() {
        val overlay = getmOverlay() ?: return
        val holder = cartdeckGuestSurface()?.holder
        if (observedSurface !== holder) {
            observedSurface?.removeCallback(presentationEvents)
            observedSurface = holder
            holder?.addCallback(presentationEvents)
            requestPresentation("bound")
        }
        if (arcFallback || quitRequested || isFinishing || isDestroyed) return
        if (arcControls?.boundToCurrentViews() == false) {
            releaseGameplayInputs()
            removeArcControls()
            rearPad?.let { (it.parent as? android.view.ViewGroup)?.removeView(it) }
            rearPad = null
            installRearPad()
        }
        overlay.setCartdeckSharedControls(true)
        val game = intent.getSerializableExtra("cartdeck.game") as? Game ?: return
        arcControls?.let { current ->
            current.setPhysicalControllerConnected(arcPhysicalDevice != null)
            if (arcResumed && hasWindowFocus() && !cartdeckMenuOpen) current.reconcileViewport()
            return
        }
        if (!arcResumed || !hasWindowFocus() || arcInstallFailed ||
            overlay.parent == null || cartdeckGuestSurface()?.parent == null
        ) {
            return
        }
        val candidate =
            runCatching {
                VitaArcControls(
                    this,
                    game,
                    ::openPauseMenuFromController,
                    companion,
                    onCompanion = { openMenu(true) },
                    onRearBounds = { bounds ->
                        if (arcRearBounds != bounds) {
                            rearPad?.release()
                            rearPad?.visibility = android.view.View.INVISIBLE
                        }
                        arcRearBounds = bounds
                        positionRearPad()
                    },
                    onFallback = { current ->
                        // The shared layout dialog's affirmative recovery action only.
                        handler.post {
                            if (current() && arcResumed && !quitRequested && !arcFallback &&
                                !isFinishing && !isDestroyed
                            ) {
                                releaseGameplayInputs()
                                arcFallback = true
                                removeArcControls()
                                getmOverlay()?.setCartdeckSharedControls(false)
                                refreshControllerOverlayScope()
                                positionRearPad()
                                android.widget.Toast.makeText(
                                    this,
                                    "Native recovery controls active for this session. Restore CARTDECK in Controls.",
                                    android.widget.Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                    },
                )
            }.getOrElse {
                reportArcInstallFailure(it)
                return
            }
        arcControls = candidate
        runCatching {
            candidate.setPhysicalControllerConnected(arcPhysicalDevice != null)
            candidate.install()
            applyControllerPresentation()
        }.onFailure {
            removeArcControls()
            reportArcInstallFailure(it)
        }
        rearPad?.bringToFront()
        ensureOverlayUiOrder()
    }

    private fun reportArcInstallFailure(error: Throwable) {
        arcInstallFailed = true
        getmOverlay()?.setCartdeckSharedControls(true)
        android.util.Log.e("CartdeckVita", "Shared controller installation failed", error)
        android.widget.Toast.makeText(
            this,
            "CARTDECK controls could not start. Rotate or reopen the game to retry.",
            android.widget.Toast.LENGTH_LONG,
        ).show()
    }

    private fun gameplayControlsVisible(): Boolean =
        VitaLifecyclePolicy.allowsGameplay(
            resumed = arcResumed,
            focused = hasWindowFocus(),
            running = arcNativeRunning && firstFrame,
            quitting = quitRequested,
            menuOpen = cartdeckMenuOpen,
            nativeAcceptsInput =
                arcNativeRunning &&
                    runCatching { !NativeLib.isImeActive() && !NativeLib.isAppPaused() }.getOrDefault(false),
        )

    private fun retrySharedControls() {
        releaseGameplayInputs()
        arcFallback = false
        arcInstallFailed = false
        getmOverlay()?.setCartdeckSharedControls(true)
        arcControls?.rebindLayout()
        if (arcNativeRunning) refreshArcControls()
        refreshArcVisibility()
    }

    private fun refreshArcVisibility(focused: Boolean = hasWindowFocus()) {
        val visible = focused && gameplayControlsVisible()
        val retain = VitaLifecyclePolicy.retainDeck(arcNativeRunning, firstFrame, cartdeckMenuOpen, quitRequested)
        if (arcInputWasVisible && !visible) releaseGameplayInputs()
        arcInputWasVisible = visible
        // Compose must measure the actual deck behind the loader before a present can match it.
        arcControls?.setVisible(
            visible,
            retainDeck = retain,
        )
        rearPad?.let { pad ->
            val bounds = arcRearBounds
            val parent = pad.parent as? android.widget.RelativeLayout
            val aligned =
                bounds != null && parent != null &&
                    pad.left == bounds.left + parent.paddingLeft && pad.top == bounds.top + parent.paddingTop &&
                    pad.width == bounds.width() && pad.height == bounds.height()
            val rearVisible =
                (visible || (retain && firstFrame)) &&
                    (arcFallback || (arcControls?.hasViewport == true && aligned))
            if (!visible || !rearVisible) pad.release()
            pad.visibility = if (rearVisible) android.view.View.VISIBLE else android.view.View.INVISIBLE
        }
    }

    private fun removeArcControls() {
        val current = arcControls ?: return
        arcControls = null
        current.close()
    }

    private fun installRearPad() {
        if (rearPad != null || isFinishing || isDestroyed) return
        val overlay = getmOverlay() ?: return
        val parent = overlay.parent as? android.widget.RelativeLayout ?: return
        val pad =
            VitaRearPadView(this, palette) { action, id, x, y ->
                if (action < 2 && (!gameplayControlsVisible() || (!arcFallback && arcControls?.hasViewport != true))) {
                    false
                } else {
                    runCatching { overlay.cartdeckRearTouch(action, id, x, y) }.getOrDefault(false)
                }
            }
        rearPad = pad
        pad.visibility = android.view.View.INVISIBLE
        applyControllerPresentation()
        parent.setMotionEventSplittingEnabled(true)
        parent.addView(pad)
        parent.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, oldRight, ob ->
            if (r - l != oldRight - ol || b - t != ob - ot) positionRearPad()
        }
        positionRearPad()
        ensureOverlayUiOrder()
    }

    private fun applyControllerPresentation() {
        val appearance = ShelfStore.readSavedAppearance(this)
        val resolved =
            resolveCartdeckAppearance(
                appearance,
                resolveCartdeckEdition(cartdeckEditionPreset(appearance.edition)),
            )
        val pad = resolved.controllerPalette
        val colours =
            intArrayOf(
                pad.bezel.toArgb(),
                pad.button.toArgb(),
                pad.trim.toArgb(),
                pad.accent.toArgb(),
                pad.onButton.toArgb(),
                pad.focus.toArgb(),
            )
        palette = colours
        CartdeckControlArt.configure(colours[0], colours[1], colours[2], colours[3], colours[4], colours[5])
        val opacity = VitaPresentationSettings(this).readOpacity(cartridgeId) / 100f
        arcControls?.setPresentation(appearance, opacity)
        getmOverlay()?.alpha = opacity
        rearPad?.setPalette(colours)
        rearPad?.alpha = opacity
    }

    private fun positionRearPad() {
        val pad = rearPad ?: return
        val parent = pad.parent as? android.widget.RelativeLayout ?: return
        arcRearBounds?.let { bounds ->
            pad.layoutParams =
                android.widget.RelativeLayout.LayoutParams(bounds.width(), bounds.height()).apply {
                    addRule(android.widget.RelativeLayout.ALIGN_PARENT_LEFT)
                    addRule(android.widget.RelativeLayout.ALIGN_PARENT_TOP)
                    leftMargin = bounds.left
                    topMargin = bounds.top
                }
            pad.bringToFront()
            ensureOverlayUiOrder()
            return
        }
        if (!arcFallback) return
        val density = resources.displayMetrics.density
        val portrait =
            resources.configuration.orientation ==
                android.content.res.Configuration.ORIENTATION_PORTRAIT
        val width = if (parent.width > 0) parent.width else resources.displayMetrics.widthPixels
        val height = if (parent.height > 0) parent.height else resources.displayMetrics.heightPixels
        val padWidth = minOf((width * if (portrait) .33f else .23f).toInt(), (200 * density).toInt())
        val padHeight = minOf((height * if (portrait) .13f else .12f).toInt(), (90 * density).toInt())
        pad.layoutParams =
            android.widget.RelativeLayout.LayoutParams(padWidth, padHeight).apply {
                addRule(android.widget.RelativeLayout.CENTER_HORIZONTAL)
                topMargin = (height * if (portrait) .77f else .72f).toInt()
            }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        releaseGameplayInputs()
        arcControls?.rebindLayout()
        arcInstallFailed = false
        super.onConfigurationChanged(newConfig)
        getmOverlay()?.post {
            if (!isFinishing && !isDestroyed) {
                retrySharedControls()
                positionRearPad()
            }
        }
    }

    private var restartRequested = false
    private var cartdeckMenuOpen = false

    override fun openPauseMenuFromController() = openMenu(false)

    private fun openMenu(consult: Boolean) {
        if (cancellingTouches || cartdeckMenuOpen || quitRequested || !arcNativeRunning ||
            !arcResumed || !firstFrame
        ) {
            return
        }
        releaseGameplayInputs()
        if (!NativeLib.setPauseReasonEnabled(NativeLib.PAUSE_REASON_MENU, true) || !NativeLib.isAppPaused() ||
            !NativeLib.setInputIntercepted(true)
        ) {
            NativeLib.setPauseReasonEnabled(NativeLib.PAUSE_REASON_MENU, false)
            android.widget.Toast.makeText(
                this,
                "Could not pause the game. Try again.",
                android.widget.Toast.LENGTH_LONG,
            )
                .show()
            return
        }
        cartdeckMenuOpen = true
        requestPresentation("menu")
        refreshArcVisibility()
        try {
            startActivityForResult(
                Intent(this, VitaCartdeckMenuActivity::class.java)
                    .putExtra("cartlink.open", consult)
                    .putExtra("cartdeck.ports", arcPresence.report("Vita SDL", "running=$arcNativeRunning"))
                    .putExtra("cartdeck.game", intent.getSerializableExtra("cartdeck.game")),
                913,
            )
        } catch (_: Exception) {
            closeCartdeckMenu()
        }
    }

    private fun closeCartdeckMenu() {
        if (!cartdeckMenuOpen) return
        cartdeckMenuOpen = false
        releaseGameplayInputs()
        if (!NativeLib.setInputIntercepted(false) ||
            !NativeLib.setPauseReasonEnabled(NativeLib.PAUSE_REASON_MENU, false)
        ) {
            failRuntime("Vita could not release the menu pause. Reopen the game from Shelf.")
        }
    }

    override fun onBackPressed() {
        if (NativeLib.isImeActive()) {
            super.onBackPressed()
        } else {
            openPauseMenuFromController()
        }
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
    ) {
        if (requestCode != 913) {
            super.onActivityResult(requestCode, resultCode, data)
            return
        }
        val exit = resultCode == Activity.RESULT_OK && data?.getBooleanExtra("cartdeck.exit", false) == true
        if (exit) {
            restartRequested = data?.getBooleanExtra("cartdeck.reopen", false) == true
            requestNativeQuit()
        } else {
            if (resultCode == Activity.RESULT_OK && data?.getBooleanExtra("cartdeck.screenshot", false) == true) {
                gameplayCapture.capture()
            }
            val game = intent.getSerializableExtra("cartdeck.game") as? Game
            if (game != null) {
                companion.reload(this, game)
            }
            closeCartdeckMenu()
            if (resultCode == Activity.RESULT_OK && data?.getBooleanExtra("cartdeck.retryControls", false) == true) {
                retrySharedControls()
            }
        }
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        val controller =
            event.isFromSource(android.view.InputDevice.SOURCE_GAMEPAD) ||
                event.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK)
        if (controller && !cartdeckMenuOpen && gameplayControlsVisible() &&
            VitaLifecyclePolicy.acceptsController(arcPhysicalDevice, event.deviceId) &&
            shortcuts.shortcut(event, ::openPauseMenuFromController, ::dispatchKeyEvent, gameplayCapture::capture)
        ) {
            return true
        }
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_MODE || event.keyCode == KeyEvent.KEYCODE_MENU ||
            (
                event.keyCode == KeyEvent.KEYCODE_BACK &&
                    !ControllerHardwareProfile.isGamepadBack(event) && !NativeLib.isImeActive()
            )
        ) {
            val allowed = !controller || VitaLifecyclePolicy.acceptsController(arcPhysicalDevice, event.deviceId)
            if (allowed && event.action == KeyEvent.ACTION_UP && !event.isCanceled) openPauseMenuFromController()
            return true
        }
        if (cartdeckMenuOpen) return true
        if (!controller) return super.dispatchKeyEvent(event)
        if (!gameplayControlsVisible() || !VitaLifecyclePolicy.acceptsController(arcPhysicalDevice, event.deviceId)) {
            return true
        }
        if (translatedFrame(event))return true
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_L2 || event.keyCode == KeyEvent.KEYCODE_BUTTON_R2) {
            val mapped =
                event.device?.let {
                        device ->
                    bindings?.invoke(device)?.entries?.firstOrNull { it.key.keyCode == event.keyCode }?.value?.keyCode
                }
            if (mapped == null || VitaControlContract.nativeAndroidKey(mapped) == null) {
                contacts.key(
                    event.keyCode == KeyEvent.KEYCODE_BUTTON_R2,
                    event.action == KeyEvent.ACTION_DOWN && !event.isCanceled,
                    ::publishContact,
                )
                return true
            }
        }
        val identity = event.deviceId to event.keyCode
        if (event.action == android.view.KeyEvent.ACTION_UP) {
            val held = pressedControllerKeys.remove(identity) ?: return true
            return super.dispatchKeyEvent(translated(event, held.keyCode))
        }
        if (event.action != android.view.KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        val existing = pressedControllerKeys[identity]
        // A key held through a pause or mapping change cannot restart via repeat.
        if (!VitaLifecyclePolicy.acceptsKeyDown(existing != null, event.repeatCount)) return true
        val target =
            existing?.keyCode ?: run {
                val device = event.device ?: return true
                val resolver = bindings ?: return true
                val source = ControllerHardwareProfile.normalizeBindableKey(event)
                val mapped =
                    resolver(device).entries.firstOrNull {
                        it.key.keyCode == source
                    }?.value?.keyCode ?: if (ControllerHardwareProfile.isGamepadBack(event)) source else null
                VitaControlContract.nativeAndroidKey(mapped ?: return true) ?: return true
            }
        val outgoing = translated(event, target)
        pressedControllerKeys[identity] = outgoing
        super.dispatchKeyEvent(outgoing)
        return true
    }

    // Vita3K 7546104e uses R2 for front and L2 for rear. Use the assigned
    // controller's calibrated stick and retain existing button overrides.
    private val contacts = VitaPadContacts()

    private fun publishContact(
        action: Int,
        id: Int,
        x: Float,
        y: Float,
    ): Boolean = getmOverlay()?.cartdeckRearTouch(action, id, x, y) == true

    private var translatedPadActive = false

    // SDL only advertises axes physically present. For cross-type mappings route the whole
    // controller through the existing Vita virtual transport, independently of touch artwork.
    private fun translatedFrame(event: android.view.InputEvent): Boolean {
        val overlay = getmOverlay() ?: return false
        val frame =
            shortcuts.translate(event, true) { key, down ->
                overlay.setCartdeckVirtualPadActive(true)
                overlay.sendMappedButton(key, down)
            } ?: return false
        translatedPadActive = true
        overlay.setCartdeckVirtualPadActive(true)
        overlay.setAxis(0, (frame.lx * 32767).toInt().toShort())
        overlay.setAxis(1, (frame.ly * 32767).toInt().toShort())
        overlay.setAxis(2, (frame.rx * 32767).toInt().toShort())
        overlay.setAxis(3, (frame.ry * 32767).toInt().toShort())
        contacts.motion(frame.rx, frame.ry, frame.rt, frame.lt, ::publishContact)
        return true
    }

    private fun releaseControllerKeys() {
        if (translatedPadActive) {
            shortcuts.cancelInput()
            getmOverlay()?.setCartdeckVirtualPadActive(false)
            translatedPadActive = false
        }
        contacts.clear(::publishContact)
        val held = pressedControllerKeys.values.toList()
        pressedControllerKeys.clear()
        held.forEach { down ->
            runCatching {
                super.dispatchKeyEvent(android.view.KeyEvent.changeAction(down, android.view.KeyEvent.ACTION_UP))
            }
        }
    }

    private val lastJoystickEvents = mutableMapOf<Int, MotionEvent>()

    private fun calibratedJoystick(
        event: MotionEvent,
        neutral: Boolean,
    ): MotionEvent {
        val ranges = PhysicalControllerInput.eventRanges(event)
        val profile = controllerManager.calibration(event.device)
        val axes = listOf(MotionEvent.AXIS_X, MotionEvent.AXIS_Y)
        val signed = ranges.filterValues { it.minimum < 0f && it.maximum > 0f }.keys
        val right = PhysicalControllerInput.rightAxes(signed)
        val outputToSample =
            mapOf(
                axes[0] to MotionEvent.AXIS_X,
                axes[1] to MotionEvent.AXIS_Y,
                right.first to MotionEvent.AXIS_Z,
                right.second to MotionEvent.AXIS_RZ,
            )
        val properties =
            Array(event.pointerCount) { index ->
                MotionEvent.PointerProperties().also { event.getPointerProperties(index, it) }
            }
        val coordinates =
            Array(event.pointerCount) { index ->
                MotionEvent.PointerCoords().also { coords ->
                    event.getPointerCoords(index, coords)
                    for ((axis, range) in ranges) {
                        if (!range.minimum.isFinite() || !range.maximum.isFinite() ||
                            range.maximum <= range.minimum
                        ) {
                            continue
                        }
                        val requested = outputToSample[axis]
                        val trigger =
                            axis in
                                setOf(
                                    MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_RTRIGGER,
                                    MotionEvent.AXIS_BRAKE, MotionEvent.AXIS_GAS, MotionEvent.AXIS_THROTTLE,
                                )
                        if (requested != null && axis in signed) {
                            val normalized =
                                if (neutral) 0f else PhysicalControllerInput.sample(event, requested, profile)
                            // SDL normalises from the advertised driver range itself. Re-encode the
                            // calibrated value in that same range, rather than normalising twice.
                            val raw = range.minimum + (normalized + 1f) * (range.maximum - range.minimum) / 2f
                            coords.setAxisValue(axis, raw)
                        } else if (neutral) {
                            val raw =
                                when {
                                    trigger -> range.minimum
                                    axis == MotionEvent.AXIS_HAT_X || axis == MotionEvent.AXIS_HAT_Y -> 0f
                                    else -> (range.minimum + range.maximum) / 2f
                                }
                            coords.setAxisValue(axis, raw)
                        }
                    }
                }
            }
        return MotionEvent.obtain(
            event.downTime,
            if (neutral) SystemClock.uptimeMillis() else event.eventTime,
            MotionEvent.ACTION_MOVE,
            event.pointerCount,
            properties,
            coordinates,
            event.metaState,
            event.buttonState,
            event.xPrecision,
            event.yPrecision,
            event.deviceId,
            event.edgeFlags,
            event.source,
            event.flags,
        )
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.actionMasked != MotionEvent.ACTION_MOVE) {
            return super.dispatchGenericMotionEvent(event)
        }
        if (!VitaLifecyclePolicy.acceptsController(arcPhysicalDevice, event.deviceId)) return true
        if (!gameplayControlsVisible()) {
            releaseJoystickAxes()
            return true
        }
        val resolver = bindings ?: return true
        val device = event.device ?: return true
        if (resolver(device).isEmpty()) return true
        if (translatedFrame(event))return true
        val calibration = controllerManager.calibration(device)
        val ranges = PhysicalControllerInput.eventRanges(event)

        fun sample(axis: Int) =
            PhysicalControllerInput.sampleAxis(
                { event.getAxisValue(it) },
                ranges,
                axis,
                calibration,
            )

        fun reserved(code: Int) =
            resolver(device).entries.any {
                it.key.keyCode == code && VitaControlContract.nativeAndroidKey(it.value.keyCode) != null
            }
        contacts.motion(
            sample(MotionEvent.AXIS_Z),
            sample(MotionEvent.AXIS_RZ),
            if (reserved(
                    KeyEvent.KEYCODE_BUTTON_R2,
                )
            ) {
                0f
            } else {
                maxOf(sample(MotionEvent.AXIS_RTRIGGER), sample(MotionEvent.AXIS_GAS))
            },
            if (reserved(
                    KeyEvent.KEYCODE_BUTTON_L2,
                )
            ) {
                0f
            } else {
                maxOf(sample(MotionEvent.AXIS_LTRIGGER), sample(MotionEvent.AXIS_BRAKE))
            },
            ::publishContact,
        )
        val outgoing = calibratedJoystick(event, neutral = false)
        try {
            lastJoystickEvents.put(event.deviceId, MotionEvent.obtain(event))?.recycle()
            // The isolated SDL frontend exposes this exact public physical pad route.
            SDLControllerManager.handleJoystickMotionEvent(outgoing)
            return true
        } finally {
            outgoing.recycle()
        }
    }

    private fun releaseJoystickAxes() {
        contacts.clear(::publishContact)
        val held = lastJoystickEvents.values.toList()
        lastJoystickEvents.clear()
        for (event in held) {
            try {
                runCatching {
                    val neutral = calibratedJoystick(event, neutral = true)
                    try {
                        SDLControllerManager.handleJoystickMotionEvent(neutral)
                    } finally {
                        neutral.recycle()
                    }
                }
            } finally {
                event.recycle()
            }
        }
    }

    private var lastTouch: MotionEvent? = null
    private var cancellingTouches = false

    private fun releaseGameplayInputs() {
        // Cancel the entire split gesture, including Compose recognisers and native recovery.
        lastTouch?.let { event ->
            lastTouch = null
            cancellingTouches = true
            try {
                event.action = MotionEvent.ACTION_CANCEL
                super.dispatchTouchEvent(event)
            } finally {
                cancellingTouches = false
                event.recycle()
            }
        }
        releaseControllerKeys()
        releaseJoystickAxes()
        releaseControllerOverlayInputs()
        arcControls?.release()
        rearPad?.release()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        if (!hasFocus) {
            releaseGameplayInputs()
            refreshArcVisibility(focused = false)
        }
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && arcResumed && observedRunning) {
            refreshArcControls()
            refreshArcVisibility()
        }
    }

    private val startup = VitaStartup()
    private var loading: ComposeView? = null
    private var stage by mutableStateOf(VitaStartup.Stage.ENGINE)
    private var firstFrame = false
    private var pendingPresentation = true
    private var measuredAgain = false
    private var observedSurface: android.view.SurfaceHolder? = null
    private val presentationEvents =
        object : android.view.SurfaceHolder.Callback {
            override fun surfaceCreated(holder: android.view.SurfaceHolder) = requestPresentation("created")

            override fun surfaceChanged(
                holder: android.view.SurfaceHolder,
                format: Int,
                width: Int,
                height: Int,
            ) = requestPresentation("changed ${width}x$height")

            override fun surfaceDestroyed(holder: android.view.SurfaceHolder) = requestPresentation("destroyed")
        }

    private fun requestPresentation(reason: String) {
        if (quitRequested || isDestroyed) return
        pendingPresentation = true
        measuredAgain = false
        val guest = cartdeckGuestSurface() ?: return
        GameSessionCheckpoint(this).observe(
            fields =
                mapOf(
                    "nativePresentation" to
                        "$reason attached=${guest.isAttachedToWindow} shown=${guest.isShown} " +
                        "view=${guest.width}x${guest.height} aligned=${arcControls?.hasViewport}",
                ),
        )
        guest.post {
            if (arcResumed && !quitRequested && !cartdeckMenuOpen && guest === cartdeckGuestSurface()) {
                arcControls?.reconcileViewport()
                refreshArcVisibility()
                guest.postInvalidateOnAnimation()
            }
        }
    }

    private var runtimeFailure: String? = null

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (!firstFrame || quitRequested || cartdeckMenuOpen || !arcResumed || !hasWindowFocus()) return true
        if (lastTouch == null && event.actionMasked != MotionEvent.ACTION_DOWN) return true
        lastTouch?.recycle()
        lastTouch =
            when (event.actionMasked) {
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> null
                else -> MotionEvent.obtainNoHistory(event)
            }
        return super.dispatchTouchEvent(event)
    }

    private fun failRuntime(detail: String) {
        runtimeFailure = detail
        requestNativeQuit()
    }

    private fun checkPresentation(
        active: Boolean,
        running: Boolean,
    ) {
        val surface = cartdeckGuestSurface()
        val aligned =
            surface != null && surface.isAttachedToWindow && surface.isShown && surface.holder.surface.isValid &&
                (arcFallback || arcControls?.hasViewport == true)
        // Vulkan reports the swapchain in buffer pixels. A SurfaceView can scale that
        // buffer into a different layout rectangle. Touch still uses the measured views.
        val frame = surface?.holder?.surfaceFrame
        val width = frame?.width() ?: 0
        val height = frame?.height() ?: 0
        val presented =
            startup.guestBufferPresented(aligned && running, width, height) { w, h ->
                NativeLib.cartdeckPresented(w, h)
            }
        if (firstFrame) {
            if (presented) {
                pendingPresentation = false
                GameSessionCheckpoint(this).observe(
                    fields = mapOf("nativePresentation" to "Vulkan resumed ${width}x$height"),
                )
            } else if (!measuredAgain && running && !aligned && surface?.isShown == true && !arcFallback) {
                measuredAgain = true
                arcControls?.rebindLayout()
            }
            return
        }
        val next = startup.stage(active, running, aligned, presented)
        if (stage != next) {
            stage = next
            GameSessionCheckpoint(this).observe("VITA_${next.name}")
        }
        if (next == VitaStartup.Stage.PRESENTED) {
            firstFrame = true
            pendingPresentation = false
            gameplayCapture.mount()
            GameSessionCheckpoint(this).observe(
                "VITA_FIRST_FRAME",
                mapOf(
                    "actualEngine" to "vita3k",
                    "nativePresentation" to "Vulkan guest present ${width}x$height",
                    "renderer" to "Vulkan",
                ),
            )
            loading?.let { (it.parent as? android.view.ViewGroup)?.removeView(it) }
            loading = null
            refreshArcVisibility()
        } else if (startup.expired(SystemClock.elapsedRealtime())) {
            failRuntime("Vita timed out at ${stage.name}. Check firmware and game files in CARTVAULT, then retry.")
        }
    }

    @Volatile private var observedRunning = false

    @Volatile private var quitRequested = false
    private val probe =
        object : Runnable {
            override fun run() {
                if (isFinishing || isDestroyed || quitRequested) return
                val active = NativeLib.isAppRunning()
                val running = active && NativeLib.cartdeckGuestRunning()
                if (firstFrame && running != arcNativeRunning && arcResumed && !cartdeckMenuOpen) {
                    GameSessionCheckpoint(this@VitaGameplayActivity).observe(
                        fields = mapOf("nativeState" to "after present active=$active guestRunning=$running"),
                    )
                }
                if (!running && arcNativeRunning) {
                    arcNativeRunning = false
                    releaseGameplayInputs()
                    refreshArcVisibility()
                }
                if (running) {
                    arcNativeRunning = true
                    if (!observedRunning) {
                        GameSessionCheckpoint(this@VitaGameplayActivity).observe(
                            "NATIVE_RUNNING",
                            mapOf(
                                "actualEngine" to "vita3k",
                                "host" to "Vita3K Android",
                                "saveScope" to "Vita native user savedata",
                                "nativeState" to "RUNNING",
                            ),
                        )
                    }
                    observedRunning = true
                    installRearPad()
                    refreshArcControls()
                    refreshArcVisibility()
                }
                if (pendingPresentation && arcResumed && !cartdeckMenuOpen && hasWindowFocus()) {
                    checkPresentation(active, running)
                }
                handler.postDelayed(this, 250)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        check(GameSessionCheckpoint(this).current()?.getProperty("component") == VitaLaunchContract.ACTIVITY)
        check(NativeLib.isInitialized())
        palette = intent.getIntArrayExtra("cartdeck.vita.palette")?.takeIf { it.size == 6 }
        palette?.let { CartdeckControlArt.configure(it[0], it[1], it[2], it[3], it[4], it[5]) }
        applyAudioGain()
        super.onCreate(savedInstanceState)
        if (isFinishing) return
        loading =
            ComposeView(this).also { view ->
                view.setContent {
                    GameMenuTheme {
                        CartdeckLoadingScreen(
                            message = stage.message,
                            title = intent.getStringExtra(Emulator.EXTRA_GAME_TITLE),
                            operationKind = "PlayStation Vita",
                        )
                    }
                }
                addContentView(view, android.view.ViewGroup.LayoutParams(-1, -1))
            }
        getmOverlay()?.setCartdeckSharedControls(true)
        applyCartdeckOrientation()
        handler.post(probe)
    }

    override fun onResume() {
        super.onResume()
        startup.foreground(SystemClock.elapsedRealtime())
        arcResumed = true
        arcInstallFailed = false
        applyCartdeckOrientation()
        audioSelection = audioStore.read(SystemID.PLAYSTATION_VITA, cartridgeId)
        audioFocus.acquire(audioSelection.behaviour)
        applyAudioGain()
        applyControllerPresentation()
        // A menu return with an unchanged viewport must not tear down the composed guest deck.
        if (arcControls?.hasViewport == false) arcControls?.rebindLayout()
        requestPresentation("resume")
        shortcuts.start()
        arcPresence.start { devices ->
            shortcuts.retainDevices(devices.map { it.id }.toSet())
            val selected = VitaLifecyclePolicy.selectedDevice(devices.map { it.id to arcPresence.port(it.id) })
            if (selected != arcPhysicalDevice) {
                releaseGameplayInputs()
                arcPhysicalDevice = selected
            }
            if (arcNativeRunning) refreshArcControls()
        }
        if (arcNativeRunning) refreshArcControls()
        mappingJob?.cancel()
        mappingJob =
            lifecycleScope.launch {
                val destination =
                    com.swordfish.lemuroid.app.shared.input.MappingDestination.key(
                        this@VitaGameplayActivity, "vita", cartridgeId,
                    )
                controllerManager.getInputBindingsObservable(destination).collect { updated ->
                    releaseGameplayInputs()
                    bindings = updated
                }
            }
        GameSessionCheckpoint(this).lifecycle(VitaLaunchContract.ACTIVITY, true)
    }

    override fun onPause() {
        startup.background(SystemClock.elapsedRealtime())
        arcResumed = false
        refreshArcVisibility()
        audioFocus.release()
        applyAudioGain()
        shortcuts.stop()
        arcPresence.stop()
        mappingJob?.cancel()
        bindings = null
        releaseGameplayInputs()
        GameSessionCheckpoint(this).lifecycle(VitaLaunchContract.ACTIVITY, false)
        super.onPause()
    }

    override fun requestNativeQuit() {
        if (quitRequested) return
        releaseGameplayInputs()
        quitRequested = true
        refreshArcVisibility()
        EngineShutdownDeadline.arm(applicationContext)
        if (!runCatching { NativeLib.requestAppQuit() }.getOrDefault(false)) {
            setFailureResult()
            super.finish()
        }
    }

    private fun setFailureResult() {
        val detail = runtimeFailure ?: "Vita stopped at ${stage.name} before a verified native exit. Reopen from Shelf."
        setResult(Activity.RESULT_CANCELED, Intent().putExtra("cartdeck.failure", detail))
    }

    override fun finish() {
        if (runtimeFailure == null && quitRequested && firstFrame &&
            runCatching { !NativeLib.isAppRunning() }.getOrDefault(false)
        ) {
            setResult(Activity.RESULT_OK, Intent().putExtra("cartdeck.reopen", restartRequested))
        } else {
            setFailureResult()
        }
        super.finish()
    }

    override fun onDestroy() {
        observedSurface?.removeCallback(presentationEvents)
        observedSurface = null
        arcResumed = false
        shortcuts.stop()
        arcPresence.stop()
        mappingJob?.cancel()
        releaseGameplayInputs()
        handler.removeCallbacksAndMessages(null)
        removeArcControls()
        rearPad?.let { pad ->
            (pad.parent as? android.view.ViewGroup)?.removeView(pad)
        }
        rearPad = null
        super.onDestroy()
    }
}

// Keep the shared mapping session and its preference listeners in the gameplay process.
class VitaControllerSettingsActivity : ControllerSettingsActivity()

class VitaCartdeckMenuActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val game = intent.getSerializableExtra("cartdeck.game") as? Game ?: return finish()
        val titleId = VitaLaunchContract.titleId(game.systemId, game.fileUri)
        val capabilities =
            GameMenuCapabilities(
                controls = true,
                states = true,
                display = titleId != null,
                advanced = true,
                audio = true,
                reporting = true,
            )
        setContent {
            GameMenuTheme {
                var page by rememberSaveable { mutableStateOf<GameMenuAction?>(null) }
                var section by rememberSaveable { mutableStateOf("Display") }
                val available = eligible(this@VitaCartdeckMenuActivity, game)
                var consult by rememberSaveable { mutableStateOf(intent.getBooleanExtra("cartlink.open", false)) }
                if (consult && available) {
                    androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
                        Consult(game = game, fullScreen = true, close = { finish() }, pin = { ref ->
                            val state = CompanionState()
                            state.bindWorkspace(
                                this@VitaCartdeckMenuActivity,
                                game,
                                settings(this@VitaCartdeckMenuActivity, game).name,
                            )
                            state.commitPin(ref)
                            finish()
                        })
                    }
                    return@GameMenuTheme
                }
                GameMenuPanel(
                    title = game.displayName(),
                    console = "PlayStation Vita",
                    page = if (page == GameMenuAction.DISPLAY) section else page?.label ?: "Game menu",
                    canGoBack = page != null,
                    onBack = {
                        if (page == null) finish()
                        section = "Display"
                        page = null
                    },
                    onResume = ::finish,
                ) {
                    if (page == null) {
                        SharedGameMenuHome(capabilities, extras = {
                            if (available) GameMenuLink("CARTLINK") { consult = true }
                            GameMenuLink("Take screenshot", icon = com.swordfish.lemuroid.R.drawable.ic_menu_image) {
                                setResult(Activity.RESULT_OK, Intent().putExtra("cartdeck.screenshot", true))
                                finish()
                            }
                            RestartGameLink { exitGame(true) }
                            if (titleId != null) {
                                for (option in listOf("Appearance", "Graphics")) {
                                    GameMenuLink(option) {
                                        section = option
                                        page = GameMenuAction.DISPLAY
                                    }
                                }
                            } else {
                                GameMenuAppearanceLink()
                            }
                            GameMenuLink("Help Centre") {
                                startActivity(
                                    com.swordfish.lemuroid.app.mobile.feature.help.HelpCentreActivity.intent(
                                        context = this@VitaCartdeckMenuActivity,
                                        articleId = "returning_to_shelf",
                                        inGameplay = true,
                                    ),
                                )
                            }
                        }) { action ->
                            when (action) {
                                GameMenuAction.RESUME -> finish()
                                GameMenuAction.RETURN_TO_SHELF -> exitGame(false)
                                GameMenuAction.REPORT_PROBLEM -> report(game)
                                else -> page = action
                            }
                        }
                    } else {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            when (page) {
                                GameMenuAction.DISPLAY ->
                                    titleId?.let {
                                        if (section == "Graphics") Display(it)
                                        if (section == "Appearance") GameMenuAppearanceLink()
                                        DisplaySettingsScreen(
                                            game,
                                            libretroHost = false,
                                            scrollable = false,
                                            initialSection = section,
                                        )
                                    }
                                GameMenuAction.ADVANCED -> {
                                    GameMenuLink("Report a Problem") { report(game) }
                                    DisplaySettingsScreen(
                                        game,
                                        libretroHost = false,
                                        scrollable = false,
                                        initialSection = "Advanced",
                                    )
                                }
                                GameMenuAction.CONTROLS -> Controls(game)
                                GameMenuAction.AUDIO -> LibretroGameplayAudioSettings(game)
                                GameMenuAction.STATES ->
                                    Text(
                                        GameplayMenuHostProfiles.capabilities(GameplayMenuHostKind.VITA3K)
                                            .saveMethodDescription,
                                        Modifier.padding(16.dp),
                                    )
                                else -> Unit
                            }
                        }
                    }
                }
            }
        }
    }

    private fun exitGame(restart: Boolean) {
        setResult(Activity.RESULT_OK, Intent().putExtra("cartdeck.exit", true).putExtra("cartdeck.reopen", restart))
        finish()
    }

    @Composable
    private fun Controls(game: Game) {
        val controls = remember { VitaPresentationSettings(this) }
        var opacity by remember { mutableStateOf(controls.readOpacity(game.cartridgeId)) }
        GameMenuLink("Controller configuration") { configure(game, false) }
        GameMenuLink("Controller mapping") { configure(game, true) }
        GameMenuLink("Controller opacity · $opacity%") {
            val next = VitaPresentationSettings.nextOpacity(opacity)
            if (controls.saveOpacity(game.cartridgeId, next)) opacity = next
        }
        GameMenuLink("Restore CARTDECK controls") {
            setResult(Activity.RESULT_OK, Intent().putExtra("cartdeck.retryControls", true))
            finish()
        }
    }

    private fun configure(
        game: Game,
        mapping: Boolean,
    ) {
        startActivity(
            Intent(this, VitaControllerSettingsActivity::class.java)
                .putExtra("cartdeck.game", game)
                .putExtra("cartdeck.mapping_only", mapping),
        )
    }

    @Composable
    private fun Display(id: String) {
        var selected by remember(id) {
            mutableStateOf(
                runCatching { (NativeLib.getCustomConfig(id) ?: NativeLib.getGlobalConfig()).screenFilter }
                    .getOrNull(),
            )
        }
        var feedback by rememberSaveable { mutableStateOf("") }
        Text("Screen filter", Modifier.padding(16.dp))
        if (selected == null) {
            Text("Display settings are unavailable for this game.")
            return
        }
        Text("FSR requires an RGBA8 surface. Other formats use bilinear filtering.", Modifier.padding(16.dp))
        if (feedback.isNotBlank()) Text(feedback, Modifier.padding(16.dp))
        for (filter in listOf("Nearest", "Bilinear", "Bicubic", "FXAA", "SMAA", "FSR")) {
            GameMenuLink(filter + if (filter == selected) " · Selected" else "") {
                feedback =
                    runCatching {
                        val cfg = NativeLib.getCustomConfig(id) ?: NativeLib.getGlobalConfig()
                        cfg.screenFilter = filter
                        cfg.stretchDisplayArea = false
                        val restart = NativeLib.saveSettings(id, cfg)
                        check(NativeLib.getCustomConfig(id)?.screenFilter == filter)
                        selected = filter
                        if (restart.isEmpty()) "Filter saved." else "Restart game to apply the change."
                    }.getOrDefault("Could not verify the saved filter. Try again.")
            }
        }
    }

    private fun report(game: Game) {
        val report =
            SessionDiagnostics.persistFailureReport(
                this,
                SessionDiagnostics.report(
                    context = this,
                    title = game.displayName(),
                    system = "PlayStation Vita",
                    requestedEngine = "Vita3K",
                    diagnostic = intent.getStringExtra("cartdeck.ports"),
                    game = game,
                ),
            )
        startActivity(com.swordfish.lemuroid.app.shared.support.SupportActivity.intent(this, report, game))
    }
}

/** Distinct multi-touch target; the front gameplay surface keeps its own input stream. */
