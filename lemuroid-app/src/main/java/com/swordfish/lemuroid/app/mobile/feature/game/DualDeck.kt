package com.swordfish.lemuroid.app.mobile.feature.game

/** Safe dp coordinates in the PadKit root. Leave room below the glass for Menu. */
internal object DualDeck {
    fun glass(
        safe: PivotArcBounds,
        pivotLeft: Boolean?,
    ): PivotArcBounds? {
        if (safe.height < 248f || safe.width < 460f) return null
        if (pivotLeft != null) {
            val module = (safe.width * 0.42f).coerceIn(310f, 376f)
            return if (pivotLeft) safe.copy(left = safe.left + module) else safe.copy(right = safe.right - module)
        }
        val side = (safe.width * 0.19f).coerceIn(154f, 202f)
        return PivotArcBounds(safe.left + side, safe.top, safe.right - side, safe.bottom - 54f)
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
        place("Menu", glass.centerX, safe.bottom - 25f)
        place("L", left - if (threeDS) 0f else 28f, mid - 2 * pitch)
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
        place("Select", left, mid + 2 * pitch)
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
