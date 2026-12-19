package com.swordfish.lemuroid.app.mobile.feature.game

/** Safe dp coordinates in the PadKit root. Keep utility controls in the side panels. */
internal object DualDeck {
    fun glass(
        safe: PivotArcBounds,
        pivotLeft: Boolean?,
        profile: PivotArcSoloProfile? = null,
        threeDS: Boolean = true,
    ): PivotArcBounds? {
        if (safe.height < 248f || safe.width < 460f) return null
        if (pivotLeft != null) {
            fun panel(width: Float) =
                if (pivotLeft) safe.copy(left = safe.left + width) else safe.copy(right = safe.right - width)
            // Measure the solver's complete constellation, including holds and the utility row.
            val maximum = safe.width - 144f
            if (profile == null) return panel(minOf(376f, maximum))
            val viewport = panel(maximum)
            val controls =
                if (pivotLeft) {
                    safe.copy(
                        right = viewport.left - 3f,
                    )
                } else {
                    safe.copy(left = viewport.right + 3f)
                }
            val fit = PivotArcSoloSolver.resolve(profile, controls, viewport, pivotLeft, 0f, 0f, true, sidePanel = true)
            if (fit !is PivotArcResolution.Fits) return null
            val seats = fit.placement.controls.values
            val extent = seats.maxOf { it.right } - seats.minOf { it.left }
            return panel(minOf(maximum, kotlin.math.ceil(extent) + 16f))
        }
        // Measure each thumb zone from the outermost target edges. DS has two
        // columns on the left, 3DS needs three for Select and both actions.
        val probe = safe.copy(left = safe.left + 152f, right = safe.right - 152f)
        val seats = targets(safe, probe, threeDS)?.values ?: return null
        val left = seats.filter { it.right <= probe.left }
        val right = seats.filter { it.left >= probe.right }
        val glass =
            safe.copy(
                left = safe.left + left.maxOf { it.right } - left.minOf { it.left } + 5.5f,
                right = safe.right - (right.maxOf { it.right } - right.minOf { it.left } + 5.5f),
            )
        return glass.takeIf { targets(safe, it, threeDS) != null }
    }

    fun targets(
        safe: PivotArcBounds,
        glass: PivotArcBounds,
        threeDS: Boolean,
    ): Map<String, PivotArcBounds>? {
        val targets = mutableMapOf<String, PivotArcBounds>()
        val left = (safe.left + glass.left) / 2
        val right = (glass.right + safe.right) / 2
        val mid = safe.centerY
        val pitch = (safe.height / 5f).coerceIn(49f, 62f)

        fun place(
            key: String,
            x: Float,
            y: Float,
            size: Float = 48.5f,
        ) {
            targets[key] = PivotArcBounds(x, y, x, y).inset(size / 2)
        }
        place("Menu", left + 28f, mid + (if (threeDS) -2 else 2) * pitch)
        place("L", left - 28f, mid - 2 * pitch)
        place("R", right + if (threeDS) 0f else 28f, mid - 2 * pitch)
        if (!threeDS) {
            place("Mic", left + 28f, mid - 2 * pitch)
            place("Lid", right - 28f, mid - 2 * pitch)
        }
        val primary = (pitch * 1.4f).coerceAtMost(82f)
        if (threeDS) place("AnalogL", left, mid - 0.79f * pitch, primary)
        place("D", left, mid + (if (threeDS) 0.63f else -0.45f) * pitch, primary)
        val dx = minOf(55f, right - glass.right - 27f)
        place("X", right, mid - pitch)
        place("Y", right - dx, mid)
        place("A", right + dx, mid)
        place("B", right, mid + pitch)
        place("Start", right, mid + 2 * pitch)
        place("Select", left - if (threeDS) 0f else 28f, mid + 2 * pitch)
        val slotY = mid + 0.9f * pitch
        val slotX = 30f
        if (threeDS) {
            // Keep both actions together under the left thumb, flanking Select.
            place("program:1", left - dx, mid + 2 * pitch)
            place("program:2", left + dx, mid + 2 * pitch)
        } else {
            place("program:1", left - slotX, slotY)
            place("program:2", left + slotX, slotY)
        }
        val all = targets.values.toList()
        return targets.takeIf {
            all.indices.all { i ->
                all[i].inside(safe) && !all[i].intersects(glass.inset(1f)) &&
                    (0 until i).none { j -> all[i].intersects(all[j]) }
            }
        }
    }
}
