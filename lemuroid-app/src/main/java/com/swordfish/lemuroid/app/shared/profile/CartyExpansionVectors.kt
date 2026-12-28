package com.swordfish.lemuroid.app.shared.profile

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.PathParser
import java.util.concurrent.ConcurrentHashMap

/**
 * Native vector layers generated directly from the 56 approved CUSTOM-04B SVG masters.
 * No WebView, no external requests, and cached Compose Path parsing per path string.
 */
internal sealed interface CartyTintRole {
    data object SHELL : CartyTintRole

    data object ACCENT : CartyTintRole

    data object INK : CartyTintRole

    data object LIGHT : CartyTintRole

    data class Literal(val argb: Long) : CartyTintRole
}

internal data class CartyRotate(val degrees: Float, val pivotX: Float, val pivotY: Float)

internal sealed interface CartyVectorPrim {
    val fill: CartyTintRole?
    val stroke: CartyTintRole?
    val strokeWidth: Float
    val opacity: Float
    val clipped: Boolean

    data class PathPrim(
        val d: String,
        override val fill: CartyTintRole?,
        override val stroke: CartyTintRole?,
        override val strokeWidth: Float,
        val roundCap: Boolean,
        val roundJoin: Boolean,
        override val opacity: Float,
        override val clipped: Boolean,
    ) : CartyVectorPrim

    data class CirclePrim(
        val cx: Float,
        val cy: Float,
        val r: Float,
        override val fill: CartyTintRole?,
        override val stroke: CartyTintRole?,
        override val strokeWidth: Float,
        override val opacity: Float,
        override val clipped: Boolean,
    ) : CartyVectorPrim

    data class RectPrim(
        val x: Float,
        val y: Float,
        val w: Float,
        val h: Float,
        val rx: Float,
        override val fill: CartyTintRole?,
        override val stroke: CartyTintRole?,
        override val strokeWidth: Float,
        override val opacity: Float,
        override val clipped: Boolean,
    ) : CartyVectorPrim

    data class EllipsePrim(
        val cx: Float,
        val cy: Float,
        val rx: Float,
        val ry: Float,
        override val fill: CartyTintRole?,
        override val stroke: CartyTintRole?,
        override val strokeWidth: Float,
        override val opacity: Float,
        override val clipped: Boolean,
        val rotate: CartyRotate?,
    ) : CartyVectorPrim
}

internal object CartyExpansionVectors {
    private val pathCache = ConcurrentHashMap<String, Path>()
    private val discClip = Path().apply { addOval(Rect(2f, 2f, 98f, 98f)) }

    private fun parsedPath(d: String): Path = pathCache.getOrPut(d) { PathParser().parsePathString(d).toPath() }

    private fun resolveRole(
        role: CartyTintRole,
        shell: Color,
        accent: Color,
        ink: Color,
        light: Color,
        opacity: Float,
    ): Color {
        val base =
            when (role) {
                CartyTintRole.SHELL -> shell
                CartyTintRole.ACCENT -> accent
                CartyTintRole.INK -> ink
                CartyTintRole.LIGHT -> light
                is CartyTintRole.Literal -> Color(role.argb)
            }
        return if (opacity < 0.999f) base.copy(alpha = base.alpha * opacity) else base
    }

    internal fun DrawScope.drawPrimitives(
        primitives: List<CartyVectorPrim>,
        shell: Color,
        accent: Color,
        ink: Color = Color(0xFF252138),
        light: Color = Color(0xFFE7FFE9),
    ) {
        primitives.forEach { prim ->
            val draw: DrawScope.() -> Unit = {
                val fillCol = prim.fill?.let { resolveRole(it, shell, accent, ink, light, prim.opacity) }
                val strokeCol = prim.stroke?.let { resolveRole(it, shell, accent, ink, light, prim.opacity) }
                when (prim) {
                    is CartyVectorPrim.PathPrim -> {
                        val path = parsedPath(prim.d)
                        if (fillCol != null) drawPath(path, fillCol)
                        if (strokeCol != null) {
                            drawPath(
                                path,
                                strokeCol,
                                style =
                                    Stroke(
                                        width = prim.strokeWidth,
                                        cap = if (prim.roundCap) StrokeCap.Round else StrokeCap.Butt,
                                        join = if (prim.roundJoin) StrokeJoin.Round else StrokeJoin.Miter,
                                    ),
                            )
                        }
                    }
                    is CartyVectorPrim.CirclePrim -> {
                        val c = Offset(prim.cx, prim.cy)
                        if (fillCol != null) drawCircle(fillCol, prim.r, c)
                        if (strokeCol != null) drawCircle(strokeCol, prim.r, c, style = Stroke(prim.strokeWidth))
                    }
                    is CartyVectorPrim.RectPrim -> {
                        val tl = Offset(prim.x, prim.y)
                        val sz = Size(prim.w, prim.h)
                        val cr = CornerRadius(prim.rx, prim.rx)
                        if (fillCol != null) drawRoundRect(fillCol, tl, sz, cr)
                        if (strokeCol != null) {
                            drawRoundRect(strokeCol, tl, sz, cr, style = Stroke(prim.strokeWidth))
                        }
                    }
                    is CartyVectorPrim.EllipsePrim -> {
                        val drawOvalBlock: DrawScope.() -> Unit = {
                            val tl = Offset(prim.cx - prim.rx, prim.cy - prim.ry)
                            val sz = Size(prim.rx * 2f, prim.ry * 2f)
                            if (fillCol != null) drawOval(fillCol, tl, sz)
                            if (strokeCol != null) drawOval(strokeCol, tl, sz, style = Stroke(prim.strokeWidth))
                        }
                        val rot = prim.rotate
                        if (rot != null) {
                            rotate(rot.degrees, Offset(rot.pivotX, rot.pivotY), drawOvalBlock)
                        } else {
                            drawOvalBlock()
                        }
                    }
                }
            }
            if (prim.clipped) {
                clipPath(discClip) { draw() }
            } else {
                draw()
            }
        }
    }

    val bodies: Map<String, List<CartyVectorPrim>> =
        mapOf(
            "RANGER" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M25 49L15 65M75 49L85 65",
                        null,
                        CartyTintRole.ACCENT,
                        7.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M36 76V87M64 76V87",
                        null,
                        CartyTintRole.INK,
                        8.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M25 20L37 14H63L75 20L82 37V74L69 84H31L18 74V37Z",
                        CartyTintRole.SHELL,
                        CartyTintRole.INK,
                        1.8f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M25 25L33 20H67L75 25M23 73L32 79H68L77 73",
                        null,
                        CartyTintRole.ACCENT,
                        3.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.RectPrim(
                        28.0f,
                        28.0f,
                        44.0f,
                        33.0f,
                        9.0f,
                        CartyTintRole.ACCENT,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.RectPrim(
                        30.0f,
                        30.0f,
                        40.0f,
                        29.0f,
                        8.0f,
                        CartyTintRole.INK,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M37 60V70M32 65H42",
                        null,
                        CartyTintRole.INK,
                        3.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.CirclePrim(51.0f, 69.0f, 2.5f, CartyTintRole.LIGHT, null, 1.0f, 1.0f, false),
                ),
            "TITAN" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M25 49L15 65M75 49L85 65",
                        null,
                        CartyTintRole.ACCENT,
                        7.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M36 76V87M64 76V87",
                        null,
                        CartyTintRole.INK,
                        8.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M21 20L30 15H70L79 20L88 34V71L76 85H24L12 71V34Z",
                        CartyTintRole.SHELL,
                        CartyTintRole.INK,
                        1.8f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.RectPrim(
                        15.0f,
                        37.0f,
                        10.0f,
                        33.0f,
                        3.0f,
                        CartyTintRole.ACCENT,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.RectPrim(
                        75.0f,
                        37.0f,
                        10.0f,
                        33.0f,
                        3.0f,
                        CartyTintRole.ACCENT,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M31 21H69M31 78H69",
                        null,
                        CartyTintRole.ACCENT,
                        4.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.RectPrim(
                        28.0f,
                        28.0f,
                        44.0f,
                        33.0f,
                        9.0f,
                        CartyTintRole.ACCENT,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.RectPrim(
                        30.0f,
                        30.0f,
                        40.0f,
                        29.0f,
                        8.0f,
                        CartyTintRole.INK,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M37 60V70M32 65H42",
                        null,
                        CartyTintRole.INK,
                        3.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.CirclePrim(51.0f, 69.0f, 2.5f, CartyTintRole.LIGHT, null, 1.0f, 1.0f, false),
                ),
            "SCOUT" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M25 49L15 65M75 49L85 65",
                        null,
                        CartyTintRole.ACCENT,
                        7.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M36 76V87M64 76V87",
                        null,
                        CartyTintRole.INK,
                        8.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M34 15H66L76 23L80 75L68 83H32L20 75L24 23Z",
                        CartyTintRole.SHELL,
                        CartyTintRole.INK,
                        1.8f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M25 25L32 20M68 20L75 25M25 74L33 79M67 79L75 74",
                        null,
                        CartyTintRole.ACCENT,
                        3.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.RectPrim(
                        28.0f,
                        28.0f,
                        44.0f,
                        33.0f,
                        9.0f,
                        CartyTintRole.ACCENT,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.RectPrim(
                        30.0f,
                        30.0f,
                        40.0f,
                        29.0f,
                        8.0f,
                        CartyTintRole.INK,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M37 60V70M32 65H42",
                        null,
                        CartyTintRole.INK,
                        3.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.CirclePrim(51.0f, 69.0f, 2.5f, CartyTintRole.LIGHT, null, 1.0f, 1.0f, false),
                ),
            "NOVA" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M25 49L15 65M75 49L85 65",
                        null,
                        CartyTintRole.ACCENT,
                        7.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M36 76V87M64 76V87",
                        null,
                        CartyTintRole.INK,
                        8.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M50 12L73 20L84 37L79 70L65 85H35L21 70L16 37L27 20Z",
                        CartyTintRole.SHELL,
                        CartyTintRole.INK,
                        1.8f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M50 17L68 25M50 17L32 25M23 65L36 79M77 65L64 79",
                        null,
                        CartyTintRole.ACCENT,
                        3.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.RectPrim(
                        28.0f,
                        28.0f,
                        44.0f,
                        33.0f,
                        9.0f,
                        CartyTintRole.ACCENT,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.RectPrim(
                        30.0f,
                        30.0f,
                        40.0f,
                        29.0f,
                        8.0f,
                        CartyTintRole.INK,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M37 60V70M32 65H42",
                        null,
                        CartyTintRole.INK,
                        3.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.CirclePrim(51.0f, 69.0f, 2.5f, CartyTintRole.LIGHT, null, 1.0f, 1.0f, false),
                ),
            "RELIC" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M25 49L15 65M75 49L85 65",
                        null,
                        CartyTintRole.ACCENT,
                        7.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M36 76V87M64 76V87",
                        null,
                        CartyTintRole.INK,
                        8.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M26 18H74L82 27V74L73 83H27L18 74V27Z",
                        CartyTintRole.SHELL,
                        CartyTintRole.INK,
                        1.8f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M22 30L29 22H71L78 30M22 72L29 79H71L78 72",
                        null,
                        CartyTintRole.ACCENT,
                        3.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.RectPrim(
                        20.0f,
                        42.0f,
                        6.0f,
                        18.0f,
                        2.0f,
                        CartyTintRole.ACCENT,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.RectPrim(
                        74.0f,
                        42.0f,
                        6.0f,
                        18.0f,
                        2.0f,
                        CartyTintRole.ACCENT,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.RectPrim(
                        28.0f,
                        28.0f,
                        44.0f,
                        33.0f,
                        9.0f,
                        CartyTintRole.ACCENT,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.RectPrim(
                        30.0f,
                        30.0f,
                        40.0f,
                        29.0f,
                        8.0f,
                        CartyTintRole.INK,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M37 60V70M32 65H42",
                        null,
                        CartyTintRole.INK,
                        3.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.CirclePrim(51.0f, 69.0f, 2.5f, CartyTintRole.LIGHT, null, 1.0f, 1.0f, false),
                ),
        ) + Carty06.bodies

    val expressions: Map<String, List<CartyVectorPrim>> =
        mapOf(
            "FOCUSED" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M37 39L45 42M38 45H44",
                        null,
                        CartyTintRole.LIGHT,
                        2.4f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M63 39L55 42M56 45H62",
                        null,
                        CartyTintRole.LIGHT,
                        2.4f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M46 53H54",
                        null,
                        CartyTintRole.LIGHT,
                        2.4f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "PROUD" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M37 44Q41 38 45 44",
                        null,
                        CartyTintRole.LIGHT,
                        2.4f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M55 44Q59 38 63 44",
                        null,
                        CartyTintRole.LIGHT,
                        2.4f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M45 51Q50 57 56 50",
                        null,
                        CartyTintRole.LIGHT,
                        2.4f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "DETERMINED" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M37 38L45 41M39 44V46",
                        null,
                        CartyTintRole.LIGHT,
                        2.4f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M63 38L55 41M61 44V46",
                        null,
                        CartyTintRole.LIGHT,
                        2.4f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M45 53Q50 49 55 53",
                        null,
                        CartyTintRole.LIGHT,
                        2.4f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "MISCHIEVOUS" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M37 42L45 45",
                        null,
                        CartyTintRole.LIGHT,
                        2.4f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M55 44Q59 37 63 44",
                        null,
                        CartyTintRole.LIGHT,
                        2.4f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M44 51Q52 58 57 49",
                        null,
                        CartyTintRole.LIGHT,
                        2.4f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "WONDER" to
                listOf(
                    CartyVectorPrim.CirclePrim(41.0f, 42.0f, 4.0f, null, CartyTintRole.LIGHT, 2.4f, 1.0f, false),
                    CartyVectorPrim.CirclePrim(59.0f, 42.0f, 4.0f, null, CartyTintRole.LIGHT, 2.4f, 1.0f, false),
                    CartyVectorPrim.CirclePrim(50.0f, 52.0f, 3.0f, null, CartyTintRole.LIGHT, 2.4f, 1.0f, false),
                ),
        ) + Carty06.expressions

    val accessories: Map<String, List<CartyVectorPrim>> =
        mapOf(
            "VISOR" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M29 26Q50 15 71 26L67 30H33Z",
                        CartyTintRole.ACCENT,
                        CartyTintRole.INK,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "CROWN" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M32 19L28 7L42 14L50 4L58 14L72 7L68 19Z",
                        CartyTintRole.ACCENT,
                        CartyTintRole.INK,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.CirclePrim(50.0f, 13.0f, 2.0f, CartyTintRole.LIGHT, null, 1.0f, 1.0f, false),
                ),
            "KNIGHT_CREST" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M42 20V9L50 3L58 9V20Z",
                        CartyTintRole.ACCENT,
                        CartyTintRole.INK,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim("M50 6V17", null, CartyTintRole.LIGHT, 2.0f, true, true, 1.0f, false),
                ),
            "ORBIT_RING" to
                listOf(
                    CartyVectorPrim.EllipsePrim(
                        50.0f,
                        49.0f,
                        46.0f,
                        20.0f,
                        null,
                        CartyTintRole.ACCENT,
                        4.0f,
                        1.0f,
                        false,
                        CartyRotate(-24.0f, 50.0f, 49.0f),
                    ),
                    CartyVectorPrim.CirclePrim(89.0f, 29.0f, 4.0f, CartyTintRole.LIGHT, null, 1.0f, 1.0f, false),
                ),
            "RACER_SPOILER" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M15 27V14H85V27M11 14H89",
                        null,
                        CartyTintRole.INK,
                        5.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M11 14H89",
                        null,
                        CartyTintRole.ACCENT,
                        3.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "HEADBAND" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M25 23Q50 19 75 23L75 27Q50 23 25 27Z",
                        CartyTintRole.ACCENT,
                        CartyTintRole.INK,
                        1.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M75 25L88 21L83 32Z",
                        CartyTintRole.ACCENT,
                        CartyTintRole.INK,
                        1.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "TOOL_BELT" to
                listOf(
                    CartyVectorPrim.RectPrim(
                        22.0f,
                        75.0f,
                        56.0f,
                        8.0f,
                        3.0f,
                        CartyTintRole.INK,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.RectPrim(
                        47.0f,
                        75.0f,
                        8.0f,
                        8.0f,
                        1.0f,
                        CartyTintRole.ACCENT,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.RectPrim(
                        25.0f,
                        76.0f,
                        10.0f,
                        11.0f,
                        2.0f,
                        CartyTintRole.ACCENT,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.RectPrim(
                        65.0f,
                        76.0f,
                        9.0f,
                        11.0f,
                        2.0f,
                        CartyTintRole.ACCENT,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                ),
            "CRYSTAL_HALO" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M35 10L43 2L50 10L57 2L65 10L57 18H43Z",
                        CartyTintRole.ACCENT,
                        CartyTintRole.INK,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M43 2L50 15L57 2",
                        null,
                        CartyTintRole.LIGHT,
                        1.5f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "PILOT_GOGGLES" to
                listOf(
                    CartyVectorPrim.RectPrim(
                        30.0f,
                        15.0f,
                        40.0f,
                        10.0f,
                        4.0f,
                        CartyTintRole.INK,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.RectPrim(
                        32.0f,
                        16.0f,
                        16.0f,
                        8.0f,
                        3.0f,
                        CartyTintRole.ACCENT,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.RectPrim(
                        52.0f,
                        16.0f,
                        16.0f,
                        8.0f,
                        3.0f,
                        CartyTintRole.ACCENT,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M36 18L41 18M56 18L61 18",
                        null,
                        CartyTintRole.LIGHT,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "ARCADE_JOYSTICK_PACK" to
                listOf(
                    CartyVectorPrim.RectPrim(
                        9.0f,
                        38.0f,
                        18.0f,
                        32.0f,
                        5.0f,
                        CartyTintRole.ACCENT,
                        CartyTintRole.INK,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim("M18 39V30", null, CartyTintRole.INK, 4.0f, true, true, 1.0f, false),
                    CartyVectorPrim.CirclePrim(18.0f, 28.0f, 5.0f, CartyTintRole.LIGHT, null, 1.0f, 1.0f, false),
                ),
            "TREASURE_KEY" to
                listOf(
                    CartyVectorPrim.CirclePrim(84.0f, 62.0f, 5.0f, CartyTintRole.ACCENT, null, 1.0f, 1.0f, false),
                    CartyVectorPrim.PathPrim(
                        "M84 67V80H90M84 75H89",
                        null,
                        CartyTintRole.ACCENT,
                        3.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "LAUREL" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M25 27Q12 18 17 7M75 27Q88 18 83 7",
                        null,
                        CartyTintRole.ACCENT,
                        3.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M17 13L10 9M19 20L12 17M83 13L90 9M81 20L88 17",
                        null,
                        CartyTintRole.ACCENT,
                        4.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "ENERGY_BAND" to
                listOf(
                    CartyVectorPrim.RectPrim(
                        12.0f,
                        57.0f,
                        11.0f,
                        10.0f,
                        3.0f,
                        CartyTintRole.INK,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.RectPrim(
                        77.0f,
                        57.0f,
                        11.0f,
                        10.0f,
                        3.0f,
                        CartyTintRole.INK,
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M15 60H20M80 60H85",
                        null,
                        CartyTintRole.LIGHT,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
        ) + Carty06.accessories

    val decals: Map<String, List<CartyVectorPrim>> =
        mapOf(
            "CROWN" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M3 19L2 5L8 10L12 2L16 10L22 5L21 19Z",
                        CartyTintRole.LIGHT,
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "SWORD" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M10 13L18 3L22 2L21 6L12 16L16 19L14 21L10 17L5 22L2 19L7 14L4 10L6 8Z",
                        CartyTintRole.LIGHT,
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "SHIELD_CREST" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M3 3H21V12Q20 19 12 23Q4 19 3 12Z",
                        CartyTintRole.LIGHT,
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M12 6V19M7 10H17",
                        null,
                        CartyTintRole.INK,
                        1.8f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "FLAME" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M12 1Q20 7 20 14Q20 22 12 23Q4 22 4 15Q4 10 8 7Q7 15 12 13Q16 10 12 1Z",
                        CartyTintRole.LIGHT,
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "SNOWFLAKE" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M12 2V22M3 7L21 17M3 17L21 7M9 5L12 8L15 5M9 19L12 16L15 19",
                        null,
                        CartyTintRole.LIGHT,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "ORBITAL_RING" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M3 14Q-1 7 12 5Q25 3 21 10Q17 19 7 19Q1 19 3 14Z",
                        null,
                        CartyTintRole.LIGHT,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "PIXEL_SPARK" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M10 1H14V8H23V14H14V23H10V14H1V8H10Z",
                        CartyTintRole.LIGHT,
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "RACING_STRIPE" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M3 20L12 3H17L8 20ZM13 20L22 3H24L16 20Z",
                        CartyTintRole.LIGHT,
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "CRYSTAL" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M12 1L22 8L18 20L12 23L6 20L2 8Z",
                        CartyTintRole.LIGHT,
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M2 8H22M12 1L8 8L12 23L16 8L12 1",
                        null,
                        CartyTintRole.INK,
                        1.8f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "RELIC_SEAL" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M12 1L22 6V18L12 23L2 18V6ZM12 6L7 12L12 18L17 12Z",
                        CartyTintRole.LIGHT,
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M12 6L7 12L12 18L17 12Z",
                        null,
                        CartyTintRole.INK,
                        1.8f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "GEAR" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M9 1H15L16 5L20 4L23 9L20 12L23 15L20 20L16 19L15 23H9L8 19L4 20L1 15L4 " +
                            "12L1 9L4 4L8 5Z",
                        CartyTintRole.LIGHT, null, 2.0f, true, true, 1.0f, false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M12 8A4 4 0 1 0 12 16A4 4 0 1 0 12 8",
                        null,
                        CartyTintRole.INK,
                        1.8f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "MUSIC_NOTE" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M9 3L22 1V16Q22 20 17 20Q12 20 13 17Q14 13 19 14V7L12 8V19Q12 23 7 23Q2 23 " +
                            "3 20Q4 16 9 17Z",
                        CartyTintRole.LIGHT, null, 2.0f, true, true, 1.0f, false,
                    ),
                ),
            "LEAF" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M22 2Q24 20 12 21Q3 23 3 13Q5 4 22 2Z",
                        CartyTintRole.LIGHT,
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim("M4 21L17 8", null, CartyTintRole.INK, 1.8f, true, true, 1.0f, false),
                ),
        ) + Carty06.decals

    val backgrounds: Map<String, List<CartyVectorPrim>> =
        mapOf(
            "FOREST" to
                listOf(
                    CartyVectorPrim.CirclePrim(
                        50.0f,
                        50.0f,
                        48.0f,
                        CartyTintRole.Literal(0xFF1D463BL),
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M3 78L20 35L35 78M65 78L81 26L98 78",
                        CartyTintRole.Literal(0xFF386D50L),
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        true,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M10 82Q50 62 90 82",
                        null,
                        CartyTintRole.Literal(0xFF8EAA69L),
                        3.0f,
                        true,
                        true,
                        1.0f,
                        true,
                    ),
                    CartyVectorPrim.CirclePrim(50.0f, 50.0f, 47.5f, null, CartyTintRole.ACCENT, 1.0f, 1.0f, false),
                ),
            "CIRCUIT_GRID" to
                listOf(
                    CartyVectorPrim.CirclePrim(
                        50.0f,
                        50.0f,
                        48.0f,
                        CartyTintRole.Literal(0xFF252B32L),
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M8 30H24V15M76 15V30H92M8 70H24V85M76 85V70H92",
                        null,
                        CartyTintRole.Literal(0xFFD6B734L),
                        3.0f,
                        true,
                        true,
                        1.0f,
                        true,
                    ),
                    CartyVectorPrim.CirclePrim(
                        24.0f,
                        15.0f,
                        3.0f,
                        CartyTintRole.Literal(0xFFF6DA59L),
                        null,
                        1.0f,
                        1.0f,
                        true,
                    ),
                    CartyVectorPrim.CirclePrim(
                        76.0f,
                        85.0f,
                        3.0f,
                        CartyTintRole.Literal(0xFFF6DA59L),
                        null,
                        1.0f,
                        1.0f,
                        true,
                    ),
                    CartyVectorPrim.CirclePrim(50.0f, 50.0f, 47.5f, null, CartyTintRole.ACCENT, 1.0f, 1.0f, false),
                ),
            "ARENA_LIGHTS" to
                listOf(
                    CartyVectorPrim.CirclePrim(
                        50.0f,
                        50.0f,
                        48.0f,
                        CartyTintRole.Literal(0xFF322344L),
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M11 7L30 75L43 75L21 7ZM89 7L70 75L57 75L79 7Z",
                        CartyTintRole.Literal(0xFF69558CL),
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        true,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M4 80H96",
                        null,
                        CartyTintRole.Literal(0xFFC3A6DBL),
                        2.0f,
                        true,
                        true,
                        1.0f,
                        true,
                    ),
                    CartyVectorPrim.CirclePrim(50.0f, 50.0f, 47.5f, null, CartyTintRole.ACCENT, 1.0f, 1.0f, false),
                ),
            "KINGDOM_HALL" to
                listOf(
                    CartyVectorPrim.CirclePrim(
                        50.0f,
                        50.0f,
                        48.0f,
                        CartyTintRole.Literal(0xFF392E45L),
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M9 81V25L20 12L31 25V81ZM69 81V25L80 12L91 25V81Z",
                        CartyTintRole.Literal(0xFF705963L),
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        true,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M5 85H95",
                        null,
                        CartyTintRole.Literal(0xFFD1AE75L),
                        3.0f,
                        true,
                        true,
                        1.0f,
                        true,
                    ),
                    CartyVectorPrim.CirclePrim(50.0f, 50.0f, 47.5f, null, CartyTintRole.ACCENT, 1.0f, 1.0f, false),
                ),
            "FROST" to
                listOf(
                    CartyVectorPrim.CirclePrim(
                        50.0f,
                        50.0f,
                        48.0f,
                        CartyTintRole.Literal(0xFF29475DL),
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M3 76L21 28L33 76ZM67 76L81 22L97 76Z",
                        CartyTintRole.Literal(0xFF5F9CB6L),
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        true,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M4 83H96",
                        null,
                        CartyTintRole.Literal(0xFFB6EEF5L),
                        3.0f,
                        true,
                        true,
                        1.0f,
                        true,
                    ),
                    CartyVectorPrim.CirclePrim(50.0f, 50.0f, 47.5f, null, CartyTintRole.ACCENT, 1.0f, 1.0f, false),
                ),
            "STARLANE" to
                listOf(
                    CartyVectorPrim.CirclePrim(
                        50.0f,
                        50.0f,
                        48.0f,
                        CartyTintRole.Literal(0xFF172746L),
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M6 63L94 24M10 83L94 44",
                        null,
                        CartyTintRole.Literal(0xFF456BA3L),
                        3.0f,
                        true,
                        true,
                        1.0f,
                        true,
                    ),
                    CartyVectorPrim.CirclePrim(
                        22.0f,
                        18.0f,
                        2.0f,
                        CartyTintRole.Literal(0xFFE6D0A5L),
                        null,
                        1.0f,
                        1.0f,
                        true,
                    ),
                    CartyVectorPrim.CirclePrim(
                        80.0f,
                        73.0f,
                        2.0f,
                        CartyTintRole.Literal(0xFFE6D0A5L),
                        null,
                        1.0f,
                        1.0f,
                        true,
                    ),
                    CartyVectorPrim.CirclePrim(
                        73.0f,
                        14.0f,
                        3.0f,
                        CartyTintRole.Literal(0xFFE6D0A5L),
                        null,
                        1.0f,
                        1.0f,
                        true,
                    ),
                    CartyVectorPrim.CirclePrim(50.0f, 50.0f, 47.5f, null, CartyTintRole.ACCENT, 1.0f, 1.0f, false),
                ),
            "RELIC_SAND" to
                listOf(
                    CartyVectorPrim.CirclePrim(
                        50.0f,
                        50.0f,
                        48.0f,
                        CartyTintRole.Literal(0xFF66503FL),
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M1 78L23 28L45 78ZM59 78L77 36L97 78Z",
                        CartyTintRole.Literal(0xFF9D7854L),
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        true,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M4 84Q50 66 96 84",
                        null,
                        CartyTintRole.Literal(0xFFD5BB83L),
                        3.0f,
                        true,
                        true,
                        1.0f,
                        true,
                    ),
                    CartyVectorPrim.CirclePrim(50.0f, 50.0f, 47.5f, null, CartyTintRole.ACCENT, 1.0f, 1.0f, false),
                ),
            "NEON_TRACK" to
                listOf(
                    CartyVectorPrim.CirclePrim(
                        50.0f,
                        50.0f,
                        48.0f,
                        CartyTintRole.Literal(0xFF23243FL),
                        null,
                        1.0f,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M2 85L28 65H72L98 85M9 92L34 72H66L91 92",
                        null,
                        CartyTintRole.Literal(0xFF5EC8D5L),
                        3.0f,
                        true,
                        true,
                        1.0f,
                        true,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M50 69V78M50 84V94",
                        null,
                        CartyTintRole.Literal(0xFFD888C6L),
                        2.0f,
                        true,
                        true,
                        1.0f,
                        true,
                    ),
                    CartyVectorPrim.CirclePrim(50.0f, 50.0f, 47.5f, null, CartyTintRole.ACCENT, 1.0f, 1.0f, false),
                ),
        )

    val icons: Map<String, List<CartyVectorPrim>> =
        mapOf(
            "KNIGHT" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M5 22V10Q5 2 12 2Q19 2 19 10V22Z",
                        CartyTintRole.LIGHT,
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M6 10H18M12 10V16",
                        null,
                        CartyTintRole.INK,
                        1.8f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "CRYSTAL" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M12 1L22 8L18 20L12 23L6 20L2 8Z",
                        CartyTintRole.LIGHT,
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M2 8H22M12 1L8 8L12 23L16 8L12 1",
                        null,
                        CartyTintRole.INK,
                        1.8f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "GEAR" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M9 1H15L16 5L20 4L23 9L20 12L23 15L20 20L16 19L15 23H9L8 19L4 20L1 15L4 " +
                            "12L1 9L4 4L8 5Z",
                        CartyTintRole.LIGHT, null, 2.0f, true, true, 1.0f, false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M12 8A4 4 0 1 0 12 16A4 4 0 1 0 12 8",
                        null,
                        CartyTintRole.INK,
                        1.8f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "LIGHTNING_CREST" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M13 1L4 13H10L8 23L21 9H14Z",
                        CartyTintRole.LIGHT,
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "FLAG" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M4 23V2H21L17 8L21 14H7V23Z",
                        CartyTintRole.LIGHT,
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "CONTROLLER" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M6 5H18Q21 5 23 15Q24 21 19 20L15 16H9L5 20Q0 21 1 15Q3 5 6 5Z",
                        CartyTintRole.LIGHT,
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M6 8V14M3 11H9M16 9H18M19 13H21",
                        null,
                        CartyTintRole.INK,
                        1.8f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "TREASURE_KEY" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M8 2A6 6 0 1 0 11 13L21 23L23 20L20 17L22 15L19 12L17 14L13 10A6 6 0 0 0 8 " +
                            "2Z",
                        CartyTintRole.LIGHT, null, 2.0f, true, true, 1.0f, false,
                    ),
                ),
            "PLANET" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M12 3A9 9 0 1 0 12 21A9 9 0 1 0 12 3Z",
                        CartyTintRole.LIGHT,
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim("M2 17L22 7", null, CartyTintRole.INK, 1.8f, true, true, 1.0f, false),
                ),
            "RACEWAY" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M7 2H18Q22 2 22 8V15Q22 22 15 22H6Q2 22 2 17V8Q2 2 7 2Z",
                        CartyTintRole.LIGHT,
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                    CartyVectorPrim.PathPrim(
                        "M8 6H16Q18 6 18 9V15Q18 18 14 18H7Q6 18 6 15V9Q6 6 8 6Z",
                        null,
                        CartyTintRole.INK,
                        1.8f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "MUSIC_NOTE" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M9 3L22 1V16Q22 20 17 20Q12 20 13 17Q14 13 19 14V7L12 8V19Q12 23 7 23Q2 23 " +
                            "3 20Q4 16 9 17Z",
                        CartyTintRole.LIGHT, null, 2.0f, true, true, 1.0f, false,
                    ),
                ),
            "FLAME" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M12 1Q20 7 20 14Q20 22 12 23Q4 22 4 15Q4 10 8 7Q7 15 12 13Q16 10 12 1Z",
                        CartyTintRole.LIGHT,
                        null,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
            "SNOWFLAKE" to
                listOf(
                    CartyVectorPrim.PathPrim(
                        "M12 2V22M3 7L21 17M3 17L21 7M9 5L12 8L15 5M9 19L12 16L15 19",
                        null,
                        CartyTintRole.LIGHT,
                        2.0f,
                        true,
                        true,
                        1.0f,
                        false,
                    ),
                ),
        ) + Carty06.icons
}
