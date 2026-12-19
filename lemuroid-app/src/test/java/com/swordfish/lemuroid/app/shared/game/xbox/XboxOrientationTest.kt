package com.swordfish.lemuroid.app.shared.game.xbox

import android.content.pm.ActivityInfo
import com.swordfish.lemuroid.app.mobile.feature.game.ControlsOrientation
import org.junit.Assert.assertEquals
import org.junit.Test

class XboxOrientationTest {
    @Test fun automaticAndFixedOverridesWinOnBothHosts() {
        val choices =
            mapOf(
                ControlsOrientation.AUTOMATIC to ActivityInfo.SCREEN_ORIENTATION_FULL_USER,
                ControlsOrientation.LANDSCAPE to ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
                ControlsOrientation.PORTRAIT to ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,
            )
        choices.forEach { (global, fallback) ->
            assertEquals(fallback, XboxOrientation.requested(global, null))
            choices.forEach { (override, expected) ->
                assertEquals(expected, XboxOrientation.requested(global, override))
            }
        }
    }
}
