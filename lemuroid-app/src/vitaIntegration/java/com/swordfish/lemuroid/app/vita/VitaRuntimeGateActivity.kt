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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.swordfish.lemuroid.BuildConfig
import com.swordfish.lemuroid.app.mobile.feature.game.ControlsOrientation
import com.swordfish.lemuroid.app.mobile.feature.game.GripArcProfileStore
import com.swordfish.lemuroid.app.mobile.feature.game.PivotArcSettingsStore
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.ControllerSettingsActivity
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuLink
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuPanel
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuTheme
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.LibretroGameplayAudioSettings
import com.swordfish.lemuroid.app.mobile.feature.product.CartdeckSafeSaveTheme
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartdeckEditionPreset
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartdeckAppearance
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartdeckEdition
import com.swordfish.lemuroid.app.shared.game.BaseGameActivity
import com.swordfish.lemuroid.app.shared.game.EngineShutdownDeadline
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.game.GameSessionCheckpoint
import com.swordfish.lemuroid.app.shared.game.GameplayAudio
import com.swordfish.lemuroid.app.shared.game.GameplayAudioFocus
import com.swordfish.lemuroid.app.shared.game.GameplayAudioSettings
import com.swordfish.lemuroid.app.shared.game.SessionDiagnostics
import com.swordfish.lemuroid.app.shared.game.VitaControlContract
import com.swordfish.lemuroid.app.shared.game.vita.VitaInstalledCatalogue
import com.swordfish.lemuroid.app.shared.game.vita.VitaLaunchContract
import com.swordfish.lemuroid.app.shared.game.vita.VitaLifecyclePolicy
import com.swordfish.lemuroid.app.shared.game.vita.VitaPresentationSettings
import com.swordfish.lemuroid.app.shared.game.vita.VitaReadiness
import com.swordfish.lemuroid.app.shared.input.GameplayControllerPresence
import com.swordfish.lemuroid.app.shared.input.InputDeviceManager
import com.swordfish.lemuroid.app.shared.input.PhysicalControllerInput
import com.swordfish.lemuroid.app.shared.profile.ProfileKind
import com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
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
    private var diagnosticStage = "PREPARATION"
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
                        Text("Preparing PlayStation Vita…", Modifier.padding(24.dp))
                    }
                }
            }
        }
        if (savedInstanceState != null) {
            fail("Vita session interrupted. Return to Shelf and reopen the cartridge.")
            return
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
                        check(
                            GameSessionCheckpoint(this@VitaRuntimeGateActivity)
                                .current()?.getProperty("cartridgeId") == selected.cartridgeId,
                        ) {
                            "Session checkpoint mismatch. Return to Shelf and reopen the cartridge."
                        }
                        // APK upgrades invalidate cached observations. Verify the actual
                        // installed components instead; native recovery protection still applies.
                        check(initialiseNative()) {
                            "Could not initialise the Vita engine. " +
                                "Verify firmware setup in CARTVAULT → PlayStation Vita → Setup."
                        }
                        val titles = readNativeTitles()
                        VitaInstalledCatalogue.publish(this@VitaRuntimeGateActivity, titles)
                        check(titles.any { it.id == titleId }) {
                            "Title $titleId is not installed in Vita storage. Reinstall it in CARTVAULT."
                        }
                        titleId
                    }
                }
            if (isFinishing || isDestroyed) return@launch
            result.fold(
                onSuccess = { titleId ->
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
                                val ready = initialiseNative()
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
                                    VitaInstalledCatalogue.publish(this@VitaRuntimeGateActivity, readNativeTitles())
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
                    val installed =
                        if (extension == "pkg") {
                            val license = NativeLib.findPkgZrif(staged.absolutePath)
                            if (license.isBlank()) {
                                needsLicense = true
                                throw VitaInstallRejected(
                                    "Import the matching PKG license first, then retry installation.",
                                )
                            }
                            beginNativeOperation()
                            NativeLib.installPkg(staged.absolutePath, license, callback)
                        } else {
                            beginNativeOperation()
                            NativeLib.installArchive(staged.absolutePath, callback, false)
                        }
                    if (!installed) throw VitaInstallRejected("Vita3K rejected the game installation.")
                    "Vita game installation completed."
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
        if (resultCode != Activity.RESULT_OK) {
            fail("Vita stopped before a verified native session exit.")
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
                launchStage = "VITA_RUNTIME_GATE",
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
class VitaGameplayActivity : Emulator() {
    private var palette: IntArray? = null
    private val handler = Handler(Looper.getMainLooper())
    private val pressedControllerKeys = mutableMapOf<Pair<Int, Int>, android.view.KeyEvent>()
    private val controllerManager by lazy {
        InputDeviceManager(this, Lazy { SharedPreferencesHelper.getSharedPreferences(this) })
    }
    private val cartridgeId by lazy {
        (intent.getSerializableExtra("cartdeck.game") as? Game)?.cartridgeId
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
        if (requestedOrientation != orientation) requestedOrientation = orientation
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
        if (arcFallback || quitRequested || isFinishing || isDestroyed) return
        overlay.setCartdeckSharedControls(true)
        val game = intent.getSerializableExtra("cartdeck.game") as? Game ?: return
        arcControls?.let { current ->
            current.setPhysicalControllerConnected(arcPhysicalDevice != null)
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
                    onRearBounds = { bounds ->
                        if (arcRearBounds != bounds) {
                            rearPad?.release()
                            rearPad?.visibility = android.view.View.INVISIBLE
                        }
                        arcRearBounds = bounds
                        positionRearPad()
                    },
                    onFallback = {
                        // The shared layout dialog's affirmative recovery action only.
                        handler.post {
                            if (!isFinishing && !isDestroyed && arcControls != null && !arcFallback) {
                                arcFallback = true
                                removeArcControls()
                                getmOverlay()?.setCartdeckSharedControls(false)
                                refreshControllerOverlayScope()
                                positionRearPad()
                                android.widget.Toast.makeText(
                                    this,
                                    "Native recovery controls active for this session. Reopen to restore CARTDECK.",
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
            running = arcNativeRunning,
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

    private fun refreshArcVisibility() {
        val visible = gameplayControlsVisible()
        if (arcInputWasVisible && !visible) releaseGameplayInputs()
        arcInputWasVisible = visible
        arcControls?.setVisible(visible)
        rearPad?.let { pad ->
            val bounds = arcRearBounds
            val parent = pad.parent as? android.widget.RelativeLayout
            val aligned =
                bounds != null && parent != null &&
                    pad.left == bounds.left + parent.paddingLeft && pad.top == bounds.top + parent.paddingTop &&
                    pad.width == bounds.width() && pad.height == bounds.height()
            val rearVisible = visible && (arcFallback || (arcControls?.hasViewport == true && aligned))
            if (!rearVisible) pad.release()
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

    override fun openPauseMenuFromController() {
        if (cartdeckMenuOpen || quitRequested || !arcNativeRunning || !arcResumed) return
        releaseGameplayInputs()
        if (!NativeLib.setPauseReasonEnabled(NativeLib.PAUSE_REASON_MENU, true)) return
        if (!NativeLib.setInputIntercepted(true)) {
            NativeLib.setPauseReasonEnabled(NativeLib.PAUSE_REASON_MENU, false)
            return
        }
        cartdeckMenuOpen = true
        try {
            startActivityForResult(
                Intent(this, VitaCartdeckMenuActivity::class.java)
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
        NativeLib.setInputIntercepted(false)
        NativeLib.setPauseReasonEnabled(NativeLib.PAUSE_REASON_MENU, false)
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
        closeCartdeckMenu()
        if (exit) {
            restartRequested = data?.getBooleanExtra("cartdeck.reopen", false) == true
            requestNativeQuit()
        } else if (resultCode == Activity.RESULT_OK && data?.getBooleanExtra("cartdeck.retryControls", false) == true) {
            retrySharedControls()
        }
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        val controller =
            event.isFromSource(android.view.InputDevice.SOURCE_GAMEPAD) ||
                event.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK)
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_MODE || event.keyCode == KeyEvent.KEYCODE_MENU ||
            (event.keyCode == KeyEvent.KEYCODE_BACK && !NativeLib.isImeActive())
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
                val mapped = resolver(device).entries.firstOrNull { it.key.keyCode == event.keyCode }?.value?.keyCode
                VitaControlContract.nativeAndroidKey(mapped ?: return true) ?: return true
            }
        val outgoing = translated(event, target)
        pressedControllerKeys[identity] = outgoing
        super.dispatchKeyEvent(outgoing)
        return true
    }

    private fun releaseControllerKeys() {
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

    private fun releaseGameplayInputs() {
        releaseControllerKeys()
        releaseJoystickAxes()
        releaseControllerOverlayInputs()
        arcControls?.release()
        rearPad?.release()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        if (!hasFocus) {
            releaseGameplayInputs()
            arcControls?.setVisible(false)
            rearPad?.visibility = android.view.View.INVISIBLE
        }
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && arcResumed && observedRunning) {
            refreshArcControls()
            refreshArcVisibility()
        }
    }

    @Volatile private var observedRunning = false

    @Volatile private var quitRequested = false
    private val probe =
        object : Runnable {
            override fun run() {
                if (isFinishing || isDestroyed) return
                val running = runCatching { NativeLib.isAppRunning() }.getOrDefault(false)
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
        getmOverlay()?.setCartdeckSharedControls(true)
        applyCartdeckOrientation()
        handler.post(probe)
    }

    override fun onResume() {
        super.onResume()
        arcResumed = true
        arcInstallFailed = false
        applyCartdeckOrientation()
        audioSelection = audioStore.read(SystemID.PLAYSTATION_VITA, cartridgeId)
        audioFocus.acquire(audioSelection.behaviour)
        applyAudioGain()
        applyControllerPresentation()
        arcControls?.rebindLayout()
        arcPresence.start { devices ->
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
                controllerManager.getInputBindingsObservable(cartridgeId).collect { updated ->
                    releaseGameplayInputs()
                    bindings = updated
                }
            }
        GameSessionCheckpoint(this).lifecycle(VitaLaunchContract.ACTIVITY, true)
    }

    override fun onPause() {
        arcResumed = false
        refreshArcVisibility()
        audioFocus.release()
        applyAudioGain()
        arcPresence.stop()
        arcControls?.setVisible(false)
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
            setResult(Activity.RESULT_CANCELED)
            super.finish()
        }
    }

    override fun finish() {
        if (quitRequested && observedRunning && runCatching { !NativeLib.isAppRunning() }.getOrDefault(false)) {
            setResult(Activity.RESULT_OK, Intent().putExtra("cartdeck.reopen", restartRequested))
        } else {
            setResult(Activity.RESULT_CANCELED)
        }
        super.finish()
    }

    override fun onDestroy() {
        arcResumed = false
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

/** Shared CARTDECK presentation; native gameplay stays paused in the private Vita process. */
class VitaCartdeckMenuActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val game = intent.getSerializableExtra("cartdeck.game") as? Game
        setContent {
            GameMenuTheme {
                GameMenuPanel(
                    title = game?.displayName() ?: "PlayStation Vita",
                    console = "PlayStation Vita",
                    page = "Game menu",
                    canGoBack = false,
                    onBack = ::finish,
                    onResume = ::finish,
                ) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        GameMenuLink("Resume") { finish() }
                        com.swordfish.lemuroid.app.mobile.feature.gamemenu.RestartGameLink {
                            setResult(
                                Activity.RESULT_OK,
                                Intent().putExtra("cartdeck.exit", true).putExtra("cartdeck.reopen", true),
                            )
                            finish()
                        }
                        val id = game?.let { VitaLaunchContract.titleId(it.systemId, it.fileUri) }
                        if (id != null) {
                            var visual by androidx.compose.runtime.remember {
                                androidx.compose.runtime.mutableStateOf("SmartVisual · display options")
                            }
                            var expanded by androidx.compose.runtime.remember {
                                androidx.compose.runtime.mutableStateOf(false)
                            }
                            GameMenuLink(visual) { expanded = !expanded }
                            if (expanded) {
                                for (filter in listOf("Nearest", "Bilinear", "Bicubic", "FXAA", "SMAA", "FSR")) {
                                    GameMenuLink(filter) {
                                        visual =
                                            runCatching {
                                                val cfg = NativeLib.getCustomConfig(id) ?: NativeLib.getGlobalConfig()
                                                cfg.screenFilter = filter
                                                cfg.stretchDisplayArea = false
                                                val restart = NativeLib.saveSettings(id, cfg)
                                                if (restart.isEmpty()) {
                                                    "SmartVisual · $filter"
                                                } else {
                                                    "$filter · restart game"
                                                }
                                            }.getOrDefault("Could not save filter · retry")
                                        expanded = false
                                    }
                                }
                            }
                        }
                        var showAudio by androidx.compose.runtime.remember { mutableStateOf(false) }
                        if (game != null) {
                            GameMenuLink("Audio") { showAudio = !showAudio }
                            if (showAudio) LibretroGameplayAudioSettings(game)
                            val orientationStore =
                                androidx.compose.runtime.remember {
                                    GripArcProfileStore(this@VitaCartdeckMenuActivity)
                                }
                            var orientation by androidx.compose.runtime.remember {
                                mutableStateOf(orientationStore.orientationOverride(game))
                            }
                            var showOrientation by androidx.compose.runtime.remember { mutableStateOf(false) }
                            val inherited = PivotArcSettingsStore(this@VitaCartdeckMenuActivity).read().orientation
                            GameMenuLink("Gameplay orientation · ${(orientation ?: inherited).name.lowercase()}") {
                                showOrientation = !showOrientation
                            }
                            if (showOrientation) {
                                for (choice in ControlsOrientation.entries) {
                                    GameMenuLink(choice.name.lowercase().replaceFirstChar(Char::uppercaseChar)) {
                                        if (orientationStore.saveOrientation(game, choice)) orientation = choice
                                    }
                                }
                                GameMenuLink("Use global orientation") {
                                    if (orientationStore.saveOrientation(game, null)) orientation = null
                                }
                            }
                        }
                        GameMenuLink("Controls") {
                            startActivity(
                                Intent(this@VitaCartdeckMenuActivity, ControllerSettingsActivity::class.java)
                                    .putExtra("cartdeck.game", game),
                            )
                        }
                        val controls =
                            androidx.compose.runtime.remember {
                                VitaPresentationSettings(this@VitaCartdeckMenuActivity)
                            }
                        var opacity by androidx.compose.runtime.remember(game?.cartridgeId) {
                            mutableStateOf(controls.readOpacity(game?.cartridgeId))
                        }
                        GameMenuLink("Controller opacity · $opacity%") {
                            val next = VitaPresentationSettings.nextOpacity(opacity)
                            if (controls.saveOpacity(game?.cartridgeId, next)) opacity = next
                        }
                        GameMenuLink("Restore CARTDECK controls") {
                            setResult(Activity.RESULT_OK, Intent().putExtra("cartdeck.retryControls", true))
                            finish()
                        }
                        GameMenuLink("Controller mapping") {
                            startActivity(
                                Intent(this@VitaCartdeckMenuActivity, ControllerSettingsActivity::class.java)
                                    .putExtra("cartdeck.game", game)
                                    .putExtra("cartdeck.mapping_only", true),
                            )
                        }
                        GameMenuLink("Report a Problem") {
                            val report =
                                com.swordfish.lemuroid.app.shared.game.SessionDiagnostics.persistFailureReport(
                                    this@VitaCartdeckMenuActivity,
                                    com.swordfish.lemuroid.app.shared.game.SessionDiagnostics.report(
                                        context = this@VitaCartdeckMenuActivity,
                                        title = game?.displayName() ?: "PlayStation Vita",
                                        system = "PlayStation Vita",
                                        requestedEngine = "Vita3K",
                                        game = game,
                                    ),
                                )
                            startActivity(
                                com.swordfish.lemuroid.app.shared.support.SupportActivity.intent(
                                    this@VitaCartdeckMenuActivity,
                                    report,
                                    game,
                                ),
                            )
                        }
                        GameMenuLink("Return to Shelf") {
                            setResult(Activity.RESULT_OK, Intent().putExtra("cartdeck.exit", true))
                            finish()
                        }
                    }
                }
            }
        }
    }
}

/** Distinct multi-touch target; the front gameplay surface keeps its own input stream. */
private class VitaRearPadView(
    context: android.content.Context,
    private var palette: IntArray?,
    private val send: (Int, Int, Float, Float) -> Boolean,
) : android.view.View(context) {
    private val contacts = mutableMapOf<Int, Pair<Float, Float>>()
    private var freshGestureRequired = true
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    init {
        contentDescription = "Vita rear touchpad"
        isClickable = true
    }

    fun setPalette(value: IntArray) {
        palette = value
        invalidate()
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        val bounds = android.graphics.RectF(2f, 2f, width - 2f, height - 2f)
        paint.style = android.graphics.Paint.Style.FILL
        paint.color = palette?.get(1)?.let { (it and 0x00ffffff) or 0xcc000000.toInt() } ?: 0xcc111923.toInt()
        canvas.drawRoundRect(bounds, 12f, 12f, paint)
        paint.style = android.graphics.Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = palette?.get(3) ?: 0xff4ed8c4.toInt()
        canvas.drawRoundRect(bounds, 12f, 12f, paint)
        paint.style = android.graphics.Paint.Style.FILL
        paint.color = palette?.get(4) ?: 0xffedf6f2.toInt()
        paint.textSize = minOf(height * .24f, 13f * resources.displayMetrics.scaledDensity)
        paint.textAlign = android.graphics.Paint.Align.CENTER
        canvas.drawText("REAR TOUCH", width / 2f, height / 2f - (paint.ascent() + paint.descent()) / 2f, paint)
        contacts.values.forEach { (x, y) ->
            paint.color = palette?.get(3) ?: 0xff4ed8c4.toInt()
            canvas.drawCircle(x * width, y * height, 7f, paint)
        }
    }

    private fun update(
        event: MotionEvent,
        index: Int,
        action: Int,
    ) {
        val id = event.getPointerId(index)
        val contact =
            com.swordfish.lemuroid.app.shared.game.vita.VitaViewportGeometry.contact(
                event.getX(index),
                event.getY(index),
                width,
                height,
                requireInside = action == 0,
            ) ?: return
        val (x, y) = contact
        if (action == 0) {
            if (contacts.size < 8 && id !in contacts && send(action, id, x, y)) contacts[id] = x to y
        } else if (id in contacts) {
            if (send(action, id, x, y)) {
                if (action == 1) contacts[id] = x to y else contacts.remove(id)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            release()
            // Do not reuse an ID whose native cancellation has not yet succeeded.
            if (contacts.isNotEmpty()) return true
            freshGestureRequired = false
        }
        if (freshGestureRequired) return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> update(event, event.actionIndex, 0)
            MotionEvent.ACTION_MOVE -> repeat(event.pointerCount) { update(event, it, 1) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> update(event, event.actionIndex, 2)
            MotionEvent.ACTION_CANCEL -> release()
        }
        invalidate()
        return true
    }

    fun release() {
        freshGestureRequired = true
        contacts.toMap().forEach { (id, position) ->
            if (send(3, id, position.first, position.second)) contacts.remove(id)
        }
        invalidate()
    }

    override fun onDetachedFromWindow() {
        release()
        super.onDetachedFromWindow()
    }
}
