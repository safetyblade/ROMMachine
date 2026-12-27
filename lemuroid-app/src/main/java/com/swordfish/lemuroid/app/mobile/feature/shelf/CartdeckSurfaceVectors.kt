package com.swordfish.lemuroid.app.mobile.feature.shelf

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import java.util.concurrent.ConcurrentHashMap

/** Native 64x64 monochrome vector primitives from approved CUSTOM-03 and CUSTOM-03B SVGs. */
internal data class SurfaceRotate(val degrees: Float, val pivotX: Float, val pivotY: Float)

internal sealed interface SurfaceVectorPrim {
    val filled: Boolean
    val stroked: Boolean
    val strokeWidth: Float
    val opacity: Float

    data class PathPrim(
        val d: String,
        override val filled: Boolean,
        override val stroked: Boolean,
        override val strokeWidth: Float,
        val roundJoin: Boolean,
        override val opacity: Float,
    ) : SurfaceVectorPrim

    data class CirclePrim(
        val cx: Float,
        val cy: Float,
        val r: Float,
        override val filled: Boolean,
        override val stroked: Boolean,
        override val strokeWidth: Float,
        override val opacity: Float,
    ) : SurfaceVectorPrim

    data class RectPrim(
        val x: Float,
        val y: Float,
        val w: Float,
        val h: Float,
        override val filled: Boolean,
        override val stroked: Boolean,
        override val strokeWidth: Float,
        override val opacity: Float,
    ) : SurfaceVectorPrim

    data class EllipsePrim(
        val cx: Float,
        val cy: Float,
        val rx: Float,
        val ry: Float,
        override val filled: Boolean,
        override val stroked: Boolean,
        override val strokeWidth: Float,
        override val opacity: Float,
        val rotate: SurfaceRotate?,
    ) : SurfaceVectorPrim
}

internal object CartdeckSurfaceVectors {
    private val pathCache = ConcurrentHashMap<String, Path>()

    private val stampPaths by lazy { Studio06.stamps.map { it.third.first() }.toSet() }

    private fun parsedPath(d: String): Path = pathCache.getOrPut(d) { PathParser().parsePathString(d).toPath() }

    internal fun DrawScope.drawTile64(
        primitives: List<SurfaceVectorPrim>,
        bounds: Rect,
        tint: Color,
    ) {
        if (bounds.width <= 0f || bounds.height <= 0f) return
        clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom) {
            withTransform({
                translate(bounds.left, bounds.top)
                val units = if (primitives.firstOrNull() in stampPaths) 24f else 64f
                scale(bounds.width / units, bounds.height / units, Offset.Zero)
            }) {
                primitives.forEach { prim ->
                    val col = if (prim.opacity < 0.999f) tint.copy(alpha = tint.alpha * prim.opacity) else tint
                    when (prim) {
                        is SurfaceVectorPrim.PathPrim -> {
                            val path = parsedPath(prim.d)
                            if (prim.filled) drawPath(path, col)
                            if (prim.stroked) {
                                drawPath(
                                    path,
                                    col,
                                    style =
                                        Stroke(
                                            width = prim.strokeWidth,
                                            join = if (prim.roundJoin) StrokeJoin.Round else StrokeJoin.Miter,
                                        ),
                                )
                            }
                        }
                        is SurfaceVectorPrim.CirclePrim -> {
                            val c = Offset(prim.cx, prim.cy)
                            if (prim.filled) drawCircle(col, prim.r, c)
                            if (prim.stroked) drawCircle(col, prim.r, c, style = Stroke(prim.strokeWidth))
                        }
                        is SurfaceVectorPrim.RectPrim -> {
                            val tl = Offset(prim.x, prim.y)
                            val sz = Size(prim.w, prim.h)
                            if (prim.filled) drawRect(col, tl, sz)
                            if (prim.stroked) drawRect(col, tl, sz, style = Stroke(prim.strokeWidth))
                        }
                        is SurfaceVectorPrim.EllipsePrim -> {
                            val drawBlock: DrawScope.() -> Unit = {
                                val tl = Offset(prim.cx - prim.rx, prim.cy - prim.ry)
                                val sz = Size(prim.rx * 2f, prim.ry * 2f)
                                if (prim.filled) drawOval(col, tl, sz)
                                if (prim.stroked) drawOval(col, tl, sz, style = Stroke(prim.strokeWidth))
                            }
                            val rot = prim.rotate
                            if (rot != null) {
                                rotate(rot.degrees, Offset(rot.pivotX, rot.pivotY), drawBlock)
                            } else {
                                drawBlock()
                            }
                        }
                    }
                }
            }
        }
    }

    val patterns: Map<String, List<SurfaceVectorPrim>> =
        mapOf(
            "energy-traces" to
                listOf(
                    SurfaceVectorPrim.PathPrim(
                        "M0 16H18L34 32H64M16 0V16M48 64V48L32 32M0 48H16L32 32",
                        false,
                        true,
                        1.5f,
                        false,
                        1.0f,
                    ),
                    SurfaceVectorPrim.CirclePrim(32.0f, 32.0f, 3.0f, true, false, 1.0f, 1.0f),
                ),
            "ocean-currents" to
                listOf(
                    SurfaceVectorPrim.PathPrim(
                        "M0 8Q16 0 32 8T64 8M0 24Q16 16 32 24T64 24M0 40Q16 32 32 40T64 40M0 56Q16 " +
                            "48 32 56T64 56",
                        false, true, 1.2f, false, 1.0f,
                    ),
                ),
            "heat-weave" to
                listOf(
                    SurfaceVectorPrim.PathPrim(
                        "M-16 0L48 64M0 0L64 64M16 0L80 64M32 0L96 64M0 16L48 64M0 32L32 64M0 48L16 " +
                            "64",
                        false, true, 4.0f, false, 0.35f,
                    ),
                    SurfaceVectorPrim.PathPrim("M0 0L64 64M0 64L64 0", false, true, 1.2f, false, 1.0f),
                ),
            "ice-facets" to
                listOf(
                    SurfaceVectorPrim.PathPrim(
                        "M0 0L32 16L64 0M0 32L32 16L64 32L32 48L0 32M0 64L32 48L64 64M32 16V48",
                        false,
                        true,
                        1.2f,
                        false,
                        1.0f,
                    ),
                ),
            "pixel-grid" to
                listOf(
                    SurfaceVectorPrim.PathPrim(
                        "M0 0H64V64H0Z M0 16H64M0 32H64M0 48H64M16 0V64M32 0V64M48 0V64",
                        false,
                        true,
                        0.7f,
                        false,
                        1.0f,
                    ),
                    SurfaceVectorPrim.RectPrim(16.0f, 16.0f, 16.0f, 16.0f, true, false, 1.0f, 0.25f),
                    SurfaceVectorPrim.RectPrim(48.0f, 48.0f, 16.0f, 16.0f, true, false, 1.0f, 0.25f),
                ),
            "orbital-bearings" to
                listOf(
                    SurfaceVectorPrim.PathPrim(
                        "M0 16H64M0 48H64M16 0V16M48 48V64M0 32H10L22 20H42L54 32H64",
                        false,
                        true,
                        1.4f,
                        false,
                        1.0f,
                    ),
                    SurfaceVectorPrim.PathPrim("M20 36L44 28M20 28L44 36", false, true, 1.0f, false, 0.45f),
                ),
            "temple-masonry" to
                listOf(
                    SurfaceVectorPrim.PathPrim(
                        "M0 0H64V64H0Z M0 16H64M0 48H64M16 0V16M48 0V16M32 16V48M16 48V64M48 48V64",
                        false,
                        true,
                        1.0f,
                        false,
                        1.0f,
                    ),
                    SurfaceVectorPrim.PathPrim(
                        "M16 24L24 32L16 40L8 32Z M48 24L56 32L48 40L40 32Z",
                        false,
                        true,
                        1.4f,
                        false,
                        1.0f,
                    ),
                ),
            "velocity-lanes" to
                listOf(
                    SurfaceVectorPrim.PathPrim(
                        "M-16 16L16 0M0 32L64 0M0 48L64 16M0 64L64 32M48 64L80 48",
                        false,
                        true,
                        3.0f,
                        false,
                        1.0f,
                    ),
                    SurfaceVectorPrim.PathPrim("M0 8H16M48 56H64", false, true, 1.0f, false, 1.0f),
                ),
            "sentinel-panels" to
                listOf(
                    SurfaceVectorPrim.PathPrim(
                        "M0 8H18L26 16V48L18 56H0M64 8H46L38 16V48L46 56H64M26 16H38M26 48H38M0 " +
                            "32H26M38 32H64",
                        false, true, 1.6f, false, 1.0f,
                    ),
                ),
            "crystal-filigree" to
                listOf(
                    SurfaceVectorPrim.PathPrim(
                        "M0 0L32 16L64 0M0 32L32 16L64 32L32 48L0 32M0 64L32 48L64 64M32 16V48",
                        false,
                        true,
                        1.2f,
                        false,
                        1.0f,
                    ),
                    SurfaceVectorPrim.CirclePrim(32.0f, 32.0f, 5.0f, false, true, 1.0f, 1.0f),
                ),
            "grid-and-apex" to
                listOf(
                    SurfaceVectorPrim.PathPrim(
                        "M0 0H16V16H32V0H48V16H64M0 32H16V48H32V32H48V48H64",
                        false,
                        true,
                        5.0f,
                        false,
                        1.0f,
                    ),
                    SurfaceVectorPrim.PathPrim("M0 24H64M0 60H64", false, true, 1.0f, false, 1.0f),
                ),
        ) + ProductionRecipes.patterns.associate { it.first to it.third }

    val engravings: Map<String, List<SurfaceVectorPrim>> =
        mapOf(
            "energy-node" to
                listOf(
                    SurfaceVectorPrim.PathPrim("M34 5L15 35H30L25 59L49 27H34Z", false, true, 3.0f, true, 1.0f),
                ),
            "sonar-shell" to
                listOf(
                    SurfaceVectorPrim.CirclePrim(32.0f, 32.0f, 25.0f, false, true, 2.0f, 1.0f),
                    SurfaceVectorPrim.PathPrim(
                        "M14 40Q23 19 32 40T50 40M18 29Q25 12 32 29T46 29",
                        false,
                        true,
                        2.5f,
                        false,
                        1.0f,
                    ),
                ),
            "forge-channel" to
                listOf(
                    SurfaceVectorPrim.PathPrim(
                        "M8 48H22L32 18L42 48H56M16 55H48M25 12H39",
                        false,
                        true,
                        3.0f,
                        true,
                        1.0f,
                    ),
                ),
            "crystal-speed" to
                listOf(
                    SurfaceVectorPrim.PathPrim(
                        "M32 5L47 24L42 48L32 59L22 48L17 24Z M17 24H47M32 5V59M4 19H13M3 32H11M51 " +
                            "45H60",
                        false, true, 2.5f, false, 1.0f,
                    ),
                ),
            "pixel-cartridge" to
                listOf(
                    SurfaceVectorPrim.PathPrim(
                        "M12 8H44L52 16V56H12Z M20 14H38V28H20Z M20 40H44V49H20Z",
                        false,
                        true,
                        3.0f,
                        false,
                        1.0f,
                    ),
                ),
            "vanguard-beacon" to
                listOf(
                    SurfaceVectorPrim.EllipsePrim(
                        32.0f,
                        32.0f,
                        28.0f,
                        14.0f,
                        false,
                        true,
                        3.0f,
                        1.0f,
                        SurfaceRotate(-32.0f, 32.0f, 32.0f),
                    ),
                    SurfaceVectorPrim.PathPrim(
                        "M32 12L46 36L32 51L18 36Z M32 24V42",
                        false,
                        true,
                        2.5f,
                        false,
                        1.0f,
                    ),
                ),
            "relic-compass" to
                listOf(
                    SurfaceVectorPrim.PathPrim(
                        "M32 4L39 25L60 32L39 39L32 60L25 39L4 32L25 25Z M32 18V46M18 32H46",
                        false,
                        true,
                        2.5f,
                        false,
                        1.0f,
                    ),
                    SurfaceVectorPrim.CirclePrim(32.0f, 32.0f, 13.0f, false, true, 1.5f, 1.0f),
                ),
            "velocity-sweep" to
                listOf(
                    SurfaceVectorPrim.PathPrim(
                        "M5 18H32L56 32L32 46H5L24 32Z M4 26H18M4 38H18",
                        false,
                        true,
                        3.0f,
                        true,
                        1.0f,
                    ),
                ),
            "fusion-core" to
                listOf(
                    SurfaceVectorPrim.PathPrim(
                        "M20 6H44L57 19V45L44 58H20L7 45V19Z M20 23L32 16L44 23V41L32 48L20 41Z",
                        false,
                        true,
                        2.5f,
                        false,
                        1.0f,
                    ),
                    SurfaceVectorPrim.CirclePrim(32.0f, 32.0f, 5.0f, true, false, 1.0f, 1.0f),
                ),
            "eternity-prism" to
                listOf(
                    SurfaceVectorPrim.PathPrim(
                        "M32 3L49 23L43 46L32 61L21 46L15 23Z M15 23H49M21 46H43M32 3V61",
                        false,
                        true,
                        2.0f,
                        false,
                        1.0f,
                    ),
                    SurfaceVectorPrim.PathPrim(
                        "M4 10Q14 4 14 16M60 54Q50 60 50 48",
                        false,
                        true,
                        1.8f,
                        false,
                        1.0f,
                    ),
                ),
            "apex-track" to
                listOf(
                    SurfaceVectorPrim.PathPrim(
                        "M11 12H43Q57 12 57 25V43Q57 52 45 52H19Q7 52 7 40V31Q7 24 17 24H36Q45 24 45 " +
                            "32V39H24",
                        false, true, 3.0f, true, 1.0f,
                    ),
                    SurfaceVectorPrim.PathPrim("M10 7V18M15 7V18", false, true, 2.0f, false, 1.0f),
                ),
        ) + ProductionRecipes.stamps.associate { it.first to it.third }
}
