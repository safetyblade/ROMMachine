package com.swordfish.lemuroid.app.shared.main

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.swordfish.lemuroid.app.gemrating.GemCatalogueIndex
import com.swordfish.lemuroid.app.gemrating.GemCatalogueVersions
import com.swordfish.lemuroid.app.gemrating.GemFeatureContributions
import com.swordfish.lemuroid.app.gemrating.GemGenreTaxonomy
import com.swordfish.lemuroid.app.gemrating.GemLocalCorrections
import com.swordfish.lemuroid.app.gemrating.GemRatingLocalStore
import com.swordfish.lemuroid.app.mobile.feature.game.ArcControlMode
import com.swordfish.lemuroid.app.mobile.feature.game.GripArcProfileStore
import com.swordfish.lemuroid.app.mobile.feature.game.PivotArcSoloProfiles
import com.swordfish.lemuroid.app.mobile.feature.game.supportsStandaloneGripActions
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.app.shared.game.DisplaySettingsStore
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry
import com.swordfish.lemuroid.app.shared.game.MotionArcSettings
import com.swordfish.lemuroid.app.shared.game.TriggerPressureSettings
import com.swordfish.lemuroid.app.shared.game.engine.EngineSelectionPreferences
import com.swordfish.lemuroid.app.shared.game.engine.NativeEngineRegistry
import com.swordfish.lemuroid.app.shared.settings.ControllerConfigsManager
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
import com.swordfish.touchinput.radial.settings.TouchControllerID
import dagger.Lazy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class CartridgeQuickSetup {
    private var dialog: ComponentDialog? = null

    fun offer(
        activity: Activity,
        game: Game,
        play: () -> Unit,
    ): Boolean {
        if (dialog?.isShowing == true) return true
        val lifecycle = activity as? LifecycleOwner ?: return false
        val system = SystemID.entries.firstOrNull { it.dbname == game.systemId } ?: return false
        if (system in setOf(SystemID.NINTENDO_3DS, SystemID.PLAYSTATION_3, SystemID.PLAYSTATION_VITA)) {
            return false
        }
        if (game.lastPlayedAt != null || game.cartridgeId.isBlank()) return false
        val preferences = activity.getSharedPreferences("cartdeck_quick_setup", Context.MODE_PRIVATE)
        val player = runCatching { GemRatingLocalStore.open(activity).session.profileId }.getOrNull() ?: return false
        val key = "$player.${game.cartridgeId}"
        val legacyKey = "${PlayerProfile.LEGACY_OWNER_ID}.${game.cartridgeId}"
        val layouts = GripArcProfileStore(activity)
        val motion = MotionArcSettings(activity)

        fun customized(): Boolean {
            val selected = motion.read(game.cartridgeId)
            return layouts.hasSelection(game) || selected.enabled || selected.nativeProfiles.isNotEmpty() ||
                DisplaySettingsStore(activity).readSafely(game.cartridgeId).own != DisplaySettingsStore.Choices()
        }
        if (preferences.contains(key) || preferences.contains(legacyKey) || customized()) return false

        val choices = linkedMapOf("Standard" to ArcControlMode.STANDARD)
        if (supportsStandaloneGripActions(system)) choices["GripARC"] = ArcControlMode.STANDARD_GRIPARC
        if (PivotArcSoloProfiles.supportsSystem(system)) choices["PivotARC"] = ArcControlMode.PIVOTARC
        var capability by mutableStateOf<MotionArcCapabilityRegistry.Capability?>(null)
        var suggestion by mutableStateOf<Triple<String, String, String>?>(null)
        var genre by mutableStateOf("General")
        var layout by mutableStateOf("Standard")
        var useReducedTouchTriggers by mutableStateOf(false)
        var appearance by mutableStateOf(ShelfStore.readSavedAppearance(activity))
        var message by mutableStateOf<String?>(null)
        var genreEdited by mutableStateOf(false)
        var layoutEdited = false
        var launchRequested = false
        var genreSource = "player"
        var genreVersion = ""
        val prompt = ComponentDialog(activity)
        dialog = prompt

        fun pressureStore(): TriggerPressureSettings? {
            val host =
                when (capability?.host) {
                    MotionArcCapabilityRegistry.Host.HAKUX -> TriggerPressureSettings.Host.HAKUX
                    MotionArcCapabilityRegistry.Host.XENIA -> TriggerPressureSettings.Host.XENIA
                    MotionArcCapabilityRegistry.Host.ARMSX2 -> TriggerPressureSettings.Host.ARMSX2
                    else -> return null
                }
            return TriggerPressureSettings(activity, game.cartridgeId, host)
        }

        fun recommendedLayout(): String =
            when {
                capability != null && genreEdited && genre in QuickSetupStyles.dualStickShooters -> "MotionARC Shooter"
                capability != null && genreEdited && genre in QuickSetupStyles.racers -> "MotionARC Racer"
                else -> "Standard"
            }

        fun chooseGenre(
            value: String,
            source: String,
            version: String,
        ) {
            genre = value
            genreSource = source
            genreVersion = version
            if (value !in QuickSetupStyles.racers) useReducedTouchTriggers = false
            if (!layoutEdited) layout = recommendedLayout()
        }

        fun complete(record: String) {
            if (launchRequested || activity.isFinishing || activity.isDestroyed) return
            launchRequested = true
            preferences.edit().putString(key, record).apply()
            prompt.dismiss()
            play()
        }

        fun applySelection() {
            if (launchRequested || activity.isFinishing || activity.isDestroyed) return
            if (customized()) {
                message = "Controls have changed. Skip to play with your current settings."
                return
            }
            val pressure = pressureStore()?.takeIf { genreEdited && genre in QuickSetupStyles.racers }
            if (useReducedTouchTriggers && pressure?.canOfferTouchPreset() != true) {
                useReducedTouchTriggers = false
                message = "Pressure settings have changed. Review your choice before playing."
                return
            }
            val saved =
                runCatching {
                    if (layout.startsWith("MotionARC ")) {
                        val route = capability ?: return
                        val prior = motion.read(game.cartridgeId)
                        val preset =
                            if (layout == "MotionARC Racer") {
                                MotionArcCapabilityRegistry.Preset.RACER
                            } else {
                                MotionArcCapabilityRegistry.Preset.SHOOTER
                            }
                        motion.save(
                            game.cartridgeId,
                            prior.withProfile(route, prior.profile(route).copy(enabled = true, preset = preset)),
                        )
                    } else {
                        choices[layout]?.let { layouts.saveLayout(game, it) } == true
                    }
                }.getOrDefault(false)
            if (saved) {
                if (useReducedTouchTriggers) pressure?.applyTouchPreset(50)
                complete("$layout|$genreVersion|$genreSource|$genre")
            } else {
                message = "Settings could not be saved. Skip to play with your current controls."
            }
        }

        val view =
            ComposeView(prompt.context).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setContent {
                    com.swordfish.lemuroid.app.shared.input.MountedDialogWindow(prompt.window)
                    CartridgeLibraryTheme(appearance = appearance) {
                        QuickSetupPanel(
                            game = game,
                            gameStyle = genre,
                            styles = (QuickSetupStyles.options + listOfNotNull(suggestion?.first)).distinct(),
                            controller = layout,
                            controllers =
                                choices.keys.toList() +
                                    if (capability != null) {
                                        listOf("MotionARC Shooter", "MotionARC Racer")
                                    } else {
                                        emptyList()
                                    },
                            recommendedController = recommendedLayout(),
                            offerTouchPressure =
                                genreEdited && genre in QuickSetupStyles.racers &&
                                    pressureStore()?.canOfferTouchPreset() == true,
                            reducedTouchPressure = useReducedTouchTriggers,
                            onTouchPressure = { useReducedTouchTriggers = it },
                            suggestion = suggestion,
                            selectedSource = genreSource,
                            error = message,
                            onStyle = {
                                genreEdited = true
                                chooseGenre(it, "player", "")
                            },
                            onUseSuggestion = {
                                suggestion?.let { (value, source, version) ->
                                    genreEdited = true
                                    chooseGenre(value, source, version)
                                }
                            },
                            onController = {
                                layoutEdited = true
                                layout = it
                            },
                            onApply = ::applySelection,
                            onSkip = { complete("skipped") },
                            onCancel = { prompt.dismiss() },
                        )
                    }
                }
            }
        prompt.setContentView(view)
        prompt.setCanceledOnTouchOutside(true)
        prompt.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val observer =
            object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    prompt.dismiss()
                }
            }
        lifecycle.lifecycle.addObserver(observer)
        val job =
            lifecycle.lifecycleScope.launch {
                val result =
                    withContext(Dispatchers.IO) {
                        Triple(
                            runCatching { recommendation(activity.applicationContext, game) }.getOrNull(),
                            runCatching { motionRoute(activity.applicationContext, game) }.getOrNull(),
                            runCatching { ShelfStore(activity.applicationContext).read().appearance }.getOrNull(),
                        )
                    }
                if (!prompt.isShowing) return@launch
                capability = result.second
                result.third?.let { appearance = it }
                suggestion = result.first
                result.first?.let { (value, source, version) ->
                    if (!genreEdited && source != "Unconfirmed title match") {
                        chooseGenre(value, source, version)
                    }
                }
                if (!layoutEdited) layout = recommendedLayout()
            }
        // Never hash an entire disc on the first-play path.
        prompt.setOnDismissListener {
            job.cancel()
            lifecycle.lifecycle.removeObserver(observer)
            dialog = null
        }
        prompt.show()
        prompt.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
        return true
    }

    private suspend fun motionRoute(
        context: Context,
        game: Game,
    ): MotionArcCapabilityRegistry.Capability? {
        val engine = EngineSelectionPreferences(context).select(game, null).engine
        val system = GameSystem.findById(game.systemId).id
        val route =
            when (engine.host) {
                NativeEngineRegistry.Host.HAKUX_SDL3 -> MotionArcCapabilityRegistry.Host.HAKUX to TouchControllerID.XBOX
                NativeEngineRegistry.Host.XENIA_ANDROID ->
                    MotionArcCapabilityRegistry.Host.XENIA to TouchControllerID.XBOX360
                NativeEngineRegistry.Host.ARMSX2_ANDROID ->
                    MotionArcCapabilityRegistry.Host.ARMSX2 to TouchControllerID.PSX_DUALSHOCK
                NativeEngineRegistry.Host.CEMU_VULKAN -> {
                    val pro =
                        context.getSharedPreferences("wiiu-runtime", Context.MODE_PRIVATE)
                            .getBoolean("pro.${game.cartridgeId}", false)
                    MotionArcCapabilityRegistry.cemuHost(pro) to TouchControllerID.WII_CLASSIC
                }
                NativeEngineRegistry.Host.LIBRETRO -> {
                    val host = MotionArcCapabilityRegistry.libretroHost(engine.config?.coreID) ?: return null
                    val config = engine.config ?: return null
                    val manager =
                        ControllerConfigsManager(Lazy { SharedPreferencesHelper.getSharedPreferences(context) })
                    val controller =
                        manager.getControllerConfigs(system, config, game)[0]?.touchControllerID ?: return null
                    host to controller
                }
                else -> return null
            }
        return MotionArcCapabilityRegistry.resolve(system, route.second, route.first)?.takeIf { it.profileKey != null }
    }

    private fun recommendation(
        context: Context,
        game: Game,
    ): Triple<String, String, String>? {
        val catalogue = GemCatalogueVersions(context).load()
        val corrections = GemLocalCorrections(context)

        val contributions =
            runCatching {
                context.assets.open("gem/features/v1.json").use {
                    GemFeatureContributions.load(it, catalogue.manifest.releases).accepted
                }
            }.getOrDefault(emptyMap())

        fun genre(source: String?): String? = GemGenreTaxonomy.classify(source, game.title).primary

        fun exactGenre(release: GemCatalogueIndex.Release): String? =
            GemGenreTaxonomy.classify(
                contributions[release.releaseId]?.primaryGenre ?: release.primaryGenre,
                release.title,
            ).primary

        val local = corrections.custom(game)
        val selected = corrections.read(game)?.let(catalogue.index::find)?.takeIf { it.systemId == game.systemId }
        val suggestion =
            when {
                local != null -> genre(local.genre) to "Your game type"
                selected != null -> exactGenre(selected) to "Your catalogue selection"
                else ->
                    when (val match = catalogue.index.match(game)) {
                        is GemCatalogueIndex.Match.Confirmed ->
                            exactGenre(match.release) to "Verified catalogue match"
                        is GemCatalogueIndex.Match.Review ->
                            match.candidates.map(::exactGenre).distinct().singleOrNull() to
                                "Unconfirmed title match"
                        GemCatalogueIndex.Match.Unmatched -> null to ""
                    }
            }
        // Genre alone supplies no evidence for action remapping or controller prerequisites.
        val safe = suggestion.first ?: return null
        return Triple(safe, suggestion.second, catalogue.index.version)
    }
}
