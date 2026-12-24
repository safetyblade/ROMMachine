package com.swordfish.lemuroid.app.mobile.feature.game

import com.swordfish.touchinput.radial.settings.NativeControlKind
import kotlin.math.abs

/** Fit against the actual glass, controls and dock after scaling and handedness have been resolved. */
internal object DirectionalReflow {
    private fun PivotArcBounds.move(
        x: Float,
        y: Float,
    ) = PivotArcBounds(left + x, top + y, right + x, bottom + y)

    private fun fit(
        controls: MutableMap<String, PivotArcBounds>,
        visuals: MutableMap<String, PivotArcSize>,
        key: String,
        factor: Float,
        panel: PivotArcBounds,
        reserved: List<PivotArcBounds>,
        movable: Set<String>,
    ) {
        val old = controls.getValue(key)
        val visual = visuals.getValue(key)
        val size = minOf(old.width, old.height)
        val maxGrowth = size * (factor - 1f) / 2f
        // Try the nearest safe centre first. Keep face clusters and other thumb groups intact.
        for (fraction in listOf(1f, .8f, .65f, .5f, .4f, .3f, .2f, .1f)) {
            val grow = maxGrowth * fraction
            val expanded = old.inset(grow)
            if (expanded.width > panel.width || expanded.height > panel.height) continue
            val step = grow + 2f
            var best = Float.POSITIVE_INFINITY
            var result: Map<String, PivotArcBounds>? = null
            val shifts = listOf(0f, -step, step, -step * 2, step * 2, -step * 3, step * 3, -4f, 4f, -8f, 8f)
            for (x in shifts) for (y in shifts) {
                val dx =
                    x.coerceIn(
                        panel.left - expanded.left,
                        maxOf(panel.left - expanded.left, panel.right - expanded.right),
                    )
                val dy =
                    y.coerceIn(
                        panel.top - expanded.top,
                        maxOf(panel.top - expanded.top, panel.bottom - expanded.bottom),
                    )
                var cost = abs(dx) + abs(dy)
                if (cost >= best || cost > size * .72f) continue
                val trial = expanded.move(dx, dy)
                val edge = trial.inset(1f)
                if (reserved.any(edge::intersects)) continue
                val hits = controls.filter { (id, rect) -> id != key && edge.intersects(rect) }
                if (!movable.containsAll(hits.keys)) continue
                val changes = mutableMapOf(key to trial)
                for ((id, rect) in hits) {
                    val options =
                        listOf(
                            rect.move(edge.left - rect.right - 1f, 0f),
                            rect.move(edge.right - rect.left + 1f, 0f),
                            rect.move(0f, edge.top - rect.bottom - 1f),
                            rect.move(0f, edge.bottom - rect.top + 1f),
                        )

                    fun distance(b: PivotArcBounds) = abs(b.left - rect.left) + abs(b.top - rect.top)
                    val replacement =
                        options.sortedBy(::distance).firstOrNull { b ->
                            val gap = b.inset(1f)
                            distance(b) <= 48f && b.inside(panel, 0f) && reserved.none(gap::intersects) &&
                                controls.none {
                                        (other, bounds) ->
                                    other != id && gap.intersects(changes[other] ?: bounds)
                                }
                        } ?: break
                    changes[id] = replacement
                    cost += distance(replacement) + 8f
                }
                if (changes.size == hits.size + 1 && cost < best) {
                    best = cost
                    result = changes
                }
            }
            if (result != null) {
                controls.putAll(result)
                val scale = 1f + 2f * grow / size
                visuals[key] = PivotArcSize(visual.w * scale, visual.h * scale)
                return
            }
        }
    }

    fun grip(
        source: GripArcCombinedPlacement,
        panel: PivotArcBounds,
        viewport: PivotArcBounds,
        choice: GripArcDirectionSize,
    ): GripArcCombinedPlacement {
        if (choice == GripArcDirectionSize.ORIGINAL) return source
        val controls = source.controls.toMutableMap()
        val visuals = source.visuals.toMutableMap()
        val specs = source.native.controls
        // A combined dock is a separately positioned module. Only standalone G keys can move.
        val standalone = source.standaloneGeometry != null
        val holds = source.dock.targets.mapKeys { "hold:${it.key}" }
        if (standalone) controls.putAll(holds)
        val reserved = if (standalone) listOf(viewport.inset(2f)) else listOf(viewport.inset(2f), source.dock.housing)
        val movable =
            specs.filter {
                it.kind == NativeControlKind.UTILITY || it.kind == NativeControlKind.SHOULDER
            }.map { it.key }.toSet() + holds.keys
        val groups = specs.groupBy { it.kind }
        for (kind in listOf(NativeControlKind.DPAD, NativeControlKind.ANALOG)) {
            for (spec in groups[kind].orEmpty()) {
                if (spec.key == "CDirection") continue
                val factor = if (kind == NativeControlKind.DPAD) choice.multiplier ?: 1.5f else 1.25f
                val secondary =
                    if (kind == NativeControlKind.DPAD) {
                        groups[NativeControlKind.ANALOG].orEmpty().map { it.key }
                    } else {
                        emptyList()
                    }
                fit(controls, visuals, spec.key, factor, panel, reserved, movable + secondary)
            }
        }
        val seats =
            specs.groupBy { it.seat }.mapValues { (_, members) ->
                val targets = members.map { controls.getValue(it.key) }
                PivotArcBounds(
                    targets.minOf {
                        it.left
                    },
                    targets.minOf { it.top },
                    targets.maxOf { it.right },
                    targets.maxOf { it.bottom },
                )
            }
        val dock =
            if (standalone) {
                source.dock.copy(
                    targets =
                        source.dock.targets.mapValues { (id, _) ->
                            checkNotNull(controls.remove("hold:$id"))
                        },
                )
            } else {
                source.dock
            }
        return source.copy(controls = controls, visuals = visuals, seats = seats, dock = dock)
    }

    fun pivot(
        source: PivotArcPlacement,
        profile: PivotArcSoloProfile?,
        panel: PivotArcBounds,
        viewport: PivotArcBounds,
        joint: CompositeControlDeckPlacement?,
        choice: GripArcDirectionSize,
    ): PivotArcPlacement {
        if (choice == GripArcDirectionSize.ORIGINAL) return source
        val controls = source.controls.toMutableMap()
        val visuals = source.visuals.toMutableMap()
        val seats = profile?.seats.orEmpty().associateBy { it.id }
        val reserved = listOf(viewport.inset(6f)) + joint?.dockFootprint.orEmpty() + joint?.futureFaces.orEmpty().values
        val movable = controls.keys.filter { it.startsWith("Hold") || seats[it]?.holdOf != null }.toSet()

        fun grow(
            id: String,
            factor: Float,
            movableKeys: Set<String>,
        ) {
            val bounds =
                joint?.island?.regions?.firstOrNull {
                    controls.getValue(id).inside(it)
                } ?: if (joint != null) return else panel
            fit(controls, visuals, id, factor, bounds, reserved, movableKeys)
        }
        val goal = choice.multiplier ?: 1.5f
        for (id in controls.keys) {
            if (id == "CDirection") continue
            val analog = id == "Analog" || seats[id]?.analog == true
            if (!analog && id !in setOf("D", "Cursor") && seats[id]?.direction == null) continue
            grow(id, if (analog) 1.25f else goal, movable)
        }
        // Only move whole Classic sticks after their normal enlargement so neither loses diameter.
        if (seats["Start"]?.label == "+" && controls.keys.containsAll(listOf("D", "AnalogL", "AnalogR"))) {
            val remaining = source.controls.getValue("D").width * goal / controls.getValue("D").width
            if (remaining > 1.001f) grow("D", remaining, movable + setOf("AnalogL", "AnalogR"))
        }
        return source.copy(controls = controls, visuals = visuals)
    }
}
