package com.swordfish.lemuroid.app.mobile.feature.game

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.ceil

/**
 * Read-only geometric screening of P1/P2. This is deliberately conservative:
 * full 48dp target inside the existing inner face, 4dp separation from all
 * occupied targets and reserved seats. Reach and hardware art remain PA-F02/04.
 */
internal object PivotArcOptionalSeatAudit {
    private const val TARGET = 48f
    private const val GAP = 4f
    private const val STEP = 2f

    fun find(
        module: PivotArcModulePlacement,
        controls: Map<String, Rect>,
        utilityKeys: Set<String>,
        safe: Rect,
        viewport: Rect,
        contoured: Boolean,
        reserved: List<Rect> = emptyList(),
    ): List<Rect> {
        val wordmark = module.wordmark ?: return emptyList()
        val plate = module.plate
        val edge = PIVOT_ARC_EDGE_DP
        val inset = plate.deflate(5f)
        if (inset.width < TARGET || inset.height < TARGET) return emptyList()
        val railWidth = controls.filterKeys { it in utilityKeys }.values.sumOf { it.width.toDouble() }.toFloat()
        val baseWidth = minOf(plate.width * 0.54f, railWidth).coerceAtLeast(edge)
        val base =
            Rect(
                plate.center.x - baseWidth / 2f,
                plate.bottom - edge * 2f,
                plate.center.x + baseWidth / 2f,
                plate.bottom - edge,
            )
        val blank = controls.filterKeys { it !in utilityKeys }.values + wordmark + base
        // Reproduce the existing inner-face outline, not the larger bounding box.
        val face =
            if (contoured) {
                convexHull(
                    blank.flatMap { seat ->
                        val box = seat.inflate(edge - 5f).intersect(inset)
                        if (box.width <= 0f || box.height <= 0f) {
                            emptyList()
                        } else {
                            corners(box, minOf(10f, box.width / 3f, box.height / 3f))
                        }
                    },
                )
            } else {
                corners(inset, 7.5f)
            }
        if (face.size < 3) return emptyList()
        val obstacles = (controls.values + reserved + wordmark + base).map { it.inflate(GAP) } + viewport
        val available = inset.intersect(safe)
        val candidates = mutableListOf<Rect>()
        var y = ceil(available.top / STEP) * STEP
        while (y + TARGET <= available.bottom) {
            var x = ceil(available.left / STEP) * STEP
            while (x + TARGET <= available.right) {
                val rect = Rect(x, y, x + TARGET, y + TARGET)
                if (obstacles.none(rect::overlaps) && corners(rect, 0f).all { inside(face, it) }) {
                    candidates += rect
                }
                x += STEP
            }
            y += STEP
        }
        if (candidates.isEmpty()) return emptyList()
        // Two independent rectangles exist exactly when some pair separates on X or Y.
        val firstX = candidates.minBy { it.left }
        val lastX = candidates.maxBy { it.left }
        if (lastX.left - firstX.left >= TARGET + GAP) return listOf(firstX, lastX)
        val firstY = candidates.minBy { it.top }
        val lastY = candidates.maxBy { it.top }
        if (lastY.top - firstY.top >= TARGET + GAP) return listOf(firstY, lastY)
        return listOf(candidates.first())
    }

    private fun corners(
        r: Rect,
        cut: Float,
    ): List<Offset> =
        listOf(
            Offset(r.left + cut, r.top),
            Offset(r.right - cut, r.top),
            Offset(r.right, r.top + cut),
            Offset(r.right, r.bottom - cut),
            Offset(r.right - cut, r.bottom),
            Offset(r.left + cut, r.bottom),
            Offset(r.left, r.bottom - cut),
            Offset(r.left, r.top + cut),
        ).distinct()

    private fun cross(
        a: Offset,
        b: Offset,
        c: Offset,
    ): Float = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)

    private fun convexHull(points: List<Offset>): List<Offset> {
        val sorted = points.distinct().sortedWith(compareBy({ it.x }, { it.y }))
        if (sorted.size < 3) return sorted

        fun edge(ordered: List<Offset>): List<Offset> {
            val chain = mutableListOf<Offset>()
            for (point in ordered) {
                while (chain.size >= 2 && cross(chain[chain.lastIndex - 1], chain.last(), point) <= 0f) {
                    chain.removeAt(chain.lastIndex)
                }
                chain += point
            }
            return chain.dropLast(1)
        }

        return edge(sorted) + edge(sorted.asReversed())
    }

    private fun inside(
        polygon: List<Offset>,
        p: Offset,
    ): Boolean =
        polygon.indices.all { index ->
            cross(polygon[index], polygon[(index + 1) % polygon.size], p) >= 0f
        }
}
