package com.swordfish.lemuroid.app.shared.game.xbox

import android.app.Activity
import android.content.pm.ActivityInfo
import com.swordfish.lemuroid.app.mobile.feature.game.ControlsOrientation
import com.swordfish.lemuroid.app.mobile.feature.game.GripArcProfileStore
import com.swordfish.lemuroid.app.mobile.feature.game.PivotArcSettingsStore
import com.swordfish.lemuroid.lib.library.db.entity.Game

/** The guest frame aspect does not select the physical controller layout. */
internal object XboxOrientation {
    fun requested(
        global: ControlsOrientation,
        cartridge: ControlsOrientation?,
    ): Int =
        when (cartridge ?: global) {
            ControlsOrientation.AUTOMATIC -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            ControlsOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            ControlsOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }

    fun apply(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        val game = activity.intent.getSerializableExtra("cartdeck.game") as? Game
        val mode =
            requested(
                PivotArcSettingsStore(activity).read().orientation,
                game?.let { GripArcProfileStore(activity).orientationOverride(it) },
            )
        com.swordfish.lemuroid.app.shared.input.AdaptiveControllers.orientation(activity, mode)
    }
}
