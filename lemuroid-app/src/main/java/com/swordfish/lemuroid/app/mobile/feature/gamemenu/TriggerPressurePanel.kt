package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.game.TriggerPressureSettings
import kotlin.math.roundToInt

@Composable
internal fun TriggerPressurePanel(
    cartridge: String,
    host: TriggerPressureSettings.Host,
) {
    val context = LocalContext.current
    val store = remember(context, cartridge, host) { TriggerPressureSettings(context, cartridge, host) }
    var target by remember(store) { mutableStateOf(TriggerPressureSettings.Defaults.CARTRIDGE) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (scope in TriggerPressureSettings.Defaults.entries) {
            FilterChip(selected = target == scope, onClick = { target = scope }, label = { Text(scope.label) })
        }
    }
    Text(
        "Reduced pressure applies to digital trigger presses. " +
            "Analog travel and MotionARC action levels keep their own settings.",
    )
    for ((button, name) in listOf(
        KeyEvent.KEYCODE_BUTTON_L2 to host.leftLabel,
        KeyEvent.KEYCODE_BUTTON_R2 to host.rightLabel,
    )) {
        var limit by remember(store, button, target) { mutableStateOf(store.limit(button, target)) }
        Text("$name · ${if (limit.percent == 100) "Normal" else "${limit.percent}%"}")
        if (limit.percent != 100) {
            Slider(
                value = limit.percent.toFloat(),
                onValueChange = { limit = limit.copy(percent = it.roundToInt()) },
                onValueChangeFinished = { store.save(button, limit, target) },
                valueRange = 5f..95f,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (scope in TriggerPressureSettings.Scope.entries) {
                    FilterChip(
                        selected = scope == limit.scope,
                        onClick = {
                            limit = limit.copy(scope = scope)
                            store.save(button, limit, target)
                        },
                        label = { Text(scope.label) },
                    )
                }
            }
            val shoulders =
                when (host) {
                    TriggerPressureSettings.Host.HAKUX -> "White" to "Black"
                    TriggerPressureSettings.Host.XENIA -> "LB" to "RB"
                    TriggerPressureSettings.Host.ARMSX2 -> "L1" to "R1"
                }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((modifier, label) in listOf(
                    0 to "Always",
                    KeyEvent.KEYCODE_BUTTON_THUMBL to "Hold L3",
                    KeyEvent.KEYCODE_BUTTON_THUMBR to "Hold R3",
                )) {
                    FilterChip(
                        selected = limit.modifier == modifier,
                        onClick = {
                            limit = limit.copy(modifier = modifier)
                            store.save(button, limit, target)
                        },
                        label = { Text(label) },
                    )
                }
            }
            if (limit.modifier != 0) Text("The modifier keeps its normal game action.")
        }
        GameMenuLink(if (limit.percent == 100) "Use reduced $name pressure" else "Restore normal $name pressure") {
            limit = if (limit.percent == 100) limit.copy(percent = 50) else TriggerPressureSettings.Limit()
            store.save(button, limit, target)
        }
    }
}
