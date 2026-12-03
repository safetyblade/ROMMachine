package com.swordfish.lemuroid.app.shared.main

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.swordfish.lemuroid.app.gemrating.GemCatalogueIndex
import com.swordfish.lemuroid.app.gemrating.GemCatalogueVersions
import com.swordfish.lemuroid.app.gemrating.GemGenreTaxonomy
import com.swordfish.lemuroid.app.gemrating.GemLocalCorrections
import com.swordfish.lemuroid.app.mobile.feature.game.ArcControlMode
import com.swordfish.lemuroid.app.mobile.feature.game.GripArcProfileStore
import com.swordfish.lemuroid.app.shared.game.DisplaySettingsStore
import com.swordfish.lemuroid.app.shared.game.MotionArcSettings
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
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
        if (system in setOf(SystemID.DOS, SystemID.NDS, SystemID.NINTENDO_3DS, SystemID.WII)) return false
        if (game.lastPlayedAt != null || game.cartridgeId.isBlank()) return false
        val preferences = activity.getSharedPreferences("cartdeck_quick_setup", Context.MODE_PRIVATE)
        val key = "${PlayerProfile.LEGACY_OWNER_ID}.${game.cartridgeId}"
        val layouts = GripArcProfileStore(activity)
        val motion = MotionArcSettings(activity).read(game.cartridgeId)
        if (preferences.contains(key) || layouts.hasSelection(game) || motion.enabled ||
            motion.nativeProfiles.isNotEmpty() || DisplaySettingsStore(activity).readSafely(game.cartridgeId).own !=
            DisplaySettingsStore.Choices()
        ) {
            return false
        }
        val prompt =
            AlertDialog.Builder(activity)
                .setTitle(game.displayName())
                .setMessage("Checking offline game recommendations…")
                .setPositiveButton("Play with current controls") { _, _ ->
                    preferences.edit().putString(key, "skipped").apply()
                    play()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton("Use Standard and play", null)
                .create()
        dialog = prompt
        prompt.show()
        val apply = prompt.getButton(AlertDialog.BUTTON_NEUTRAL)
        apply.isEnabled = false
        val lookup =
            lifecycle.lifecycleScope.launch {
                val result =
                    withContext(Dispatchers.IO) {
                        runCatching { recommendation(activity.applicationContext, game) }.getOrNull()
                    }
                if (!prompt.isShowing) return@launch
                if (result == null) {
                    prompt.setMessage(
                        "No reliable controls recommendation is available. You can play with your current controls.",
                    )
                    return@launch
                }
                val (genre, match, version) = result
                prompt.setMessage("$genre · $match\n\nRecommended controller type: Standard.")
                apply.isEnabled = true
                apply.setOnClickListener {
                    if (layouts.hasSelection(game) || !layouts.saveLayout(game, ArcControlMode.STANDARD)) {
                        prompt.setMessage(
                            "Your current controls could not be updated. You can play with them as they are.",
                        )
                        apply.isEnabled = false
                    } else {
                        preferences.edit().putString(key, "standard|$version|$match|$genre").apply()
                        prompt.dismiss()
                        play()
                    }
                }
            }
        prompt.setOnDismissListener {
            lookup.cancel()
            dialog = null
        }
        return true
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
        val safe = suggestion.first?.takeIf { it in setOf("Platform", "Puzzle", "Role-Playing") } ?: return null
        return Triple(safe, suggestion.second, catalogue.index.version)
    }
}
