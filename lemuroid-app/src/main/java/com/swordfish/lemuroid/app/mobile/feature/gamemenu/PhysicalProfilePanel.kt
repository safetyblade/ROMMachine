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
        if (pad.orientation == RotationPolicy.PORTRAIT) {
            Text("Visible from the top · ${pad.visible}%. Adjust to your clip. 48% is an estimate.")
            GameMenuLink("Less visible screen", enabled = pad.visible > 35) {
                save(current.copy(visiblePercent = (pad.visible - 2).coerceAtLeast(35)))
            }
            GameMenuLink("More visible screen", enabled = pad.visible < 100) {
                save(current.copy(visiblePercent = (pad.visible + 2).coerceAtMost(100)))
            }
            Text("Android keyboards, permission prompts and file pickers may need the clip removed. Back cancels.")
        }
        if (pad.definition.normalizePad) {
            if (!current.cardinal) {
                val mode = if (current.stickMode) "Left stick" else "D-pad"
                GameMenuLink("Hardware X/Y mode in games · $mode") {
                    save(current.copy(stickMode = !current.stickMode))
                }
            }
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
