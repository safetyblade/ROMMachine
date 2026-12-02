package com.swordfish.lemuroid.app.mobile.feature.game

import kotlin.math.ceil
import kotlin.math.floor

/**
 * CTRL-LOCK-01: a versioned controller definition owns every seat and cap.
 * Fitting translates whole authored regions and applies one uniform scale.
 * It never searches for new button positions, grows individual buttons or
 * changes input identities. A too-small region is unavailable, not a new layout.
 */
internal object LockedControllerGeometry {
    enum class Region {
        PANEL,
        LEFT,
        RIGHT,
        RAIL,
    }

    data class Seat(
        val id: String,
        val x: Float,
        val y: Float,
        val target: Float = 48f,
        val cap: PivotArcSize = PivotArcSize(43f, 43f),
    ) {
        val bounds: PivotArcBounds
            get() = PivotArcBounds(x, y, x, y).inset(target / 2f)
    }

    data class Zone(
        val region: Region,
        val width: Float,
        val height: Float,
        val seats: List<Seat>,
        val bottomAligned: Boolean = false,
    )

    data class Definition(
        val id: String,
        val zones: List<Zone>,
    ) {
        init {
            val seats = zones.flatMap { it.seats }
            require(zones.isNotEmpty() && zones.map { it.region }.distinct().size == zones.size)
            require(seats.isNotEmpty() && seats.map { it.id }.distinct().size == seats.size)
            for (zone in zones) {
                val frame = PivotArcBounds(0f, 0f, zone.width, zone.height)
                require(frame.isFiniteArea())
                require(
                    zone.seats.all {
                        it.target >= 48f && it.cap.w > 0f && it.cap.h > 0f &&
                            it.cap.w <= it.target && it.cap.h <= it.target && it.bounds.inside(frame, 0f)
                    },
                )
                require(independent(zone.seats.map { it.bounds }))
            }
        }

        val ids: Set<String> get() = zones.flatMap { it.seats }.map { it.id }.toSet()
    }

    data class Fit(
        val definition: Definition,
        val scale: Float,
        val bounds: Map<String, PivotArcBounds>,
        val visuals: Map<String, PivotArcSize>,
    )

    fun fit(
        definition: Definition,
        regions: Map<Region, PivotArcBounds>,
        safe: PivotArcBounds,
        viewport: PivotArcBounds,
    ): Fit? {
        if (!safe.isFiniteArea() || !viewport.isFiniteArea()) return null
        val frames =
            definition.zones.associate { zone ->
                val region = regions[zone.region] ?: return null
                if (!region.isFiniteArea() || !region.inside(safe, 0f)) return null
                zone.region to
                    PivotArcBounds(
                        ceil(region.left * 16f) / 16f,
                        ceil(region.top * 16f) / 16f,
                        floor(region.right * 16f) / 16f,
                        floor(region.bottom * 16f) / 16f,
                    )
            }
        val limit =
            minOf(
                1.25f,
                definition.zones.minOf { zone ->
                    val frame = frames.getValue(zone.region)
                    minOf(frame.width / zone.width, frame.height / zone.height)
                },
            )
        // Binary-exact scale steps keep the 48dp floor exact on fractional displays.
        val scale = floor(limit * 16f) / 16f
        if (scale < 1f) return null
        val bounds = linkedMapOf<String, PivotArcBounds>()
        val visuals = linkedMapOf<String, PivotArcSize>()
        for (zone in definition.zones) {
            val frame = frames.getValue(zone.region)
            val x = floor((frame.left + (frame.width - zone.width * scale) / 2f) * 16f) / 16f
            val y =
                if (zone.bottomAligned) {
                    frame.bottom - zone.height * scale
                } else {
                    floor((frame.top + (frame.height - zone.height * scale) / 2f) * 16f) / 16f
                }
            for (seat in zone.seats) {
                val reference = seat.bounds
                val target =
                    PivotArcBounds(
                        x + reference.left * scale,
                        y + reference.top * scale,
                        x + reference.right * scale,
                        y + reference.bottom * scale,
                    )
                if (!target.inside(frame, 0f) || !target.inside(safe, 0f) ||
                    target.width < 48f || target.height < 48f || target.intersects(viewport.inset(1.5f))
                ) {
                    return null
                }
                bounds[seat.id] = target
                visuals[seat.id] = PivotArcSize(seat.cap.w * scale, seat.cap.h * scale)
            }
        }
        if (bounds.keys != definition.ids || !independent(bounds.values.toList())) return null
        return Fit(definition, scale, bounds, visuals)
    }

    private fun independent(targets: List<PivotArcBounds>): Boolean =
        targets.indices.all { index ->
            targets.drop(index + 1).none(targets[index]::intersects)
        }
}
