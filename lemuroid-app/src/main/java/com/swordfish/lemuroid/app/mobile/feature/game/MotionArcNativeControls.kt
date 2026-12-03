package com.swordfish.lemuroid.app.mobile.feature.game

import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartdeckEditionTokens
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry
import com.swordfish.lemuroid.app.shared.game.viewmodel.MotionArcNativeSession
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.touchinput.radial.settings.NativeControlIcon
import com.swordfish.touchinput.radial.settings.NativeControlInventory
import com.swordfish.touchinput.radial.settings.NativeControlKind
import com.swordfish.touchinput.radial.settings.TouchControllerID
import com.swordfish.touchinput.radial.ui.LemuroidButtonForeground
import com.swordfish.touchinput.radial.ui.LemuroidControlBackground
import gg.padkit.PadKitScope
import kotlin.math.roundToInt

private val dualShockSeats =
    PivotArcSoloProfile(
        checkNotNull(NativeControlInventory.forController(TouchControllerID.PSX_DUALSHOCK)).controls.map { control ->
            val label =
                when (control.icon) {
                    NativeControlIcon.CIRCLE -> "Circle"
                    NativeControlIcon.CROSS -> "Cross"
                    NativeControlIcon.TRIANGLE -> "Triangle"
                    NativeControlIcon.SQUARE -> "Square"
                    else -> control.label
                }
            PivotArcSoloSeat(
                control.key,
                0f,
                0f,
                label = label,
                keyCode = control.keyCode,
                direction = control.motionSource,
                analog = control.kind == NativeControlKind.ANALOG,
            )
        } +
            listOf(
                PivotArcSoloSeat("L3", 0f, 0f, keyCode = KeyEvent.KEYCODE_BUTTON_THUMBL),
                PivotArcSoloSeat("R3", 0f, 0f, keyCode = KeyEvent.KEYCODE_BUTTON_THUMBR),
            ),
    )

internal val motionArcGameCubeSeats = nativeSeats(SystemID.GAMECUBE, TouchControllerID.GAMECUBE)
internal val motionArcWiiClassicSeats = nativeSeats(SystemID.WII, TouchControllerID.WII_CLASSIC)

private fun nativeSeats(
    system: SystemID,
    controller: TouchControllerID,
): PivotArcSoloProfile =
    PivotArcSoloProfile(
        checkNotNull(StandaloneGripArcLayout.inventoryFor(controller, system)).controls.map { control ->
            PivotArcSoloSeat(
                control.key,
                0f,
                0f,
                label = control.label,
                keyCode = control.keyCode,
                direction = control.motionSource,
                analog = control.kind == NativeControlKind.ANALOG,
                utility = control.kind == NativeControlKind.UTILITY,
            )
        },
    )

@Composable
internal fun PadKitScope.MotionArcNativeControls(
    fit: LockedControllerGeometry.Fit,
    hardware: Boolean,
    tokens: CartdeckEditionTokens,
    system: SystemID,
) {
    if (hardware) {
        Canvas(Modifier.fillMaxSize()) {
            fun inset(
                rect: Rect,
                chamfer: Float,
            ) {
                drawControllerInset(
                    chamferedIsland(rect, chamfer),
                    chamferedIsland(rect.deflate(2.dp.toPx()), chamfer / 2f),
                    rect,
                    tokens,
                    1.dp.toPx(),
                )
            }
            for (zone in fit.definition.zones) {
                val seats = zone.seats.map { fit.bounds.getValue(it.id) }
                val shell =
                    Rect(
                        seats.minOf { it.left }.dp.toPx(),
                        seats.minOf { it.top }.dp.toPx(),
                        seats.maxOf { it.right }.dp.toPx(),
                        seats.maxOf { it.bottom }.dp.toPx(),
                    )
                inset(shell, 14.dp.toPx())
            }
            fit.bounds.forEach { (id, bounds) ->
                val cap = fit.visuals.getValue(id)
                val center = Offset(bounds.centerX.dp.toPx(), bounds.centerY.dp.toPx())
                val radius = minOf(bounds.width / 2f, cap.w / 2f + 3f).dp.toPx()
                if (id in setOf("D", "A", "B", "X", "Y", "AnalogL", "AnalogR", "AimEntry", "ActionEntry")) {
                    drawCircle(tokens.bezel, radius, center)
                    drawCircle(tokens.secondary, radius, center, style = Stroke(1.dp.toPx()))
                } else {
                    inset(Rect(center, radius).deflate(2.dp.toPx()), 5.dp.toPx())
                }
            }
        }
        val dpad = fit.bounds.getValue("D")
        Text(
            "MotionARC",
            modifier = Modifier.offset((dpad.left + 5f).dp, (dpad.bottom + 4f).dp),
            color = tokens.onChassis,
            fontStyle = FontStyle.Italic,
            fontSize = 10.sp,
        )
    }
    val seats =
        when (system) {
            SystemID.GAMECUBE -> motionArcGameCubeSeats
            SystemID.WII -> motionArcWiiClassicSeats
            else -> dualShockSeats
        }
    val native = fit.bounds.filterKeys { seats.seat(it) != null }
    PivotArcControlGroup(
        PivotArcPlacement(native, fit.visuals.filterKeys { it in native }, 0f, 0f, fit.scale),
        system = system,
        heldKeys = emptySet(),
        accent = tokens.accent,
        onToggleHold = {},
        soloProfile = seats,
    )
}

@Composable
internal fun MotionArcNativeEntries(
    fit: LockedControllerGeometry.Fit,
    profile: MotionArcCapabilityRegistry.NativeProfile,
    session: MotionArcNativeSession?,
    capability: MotionArcCapabilityRegistry.Capability,
) {
    val stick = if (profile.stick == MotionArcCapabilityRegistry.Stick.RIGHT) "Aim" else "Steer"
    val action = profile.action(capability)
    val plain = fit.bounds.getValue("AimEntry")
    val coupled = fit.bounds.getValue("ActionEntry")
    val left = minOf(plain.left, coupled.left)
    val top = minOf(plain.top, coupled.top)
    val width = maxOf(plain.right, coupled.right) - left
    val height = maxOf(plain.bottom, coupled.bottom) - top
    val rendered = remember { mutableStateOf<Pair<Boolean, Offset>?>(null) }
    val input =
        if (session == null) {
            Modifier
        } else {
            Modifier.pointerInput(session, plain, coupled, profile) {
                val split = (plain.right - left).dp.toPx()
                val coupledLeft = (coupled.left - left).dp.toPx()
                var owner: PointerId? = null
                var origin = Offset.Zero
                var actionHeld = false
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val previous = event.changes.firstOrNull { it.id == owner }
                            val released = owner
                            if (released != null && (previous == null || !previous.pressed)) {
                                session.end(released.value)
                                previous?.consume()
                                owner = null
                                rendered.value = null
                            }
                            if (owner == null) {
                                for (contact in event.changes) {
                                    if (contact.previousPressed || !contact.pressed || contact.isConsumed) continue
                                    val x = contact.position.x
                                    if (contact.position.y !in 0f..size.height.toFloat()) continue
                                    val isAction =
                                        when {
                                            x in 0f..split -> false
                                            x in coupledLeft..size.width.toFloat() -> true
                                            else -> continue
                                        }
                                    if (!session.begin(contact.id.value, isAction, size.width, size.height)) continue
                                    owner = contact.id
                                    origin = contact.position
                                    actionHeld = isAction
                                    rendered.value = isAction to Offset.Zero
                                    contact.consume()
                                    break
                                }
                            }
                            val current = event.changes.firstOrNull { it.id == owner && it.previousPressed }
                            if (current != null) {
                                val travel = plain.width.dp.toPx() * 0.32f
                                val delta = current.position - origin
                                session.move(current.id.value, delta.x / travel, delta.y / travel)
                                val limit = travel * 0.45f
                                val capOffset = Offset(delta.x.coerceIn(-limit, limit), delta.y.coerceIn(-limit, limit))
                                rendered.value = actionHeld to capOffset
                                current.consume()
                            }
                        }
                    }
                } finally {
                    owner?.let { session.end(it.value) }
                    rendered.value = null
                }
            }
        }
    Box(Modifier.offset(left.dp, top.dp).size(width.dp, height.dp).then(input)) {
        val contact = rendered.value
        MotionArcNativeCap(
            Modifier.offset((plain.left - left).dp, (plain.top - top).dp),
            plain.width,
            stick,
            stick,
            contact?.second?.takeIf { !contact.first },
        )
        MotionArcNativeCap(
            Modifier.offset((coupled.left - left).dp, (coupled.top - top).dp),
            coupled.width,
            "$stick + ${action.label}",
            action.label,
            contact?.second?.takeIf { contact.first },
        )
    }
}

@Composable
private fun MotionArcNativeCap(
    modifier: Modifier,
    diameter: Float,
    description: String,
    label: String,
    cap: Offset?,
) {
    val held = rememberUpdatedState(cap != null)
    Box(
        modifier.size(diameter.dp).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        LemuroidControlBackground(Modifier.fillMaxSize(0.84f))
        val travel = cap ?: Offset.Zero
        Box(
            Modifier.size((diameter * 0.64f).dp)
                .offset { IntOffset(travel.x.roundToInt(), travel.y.roundToInt()) },
        ) {
            LemuroidButtonForeground(pressed = held, label = label, labelScale = 0.66f, largeCap = true)
        }
    }
}
