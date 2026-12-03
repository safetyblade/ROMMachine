package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import android.view.KeyEvent
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.swordfish.lemuroid.app.shared.game.TouchPressureSettings
import kotlin.math.roundToInt

@Composable
internal fun TouchPressurePanel(
    cartridge: String,
    host: TouchPressureSettings.Host,
) {
    val context = LocalContext.current
    val store = remember(context, cartridge, host) { TouchPressureSettings(context, cartridge, host) }
    Text("Touch pressure also applies to MotionARC. Physical trigger travel is unchanged.")
    for ((button, name) in listOf(
        KeyEvent.KEYCODE_BUTTON_L2 to host.leftLabel,
        KeyEvent.KEYCODE_BUTTON_R2 to host.rightLabel,
    )) {
        var limit by remember(store, button) { mutableIntStateOf(store.limit(button)) }
        Text("$name · ${if (limit == 100) "Normal" else "$limit%"}")
        if (limit != 100) {
            Slider(
                value = limit.toFloat(),
                onValueChange = { limit = it.roundToInt() },
                onValueChangeFinished = { store.save(button, limit) },
                valueRange = 5f..95f,
            )
        }
        GameMenuLink(if (limit == 100) "Use reduced $name pressure" else "Restore normal $name pressure") {
            limit = if (limit == 100) 50 else 100
            store.save(button, limit)
        }
    }
}
