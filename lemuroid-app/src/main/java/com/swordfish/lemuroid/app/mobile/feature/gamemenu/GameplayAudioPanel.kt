package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.game.GameplayAudio
import com.swordfish.lemuroid.app.shared.game.GameplayAudioBehaviour
import kotlin.math.roundToInt

@Composable
internal fun GameplayAudioPanel(
    settings: GameplayAudio,
    onChange: (GameplayAudio) -> Unit,
    onReset: () -> Unit,
    system: com.swordfish.lemuroid.lib.library.SystemID? = null,
    playerDefaults: Boolean = false,
) {
    Column(Modifier.padding(16.dp)) {
        Text("Game volume ${settings.volume}%")
        Slider(
            value = settings.volume.toFloat(),
            onValueChange = { onChange(settings.copy(volume = it.roundToInt())) },
            valueRange = 0f..100f,
        )
        GameMenuLink(if (settings.muted) "Unmute game" else "Mute game") {
            onChange(settings.copy(muted = !settings.muted))
        }
        Text("Audio behaviour: ${settings.behaviour.label}")
        GameplayAudioBehaviour.entries.forEach { behaviour ->
            GameMenuLink(behaviour.label) { onChange(settings.copy(behaviour = behaviour)) }
        }
        GameMenuLink(if (playerDefaults)"Reset player audio" else "Reset to inherited volume", onClick = onReset)
        if (system != null) {
            val context = androidx.compose.ui.platform.LocalContext.current
            val store =
                androidx.compose.runtime.remember(context) {
                    com.swordfish.lemuroid.app.shared.game.GameplayAudioSettings(context)
                }
            GameMenuLink("Use as console audio default") { store.saveDefault(system, settings) }
            GameMenuLink("Reset console to player audio") { store.resetDefault(system) }
            GameMenuLink("Use as player audio default") { store.saveDefault(null, settings) }
        }
    }
}

@Composable
internal fun LibretroGameplayAudioSettings(game: com.swordfish.lemuroid.lib.library.db.entity.Game) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val system = com.swordfish.lemuroid.lib.library.GameSystem.findById(game.systemId).id
    val store =
        androidx.compose.runtime.remember(context) {
            com.swordfish.lemuroid.app.shared.game.GameplayAudioSettings(context)
        }
    val state =
        androidx.compose.runtime.remember(store, game.cartridgeId) {
            androidx.compose.runtime.mutableStateOf(store.read(system, game.cartridgeId))
        }
    GameplayAudioPanel(
        state.value,
        system = system,
        onChange = { next ->
            store.save(game.cartridgeId, next)
            state.value = next
        },
        onReset = {
            store.save(game.cartridgeId, null)
            state.value = store.inherited(system)
        },
    )
}
