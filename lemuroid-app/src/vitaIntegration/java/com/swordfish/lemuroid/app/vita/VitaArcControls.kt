package com.swordfish.lemuroid.app.vita

import android.graphics.Rect
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.RelativeLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import com.swordfish.lemuroid.app.mobile.feature.game.XboxGameControls
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuTheme
import com.swordfish.lemuroid.app.mobile.feature.main.CompanionState
import com.swordfish.lemuroid.app.mobile.feature.main.ReferenceOverlay
import com.swordfish.lemuroid.app.mobile.feature.main.eligible
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry
import com.swordfish.lemuroid.app.shared.game.VitaControlContract
import com.swordfish.lemuroid.app.shared.game.viewmodel.MotionArcNativeSession
import com.swordfish.lemuroid.app.shared.game.viewmodel.PivotArcHeldInputGate
import com.swordfish.lemuroid.app.shared.game.viewmodel.dispatchPadKitDirection
import com.swordfish.lemuroid.app.shared.game.vita.VitaViewportGeometry
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.touchinput.radial.settings.TouchControllerID
import gg.padkit.inputevents.InputEvent
import org.vita3k.emulator.Emulator
import org.vita3k.emulator.overlay.InputOverlay

/** CARTDECK owns the touch layout; Vita SDL owns the guest and virtual pad input transport. */
internal class VitaArcControls(
    private val host: Emulator,
    private val game: Game,
    private val onMenu: () -> Unit,
    private val companion: CompanionState,
    private val onCompanion: () -> Unit,
    private val onRearBounds: (Rect?) -> Unit,
    private val onFallback: (() -> Boolean) -> Unit,
) {
    private val overlay = requireNotNull(host.getmOverlay())
    private val guest = requireNotNull(host.cartdeckGuestSurface())
    private val parent = requireNotNull(guest.parent as? RelativeLayout)
    private val originalLayout = guest.layoutParams
    private var visible = false
    private var closed = false
    private var installed = false
    private var physicalController by mutableStateOf(false)
    private var appearance by mutableStateOf(ShelfStore.readSavedAppearance(host))
    private var controlOpacity by mutableStateOf(1f)
    private var layoutGeneration by mutableStateOf(0)
    private val pressedVirtualKeys = mutableSetOf<Int>()
    private var releasing = false
    private var activeSticks = 0
    private var allocation: VitaViewportGeometry.Allocation? = null
    private var gripChassis = false
    private var lastRootAperture: Rect? = null
    private var lastFrontEvent: MotionEvent? = null
    val hasViewport: Boolean
        get() {
            val current = allocation ?: return false
            return !closed && matches(guest, current.guest) && matches(front, current.front)
        }
    private val gate = PivotArcHeldInputGate { action, code -> sendButton(code, action == KeyEvent.ACTION_DOWN) }
    private val motion =
        MotionArcNativeSession(
            gate,
            canBegin = ::virtualInputReady,
        ) { stick, x, y ->
            sendStick(if (stick == MotionArcCapabilityRegistry.Stick.LEFT) 1 else 2, x, y)
        }.also { session -> gate.onNeutralized = session::gateCleared }
    private val front =
        View(host).apply {
            contentDescription = "Vita front touchscreen"
            setOnTouchListener { _, event ->
                if (!visible || !hasViewport) {
                    false
                } else {
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        if (VitaViewportGeometry.contact(event.x, event.y, width, height, true) == null) {
                            return@setOnTouchListener false
                        }
                        this@VitaArcControls.overlay.cartdeckSelectFrontTouch()
                    }
                    if (event.actionMasked != MotionEvent.ACTION_DOWN && lastFrontEvent == null) {
                        return@setOnTouchListener false
                    }
                    val accepted = guest.cartdeckFrontTouch(event)
                    lastFrontEvent?.recycle()
                    lastFrontEvent =
                        if (event.actionMasked == MotionEvent.ACTION_UP ||
                            event.actionMasked == MotionEvent.ACTION_CANCEL
                        ) {
                            null
                        } else if (accepted) {
                            MotionEvent.obtainNoHistory(event)
                        } else {
                            null
                        }
                    accepted
                }
            }
        }
    private val deck =
        ComposeView(host).apply {
            setContent {
                val generation = layoutGeneration
                key(generation) {
                    GameMenuTheme(appearance) {
                        ReferenceOverlay(
                            game = game,
                            state = companion,
                            enabled =
                                eligible(
                                    host,
                                    game,
                                ),
                            open = onCompanion,
                            play = {
                                XboxGameControls(
                                    onInput = { events -> if (generation == layoutGeneration) input(events) },
                                    controllerId = TouchControllerID.PSX_DUALSHOCK,
                                    physicalControllerConnected = physicalController,
                                    game = game,
                                    canUseGrip = { generation == layoutGeneration && virtualInputReady() },
                                    onGripMenu = {
                                        if (generation == layoutGeneration && virtualInputReady()) onMenu()
                                    },
                                    presentationAspect = 16f / 9f,
                                    pivotSystem = SystemID.PLAYSTATION_VITA,
                                    pivotGate = gate,
                                    onTogglePivotHold = { key ->
                                        if (generation == layoutGeneration && virtualInputReady()) gate.toggleHold(key)
                                    },
                                    nativeMotionArc = motion,
                                    nativeMotionArcHost = MotionArcCapabilityRegistry.Host.VITA3K,
                                    onLayoutFallback = {
                                        onFallback { !closed && generation == layoutGeneration }
                                    },
                                    onControlModeReleased = ::release,
                                    appearanceOverride = appearance,
                                    controlOpacity = controlOpacity,
                                    onViewportUnavailable = {
                                        if (generation == layoutGeneration) invalidateViewport()
                                    },
                                    onVitaViewport = { bounds, grip ->
                                        if (generation == layoutGeneration) placeGuest(bounds, grip)
                                    },
                                    onViewport = { bounds ->
                                        if (generation == layoutGeneration) placeGuest(bounds)
                                    },
                                )
                            },
                        )
                    }
                }
            }
        }

    private val surfaceLayoutListener =
        View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            syncFrontVisibility()
            if (!hasViewport && lastRootAperture != null) deck.post { reconcileViewport() }
        }
    private val deckLayoutListener =
        View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (deck.isLaidOut && !closed) lastRootAperture?.let { placeGuest(it, gripChassis) }
        }

    fun install() {
        check(!installed && !closed && overlay.parent === parent)
        overlay.setCartdeckSharedControls(true)
        deck.visibility = View.INVISIBLE
        front.visibility = View.INVISIBLE
        parent.setMotionEventSplittingEnabled(true)
        parent.addView(
            deck,
            RelativeLayout.LayoutParams(
                RelativeLayout.LayoutParams.MATCH_PARENT,
                RelativeLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        // Compose handles only card actions and controller targets. Forward remaining touches to the guest.
        parent.addView(front, parent.indexOfChild(deck), RelativeLayout.LayoutParams(1, 1))
        guest.addOnLayoutChangeListener(surfaceLayoutListener)
        front.addOnLayoutChangeListener(surfaceLayoutListener)
        deck.addOnLayoutChangeListener(deckLayoutListener)
        installed = true
        overlay.cartdeckSelectFrontTouch()
        overlay.setCartdeckVirtualPadActive(!physicalController)
        host.ensureOverlayUiOrder()
    }

    fun setPresentation(
        value: ShelfAppearance,
        opacity: Float,
    ) {
        appearance = value
        controlOpacity = opacity.coerceIn(.4f, 1f)
    }

    fun setPhysicalControllerConnected(value: Boolean) {
        if (closed || physicalController == value) return
        rebindLayout()
        physicalController = value
        if (installed) overlay.setCartdeckVirtualPadActive(!value)
    }

    private fun placeGuest(
        bounds: Rect,
        grip: Boolean = false,
    ) {
        if (closed) return
        gripChassis = grip
        lastRootAperture = Rect(bounds)
        val rootLocation = IntArray(2)
        val parentLocation = IntArray(2)
        deck.getLocationInWindow(rootLocation)
        parent.getLocationInWindow(parentLocation)
        val next =
            VitaViewportGeometry.allocate(
                VitaViewportGeometry.Pixels(bounds.left, bounds.top, bounds.right, bounds.bottom),
                rootLocation[0],
                rootLocation[1],
                parentLocation[0] + parent.paddingLeft,
                parentLocation[1] + parent.paddingTop,
                parent.width - parent.paddingLeft - parent.paddingRight,
                parent.height - parent.paddingTop - parent.paddingBottom,
                host.resources.displayMetrics.density,
                grip,
            )
        if (next == null) {
            clearAllocation()
            return
        }
        if (next == allocation) {
            // SDL can relayout the guest to full-screen without changing the requested aperture.
            if (!hasViewport && !guest.isLayoutRequested && !front.isLayoutRequested) {
                if (!matches(guest, next.guest)) guest.layoutParams = params(next.guest)
                if (!matches(front, next.front)) front.layoutParams = params(next.front)
            }
            syncFrontVisibility()
            return
        }
        clearAllocation()
        allocation = next
        guest.layoutParams = params(next.guest)
        front.layoutParams = params(next.front)
        onRearBounds(Rect(next.rear.left, next.rear.top, next.rear.right, next.rear.bottom))
        syncFrontVisibility()
        host.ensureOverlayUiOrder()
    }

    fun reconcileViewport() {
        if (!closed && !hasViewport && deck.isLaidOut) {
            lastRootAperture?.let { placeGuest(it, gripChassis) }
        }
    }

    private fun matches(
        view: View,
        bounds: VitaViewportGeometry.Pixels,
    ): Boolean =
        view.left == bounds.left + parent.paddingLeft && view.top == bounds.top + parent.paddingTop &&
            view.width == bounds.width && view.height == bounds.height &&
            view.right <= parent.width - parent.paddingRight && view.bottom <= parent.height - parent.paddingBottom

    private fun syncFrontVisibility() {
        front.visibility = if (visible && hasViewport) View.VISIBLE else View.INVISIBLE
    }

    private fun clearAllocation() {
        if (allocation != null) release()
        allocation = null
        front.visibility = View.INVISIBLE
        onRearBounds(null)
    }

    fun invalidateViewport() {
        lastRootAperture = null
        clearAllocation()
    }

    /** Force a fresh Compose measurement and discard old pointer recognisers. */
    fun boundToCurrentViews() =
        !closed && host.getmOverlay() === overlay &&
            host.cartdeckGuestSurface() === guest && guest.parent === parent && deck.parent === parent

    fun rebindLayout() {
        if (closed) return
        release()
        invalidateViewport()
        layoutGeneration++
    }

    private fun virtualInputReady(): Boolean = visible && hasViewport && !physicalController && !releasing

    private fun params(bounds: VitaViewportGeometry.Pixels): RelativeLayout.LayoutParams =
        RelativeLayout.LayoutParams(bounds.width, bounds.height).apply {
            addRule(RelativeLayout.ALIGN_PARENT_LEFT)
            addRule(RelativeLayout.ALIGN_PARENT_TOP)
            leftMargin = bounds.left
            topMargin = bounds.top
        }

    fun setVisible(
        value: Boolean,
        retainDeck: Boolean = false,
    ) {
        if (closed) return
        if (visible && !value) release()
        visible = value
        deck.visibility = if (value || retainDeck) View.VISIBLE else View.INVISIBLE
        syncFrontVisibility()
    }

    fun release() {
        if (closed || releasing) return
        releasing = true
        try {
            gate.clear()
            activeSticks = 0
            pressedVirtualKeys.toList().forEach { sendButton(it, false) }
            sendStick(1, 0f, 0f)
            sendStick(2, 0f, 0f)
            overlay.releaseAllInputs()
            cancelFrontContacts()
        } finally {
            releasing = false
        }
    }

    private fun cancelFrontContacts() {
        lastFrontEvent?.let { event ->
            lastFrontEvent = null
            try {
                event.action = MotionEvent.ACTION_CANCEL
                guest.cartdeckFrontTouch(event)
            } finally {
                event.recycle()
            }
        }
    }

    fun close() {
        if (closed) return
        release()
        closed = true
        guest.removeOnLayoutChangeListener(surfaceLayoutListener)
        front.removeOnLayoutChangeListener(surfaceLayoutListener)
        deck.removeOnLayoutChangeListener(deckLayoutListener)
        parent.removeView(front)
        parent.removeView(deck)
        deck.disposeComposition()
        guest.layoutParams = originalLayout
        // Removing a deck is not permission to enable the engine overlay.
        installed = false
        overlay.setCartdeckVirtualPadActive(false)
        onRearBounds(null)
    }

    private fun input(events: List<InputEvent>) {
        if (!virtualInputReady()) {
            if (pressedVirtualKeys.isNotEmpty() || activeSticks != 0) release()
            return
        }
        for (event in events) {
            when (event) {
                is InputEvent.Button ->
                    if (event.id == KeyEvent.KEYCODE_BUTTON_MODE) {
                        if (!event.pressed) onMenu()
                    } else if (!gate.setSource(event.id, "vita-touch", event.pressed)) {
                        sendButton(event.id, event.pressed)
                    }
                is InputEvent.ContinuousDirection -> dispatchPadKitDirection(event.id, event.direction, ::direction)
                is InputEvent.DiscreteDirection -> dispatchPadKitDirection(event.id, event.direction, ::direction)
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
            sendButton(KeyEvent.KEYCODE_DPAD_UP, y < -.5f)
            sendButton(KeyEvent.KEYCODE_DPAD_DOWN, y > .5f)
        } else if (source in 1..2) {
            sendStick(source, x, y)
        }
    }

    private fun sendStick(
        source: Int,
        x: Float,
        y: Float,
    ) {
        if (closed || (!virtualInputReady() && (x != 0f || y != 0f))) return
        if (!x.isFinite() || !y.isFinite()) return sendStick(source, 0f, 0f)
        activeSticks = if (x != 0f || y != 0f) activeSticks or source else activeSticks and source.inv()
        val axis = (source - 1) * 2
        overlay.setAxis(axis, (x.coerceIn(-1f, 1f) * 32767).toInt().toShort())
        overlay.setAxis(axis + 1, (y.coerceIn(-1f, 1f) * 32767).toInt().toShort())
    }

    private fun sendButton(
        key: Int,
        down: Boolean,
    ) {
        if (closed || (down && !virtualInputReady())) return
        val nativeKey = VitaControlContract.nativeAndroidKey(key) ?: return
        if (down) {
            if (!pressedVirtualKeys.add(key)) return
        } else if (!pressedVirtualKeys.remove(key)) {
            return
        }
        overlay.sendMappedButton(nativeKey,down)
    }
}

internal fun InputOverlay.sendMappedButton(key:Int,down:Boolean) {
        val id =
            when (key) {
                KeyEvent.KEYCODE_BUTTON_A -> InputOverlay.ControlId.a
                KeyEvent.KEYCODE_BUTTON_B -> InputOverlay.ControlId.b
                KeyEvent.KEYCODE_BUTTON_X -> InputOverlay.ControlId.x
                KeyEvent.KEYCODE_BUTTON_Y -> InputOverlay.ControlId.y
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
    setButton(id,down)
}
