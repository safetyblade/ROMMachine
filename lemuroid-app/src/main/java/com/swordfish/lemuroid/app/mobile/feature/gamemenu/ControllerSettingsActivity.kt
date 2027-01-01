package com.swordfish.lemuroid.app.mobile.feature.gamemenu
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.swordfish.lemuroid.app.mobile.feature.settings.layout.PivotArcSettingsScreen
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry
import com.swordfish.lemuroid.app.shared.game.engine.EngineSelectionPreferences
import com.swordfish.lemuroid.app.shared.game.engine.NativeEngineRegistry
import com.swordfish.lemuroid.app.shared.game.viewmodel.ControllerPlan
import com.swordfish.lemuroid.app.shared.input.ControllerCaptureWindow
import com.swordfish.lemuroid.app.shared.settings.ControllerConfigsManager
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
import dagger.Lazy
import kotlinx.coroutines.launch

/** Settings and cartridge entry points use the same editor, tester and store as native hosts. */
open class ControllerSettingsActivity : ComponentActivity(), ControllerCaptureWindow {
    override val captureDigitalDirections = true
    private var editorMotion: ((MotionEvent) -> Boolean)? = null
    private var editorKey: ((KeyEvent) -> Boolean)? = null
    private lateinit var session: NativeControllerMappingSession

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        val game = intent.getSerializableExtra("cartdeck.game") as? Game
        val console =
            intent.getStringExtra("cartdeck.console")?.let {
                    key ->
                GameSystem.all().firstOrNull {
                    it.id.dbname == key && com.swordfish.lemuroid.lib.library.NativeGameSystems.active(key)
                }
            }
        if (intent.hasExtra("cartdeck.console") && (console == null || game != null)) {
            finish()
            return
        }
        val engine = game?.let { runCatching { EngineSelectionPreferences(this).select(it, null).engine }.getOrNull() }
        val config =
            console?.systemCoreConfigs?.firstOrNull() ?: engine?.config ?: game?.let {
                GameSystem.findById(it.systemId).systemCoreConfigs.firstOrNull()
            }
        val controller =
            config?.controllerConfigs?.get(0)?.firstOrNull()?.touchControllerID
                ?: console?.let {
                    nativePreviewController(it.id)
                } ?: game?.let { nativePreviewController(GameSystem.findById(it.systemId).id) }
        val system = console?.id ?: game?.let { GameSystem.findById(it.systemId).id }
        val ports = config?.let { (0 until ControllerPlan.capacity(it.coreID, system)).toSet() }.orEmpty()
        val capacity =
            when (console?.id?.dbname) {
                "ps2" -> 8
                "wiiu", "xbox", "xbox360" -> 4
                "vita" -> 1
                else -> controllerPortCapacity(engine?.host, ports, game != null || console != null)
            }
        session =
            NativeControllerMappingSession(
                this, lifecycleScope, controller, game?.cartridgeId,
                runtime = false, portCapacity = capacity, console = system?.dbname,
            ) { null }
        if (game != null && config != null) {
            lifecycleScope.launch {
                val preferences = Lazy { SharedPreferencesHelper.getSharedPreferences(this@ControllerSettingsActivity) }
                val manager = ControllerConfigsManager(preferences)
                val selected = manager.getControllerConfigs(GameSystem.findById(game.systemId).id, config, game)[0]
                session.updateController(selected?.touchControllerID ?: controller)
            }
        }
        val nativeMotionHost =
            MotionArcCapabilityRegistry.nativeHost(
                engine?.host,
                getSharedPreferences("wiiu-runtime", MODE_PRIVATE)
                    .getBoolean("pro.${game?.cartridgeId}", false),
            )
        val mappingOnly = intent.getBooleanExtra("cartdeck.mapping_only", false)
        setContent {
            if (console != null && mappingOnly) {
                com.swordfish.lemuroid.app.mobile.feature.product.CartdeckSafeSaveTheme {
                    com.swordfish.lemuroid.app.mobile.feature.cartvault.ConsoleEditor(console, controller, {
                        editorKey = it
                    }, { finish() }, { editorMotion = it })
                }
                return@setContent
            }
            GameMenuTheme {
                val light = androidx.compose.material3.MaterialTheme.colorScheme.background.luminance() > 0.5f
                androidx.compose.runtime.SideEffect {
                    androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = light
                        isAppearanceLightNavigationBars = light
                    }
                }
                GameMenuPanel(
                    title = game?.displayName() ?: console?.let { getString(it.titleResId) } ?: "CARTDECK",
                    console = "Controller configuration",
                    page = if (mappingOnly) "Controller mapping" else "Controls",
                    canGoBack = true,
                    fullScreen = mappingOnly,
                    onBack = ::finish,
                    onResume = ::finish,
                ) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        if (mappingOnly) {
                            session.Panel()
                        } else {
                            UniversalControls(
                                game,
                                core = config,
                                libretroMotionArc = game == null || engine?.host == NativeEngineRegistry.Host.LIBRETRO,
                                nativeMotionArcHost = nativeMotionHost,
                                physical = { session.Panel() },
                                onSavedController = session::updateController,
                                advanced = {
                                    PivotArcSettingsScreen(
                                        Modifier.heightIn(max = 360.dp),
                                        showLayoutChoices = false,
                                    )
                                },
                            )
                        }
                        GameMenuLink("Controller & mapping help") {
                            startActivity(
                                com.swordfish.lemuroid.app.mobile.feature.help.HelpCentreActivity.intent(
                                    context = this@ControllerSettingsActivity,
                                    articleId = "controller_mapping",
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::session.isInitialized) session.start()
    }

    override fun onPause() {
        editorMotion = null
        editorKey = null
        if (::session.isInitialized) session.stop()
        super.onPause()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (editorKey?.invoke(event) == true) return true
        if (::session.isInitialized && session.captureKey(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (::session.isInitialized) {
            if (editorMotion?.invoke(event) == true)return true
            session.observeMotion(event)
            if (event.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK)) return true
        }
        return super.dispatchGenericMotionEvent(event)
    }
}

internal fun controllerPortCapacity(
    host: NativeEngineRegistry.Host?,
    declared: Set<Int>,
    hasGame: Boolean,
): Int =
    when (host) {
        NativeEngineRegistry.Host.ARMSX3_ANDROID, NativeEngineRegistry.Host.RPCS3_LIBRETRO -> 7
        NativeEngineRegistry.Host.HAKUX_SDL3, NativeEngineRegistry.Host.XENIA_ANDROID -> 4
        NativeEngineRegistry.Host.ARMSX2_ANDROID -> 8
        NativeEngineRegistry.Host.CEMU_VULKAN -> 4
        NativeEngineRegistry.Host.LIBRETRO -> ((declared.maxOrNull() ?: 0) + 1).coerceIn(1, 8)
        null -> if (hasGame) ((declared.maxOrNull() ?: 0) + 1).coerceIn(1, 8) else 16
        else -> 1 // Current native JNI adapters expose a single attached gameplay pad.
    }
