package com.swordfish.lemuroid.app.mobile.feature.shelf

import android.view.KeyEvent
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.swordfish.lemuroid.app.shared.input.ControllerHardwareProfile
import com.swordfish.lemuroid.app.shared.input.PhysicalControllerInput
import com.swordfish.lemuroid.app.shared.input.PhysicalControllerInput.Control

// Interaction state only. All placements and edits are resolved by stable ID against ShelfLayout.
internal class ShelfOrganisation {
    val tabs = mutableStateMapOf<String, Rect>()
    var tabHover by mutableStateOf<String?>(null)
    var held by mutableStateOf<String?>(null)
    var awaiting: List<ShelfSection>? = null
    var restore by mutableStateOf<String?>(null)
    var owner = 0
    var flipLabel by mutableStateOf("X")
    var controller by mutableStateOf(false)
    var hints by mutableStateOf("Accept · Pick up   X · Flip   Y · Options   L/R · Section")

    fun identify(event: KeyEvent) {
        controller = true
        val family = event.device?.let { ControllerHardwareProfile.family(it) }
        flipLabel =
            when (family) {
                ControllerHardwareProfile.Family.PLAYSTATION -> "□"
                ControllerHardwareProfile.Family.SWITCH -> "West"
                else -> "X"
            }
        hints =
            when (family) {
                ControllerHardwareProfile.Family.PLAYSTATION ->
                    "× · Pick up   □ · Flip   △ · Options   L1/R1 · Section"
                ControllerHardwareProfile.Family.SWITCH ->
                    "South · Pick up   West · Flip   North · Options   L/R · Section"
                else -> "A · Pick up   X · Flip   Y · Options   LB/RB · Section"
            }
    }
}

internal val LocalOrganisation = compositionLocalOf<ShelfOrganisation?> { null }
internal val LocalShelfSections = compositionLocalOf<List<ShelfSection>> { emptyList() }
internal val LocalGoToSection = compositionLocalOf<(String) -> Unit> { {} }

internal fun KeyEvent.shelfControl() =
    when (keyCode) {
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> Control.FACE_SOUTH
        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> Control.FACE_EAST
        else -> PhysicalControllerInput.keys[keyCode]
    }

internal data class DropPosition(val section: String, val before: String?, val reserve: Boolean = false)

internal fun ShelfLayout.place(
    id: String,
    drop: DropPosition,
): ShelfLayout {
    val target = sections.firstOrNull { it.id == drop.section } ?: return this
    if (drop.before != null && target.cells.none { it.id == drop.before }) return this
    if (sections.none { section -> section.cells.any { it.id == id } }) return this
    return moveCell(id, drop.section, drop.before, swapSpace = drop.reserve)
}

// The pointer belongs to the stationary viewport. Recycling the source row cannot cancel a drag.
internal fun Modifier.shelfDrag(
    active: Boolean,
    start: (Offset) -> String?,
    move: (String, Offset) -> Unit,
    finish: (Boolean) -> Unit,
): Modifier =
    if (!active) {
        this
    } else {
        pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val source = start(down.position) ?: return@awaitEachGesture
                var moving = false
                var released = false
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val point = event.changes.singleOrNull() ?: break
                        if (point.id != down.id || point.isConsumed) break
                        if (!moving && (point.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                            moving = true
                        }
                        if (moving) {
                            point.consume()
                            move(source, point.position)
                        }
                        if (!point.pressed) {
                            released = true
                            break
                        }
                    }
                } finally {
                    if (moving) finish(released)
                }
            }
        }
    }
