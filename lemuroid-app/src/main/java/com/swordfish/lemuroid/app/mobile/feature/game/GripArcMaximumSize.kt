package com.swordfish.lemuroid.app.mobile.feature.game

import com.swordfish.touchinput.radial.settings.NativeControlKind
import com.swordfish.touchinput.radial.settings.TouchControllerID

/** C07-C01: preserve the fitted chassis and maximise controls in its remaining free space. */
internal object GripArcMaximumSize {
    private val controllers =
        setOf(
            TouchControllerID.GAMECUBE,
            TouchControllerID.PSX,
            TouchControllerID.PSX_DUALSHOCK,
            TouchControllerID.XBOX,
            TouchControllerID.XBOX360,
            TouchControllerID.SNES,
            TouchControllerID.GENESIS_3,
            TouchControllerID.GENESIS_6,
            TouchControllerID.PSP,
            TouchControllerID.N64,
            TouchControllerID.ARCADE_2,
            TouchControllerID.ARCADE_3,
            TouchControllerID.ARCADE_4,
            TouchControllerID.ARCADE_6,
        )

    fun applies(controller: TouchControllerID): Boolean = controller in controllers

    // Wii Classic shares an enum with Cemu, but only Cemu has stick clicks and no Wii Home seat.
    fun usesWiiuCaps(placement: GripArcCombinedPlacement): Boolean =
        placement.native.controller == TouchControllerID.WII_CLASSIC &&
            placement.native.controls.any { it.key == "LS" } &&
            placement.native.controls.any { it.key == "RS" } &&
            placement.native.controls.none { it.key == "Home" }

    fun thumbDiameter(
        placement: GripArcCombinedPlacement,
        key: String,
    ): Float {
        val fraction =
            if (applies(placement.native.controller) || placement.native.controller == TouchControllerID.WII_NUNCHUK ||
                usesWiiuCaps(placement)
            ) {
                0.72f
            } else {
                0.52f
            }
        return placement.visuals.getValue(key).w * fraction
    }

    /** Grow directional targets and artwork together without moving any existing seat. */
    private fun growDigitalDirections(
        baseline: GripArcCombinedPlacement,
        landscape: Boolean,
    ): GripArcCombinedPlacement {
        if (baseline.native.controller in
            setOf(TouchControllerID.WII_SIDEWAYS, TouchControllerID.WII_NUNCHUK, TouchControllerID.WII_CLASSIC)
        ) {
            return baseline
        }
        val geometry = baseline.standaloneGeometry ?: return baseline
        val panel = if (landscape) geometry.safe else baseline.dock.housing
        val display = geometry.viewport.inset(1.5f)
        val multiplier =
            if (baseline.native.controller in
                setOf(TouchControllerID.MELONDS, TouchControllerID.DESMUME, TouchControllerID.NINTENDO_3DS)
            ) {
                1.25f
            } else {
                1.15f
            }
        val controls = baseline.controls.toMutableMap()
        val visuals = baseline.visuals.toMutableMap()
        for (control in baseline.native.controls.filter { it.kind == NativeControlKind.DPAD }) {
            val target = controls.getValue(control.key)
            var low = 0f
            var high = minOf(target.width, target.height) * (multiplier - 1f) / 2f
            repeat(14) {
                val mid = (low + high) / 2f
                val candidate = target.inset(mid)
                val clearance = candidate.inset(1f)
                if (candidate.inside(panel, tolerance = 0f) &&
                    !clearance.intersects(display) &&
                    baseline.dock.targets.values.none { clearance.intersects(it) } &&
                    controls.none { (key, other) -> key != control.key && clearance.intersects(other) }
                ) {
                    low = mid
                } else {
                    high = mid
                }
            }
            if (low >= 0.1f) {
                controls[control.key] = target.inset(low)
                val visual = visuals.getValue(control.key)
                visuals[control.key] = PivotArcSize(visual.w + low * 2f, visual.h + low * 2f)
            }
        }
        val seats =
            baseline.native.controls.groupBy { it.seat }.mapValues { (_, members) ->
                val targets = members.map { controls.getValue(it.key) }
                PivotArcBounds(
                    targets.minOf { it.left },
                    targets.minOf { it.top },
                    targets.maxOf { it.right },
                    targets.maxOf { it.bottom },
                )
            }
        return baseline.copy(controls = controls, visuals = visuals, seats = seats)
    }

    /** An explicit choice changes only digital direction targets; other approved controls remain fitted. */
    fun withDirectionSize(
        baseline: GripArcCombinedPlacement,
        automatic: GripArcCombinedPlacement,
        landscape: Boolean,
        choice: GripArcDirectionSize,
    ): GripArcCombinedPlacement {
        val multiplier = choice.multiplier ?: return automatic
        if (!supportsDirectionSize(baseline.native.controller)) return automatic
        val geometry = automatic.standaloneGeometry ?: return automatic
        val panel = if (landscape) geometry.safe else automatic.dock.housing
        val controls = automatic.controls.toMutableMap()
        val visuals = automatic.visuals.toMutableMap()
        for (control in baseline.native.controls.filter { it.kind == NativeControlKind.DPAD }) {
            val key = control.key
            val original = baseline.controls.getValue(key)
            val originalVisual = baseline.visuals.getValue(key)

            fun fits(candidate: PivotArcBounds): Boolean {
                val clearance = candidate.inset(1f)
                return candidate.inside(panel, tolerance = 0f) &&
                    !clearance.intersects(geometry.viewport.inset(1.5f)) &&
                    automatic.dock.targets.values.none { clearance.intersects(it) } &&
                    controls.none { (other, bounds) -> other != key && clearance.intersects(bounds) }
            }
            // The baseline seat is a subset of the accepted automatic target.
            var low = 0f
            var high = minOf(original.width, original.height) * (multiplier - 1f) / 2f
            repeat(14) {
                val mid = (low + high) / 2f
                if (fits(original.inset(mid))) low = mid else high = mid
            }
            controls[key] = original.inset(low)
            visuals[key] = PivotArcSize(originalVisual.w + 2f * low, originalVisual.h + 2f * low)
        }
        val seats =
            baseline.native.controls.groupBy { it.seat }.mapValues { (_, members) ->
                val targets = members.map { controls.getValue(it.key) }
                PivotArcBounds(
                    targets.minOf { it.left },
                    targets.minOf { it.top },
                    targets.maxOf { it.right },
                    targets.maxOf { it.bottom },
                )
            }
        return automatic.copy(controls = controls, visuals = visuals, seats = seats)
    }

    fun apply(
        baseline: GripArcCombinedPlacement,
        landscape: Boolean,
    ): GripArcCombinedPlacement {
        if (!applies(baseline.native.controller)) return growDigitalDirections(baseline, landscape)
        val geometry = baseline.standaloneGeometry ?: return baseline
        val safe = geometry.safe
        val viewport = geometry.viewport
        val display = viewport.inset(1.5f)
        val panel = baseline.dock.housing
        val controls = baseline.controls.toMutableMap()
        val fixed = baseline.dock.targets.values
        val zones =
            if (landscape) {
                listOf(
                    PivotArcBounds(safe.left, safe.top, viewport.left - 6f, safe.bottom),
                    PivotArcBounds(viewport.right + 6f, safe.top, safe.right, safe.bottom),
                    PivotArcBounds(viewport.left, viewport.bottom + 6f, viewport.right, safe.bottom),
                ).filter { it.isFiniteArea() }
            } else {
                listOf(panel)
            }
        val zoneByKey = baseline.controls.mapValues { (_, target) -> zones.firstOrNull { target.inside(it) } }
        val directionKeys =
            baseline.native.controls
                .filter { it.kind == NativeControlKind.DPAD || it.kind == NativeControlKind.ANALOG }
                .map { it.key }
        val faceKeys = baseline.native.controls.filter { it.kind == NativeControlKind.FACE }.map { it.key }

        fun growTogether(keys: List<String>) {
            if (keys.isEmpty() || keys.any { zoneByKey[it] == null }) return
            val keySet = keys.toSet()

            fun expanded(growth: Float): Map<String, PivotArcBounds> =
                controls.mapValues { (key, target) ->
                    if (key in keySet) target.inset(growth) else target
                }

            fun fits(growth: Float): Boolean {
                val trial = expanded(growth)
                return keys.all { key ->
                    val target = trial.getValue(key)
                    val zone = checkNotNull(zoneByKey[key])
                    val clearance = target.inset(1f)
                    target.inside(zone, tolerance = 0f) &&
                        !clearance.intersects(display) &&
                        fixed.none { clearance.intersects(it) } &&
                        trial.none { (other, bounds) -> key != other && clearance.intersects(bounds) }
                }
            }

            var low = 0f
            var high = minOf(panel.width, panel.height) / 2f
            repeat(14) {
                val mid = (low + high) / 2f
                if (fits(mid)) low = mid else high = mid
            }
            if (low >= 0.1f) controls.putAll(expanded(low))
        }

        fun maximise(keys: List<String>) {
            growTogether(keys)
            // Geometry order, not control identity: PSP's alternate primary
            // layout can swap D-pad and analogue without changing the seats.
            val ordered =
                keys.sortedWith(
                    compareBy<String> { controls.getValue(it).centerY }
                        .thenBy { controls.getValue(it).centerX },
                )
            for (key in ordered) growTogether(listOf(key))
        }

        maximise(directionKeys)
        val gameCube = baseline.native.controller == TouchControllerID.GAMECUBE
        if (gameCube) {
            // Keep A/B equal and grow the primary pair before secondary actions.
            growTogether(faceKeys.filter { it in setOf("A", "B") })
            growTogether(faceKeys.filter { it in setOf("X", "Y", "Z") })
        } else {
            maximise(faceKeys)
        }

        val visuals = baseline.visuals.toMutableMap()
        for (control in baseline.native.controls) {
            if (control.key !in directionKeys) continue
            val target = controls.getValue(control.key)
            val diameter = minOf(target.width, target.height)
            val preferred =
                when {
                    control.kind == NativeControlKind.DPAD -> diameter - 4f
                    baseline.native.controller == TouchControllerID.GAMECUBE && control.key == "AnalogR" ->
                        diameter * 0.86f
                    else -> diameter * 0.94f
                }
            val size = maxOf(visuals.getValue(control.key).w, preferred)
            visuals[control.key] = PivotArcSize(size, size)
        }

        // Preserve equal manufactured cap families, not just the input positions.
        val faceFamilies = faceKeys.groupBy { baseline.visuals.getValue(it) }
        for ((old, members) in faceFamilies) {
            val available =
                members.minOf { key ->
                    val target = controls.getValue(key)
                    minOf(target.width, target.height) - 4f
                }
            val limit =
                if (gameCube && members.none { it in setOf("A", "B") }) {
                    minOf(available, minOf(controls.getValue("A").width, controls.getValue("B").width) - 12f)
                } else {
                    available
                }
            val size = maxOf(old.w, limit)
            for (key in members) visuals[key] = PivotArcSize(size, size)
        }

        val seats =
            baseline.native.controls.groupBy { it.seat }.mapValues { (_, members) ->
                val targets = members.map { controls.getValue(it.key) }
                PivotArcBounds(
                    targets.minOf { it.left },
                    targets.minOf { it.top },
                    targets.maxOf { it.right },
                    targets.maxOf { it.bottom },
                )
            }
        return baseline.copy(controls = controls, visuals = visuals, seats = seats)
    }
}
