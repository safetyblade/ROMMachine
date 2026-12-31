package com.swordfish.lemuroid.app.shared.input

import android.view.KeyEvent
import com.swordfish.touchinput.radial.settings.TouchControllerID
import kotlinx.serialization.Serializable

@Serializable
data class PhysicalAssignment(
    val profile: String? = null,
    val nickname: String = "",
    val rotation: String? = null,
    val visiblePercent: Int? = null,
    val cardinal: Boolean = false,
    val stickMode: Boolean = false,
    val forceDpad: Boolean = false,
) {
    internal fun useStick(guest: TouchControllerID?): Boolean =
        stickMode || (!forceDpad && (guest == TouchControllerID.GAMECUBE || guest == TouchControllerID.WII_NUNCHUK))
}

// Axis-only devices report hasKeys=false for synthetic directions. Preserve real remaps.
internal fun directionTarget(
    code: Int,
    target: Int?,
    normalized: Boolean,
): Int? =
    if (normalized && code in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT &&
        target == KeyEvent.KEYCODE_UNKNOWN
    ) {
        code
    } else {
        target
    }

internal enum class Structure(val label: String) {
    STANDARD("Standalone"),
    TELESCOPIC("Telescopic"),
    CLIP("Vertical clip"),
    MOUNT("Phone mount"),
    SLIDE("Magnetic / sliding"),
    SPECIAL("Specialised"),
    CUSTOM("Custom"),
}

internal enum class RotationPolicy { FOLLOW, PORTRAIT, LANDSCAPE }

internal data class HardwareIdentity(
    val id: Int,
    val descriptor: String,
    val name: String,
    val usb: Pair<Int, Int>,
    val keys: Set<Int>,
    val axes: Set<Int>,
)

internal data class PhysicalProfile(
    val id: String,
    val name: String,
    val structure: Structure,
    val orientation: RotationPolicy = RotationPolicy.FOLLOW,
    val visible: Int = 100,
    val hidePad: Boolean = structure != Structure.STANDARD,
    val aliases: Set<String> = emptySet(),
    val verifiedIds: Set<Pair<Int, Int>> = emptySet(),
    val requiredKeys: Set<Int> = emptySet(),
    val requiredAxes: Set<Int> = emptySet(),
    val normalizePad: Boolean = false,
    val gripMm: Float? = null,
    val shortcut: Set<Int> = emptySet(),
) {
    init {
        require(id.matches(Regex("[a-z0-9-]+")) && name.isNotBlank())
        require(visible in 35..100 && (visible == 100 || orientation == RotationPolicy.PORTRAIT))
        require(verifiedIds.all { it.first in 1..65535 && it.second in 1..65535 })
        require(shortcut.size in setOf(0, 2) && (requiredKeys + requiredAxes + shortcut).all { it >= 0 })
        require(aliases.all { normalize(it) !in setOf("", "procontroller", "xboxwirelesscontroller") })
    }

    fun matches(device: HardwareIdentity) =
        (device.usb in verifiedIds || aliases.any { normalize(it) == normalize(device.name) }) &&
            device.keys.containsAll(requiredKeys) && device.axes.containsAll(requiredAxes)

    private fun normalize(value: String) = value.lowercase().filter(Char::isLetterOrDigit)
}

internal fun heldDirection(
    port: Int,
    outputs: Collection<Pair<Int, Int>>,
): Pair<Float, Float> {
    fun held(code: Int) = if ((port to code) in outputs) 1f else 0f
    return (held(KeyEvent.KEYCODE_DPAD_RIGHT) - held(KeyEvent.KEYCODE_DPAD_LEFT)) to
        (held(KeyEvent.KEYCODE_DPAD_DOWN) - held(KeyEvent.KEYCODE_DPAD_UP))
}

internal data class MountedPad(
    val device: HardwareIdentity,
    val definition: PhysicalProfile,
    val assignment: PhysicalAssignment,
    val ambiguous: Boolean,
) {
    val orientation =
        if (definition.structure == Structure.CLIP) {
            RotationPolicy.FOLLOW
        } else {
            RotationPolicy.entries.find { it.name == assignment.rotation } ?: definition.orientation
        }
    val visible =
        if (definition.structure == Structure.CLIP || orientation == RotationPolicy.PORTRAIT) {
            assignment.visiblePercent?.coerceIn(35, 100) ?: definition.visible
        } else {
            100
        }
    val adapted get() = definition.hidePad || visible < 100 || orientation != RotationPolicy.FOLLOW

    // Keep the touch guard, activity and dialog on the same physical screen edge.
    fun accessibleHeight(
        width: Int,
        height: Int,
        dpi: Float,
        density: Float,
    ): Int {
        if (visible == 100 || width >= height) return height
        val clearance = (16f * density).toInt().coerceIn(0, height / 24)
        return (boundary(height, dpi) - clearance).coerceAtLeast(0)
    }

    fun menuHeight(
        width: Int,
        height: Int,
        dpi: Float,
        density: Float,
    ): Int {
        val safe = accessibleHeight(width, height, dpi, density)
        return if (width < height && definition.structure == Structure.CLIP && visible < 100) {
            (safe - height / 50).coerceAtLeast(0)
        } else {
            safe
        }
    }

    fun accessibleHeight(metrics: android.util.DisplayMetrics) =
        with(metrics) {
            accessibleHeight(widthPixels, heightPixels, ydpi, density)
        }

    fun boundary(
        height: Int,
        dpi: Float = 0f,
    ): Int {
        val grip = definition.gripMm
        val length = height * 25.4f / dpi
        if (visible < 100 && grip != null && assignment.visiblePercent == null && dpi >= 200f && length in 105f..230f) {
            return (height * (1f - grip / length).coerceIn(.35f, 1f)).toInt()
        }
        return (height.toLong() * visible / 100).toInt()
    }
}

internal object PhysicalProfiles {
    const val VERSION = 1
    val catalogue =
        Structure.entries.map {
            when (it) {
                Structure.TELESCOPIC -> PhysicalProfile("telescopic", it.label, it, RotationPolicy.LANDSCAPE)
                Structure.CLIP -> PhysicalProfile("clip", it.label, it, RotationPolicy.PORTRAIT, 48)
                else -> PhysicalProfile(it.name.lowercase(), it.label, it)
            }
        } +
            PhysicalProfile(
                "pocket-1", "GameSir Pocket Taco", Structure.CLIP, RotationPolicy.PORTRAIT, 66,
                aliases = setOf("Gamesir -Pocket 1", "Gamesir Pocket 1"),
                normalizePad = true, gripMm = 52f,
                shortcut = setOf(KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT),
            )

    init {
        check(catalogue.distinctBy { it.id }.size == catalogue.size)
    }

    fun resolve(
        hardware: HardwareIdentity,
        saved: PhysicalAssignment,
        collision: Boolean,
    ): MountedPad {
        val ambiguous = collision || hardware.descriptor.isBlank()
        val assignment = if (ambiguous) PhysicalAssignment() else saved
        val profile =
            catalogue.find { it.id == assignment.profile }
                ?: catalogue.singleOrNull { it.matches(hardware) } ?: catalogue.first()
        return MountedPad(hardware, profile, assignment, ambiguous)
    }

    fun owner(
        pads: List<MountedPad>,
        previous: MountedPad?,
    ): MountedPad? {
        val eligible = pads.filter { it.adapted }
        // A HAT/axis capability change must not transfer the phone to a second pad.
        val incumbent = previous?.device
        return eligible.singleOrNull {
            incumbent != null && it.device.id == incumbent.id && it.device.descriptor == incumbent.descriptor
        } ?: eligible.singleOrNull {
            previous != null && !it.ambiguous && !previous.ambiguous &&
                it.device.descriptor == previous.device.descriptor
        }
            ?: eligible.minWithOrNull(compareBy({ it.assignment.profile == null }, { it.device.id }))
    }
}

/** A direction stays down until the last equivalent source releases it. */
internal class PhysicalDirections(private val cardinal: Boolean) {
    private val keys = linkedSetOf<Int>()
    val digitalHeld get() = keys.isNotEmpty()
    private var axes = emptySet<Int>()
    private var active = emptySet<Int>()

    fun key(
        code: Int,
        down: Boolean,
        emit: (Int, Boolean) -> Unit,
    ) {
        if (down) keys.add(code) else keys.remove(code)
        reconcile(emit)
    }

    fun motion(
        hx: Float,
        hy: Float,
        x: Float,
        y: Float,
        emit: (Int, Boolean) -> Unit,
    ) {
        axes =
            buildSet {
                fun axis(
                    value: Float,
                    neg: Int,
                    pos: Int,
                ) {
                    val direction = if (value < 0) neg else pos
                    if (kotlin.math.abs(value) >= (if (direction in axes) 0.35f else 0.6f)) add(direction)
                }
                axis(hx, 21, 22)
                axis(hy, 19, 20)
                axis(x, 21, 22)
                axis(y, 19, 20)
            }
        reconcile(emit)
    }

    fun clear(emit: (Int, Boolean) -> Unit) {
        keys.clear()
        axes = emptySet()
        reconcile(emit)
    }

    private fun reconcile(emit: (Int, Boolean) -> Unit) {
        val held = keys + axes
        val ordered = active.intersect(held) + held
        val next =
            ordered.distinctBy {
                if (cardinal) {
                    0
                } else if (it <= 20) {
                    1
                } else {
                    2
                }
            }.toSet()
        val old = active
        active = next
        (old - next).forEach { emit(it, false) }
        (next - old).forEach { emit(it, true) }
    }
}
