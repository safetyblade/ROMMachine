package com.swordfish.lemuroid.app.vita

import android.graphics.Rect
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.RelativeLayout
import androidx.compose.ui.platform.ComposeView
import com.swordfish.lemuroid.app.mobile.feature.game.ArcControlMode
import com.swordfish.lemuroid.app.mobile.feature.game.GripArcProfileStore
import com.swordfish.lemuroid.app.mobile.feature.game.XboxGameControls
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuTheme
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry
import com.swordfish.lemuroid.app.shared.game.MotionArcSettings
import com.swordfish.lemuroid.app.shared.game.viewmodel.MotionArcNativeSession
import com.swordfish.lemuroid.app.shared.game.viewmodel.PivotArcHeldInputGate
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.touchinput.radial.settings.TouchControllerID
import gg.padkit.inputevents.InputEvent
import org.vita3k.emulator.Emulator
import org.vita3k.emulator.overlay.InputOverlay

/** Opt-in CARTDECK deck; the original Vita SDL guest and virtual pad remain authoritative. */
internal class VitaArcControls(
    private val host: Emulator,
    private val game: Game,
    private val onMenu: () -> Unit,
    private val onRearBounds: (Rect?) -> Unit,
    private val onFallback: () -> Unit,
) {
    private val overlay = requireNotNull(host.getmOverlay())
    private val guest = requireNotNull(host.cartdeckGuestSurface())
    private val parent = requireNotNull(guest.parent as? RelativeLayout)
    private val originalLayout = guest.layoutParams
    private var visible = true
    private var closed = false
    private var viewport: Rect? = null
    private var frontDownTime: Long? = null
    private val gate = PivotArcHeldInputGate { action, code -> sendButton(code, action == KeyEvent.ACTION_DOWN) }
    private val motion =
        MotionArcNativeSession(
            gate,
            canBegin = { visible && !closed },
        ) { stick, x, y ->
            sendStick(if (stick == MotionArcCapabilityRegistry.Stick.LEFT) 1 else 2, x, y)
        }.also { session -> gate.onNeutralized = session::gateCleared }
    private val front =
        View(host).apply {
            contentDescription = "Vita front touchscreen"
            setOnTouchListener { _, event ->
                if (!visible || closed) {
                    false
                } else {
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> frontDownTime = event.downTime
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> frontDownTime = null
                    }
                    guest.onTouch(guest, event)
                }
            }
        }
    private val deck =
        ComposeView(host).apply {
            setContent {
                GameMenuTheme(ShelfStore.readSavedAppearance(host)) {
                    XboxGameControls(
                        onInput = ::input,
                        controllerId = TouchControllerID.PSX_DUALSHOCK,
                        game = game,
                        canUseGrip = { visible && !closed },
                        onGripMenu = onMenu,
                        presentationAspect = 16f / 9f,
                        pivotSystem = SystemID.PLAYSTATION_VITA,
                        pivotGate = gate,
                        onTogglePivotHold = gate::toggleHold,
                        nativeMotionArc = motion,
                        nativeMotionArcHost = MotionArcCapabilityRegistry.Host.VITA3K,
                        onLayoutFallback = onFallback,
                        onViewport = ::placeGuest,
                    )
                }
            }
        }

    fun install() {
        check(overlay.parent === parent)
        overlay.setCartdeckSharedControls(true)
        parent.setMotionEventSplittingEnabled(true)
        parent.addView(
            deck,
            RelativeLayout.LayoutParams(
                RelativeLayout.LayoutParams.MATCH_PARENT,
                RelativeLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        parent.addView(front, RelativeLayout.LayoutParams(1, 1))
        host.ensureOverlayUiOrder()
    }

    private fun placeGuest(bounds: Rect) {
        if (closed || bounds.width() <= 0 || bounds.height() <= 0 || viewport == bounds) return
        viewport = Rect(bounds)
        release()
        // Reserve a real rear-touch strip inside the aperture. Front touch uses
        // exactly the remaining native surface, not coordinates from the rear panel.
        val rearHeight = minOf((48f * host.resources.displayMetrics.density).toInt(), bounds.height() / 5)
        val gap = (4f * host.resources.displayMetrics.density).toInt().coerceAtLeast(1)
        val available = bounds.height() - rearHeight - gap
        if (available <= 0) {
            onFallback()
            return
        }
        val width = minOf(bounds.width(), (available * 16f / 9f).toInt())
        val height = (width * 9f / 16f).toInt()
        if (width <= 0 || height <= 0) {
            onFallback()
            return
        }
        val x = bounds.centerX() - width / 2
        val y = bounds.top + (available - height) / 2
        val native = Rect(x, y, x + width, y + height)
        guest.layoutParams = params(native)
        front.layoutParams = params(native)
        val rearWidth = minOf(bounds.width(), (180f * host.resources.displayMetrics.density).toInt())
        val rearX = bounds.centerX() - rearWidth / 2
        onRearBounds(Rect(rearX, bounds.bottom - rearHeight, rearX + rearWidth, bounds.bottom))
        host.ensureOverlayUiOrder()
    }

    private fun params(bounds: Rect): RelativeLayout.LayoutParams =
        RelativeLayout.LayoutParams(bounds.width(), bounds.height()).apply {
            leftMargin = bounds.left
            topMargin = bounds.top
        }

    fun setVisible(value: Boolean) {
        if (closed || visible == value) return
        if (!value) release()
        visible = value
        deck.visibility = if (value) View.VISIBLE else View.INVISIBLE
        front.visibility = if (value) View.VISIBLE else View.INVISIBLE
    }

    fun release() {
        gate.clear()
        overlay.releaseAllInputs()
        frontDownTime?.let { down ->
            val event =
                MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
            try {
                guest.onTouch(guest, event)
            } finally {
                event.recycle()
            }
        }
        frontDownTime = null
    }

    fun close() {
        if (closed) return
        release()
        closed = true
        parent.removeView(front)
        parent.removeView(deck)
        deck.disposeComposition()
        guest.layoutParams = originalLayout
        overlay.setCartdeckSharedControls(false)
        host.refreshControllerOverlayScope()
        onRearBounds(null)
    }

    private fun input(events: List<InputEvent>) {
        if (!visible || closed) return
        for (event in events) {
            when (event) {
                is InputEvent.Button ->
                    if (event.id == KeyEvent.KEYCODE_BUTTON_MODE) {
                        if (!event.pressed) onMenu()
                    } else if (!gate.setSource(event.id, "vita-touch", event.pressed)) {
                        sendButton(event.id, event.pressed)
                    }
                is InputEvent.ContinuousDirection -> direction(event.id, event.direction.x, event.direction.y)
                is InputEvent.DiscreteDirection -> direction(event.id, event.direction.x, event.direction.y)
            }
        }
    }

    private fun direction(
        source: Int,
        x: Float,
        y: Float,
    ) {
        if (source == 0) {
            sendButton(KeyEvent.KEYCODE_DPAD_LEFT, x < -.5f)
            sendButton(KeyEvent.KEYCODE_DPAD_RIGHT, x > .5f)
            sendButton(KeyEvent.KEYCODE_DPAD_UP, y > .5f)
            sendButton(KeyEvent.KEYCODE_DPAD_DOWN, y < -.5f)
        } else if (source in 1..2) {
            sendStick(source, x, -y)
        }
    }

    private fun sendStick(
        source: Int,
        x: Float,
        y: Float,
    ) {
        val axis = (source - 1) * 2
        overlay.setAxis(axis, (x.coerceIn(-1f, 1f) * 32767).toInt().toShort())
        overlay.setAxis(axis + 1, (y.coerceIn(-1f, 1f) * 32767).toInt().toShort())
    }

    private fun sendButton(
        key: Int,
        down: Boolean,
    ) {
        val id =
            when (key) {
                KeyEvent.KEYCODE_BUTTON_A -> InputOverlay.ControlId.b
                KeyEvent.KEYCODE_BUTTON_B -> InputOverlay.ControlId.a
                KeyEvent.KEYCODE_BUTTON_X -> InputOverlay.ControlId.y
                KeyEvent.KEYCODE_BUTTON_Y -> InputOverlay.ControlId.x
                KeyEvent.KEYCODE_BUTTON_L1 -> InputOverlay.ControlId.l1
                KeyEvent.KEYCODE_BUTTON_R1 -> InputOverlay.ControlId.r1
                KeyEvent.KEYCODE_BUTTON_SELECT -> InputOverlay.ControlId.select
                KeyEvent.KEYCODE_BUTTON_START -> InputOverlay.ControlId.start
                KeyEvent.KEYCODE_DPAD_UP -> InputOverlay.ControlId.dup
                KeyEvent.KEYCODE_DPAD_DOWN -> InputOverlay.ControlId.ddown
                KeyEvent.KEYCODE_DPAD_LEFT -> InputOverlay.ControlId.dleft
                KeyEvent.KEYCODE_DPAD_RIGHT -> InputOverlay.ControlId.dright
                else -> return
            }
        overlay.setButton(id, down)
    }

    companion object {
        fun selected(
            host: Emulator,
            game: Game,
        ): Boolean {
            val motion = MotionArcSettings(host).read(game.cartridgeId).profile(MotionArcCapabilityRegistry.vita)
            return motion.enabled || GripArcProfileStore(host).read(game).mode != ArcControlMode.STANDARD
        }
    }
}
