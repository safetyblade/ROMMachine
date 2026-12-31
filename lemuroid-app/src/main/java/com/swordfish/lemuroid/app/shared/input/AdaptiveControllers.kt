package com.swordfish.lemuroid.app.shared.input

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Native and libretro hosts switch routing without changing Android player IDs. */
interface AdaptiveGuest {
    val guestOwnsDirections: Boolean get() = true
}

/** Keep mapping capture on raw physical events. */
interface ControllerCaptureWindow {
    val captureDigitalDirections: Boolean get() = false
}

internal object AdaptiveControllers : Application.ActivityLifecycleCallbacks {
    private val windows = mutableMapOf<Activity, AdaptiveWindow>()
    private var presence: GameplayControllerPresence? = null
    private var devices by mutableStateOf(emptyMap<Int, MountedPad>())
    var owner by mutableStateOf<MountedPad?>(null)
        private set
    val maximised get() = owner?.definition?.hidePad == true
    private var portrait by mutableStateOf(true)
    private var foreground: Activity? = null
    val clipped get() = portrait && (owner?.visible ?: 100) < 100

    fun updateDisplay(activity: Activity) {
        if (activity !== foreground) return
        val upright = activity.window.decorView.isPortraitWindow()
        if (portrait == upright) return
        windows[activity]?.cancelTouch()
        portrait = upright
        NativeDialogs.refreshAll()
    }

    fun pad(id: Int) = devices[id]

    fun timedShortcut(
        id: Int,
        keys: Set<Int>,
    ) = keys.size == 2 && pad(id)?.definition?.shortcut == keys

    fun identity(device: InputDevice): HardwareIdentity {
        val codes =
            (KeyEvent.KEYCODE_BUTTON_A..KeyEvent.KEYCODE_BUTTON_MODE).toList() +
                (KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT)
        val available = runCatching { device.hasKeys(*codes.toIntArray()) }.getOrDefault(BooleanArray(codes.size))
        return HardwareIdentity(
            device.id,
            device.descriptor,
            device.name,
            device.vendorId to device.productId,
            codes.filterIndexed { index, _ -> available[index] }.toSet(),
            device.motionRanges.map { it.axis }.toSet(),
        )
    }

    fun collision(descriptor: String) =
        descriptor.isBlank() || InputDevice.getDeviceIds().count {
            InputDevice.getDevice(it)?.let { pad ->
                pad.descriptor == descriptor && ControllerHardwareProfile.isGameplayPad(pad)
            } == true
        } > 1

    internal fun update(
        context: Application,
        connected: List<InputDevice>,
    ) {
        val store = ControllerProfileStore(context)
        val counts =
            InputDevice.getDeviceIds().asSequence().mapNotNull { InputDevice.getDevice(it) }
                .filter { ControllerHardwareProfile.isGameplayPad(it) }.groupingBy { it.descriptor }.eachCount()
        val pads =
            connected.map {
                val duplicate = it.descriptor.isBlank() || counts[it.descriptor] != 1
                val preference = if (duplicate) null else runCatching { store.read(it.descriptor).mount }.getOrNull()
                PhysicalProfiles.resolve(identity(it), preference ?: PhysicalAssignment(), duplicate)
            }
        val previous = owner
        val next = PhysicalProfiles.owner(pads, previous)
        val resolved = pads.associateBy { it.device.id }
        if (devices == resolved) return
        val changed =
            if (previous != next) {
                null
            } else {
                (devices.keys + resolved.keys).filter { devices[it] != resolved[it] }
            }
        windows.values.toList().forEach { it.release(changed) }
        devices = resolved
        owner = next
        if (previous != next) {
            windows.values.toList().forEach { it.applyProfile() }
            NativeDialogs.refreshAll()
            if (portrait && next == null && previous != null && previous.visible < 100 &&
                previous.device.id !in devices
            ) {
                windows.values.toList().forEach { it.recoverClip() }
            }
        }
    }

    fun orientation(
        activity: Activity,
        requested: Int,
    ) {
        val state = windows[activity]
        if (state == null) {
            if (activity.requestedOrientation != requested) activity.requestedOrientation = requested
        } else {
            state.originalOrientation = requested
            state.rotate()
        }
    }

    override fun onActivityCreated(
        activity: Activity,
        state: Bundle?,
    ) = ensurePresence(activity.application)

    private fun ensurePresence(app: Application) {
        if (presence == null) {
            presence =
                GameplayControllerPresence(app).also {
                    it.start { list -> update(app, list) }
                }
        }
    }

    override fun onActivityStarted(activity: Activity) {
        // A previous window may have destroyed the last listener between create and start.
        ensurePresence(activity.application)
        windows.getOrPut(activity) { AdaptiveWindow(activity) }.applyProfile()
    }

    override fun onActivityResumed(activity: Activity) {
        foreground = activity
        updateDisplay(activity)
        // Reconcile Bluetooth sleep and mode changes missed while backgrounded.
        presence?.let { update(activity.application, it.connected()) }
        windows[activity]?.applyProfile()
    }

    override fun onActivityPaused(activity: Activity) {
        windows[activity]?.release()
    }

    override fun onActivityStopped(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(
        activity: Activity,
        state: Bundle,
    ) = Unit

    override fun onActivityDestroyed(activity: Activity) {
        if (foreground === activity) foreground = null
        windows.remove(activity)?.dispose()
        if (windows.isEmpty()) {
            presence?.stop()
            presence = null
            devices = emptyMap()
            owner = null
        }
    }
}

internal fun RotationPolicy?.requested(previous: Int) =
    when (this) {
        RotationPolicy.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        RotationPolicy.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else -> previous
    }

/** Measure the content, not a scaled screenshot. The decor remains the physical window. */
private class AdaptiveWindow(private val activity: Activity) {
    private val window = activity.window
    private val decor = window.decorView
    private val content = window.findViewById<View>(android.R.id.content)
    private val input = AdaptiveInput(window.callback, activity as? AdaptiveGuest, decor)
    private val resized = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> measure() }
    private var originalBottom: Int? = null

    // A layout callback runs after the children have been measured. Android can clear the
    // padding change's layout request as it unwinds that same pass. Retry before presenting.
    private val remeasure =
        object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                decor.viewTreeObserver.removeOnPreDrawListener(this)
                content.requestLayout()
                return false
            }
        }

    var originalOrientation = activity.requestedOrientation
    private var locked = false

    fun rotate() {
        val policy = AdaptiveControllers.owner?.orientation
        val requested = policy.requested(originalOrientation)
        if (activity.requestedOrientation != requested) {
            try {
                activity.requestedOrientation = requested
            } catch (error: IllegalStateException) {
                // Android 8.0 disallows locking translucent windows. The parent activity owns orientation.
                if (android.os.Build.VERSION.SDK_INT != 26) throw error
            }
        }
        locked = policy != null && policy != RotationPolicy.FOLLOW
    }

    private fun measure() {
        AdaptiveControllers.updateDisplay(activity)
        val pad = AdaptiveControllers.owner
        val bottom = originalBottom ?: return
        val bounds = IntArray(2)
        content.getLocationOnScreen(bounds)
        val metrics = decor.resources.displayMetrics
        val edge =
            if (decor.width <= 0 || !decor.isPortraitWindow() || pad == null) {
                content.height + bounds[1]
            } else {
                if (activity is com.swordfish.lemuroid.app.mobile.feature.main.MainActivity) {
                    pad.menuHeight(decor.width, decor.height, metrics.ydpi, metrics.density)
                } else {
                    pad.accessibleHeight(decor.width, decor.height, metrics.ydpi, metrics.density)
                }
            }
        val covered = (content.height + bounds[1] - edge).coerceIn(0, content.height)
        val inset = maxOf(covered, bottom)
        if (content.paddingBottom != inset) {
            content.setPadding(content.paddingLeft, content.paddingTop, content.paddingRight, inset)
            decor.viewTreeObserver.removeOnPreDrawListener(remeasure)
            decor.viewTreeObserver.addOnPreDrawListener(remeasure)
        }
    }

    private var recovery: AlertDialog? = null

    fun recoverClip() {
        if (!decor.hasWindowFocus() || activity.isDestroyed || activity.isFinishing) return
        recovery =
            AlertDialog.Builder(activity)
                .setMessage("Clip disconnected. Reconnect or remove the clip to use the full screen.")
                .setPositiveButton("Restore touch", null)
                .create().apply {
                    setCanceledOnTouchOutside(false)
                    window?.setGravity(Gravity.TOP or Gravity.CENTER_HORIZONTAL)
                    show()
                }
    }

    fun applyProfile() {
        if (activity.isDestroyed || activity.isFinishing) return
        if (AdaptiveControllers.owner != null) {
            recovery?.dismiss()
            recovery = null
        }
        if (!locked) originalOrientation = activity.requestedOrientation
        if (locked || AdaptiveControllers.owner != null) rotate()
        if (AdaptiveControllers.owner != null) {
            if (window.callback === input.original) window.callback = input
        } else if (window.callback === input) {
            window.callback = input.original
        }
        if ((AdaptiveControllers.owner?.visible ?: 100) < 100) {
            if (originalBottom == null) {
                originalBottom = content.paddingBottom
                content.addOnLayoutChangeListener(resized)
                decor.addOnLayoutChangeListener(resized)
            }
            measure()
        } else {
            originalBottom?.let {
                content.setPadding(content.paddingLeft, content.paddingTop, content.paddingRight, it)
                originalBottom = null
                content.removeOnLayoutChangeListener(resized)
                decor.removeOnLayoutChangeListener(resized)
            }
        }
    }

    fun cancelTouch() = input.cancelTouch()

    fun release(ids: List<Int>? = null) = input.release(ids)

    fun dispose() {
        recovery?.dismiss()
        decor.viewTreeObserver.removeOnPreDrawListener(remeasure)
        release()
        if (window.callback === input) window.callback = input.original
        content.removeOnLayoutChangeListener(resized)
        decor.removeOnLayoutChangeListener(resized)
    }
}

// Resource metrics can still describe the previous rotation. Never measure the padded game child here.
private fun android.view.View.isPortraitWindow(): Boolean {
    if (width > 0 && height > 0) return width < height
    val metrics = resources.displayMetrics
    return metrics.widthPixels < metrics.heightPixels
}
