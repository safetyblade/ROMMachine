package com.swordfish.lemuroid.app.mobile.feature.game
import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.compose.runtime.Composable
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuActivity
import com.swordfish.lemuroid.app.shared.game.BaseGameActivity
import com.swordfish.lemuroid.app.shared.game.BaseGameScreenViewModel
import com.swordfish.lemuroid.app.shared.game.DisplaySettingsStore
import com.swordfish.lemuroid.app.shared.game.DualScreen
import com.swordfish.lemuroid.app.shared.input.AdaptiveGuest
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game

internal fun Activity.applyGameplayOrientation(
    game: Game?,
    displayChoice: String? = null,
) {
    val preference =
        when (displayChoice) {
            "Force Portrait" -> ControlsOrientation.PORTRAIT
            "Force Landscape" -> ControlsOrientation.LANDSCAPE
            "Auto" -> ControlsOrientation.AUTOMATIC
            else ->
                game?.let { GripArcProfileStore(this).orientationOverride(it) }
                    ?: PivotArcSettingsStore(this).read().orientation
        }
    val requested =
        when (preference) {
            ControlsOrientation.AUTOMATIC -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            ControlsOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            ControlsOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    com.swordfish.lemuroid.app.shared.input.AdaptiveControllers.orientation(this, requested)
}

internal fun Activity.applyLibretroOrientation(game: Game) {
    val choice =
        if (game.systemId == SystemID.NDS.dbname || game.systemId == SystemID.NINTENDO_3DS.dbname) {
            val namespace = DualScreen.namespace(game.systemId)
            val display = DisplaySettingsStore(this).readSafely(game.cartridgeId.takeIf { it.isNotBlank() })
            display.effective.engineOptions["$namespace:${DualScreen.ORIENTATION}"]
        } else {
            null
        }
    applyGameplayOrientation(game, choice)
}

class GameActivity : BaseGameActivity(), AdaptiveGuest {
    override fun onResume() {
        super.onResume()
        if (isFinishing) return
        applyLibretroOrientation(game)
    }

    @Composable
    override fun GameScreen(viewModel: BaseGameScreenViewModel) {
        MobileGameScreen(viewModel)
    }

    override fun getDialogClass() = GameMenuActivity::class.java
}
