package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import android.view.InputDevice
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.swordfish.lemuroid.app.shared.input.AdaptiveControllers
import com.swordfish.lemuroid.app.shared.input.ControllerProfileStore
import com.swordfish.lemuroid.app.shared.input.PhysicalAssignment
import com.swordfish.lemuroid.app.shared.input.PhysicalProfiles
import com.swordfish.lemuroid.app.shared.input.RotationPolicy
import com.swordfish.lemuroid.app.shared.input.Structure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun PhysicalProfilePanel(
    device: InputDevice,
    store: ControllerProfileStore,
) {
    val pad = AdaptiveControllers.pad(device.id) ?: return
    val current = pad.assignment
    val label = current.nickname.ifBlank { device.name }
    var expanded by remember(device.id) { mutableStateOf(false) }
    GameMenuLink("$label · ${pad.definition.name} · Physical setup") { expanded = !expanded }
    if (!expanded) return
    Text("Reported by Android · ${device.name}")
    if (pad.ambiguous) {
        Text("Device identity is unavailable or shared. Disconnect identical controllers before editing.")
        return
    }
    val scope = rememberCoroutineScope()
    var busy by remember(device.id) { mutableStateOf(false) }
    var message by remember(device.id) { mutableStateOf("") }
    var name by remember(device.id, current.nickname) { mutableStateOf(current.nickname) }
    var choosing by remember(device.id) { mutableStateOf(false) }

    fun save(next: PhysicalAssignment) {
        if (busy) return
        busy = true
        scope.launch {
            val result =
                withContext(Dispatchers.IO) {
                    runCatching {
                        val key = device.descriptor
                        check(
                            InputDevice.getDevice(device.id)?.descriptor == key && !AdaptiveControllers.collision(key),
                        )
                        store.updateMount(key, next)
                    }
                }
            busy = false
            message = if (result.isSuccess) "Saved on this device" else "Check the connection and retry."
        }
    }
    OutlinedTextField(name, { name = it.take(40) }, singleLine = true, label = { Text("Controller nickname") })
    GameMenuLink("Save name", enabled = !busy && name.trim() != current.nickname) {
        save(current.copy(nickname = name.trim()))
    }
    val detection = if (current.profile == null) "Automatic" else "Assigned"
    GameMenuLink("$detection · ${pad.definition.name} · Change") { choosing = !choosing }
    if (choosing) {
        Text("Choose how the controller fits your phone. Your game buttons stay mapped.")
        GameMenuLink("Detect automatically") {
            choosing = false
            save(PhysicalAssignment(nickname = current.nickname))
        }
        PhysicalProfiles.catalogue.forEach { item ->
            GameMenuLink(if (item.id == current.profile) "✓ ${item.name}" else item.name) {
                choosing = false
                save(PhysicalAssignment(profile = item.id, nickname = current.nickname))
            }
        }
    }
    if (pad.definition.structure != Structure.STANDARD) {
        if (pad.definition.structure != Structure.CLIP) {
            val modes = RotationPolicy.entries
            GameMenuLink("Orientation · ${pad.orientation.name.lowercase()} · Change") {
                val next = modes[(pad.orientation.ordinal + 1) % modes.size]
                save(current.copy(rotation = next.name))
            }
        }
        if (pad.definition.structure == Structure.CLIP || pad.orientation == RotationPolicy.PORTRAIT) {
            val metrics = androidx.compose.ui.platform.LocalContext.current.resources.displayMetrics
            val percent =
                current.visiblePercent ?: (
                    pad.boundary(metrics.heightPixels, metrics.ydpi) * 100 /
                        metrics.heightPixels.coerceAtLeast(1)
                )
            Text("Portrait clip edge · $percent%. A small margin protects navigation.")
            if (current.visiblePercent != null) {
                GameMenuLink(
                    "Use estimated fit",
                ) { save(current.copy(visiblePercent = null)) }
            }
            GameMenuLink("Less visible screen", enabled = percent > 35) {
                save(current.copy(visiblePercent = (percent - 2).coerceAtLeast(35)))
            }
            GameMenuLink("More visible screen", enabled = percent < 100) {
                save(current.copy(visiblePercent = (percent + 2).coerceAtMost(100)))
            }
            Text("Android keyboards, permission prompts and file pickers may need the clip removed. Back cancels.")
        }
        if (pad.definition.normalizePad) {
            val mode =
                when {
                    current.stickMode -> "Left stick (digital)"
                    current.forceDpad -> "D-pad"
                    else -> "Automatic"
                }
            GameMenuLink("Direction output · $mode") {
                save(
                    when {
                        current.stickMode -> current.copy(stickMode = false, forceDpad = true)
                        current.forceDpad -> current.copy(forceDpad = false)
                        else -> current.copy(stickMode = true)
                    },
                )
            }
            Text("Automatic uses the main stick for GameCube and Wii Nunchuk, and the D-pad otherwise.")
            Text("Default menu · Start + Select. A saved shortcut takes priority. No second stick is added.")
        }
        GameMenuLink("Four-direction lock · " + if (current.cardinal) "On" else "Off") {
            save(current.copy(cardinal = !current.cardinal))
        }
        GameMenuLink("Release mount · Use as standalone") {
            save(PhysicalAssignment(profile = "standard", nickname = current.nickname))
        }
    }
    GameMenuLink("Reset physical setup to automatic") { save(PhysicalAssignment()) }
    if (message.isNotBlank()) Text(message)
}
