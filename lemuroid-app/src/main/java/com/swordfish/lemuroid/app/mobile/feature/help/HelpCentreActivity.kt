package com.swordfish.lemuroid.app.mobile.feature.help

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.ControllerSettingsActivity
import com.swordfish.lemuroid.app.mobile.feature.main.MainActivity
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.app.shared.support.SupportActivity

/**
 * Standalone contextual Help Centre host for activities outside MainActivity
 * (such as Game Menu, Controller settings, Customisation Studio, and Support).
 * Routes every advertised article destination safely, or explains explicitly when
 * leaving an active gameplay session is required first.
 */
class HelpCentreActivity : ComponentActivity() {
    private var gameplayActionNotice by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val articleId = intent.getStringExtra(EXTRA_ARTICLE_ID)
        val category = intent.getStringExtra(EXTRA_CATEGORY)
        val inGameplay = intent.getBooleanExtra(EXTRA_IN_GAMEPLAY, false)
        setContent {
            CartridgeLibraryTheme(ShelfStore.readSavedAppearance(this)) {
                HelpCentreScreen(
                    modifier = Modifier.safeDrawingPadding(),
                    initialArticleId = articleId,
                    initialCategory = category,
                    actionNotice = gameplayActionNotice,
                    onDismissActionNotice = { gameplayActionNotice = null },
                    onAction = { target -> handleTarget(target, inGameplay) },
                    onOpenSupport = { startActivity(SupportActivity.intent(this)) },
                    onBack = ::finish,
                )
            }
        }
    }

    private fun handleTarget(
        target: HelpActionTarget,
        inGameplay: Boolean,
    ) {
        when (target) {
            HelpActionTarget.OPEN_CONTROLLERS -> {
                gameplayActionNotice = null
                startActivity(Intent(this, ControllerSettingsActivity::class.java))
            }
            HelpActionTarget.OPEN_SUPPORT -> {
                gameplayActionNotice = null
                startActivity(SupportActivity.intent(this))
            }
            else -> {
                if (inGameplay) {
                    gameplayActionNotice =
                        "Close this game and return to Shelf from the Game Menu to open " +
                        "${destinationName(target)} safely without losing progress."
                } else {
                    gameplayActionNotice = null
                    startActivity(
                        Intent(this, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            .putExtra(EXTRA_HELP_TARGET, target.name),
                    )
                    finish()
                }
            }
        }
    }

    companion object {
        const val EXTRA_ARTICLE_ID = "cartdeck.help.article"
        const val EXTRA_CATEGORY = "cartdeck.help.category"
        const val EXTRA_IN_GAMEPLAY = "cartdeck.help.in_gameplay"
        const val EXTRA_HELP_TARGET = "cartdeck.help.target"

        internal fun destinationName(target: HelpActionTarget): String =
            when (target) {
                HelpActionTarget.OPEN_SHELF -> "Shelf"
                HelpActionTarget.OPEN_CARTVAULT -> "CARTVAULT"
                HelpActionTarget.OPEN_VITA_MANAGEMENT -> "PlayStation Vita management"
                HelpActionTarget.OPEN_PS3_MANAGEMENT -> "PlayStation 3 management"
                HelpActionTarget.OPEN_BIOS -> "BIOS Management"
                HelpActionTarget.OPEN_DEVICE_FIT -> "DeviceFit"
                HelpActionTarget.OPEN_DEVICE_SETUP -> "Device Setup"
                HelpActionTarget.OPEN_SYSTEM_MANAGEMENT -> "System Management"
                HelpActionTarget.OPEN_CONSOLE_MANAGER -> "Console Manager"
                HelpActionTarget.OPEN_STORAGE_BROWSER -> "Storage Browser"
                HelpActionTarget.OPEN_CONTROLLERS -> "Controller settings"
                HelpActionTarget.OPEN_SMARTVISUAL -> "SmartVisual settings"
                HelpActionTarget.OPEN_DISPLAY -> "Display settings"
                HelpActionTarget.OPEN_SAFESAVE -> "SafeSave"
                HelpActionTarget.OPEN_PROFILES -> "Profiles"
                HelpActionTarget.OPEN_CUSTOMISATION_STUDIO -> "Customisation Studio"
                HelpActionTarget.OPEN_CARTLINK -> "CARTLINK"
                HelpActionTarget.OPEN_SUPPORT -> "Support"
            }

        internal fun intent(
            context: Context,
            articleId: String? = null,
            category: HelpCategory? = null,
            inGameplay: Boolean = false,
        ): Intent =
            Intent(context, HelpCentreActivity::class.java).apply {
                if (!articleId.isNullOrBlank()) putExtra(EXTRA_ARTICLE_ID, articleId)
                if (category != null) putExtra(EXTRA_CATEGORY, category.name)
                if (inGameplay) putExtra(EXTRA_IN_GAMEPLAY, true)
            }
    }
}
