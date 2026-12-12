package com.swordfish.lemuroid.app.vita

import android.app.Activity
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuTheme
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuPanel
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuLink
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.ControllerSettingsActivity
import android.content.Intent
import android.provider.OpenableColumns
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.widget.TextView
import android.view.InputDevice
import android.view.MotionEvent
import android.widget.Button
import android.widget.LinearLayout
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.lifecycleScope
import com.swordfish.lemuroid.BuildConfig
import com.swordfish.lemuroid.app.shared.game.BaseGameActivity
import com.swordfish.lemuroid.app.shared.game.EngineShutdownDeadline
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.game.GameSessionCheckpoint
import com.swordfish.lemuroid.app.shared.game.vita.VitaInstalledCatalogue
import com.swordfish.lemuroid.app.shared.game.vita.VitaLaunchContract
import com.swordfish.lemuroid.app.shared.game.vita.VitaReadiness
import com.swordfish.lemuroid.app.shared.input.InputDeviceManager
import com.swordfish.lemuroid.app.shared.input.PhysicalControllerInput
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
import dagger.Lazy
import com.swordfish.lemuroid.app.shared.profile.ProfileKind
import com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
import com.swordfish.lemuroid.lib.library.db.entity.Game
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
import java.io.File

/** Gate and real Vita3K renderer share one private process and game/save lease. */
class VitaRuntimeGateActivity : ComponentActivity() {
    private val started = SystemClock.elapsedRealtime()
    private lateinit var operationStatus: TextView
    private lateinit var cancelOperation: Button
    private val installPhase = java.util.concurrent.atomic.AtomicInteger(0)

    private fun requestOperationCancellation() {
        if (installPhase.compareAndSet(0, 1)) {
            operationStatus.text = "Cancelling preparation…"
            cancelOperation.isEnabled = false
        } else if (installPhase.get() == 2) {
            operationStatus.text = "Native installation is active. Finishing safely; do not close the app."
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
            cancelOperation.isEnabled = false
            operationStatus.text = "Native operation in progress…"
        }
    }
    private val game: Game? by lazy { intent.getSerializableExtra("cartdeck.game") as? Game }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply { text = "Preparing PlayStation Vita…" })
        if (intent.getBooleanExtra(VitaLaunchContract.EXTRA_DISCOVER, false) ||
            intent.hasExtra(VitaLaunchContract.EXTRA_OPERATION)
        ) {
            operationStatus = TextView(this).apply { text = "Preparing PlayStation Vita…" }
            cancelOperation = Button(this).apply {
                text = "Cancel preparation"
                setOnClickListener { requestOperationCancellation() }
            }
            setContentView(
                LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(operationStatus)
                    addView(cancelOperation)
                },
            )
            onBackPressedDispatcher.addCallback(
                this,
                object : OnBackPressedCallback(true) {
                    override fun handleOnBackPressed() = requestOperationCancellation()
                },
            )
            discover(savedInstanceState == null)
            return
        }
        if (savedInstanceState != null) {
            fail("Vita session interrupted. Return to Shelf and reopen the cartridge.")
            return
        }
        lifecycleScope.launch {
            val result =
                runCatching {
                    withContext(Dispatchers.IO) {
                        check(BuildConfig.VITA_HOST_ENABLED && android.os.Build.VERSION.SDK_INT >= 28)
                        val selected = requireNotNull(game)
                        val titleId = requireNotNull(VitaLaunchContract.titleId(selected.systemId, selected.fileUri))
                        check(intent.getStringExtra(VitaLaunchContract.EXTRA_TITLE_ID) == titleId)
                        check(ProfileRuntimeResolver.canPlay(this@VitaRuntimeGateActivity, selected))
                        GameProcessLock.acquireExclusive(this@VitaRuntimeGateActivity)
                        check(GameSessionCheckpoint(this@VitaRuntimeGateActivity).current()?.getProperty("cartridgeId") == selected.cartridgeId)
                        check(initialiseNative())
                        val titles = readNativeTitles()
                        VitaInstalledCatalogue.publish(this@VitaRuntimeGateActivity, titles)
                        check(titles.any { it.id == titleId })
                        titleId
                    }
                }
            if (isFinishing || isDestroyed) return@launch
            result.fold(
                onSuccess = { titleId ->
                    startActivityForResult(
                        Intent(this@VitaRuntimeGateActivity, VitaGameplayActivity::class.java)
                            .putExtra(Emulator.EXTRA_TITLE_ID, titleId)
                            .putExtra(Emulator.EXTRA_GAME_TITLE, game?.displayName())
                            .putExtra("cartdeck.game", game),
                        REQUEST_RUNTIME,
                    )
                },
                onFailure = { fail("Vita setup or installed-title verification failed. Your files are retained.") },
            )
        }
    }

    private fun initialiseNative(): Boolean {
        check(VitaReadiness.runtimeUnavailable(this) == null)
        val root = File(filesDir, "cartdeck/vita-owner").canonicalFile
        check(root.toPath().startsWith(filesDir.canonicalFile.toPath()))
        check(root.isDirectory || root.mkdirs())
        System.loadLibrary("Vita3K")
        SDLActivity.nativeSetenv("SDL_ANDROID_ALLOW_RECREATE_ACTIVITY", "0")
        check(!NativeLib.isInitialized())
        check(NativeLib.init(root.absolutePath))
        check(File(NativeLib.getCurrentEmulatorPath()).canonicalFile == File(root, "vita").canonicalFile)
        val ready = FirmwareInstallState.fromMask(NativeLib.getFirmwareInstallStateMask()).hasRequiredComponents
        VitaReadiness.recordFirmwareObservation(this, ready)
        return ready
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
                        check(fresh)
                        check(ProfileRuntimeResolver.activeIdentity(this@VitaRuntimeGateActivity).kind == ProfileKind.MANAGER)
                        var receipt = "Vita catalogue refreshed."
                        check(
                            GameProcessLock.withIdleAccess(this@VitaRuntimeGateActivity) {
                                ensurePreparing()
                                val ready = initialiseNative()
                                val operation = intent.getStringExtra(VitaLaunchContract.EXTRA_OPERATION)
                                if (operation != null) {
                                    if (operation == VitaLaunchContract.GAME && !ready) {
                                        throw VitaInstallRejected("Install required firmware and fonts first.")
                                    }
                                    receipt = install(operation)
                                } else {
                                    beginNativeOperation()
                                }
                                val currentReady =
                                    FirmwareInstallState.fromMask(NativeLib.getFirmwareInstallStateMask()).hasRequiredComponents
                                VitaReadiness.recordFirmwareObservation(this@VitaRuntimeGateActivity, currentReady)
                                if (currentReady) {
                                    VitaInstalledCatalogue.publish(this@VitaRuntimeGateActivity, readNativeTitles())
                                } else {
                                    receipt += " Required firmware or fonts still missing."
                                }
                            },
                        ) { "Another game or storage operation is active." }
                        receipt
                    }
                }
            val message =
                result.getOrElse { failure ->
                    val reason = (failure as? VitaInstallRejected)?.message
                    val prefix = reason ?: "Vita operation failed."
                    "$prefix Existing cartridge records and source files retained."
                }
            installPhase.set(3)
            setResult(
                if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED,
                Intent().putExtra(VitaLaunchContract.EXTRA_RECEIPT, message),
            )
            finish()
        }
    }

    private fun install(operation: String): String {
        val uri = requireNotNull(intent.data)
        require(uri.scheme == "content")
        val name =
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: error("File name unavailable")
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
        val staged = File.createTempFile("vita-import-", ".$extension", cacheDir)
        try {
            requireNotNull(contentResolver.openInputStream(uri)).use { input ->
                staged.outputStream().use { output ->
                    val buffer = ByteArray(128 * 1024)
                    var total = 0L
                    while (true) {
                        ensurePreparing()
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        total += count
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
                    override fun onProgress(percent: Int, status: String) {
                        runOnUiThread {
                            if (!isFinishing) {
                                operationStatus.text = "Installing Vita content: $percent% — $status"
                            }
                        }
                    }
                }
            return when (operation) {
                VitaLaunchContract.FIRMWARE -> {
                    beginNativeOperation()
                    check(NativeLib.installFirmware(staged.absolutePath, callback).isNotBlank())
                    "Vita firmware installation completed."
                }
                VitaLaunchContract.LICENSE -> {
                    beginNativeOperation()
                    check(NativeLib.copyLicense(staged.absolutePath))
                    "Vita license imported."
                }
                else -> {
                    val installed =
                        if (extension == "pkg") {
                            val license = NativeLib.findPkgZrif(staged.absolutePath)
                            if (license.isBlank()) {
                                throw VitaInstallRejected("Import the matching PKG license first, then retry installation.")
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
                .putExtra(BaseGameActivity.PLAY_GAME_RESULT_GAME, game)
                .putExtra(BaseGameActivity.PLAY_GAME_RESULT_LEANBACK, intent.getBooleanExtra("cartdeck.leanback", false))
                .putExtra(BaseGameActivity.PLAY_GAME_RESULT_SESSION_DURATION, SystemClock.elapsedRealtime() - started),
        )
        finish()
    }

    private fun fail(message: String) {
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
    private val handler = Handler(Looper.getMainLooper())
    private val pressedControllerKeys = mutableMapOf<Pair<Int, Int>, android.view.KeyEvent>()
    private val controllerManager by lazy {
        InputDeviceManager(this, Lazy { SharedPreferencesHelper.getSharedPreferences(this) })
    }
    private val cartridgeId by lazy {
        (intent.getSerializableExtra("cartdeck.game") as? Game)?.cartridgeId
    }
    private var mappingJob: kotlinx.coroutines.Job? = null
    private var bindings: ((android.view.InputDevice?) ->
        Map<com.swordfish.lemuroid.app.shared.input.InputKey, com.swordfish.lemuroid.app.shared.input.RetroKey>)? = null

    private fun nativeKey(key: Int): Int? =
        when (key) {
            android.view.KeyEvent.KEYCODE_BUTTON_A -> android.view.KeyEvent.KEYCODE_BUTTON_B
            android.view.KeyEvent.KEYCODE_BUTTON_B -> android.view.KeyEvent.KEYCODE_BUTTON_A
            android.view.KeyEvent.KEYCODE_BUTTON_X -> android.view.KeyEvent.KEYCODE_BUTTON_Y
            android.view.KeyEvent.KEYCODE_BUTTON_Y -> android.view.KeyEvent.KEYCODE_BUTTON_X
            android.view.KeyEvent.KEYCODE_BUTTON_START,
            android.view.KeyEvent.KEYCODE_BUTTON_SELECT,
            android.view.KeyEvent.KEYCODE_BUTTON_L1,
            android.view.KeyEvent.KEYCODE_BUTTON_R1,
            android.view.KeyEvent.KEYCODE_DPAD_UP,
            android.view.KeyEvent.KEYCODE_DPAD_DOWN,
            android.view.KeyEvent.KEYCODE_DPAD_LEFT,
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
            -> key
            else -> null
        }

    private fun translated(event: android.view.KeyEvent, key: Int): android.view.KeyEvent =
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

    private var cartdeckMenuOpen = false

    override fun openPauseMenuFromController() {
        if (cartdeckMenuOpen || quitRequested || !observedRunning) return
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

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != 913) {
            super.onActivityResult(requestCode, resultCode, data)
            return
        }
        val exit = resultCode == Activity.RESULT_OK && data?.getBooleanExtra("cartdeck.exit", false) == true
        closeCartdeckMenu()
        if (exit) requestNativeQuit()
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_MODE || event.keyCode == KeyEvent.KEYCODE_MENU ||
            (event.keyCode == KeyEvent.KEYCODE_BACK && !NativeLib.isImeActive())
        ) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) openPauseMenuFromController()
            return true
        }
        if (cartdeckMenuOpen) return true
        val controller = event.isFromSource(android.view.InputDevice.SOURCE_GAMEPAD) ||
            event.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK)
        if (!controller) return super.dispatchKeyEvent(event)
        val identity = event.deviceId to event.keyCode
        if (event.action == android.view.KeyEvent.ACTION_UP) {
            val held = pressedControllerKeys.remove(identity) ?: return true
            return super.dispatchKeyEvent(translated(event, held.keyCode))
        }
        if (event.action != android.view.KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        val existing = pressedControllerKeys[identity]
        val target = existing?.keyCode ?: run {
            val device = event.device ?: return true
            val resolver = bindings ?: return true
            val mapped = resolver(device).entries.firstOrNull { it.key.keyCode == event.keyCode }?.value?.keyCode
            nativeKey(mapped ?: return true) ?: return true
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
            super.dispatchKeyEvent(android.view.KeyEvent.changeAction(down, android.view.KeyEvent.ACTION_UP))
        }
    }

    private val lastJoystickEvents = mutableMapOf<Int, MotionEvent>()

    private fun calibratedJoystick(event: MotionEvent, neutral: Boolean): MotionEvent {
        val ranges = PhysicalControllerInput.eventRanges(event)
        val profile = controllerManager.calibration(event.device)
        val axes = listOf(MotionEvent.AXIS_X, MotionEvent.AXIS_Y)
        val signed = ranges.filterValues { it.minimum < 0f && it.maximum > 0f }.keys
        val right = PhysicalControllerInput.rightAxes(signed)
        val outputToSample = mapOf(
            axes[0] to MotionEvent.AXIS_X,
            axes[1] to MotionEvent.AXIS_Y,
            right.first to MotionEvent.AXIS_Z,
            right.second to MotionEvent.AXIS_RZ,
        )
        val properties = Array(event.pointerCount) { index ->
            MotionEvent.PointerProperties().also { event.getPointerProperties(index, it) }
        }
        val coordinates = Array(event.pointerCount) { index ->
            MotionEvent.PointerCoords().also { coords ->
                event.getPointerCoords(index, coords)
                for ((axis, range) in ranges) {
                    if (!range.minimum.isFinite() || !range.maximum.isFinite() || range.maximum <= range.minimum) continue
                    val requested = outputToSample[axis]
                    val trigger = axis in setOf(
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
                        val raw = when {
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
        if (runCatching { NativeLib.isAppPaused() }.getOrDefault(true)) {
            releaseJoystickAxes()
            return super.dispatchGenericMotionEvent(event)
        }
        val resolver = bindings ?: return true
        val device = event.device ?: return true
        if (resolver(device).isEmpty()) return true
        val outgoing = calibratedJoystick(event, neutral = false)
        try {
            lastJoystickEvents.put(event.deviceId, MotionEvent.obtain(event))?.recycle()
            // The isolated SDL frontend exposes this exact public physical pad route.
            return SDLControllerManager.handleJoystickMotionEvent(outgoing)
        } finally {
            outgoing.recycle()
        }
    }

    private fun releaseJoystickAxes() {
        val held = lastJoystickEvents.values.toList()
        lastJoystickEvents.clear()
        for (event in held) {
            try {
                val neutral = calibratedJoystick(event, neutral = true)
                try {
                    SDLControllerManager.handleJoystickMotionEvent(neutral)
                } finally {
                    neutral.recycle()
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
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        if (!hasFocus) releaseGameplayInputs()
        super.onWindowFocusChanged(hasFocus)
    }
    @Volatile private var observedRunning = false
    @Volatile private var quitRequested = false
    private val probe =
        object : Runnable {
            override fun run() {
                if (isFinishing || isDestroyed) return
                if (runCatching { NativeLib.isAppRunning() }.getOrDefault(false)) observedRunning = true
                handler.postDelayed(this, 250)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        check(GameSessionCheckpoint(this).current()?.getProperty("component") == VitaLaunchContract.ACTIVITY)
        check(NativeLib.isInitialized())
        super.onCreate(savedInstanceState)
        handler.post(probe)
    }

    override fun onResume() {
        super.onResume()
        mappingJob?.cancel()
        mappingJob = lifecycleScope.launch {
            controllerManager.getInputBindingsObservable(cartridgeId).collect { updated ->
                releaseGameplayInputs()
                bindings = updated
            }
        }
        GameSessionCheckpoint(this).lifecycle(VitaLaunchContract.ACTIVITY, true)
    }

    override fun onPause() {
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
        EngineShutdownDeadline.arm(applicationContext)
        if (!runCatching { NativeLib.requestAppQuit() }.getOrDefault(false)) {
            setResult(Activity.RESULT_CANCELED)
            super.finish()
        }
    }

    override fun finish() {
        if (quitRequested && observedRunning && runCatching { !NativeLib.isAppRunning() }.getOrDefault(false)) {
            setResult(Activity.RESULT_OK)
        } else {
            setResult(Activity.RESULT_CANCELED)
        }
        super.finish()
    }

    override fun onDestroy() {
        mappingJob?.cancel()
        releaseGameplayInputs()
        handler.removeCallbacks(probe)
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
                        GameMenuLink("Controls") {
                            startActivity(
                                Intent(this@VitaCartdeckMenuActivity, ControllerSettingsActivity::class.java)
                                    .putExtra("cartdeck.game", game),
                            )
                        }
                        GameMenuLink("Controller mapping") {
                            startActivity(
                                Intent(this@VitaCartdeckMenuActivity, ControllerSettingsActivity::class.java)
                                    .putExtra("cartdeck.game", game)
                                    .putExtra("cartdeck.mapping_only", true),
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
