package com.swordfish.lemuroid.app.vita

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.swordfish.lemuroid.BuildConfig
import com.swordfish.lemuroid.app.shared.game.BaseGameActivity
import com.swordfish.lemuroid.app.shared.game.EngineShutdownDeadline
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.game.GameSessionCheckpoint
import com.swordfish.lemuroid.app.shared.game.vita.VitaInstalledCatalogue
import com.swordfish.lemuroid.app.shared.game.vita.VitaLaunchContract
import com.swordfish.lemuroid.app.shared.game.vita.VitaReadiness
import com.swordfish.lemuroid.app.shared.profile.ProfileKind
import com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
import com.swordfish.lemuroid.lib.library.db.entity.Game
import dev.prestwich.cartdeck.vita.sdl.SDLActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vita3k.emulator.Emulator
import org.vita3k.emulator.NativeLib
import org.vita3k.emulator.data.FirmwareInstallState
import java.io.File

/** Gate and real Vita3K renderer share one private process and game/save lease. */
class VitaRuntimeGateActivity : ComponentActivity() {
    private val started = SystemClock.elapsedRealtime()
    private val game: Game? by lazy { intent.getSerializableExtra("cartdeck.game") as? Game }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply { text = "Preparing PlayStation Vita…" })
        if (intent.getBooleanExtra(VitaLaunchContract.EXTRA_DISCOVER, false)) {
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
                            .putExtra(Emulator.EXTRA_GAME_TITLE, game?.displayName()),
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
            val success =
                withContext(Dispatchers.IO) {
                    runCatching {
                        check(fresh)
                        check(ProfileRuntimeResolver.activeIdentity(this@VitaRuntimeGateActivity).kind == ProfileKind.MANAGER)
                        check(GameProcessLock.withIdleAccess(this@VitaRuntimeGateActivity) {
                            check(initialiseNative())
                            VitaInstalledCatalogue.publish(this@VitaRuntimeGateActivity, readNativeTitles())
                        })
                    }.isSuccess
                }
            setResult(if (success) Activity.RESULT_OK else Activity.RESULT_CANCELED)
            finish()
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
        if (isFinishing) Process.killProcess(Process.myPid())
    }

    companion object {
        private const val REQUEST_RUNTIME = 912
    }
}

/** Inherit the pinned SDL renderer and JNI callbacks, not a mock frontend. */
class VitaGameplayActivity : Emulator() {
    private val handler = Handler(Looper.getMainLooper())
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
        GameSessionCheckpoint(this).lifecycle(VitaLaunchContract.ACTIVITY, true)
    }

    override fun onPause() {
        GameSessionCheckpoint(this).lifecycle(VitaLaunchContract.ACTIVITY, false)
        super.onPause()
    }

    override fun requestNativeQuit() {
        if (quitRequested) return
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
        handler.removeCallbacks(probe)
        super.onDestroy()
    }
}
