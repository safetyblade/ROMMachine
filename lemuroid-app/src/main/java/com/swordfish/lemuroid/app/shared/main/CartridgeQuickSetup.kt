package com.swordfish.lemuroid.app.shared.main

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Spinner
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.swordfish.lemuroid.app.gemrating.GemCatalogueIndex
import com.swordfish.lemuroid.app.gemrating.GemCatalogueVersions
import com.swordfish.lemuroid.app.gemrating.GemGenreTaxonomy
import com.swordfish.lemuroid.app.gemrating.GemLocalCorrections
import com.swordfish.lemuroid.app.gemrating.GemRatingLocalStore
import com.swordfish.lemuroid.app.mobile.feature.game.ArcControlMode
import com.swordfish.lemuroid.app.mobile.feature.game.GripArcProfileStore
import com.swordfish.lemuroid.app.mobile.feature.game.PivotArcSoloProfiles
import com.swordfish.lemuroid.app.mobile.feature.game.supportsStandaloneGripActions
import com.swordfish.lemuroid.app.shared.game.DisplaySettingsStore
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry
import com.swordfish.lemuroid.app.shared.game.MotionArcSettings
import com.swordfish.lemuroid.app.shared.game.engine.EngineSelectionPreferences
import com.swordfish.lemuroid.app.shared.game.engine.NativeEngineRegistry
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.touchinput.radial.settings.TouchControllerID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class CartridgeQuickSetup {
    private var dialog: AlertDialog? = null

    fun offer(
        activity: Activity,
        game: Game,
        play: () -> Unit,
    ): Boolean {
        if (dialog?.isShowing == true) return true
        val lifecycle = activity as? LifecycleOwner ?: return false
        val system = SystemID.entries.firstOrNull { it.dbname == game.systemId } ?: return false
        if (system in setOf(SystemID.DOS, SystemID.NINTENDO_3DS, SystemID.PLAYSTATION_3)) return false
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

        val gameTypes =
            mutableListOf(
                "General", "Action", "Adventure", "Shooter", "Racing", "Platform", "Fighting", "Sports",
                "Role-Playing", "Strategy", "Card / Board", "Puzzle", "Simulation", "Music", "Horror / Stealth",
                "Party", "Roguelike", "Collection", "Educational", "Other",
            )
        val types = Spinner(activity).apply { contentDescription = "Game type" }
        val typeAdapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, gameTypes)
        types.adapter = typeAdapter
        val controls = Spinner(activity).apply { contentDescription = "Controller type" }
        val choices = linkedMapOf("Standard" to ArcControlMode.STANDARD)
        if (supportsStandaloneGripActions(system)) choices["GripARC"] = ArcControlMode.STANDARD_GRIPARC
        if (PivotArcSoloProfiles.supportsSystem(system)) choices["PivotARC"] = ArcControlMode.PIVOTARC
        val labels = choices.keys.toMutableList()
        val controlAdapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, labels)
        controls.adapter = controlAdapter
        var capability: MotionArcCapabilityRegistry.Capability? = null
        var launchRequested = false
        var genreSource = "player"
        var genreVersion = ""
        var note = "General controls · pressure uses your current settings."
        val suggestionButton = Button(activity).apply { visibility = android.view.View.GONE }
        val body =
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(types)
                addView(suggestionButton)
                addView(controls)
            }

        fun complete(record: String) {
            if (launchRequested || activity.isFinishing || activity.isDestroyed) return
            launchRequested = true
            preferences.edit().putString(key, record).apply()
            play()
        }

        val prompt =
            AlertDialog.Builder(activity)
                .setTitle(
                    game.displayName().replace(
                        Regex("\\.(?:iso|xiso|chd|rvz|gcm|bin|cue|wbfs|cso|zip|7z)$", RegexOption.IGNORE_CASE),
                        "",
                    ),
                )
                .setMessage(note)
                .setView(body)
                .setPositiveButton("Skip and play") { _, _ -> complete("skipped") }
                .setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton("Apply and play", null)
                .create()
        dialog = prompt
        prompt.show()
        prompt.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            if (launchRequested || customized()) {
                prompt.setMessage("Controls have changed. You can play with your current settings.")
                return@setOnClickListener
            }
            val genre = types.selectedItem as? String
            val layout = controls.selectedItem as? String ?: return@setOnClickListener
            val saved =
                if (layout == "MotionARC") {
                    val route = capability ?: return@setOnClickListener
                    val prior = motion.read(game.cartridgeId)
                    val preset =
                        if (genre == "Racing") {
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
            if (saved) {
                prompt.dismiss()
                complete("$layout|$genreVersion|$genreSource|$genre")
            } else {
                prompt.setMessage("Settings could not be saved. You can skip and play with your current controls.")
            }
        }
        val job =
            lifecycle.lifecycleScope.launch {
                val result =
                    withContext(Dispatchers.IO) {
                        val suggestion = runCatching { recommendation(activity.applicationContext, game) }.getOrNull()
                        val route = runCatching { motionRoute(activity.applicationContext, game) }.getOrNull()
                        suggestion to route
                    }
                if (!prompt.isShowing) return@launch
                capability = result.second
                if (capability != null) {
                    labels.add("MotionARC")
                    controlAdapter.notifyDataSetChanged()
                }
                result.first?.let { (genre, source, version) ->
                    if (genre !in gameTypes) gameTypes.add(genre)
                    typeAdapter.notifyDataSetChanged()
                    suggestionButton.text = "Use $genre · $source"
                    suggestionButton.visibility = android.view.View.VISIBLE
                    suggestionButton.setOnClickListener {
                        types.setSelection(gameTypes.indexOf(genre))
                        genreSource = source
                        genreVersion = version
                        note = "$genre · $source\nPressure uses your current settings."
                        prompt.setMessage(note)
                        if (capability != null && genre in setOf("Shooter", "Racing")) {
                            controls.setSelection(labels.indexOf("MotionARC"))
                        }
                    }
                    prompt.setMessage("Suggested: $genre · $source\n$note")
                }
            }
        // Disc hashing belongs to explicit identification, never automatic first play.
        prompt.setOnDismissListener {
            job.cancel()
            dialog = null
        }
        return true
    }

    private fun motionRoute(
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
                    val controller =
                        engine.config?.controllerConfigs?.get(0)?.singleOrNull()?.touchControllerID ?: return null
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

        fun genre(source: String?): String? = GemGenreTaxonomy.classify(source, game.title).primary
        val local = corrections.custom(game)
        val selected = corrections.read(game)?.let(catalogue.index::find)?.takeIf { it.systemId == game.systemId }
        val suggestion =
            when {
                local != null -> genre(local.genre) to "Your game type"
                selected != null -> genre(selected.primaryGenre) to "Your catalogue selection"
                else ->
                    when (val match = catalogue.index.match(game)) {
                        is GemCatalogueIndex.Match.Confirmed ->
                            genre(match.release.primaryGenre) to "Verified catalogue match"
                        is GemCatalogueIndex.Match.Review ->
                            match.candidates.map { genre(it.primaryGenre) }.distinct().singleOrNull() to
                                "Unconfirmed title match"
                        GemCatalogueIndex.Match.Unmatched -> null to ""
                    }
            }
        // Genre alone supplies no evidence for action remapping or controller prerequisites.
        val safe = suggestion.first ?: return null
        return Triple(safe, suggestion.second, catalogue.index.version)
    }
}
