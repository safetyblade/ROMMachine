package com.swordfish.lemuroid.app.mobile.feature.shelf

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckSurfaceVectors.drawTile64
import kotlin.math.ceil
import kotlin.math.sqrt

/**
 * Original CARTDECK surface art. Pattern cells and stamps never claim a
 * viewport or a touch target; callers supply their measured exclusion zones.
 * Shared by handheld portrait/landscape, tablet and the library/navigation.
 */
object CartdeckSurfaceDesign {
    const val PATTERN_NONE = "none"
    const val PATTERN_TACTICAL_GRID = "tactical-grid"
    const val PATTERN_CAMO = "camo"
    const val PATTERN_DIAGONAL = "diagonal"
    const val PATTERN_PIXEL = "pixel"
    const val PATTERN_ARCANA = "arcana-card"
    const val PATTERN_CONTOUR = "forge-contour"
    const val PATTERN_ENERGY_TRACES = "energy-traces"
    const val PATTERN_OCEAN_CURRENTS = "ocean-currents"
    const val PATTERN_HEAT_WEAVE = "heat-weave"
    const val PATTERN_ICE_FACETS = "ice-facets"
    const val PATTERN_PIXEL_GRID = "pixel-grid"
    const val PATTERN_ORBITAL_BEARINGS = "orbital-bearings"
    const val PATTERN_TEMPLE_MASONRY = "temple-masonry"
    const val PATTERN_VELOCITY_LANES = "velocity-lanes"
    const val PATTERN_SENTINEL_PANELS = "sentinel-panels"
    const val PATTERN_CRYSTAL_FILIGREE = "crystal-filigree"
    const val PATTERN_GRID_AND_APEX = "grid-and-apex"

    const val STAMP_NONE = "none"
    const val STAMP_CHEVRON = "c-chevron"
    const val STAMP_SMILEY = "smiley"
    const val STAMP_SIGNAL = "signal"
    const val STAMP_ARCANA = "arcana-diamond"
    const val STAMP_SUMMIT = "forge-summit"
    const val STAMP_ENERGY_NODE = "energy-node"
    const val STAMP_SONAR_SHELL = "sonar-shell"
    const val STAMP_FORGE_CHANNEL = "forge-channel"
    const val STAMP_CRYSTAL_SPEED = "crystal-speed"
    const val STAMP_PIXEL_CARTRIDGE = "pixel-cartridge"
    const val STAMP_VANGUARD_BEACON = "vanguard-beacon"
    const val STAMP_RELIC_COMPASS = "relic-compass"
    const val STAMP_VELOCITY_SWEEP = "velocity-sweep"
    const val STAMP_FUSION_CORE = "fusion-core"
    const val STAMP_ETERNITY_PRISM = "eternity-prism"
    const val STAMP_APEX_TRACK = "apex-track"

    const val FINISH_NONE = "none"

    val patterns =
        linkedMapOf(
            PATTERN_NONE to "No pattern",
            PATTERN_TACTICAL_GRID to "Tactical grid",
            PATTERN_CAMO to "Camo",
            PATTERN_DIAGONAL to "Diagonal hatching",
            PATTERN_PIXEL to "Pixel relief",
            PATTERN_ARCANA to "Arcana engraving",
            PATTERN_CONTOUR to "Expedition contours",
            PATTERN_ENERGY_TRACES to "Energy traces",
            PATTERN_OCEAN_CURRENTS to "Ocean currents",
            PATTERN_HEAT_WEAVE to "Heat weave",
            PATTERN_ICE_FACETS to "Ice facets",
            PATTERN_PIXEL_GRID to "Pixel grid",
            PATTERN_ORBITAL_BEARINGS to "Orbital bearings",
            PATTERN_TEMPLE_MASONRY to "Temple masonry",
            PATTERN_VELOCITY_LANES to "Velocity lanes",
            PATTERN_SENTINEL_PANELS to "Sentinel panels",
            PATTERN_CRYSTAL_FILIGREE to "Crystal filigree",
            PATTERN_GRID_AND_APEX to "Grid & apex",
        ).apply { ProductionRecipes.patterns.forEach { put(it.first, it.second) } }

    val stamps =
        linkedMapOf(
            STAMP_NONE to "No stamp",
            STAMP_CHEVRON to "CARTDECK chevron",
            STAMP_SMILEY to "Smiley",
            STAMP_SIGNAL to "Signal",
            STAMP_ARCANA to "Arcana card",
            STAMP_SUMMIT to "Summit crest",
            STAMP_ENERGY_NODE to "Energy node",
            STAMP_SONAR_SHELL to "Sonar shell",
            STAMP_FORGE_CHANNEL to "Forge channel",
            STAMP_CRYSTAL_SPEED to "Crystal speed",
            STAMP_PIXEL_CARTRIDGE to "Pixel cartridge",
            STAMP_VANGUARD_BEACON to "Vanguard beacon",
            STAMP_RELIC_COMPASS to "Relic compass",
            STAMP_VELOCITY_SWEEP to "Velocity sweep",
            STAMP_FUSION_CORE to "Fusion core",
            STAMP_ETERNITY_PRISM to "Eternity prism",
            STAMP_APEX_TRACK to "Apex track",
        ).apply { ProductionRecipes.stamps.forEach { put(it.first, it.second) } }

    val finishes: LinkedHashMap<String, String> =
        linkedMapOf(FINISH_NONE to "Standard matte").apply {
            CartdeckApprovedCatalogue.materialFinishes.forEach { (id, finish) ->
                put(id, finish.title)
            }
        }

    fun validPattern(value: String): Boolean = value in patterns

    fun validStamp(value: String): Boolean = value in stamps

    fun validFinish(value: String): Boolean = value in finishes

    /**
     * Geometric safety invariant: every painted tile remains completely inside
     * the residual frame and outside the expanded video, control and brand rects.
     */
    fun safeTiles(
        frame: Rect,
        exclusions: List<Rect>,
        requestedStep: Float,
        clearance: Float,
    ): List<Rect> {
        if (frame.width <= 0f || frame.height <= 0f || requestedStep <= 0f) return emptyList()
        // At most ~420 bounded tile tests, including tablet and TV windows.
        val step = maxOf(requestedStep, sqrt(frame.width * frame.height / 420f))
        val columns = ceil(frame.width / step).toInt().coerceAtMost(80)
        val rows = ceil(frame.height / step).toInt().coerceAtMost(80)
        val blocked = exclusions.map { expanded(it, clearance) }
        val cells = ArrayList<Rect>(minOf(420, columns * rows))
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                val left = frame.left + column * step
                val top = frame.top + row * step
                val cell =
                    Rect(
                        left,
                        top,
                        minOf(left + step, frame.right),
                        minOf(top + step, frame.bottom),
                    )
                if (cell.width < step * 0.55f || cell.height < step * 0.55f) continue
                if (blocked.none { intersects(it, cell) }) cells.add(cell)
                if (cells.size >= 420) return cells
            }
        }
        return cells
    }

    fun stampSeat(
        frame: Rect,
        exclusions: List<Rect>,
        requestedSize: Float,
        clearance: Float,
    ): Rect? {
        if (frame.width <= 0f || frame.height <= 0f) return null
        val side = minOf(requestedSize, frame.width * 0.18f, frame.height * 0.22f)
        if (side < 18f) return null
        val inset = maxOf(5f, clearance)
        val candidates =
            listOf(
                Offset(frame.right - side - inset, frame.bottom - side - inset),
                Offset(frame.left + inset, frame.bottom - side - inset),
                Offset(frame.right - side - inset, frame.top + inset),
                Offset(frame.left + inset, frame.top + inset),
                Offset(frame.left + inset, frame.center.y - side / 2f),
                Offset(frame.right - side - inset, frame.center.y - side / 2f),
            )
        val blocked = exclusions.map { expanded(it, clearance) }
        return candidates
            .map { Rect(it.x, it.y, it.x + side, it.y + side) }
            .firstOrNull { candidate ->
                candidate.left >= frame.left && candidate.right <= frame.right &&
                    candidate.top >= frame.top && candidate.bottom <= frame.bottom &&
                    blocked.none { intersects(it, candidate) }
            }
    }

    private fun expanded(
        rect: Rect,
        by: Float,
    ): Rect = Rect(rect.left - by, rect.top - by, rect.right + by, rect.bottom + by)

    private fun intersects(
        one: Rect,
        two: Rect,
    ): Boolean = one.left < two.right && one.right > two.left && one.top < two.bottom && one.bottom > two.top
}

/** Static material gradient finish clipped to [frame]; disabled when high contrast is enabled. */
internal fun DrawScope.drawCartdeckMaterialFinish(
    finishId: String,
    frame: Rect,
    exclusions: List<Rect> = emptyList(),
    textureTint: Color = Color.White,
    highContrast: Boolean = false,
    skipTexture: Boolean = false,
) {
    if (highContrast || finishId == CartdeckSurfaceDesign.FINISH_NONE) return
    val finish = CartdeckApprovedCatalogue.materialFinishes[finishId] ?: return
    if (frame.width <= 0f || frame.height <= 0f || finish.stops.size < 2) return
    val colorStops =
        finish.stops.map { stop ->
            stop.position to Color(stop.argb).copy(alpha = stop.alpha)
        }.toTypedArray()
    val angle = finish.angle?.let { Math.toRadians(it.toDouble()) }
    val axis = angle?.let { Offset(kotlin.math.cos(it).toFloat(), kotlin.math.sin(it).toFloat()) }
    val reach = axis?.let { it * ((frame.width * kotlin.math.abs(it.x) + frame.height * kotlin.math.abs(it.y)) / 2f) }
    clipRect(frame.left, frame.top, frame.right, frame.bottom) {
        drawRect(
            brush =
                Brush.linearGradient(
                    colorStops = colorStops,
                    start = reach?.let { frame.center - it } ?: Offset(frame.left, frame.top),
                    end = reach?.let { frame.center + it } ?: Offset(frame.right, frame.bottom),
                ),
            topLeft = frame.topLeft,
            size = frame.size,
        )
        val texId = finish.texturePatternId
        if (!skipTexture && texId != null && finish.textureOpacity > 0f) {
            val prims = CartdeckSurfaceVectors.patterns[texId]
            if (prims != null) {
                val tiles = CartdeckSurfaceDesign.safeTiles(frame, exclusions, 48f, 2f)
                val tint = textureTint.copy(alpha = finish.textureOpacity)
                tiles.forEach { tile -> drawTile64(prims, tile, tint) }
            }
        }
    }
}

/** Static, GPU-backed cosmetic drawing only; no gesture modifiers or emulator rendering. */
internal fun DrawScope.drawCartdeckSurfaceDesign(
    patternId: String,
    stampId: String,
    frame: Rect,
    exclusions: List<Rect>,
    lineColour: Color,
    stampColour: Color,
    cellSize: Float,
    clearance: Float,
    stampSeatOverride: Rect? = null,
    finishId: String = CartdeckSurfaceDesign.FINISH_NONE,
    patternTint: Color? = null,
    sealTint: Color? = null,
    repeatLimit: Float = Float.POSITIVE_INFINITY,
) {
    val patternColour = patternTint ?: lineColour
    val sealColour = sealTint ?: stampColour
    val recipe = OverlayRecipe.patterns[patternId]
    val mark = OverlayRecipe.seals[stampId]
    if (finishId != CartdeckSurfaceDesign.FINISH_NONE) {
        drawCartdeckMaterialFinish(
            finishId = finishId,
            frame = frame,
            exclusions = exclusions,
            textureTint = patternColour,
            skipTexture = recipe != null && recipe.finish == finishId,
            highContrast = false,
        )
    }
    if (patternId != CartdeckSurfaceDesign.PATTERN_NONE) {
        val approvedVectorPattern = CartdeckSurfaceVectors.patterns[patternId]
        // Artwork repeat is authored for physical hardware. Miniatures need the same
        // relative density, otherwise every tile crosses a protected control or screen.
        val repeat =
            recipe?.let {
                minOf(it.repeatDp.dp.toPx(), frame.width / 5f, frame.height / 5f).coerceAtMost(repeatLimit)
            } ?: cellSize
        CartdeckSurfaceDesign.safeTiles(frame, exclusions, repeat, clearance).forEach { tile ->
            if (approvedVectorPattern != null) {
                val tint =
                    recipe?.let {
                        val authored = if (lineColour.luminance() > 0.5f) it.secondary else it.ink
                        (patternTint ?: Color(authored)).copy(alpha = it.opacity)
                    } ?: patternColour.copy(alpha = 0.16f)
                drawTile64(approvedVectorPattern, tile, tint)
            } else {
                val cx = tile.center.x
                val cy = tile.center.y
                val stroke = maxOf(1f, tile.width * 0.035f)
                when (patternId) {
                    CartdeckSurfaceDesign.PATTERN_TACTICAL_GRID -> {
                        val colour = patternColour.copy(alpha = 0.19f)
                        drawLine(colour, Offset(tile.left, cy), Offset(tile.right, cy), stroke)
                        drawLine(colour, Offset(cx, tile.top), Offset(cx, tile.bottom), stroke)
                        drawCircle(colour, radius = stroke * 1.5f, center = tile.center)
                    }
                    CartdeckSurfaceDesign.PATTERN_DIAGONAL -> {
                        drawLine(
                            patternColour.copy(alpha = 0.22f),
                            Offset(tile.left + tile.width * 0.12f, tile.bottom - tile.height * 0.1f),
                            Offset(tile.right - tile.width * 0.12f, tile.top + tile.height * 0.1f),
                            strokeWidth = stroke * 1.7f,
                        )
                    }
                    CartdeckSurfaceDesign.PATTERN_CAMO -> {
                        val silhouette =
                            Path().apply {
                                moveTo(tile.left + tile.width * 0.12f, cy)
                                lineTo(cx - tile.width * 0.1f, tile.top + tile.height * 0.15f)
                                lineTo(tile.right - tile.width * 0.1f, tile.top + tile.height * 0.3f)
                                lineTo(tile.right - tile.width * 0.24f, tile.bottom - tile.height * 0.1f)
                                lineTo(tile.left + tile.width * 0.25f, tile.bottom - tile.height * 0.19f)
                                close()
                            }
                        drawPath(silhouette, patternColour.copy(alpha = 0.14f))
                    }
                    CartdeckSurfaceDesign.PATTERN_ARCANA -> {
                        val diamond =
                            Path().apply {
                                moveTo(cx, tile.top + tile.height * 0.14f)
                                lineTo(tile.right - tile.width * 0.22f, cy)
                                lineTo(cx, tile.bottom - tile.height * 0.14f)
                                lineTo(tile.left + tile.width * 0.22f, cy)
                                close()
                            }
                        drawPath(diamond, patternColour.copy(alpha = 0.22f), style = Stroke(stroke))
                        drawCircle(patternColour.copy(alpha = 0.2f), stroke * 1.5f, tile.center)
                    }
                    CartdeckSurfaceDesign.PATTERN_CONTOUR -> {
                        repeat(3) { index ->
                            val y = tile.top + tile.height * (0.2f + index * 0.28f)
                            val contour =
                                Path().apply {
                                    moveTo(tile.left + tile.width * 0.08f, y)
                                    quadraticBezierTo(cx, y - tile.height * 0.15f, tile.right - tile.width * 0.08f, y)
                                }
                            drawPath(contour, patternColour.copy(alpha = 0.18f), style = Stroke(stroke))
                        }
                    }
                    CartdeckSurfaceDesign.PATTERN_PIXEL -> {
                        drawRect(
                            patternColour.copy(alpha = 0.22f),
                            topLeft = Offset(tile.left + tile.width * 0.2f, tile.top + tile.height * 0.22f),
                            size = androidx.compose.ui.geometry.Size(tile.width * 0.33f, tile.height * 0.33f),
                        )
                    }
                }
            }
        }
    }

    if (stampId == CartdeckSurfaceDesign.STAMP_NONE) return
    val stamp =
        stampSeatOverride
            ?: CartdeckSurfaceDesign.stampSeat(
                frame = frame,
                exclusions = exclusions,
                requestedSize = cellSize * 2.1f,
                clearance = clearance,
            )
            ?: return
    val approvedVectorStamp = CartdeckSurfaceVectors.engravings[stampId]
    if (approvedVectorStamp != null) {
        drawTile64(
            approvedVectorStamp,
            stamp,
            mark?.let {
                (sealTint ?: Color(it.engraving)).copy(alpha = it.stampOpacity)
            } ?: sealColour.copy(alpha = 0.55f),
        )
        return
    }
    val center = stamp.center
    val radius = minOf(stamp.width, stamp.height) * 0.38f
    val ink = sealColour.copy(alpha = 0.72f)
    val stroke = maxOf(1f, radius * 0.12f)
    when (stampId) {
        CartdeckSurfaceDesign.STAMP_CHEVRON -> {
            val logo =
                Path().apply {
                    moveTo(center.x + radius * 0.6f, center.y - radius * 0.8f)
                    lineTo(center.x - radius * 0.5f, center.y - radius * 0.8f)
                    lineTo(center.x - radius, center.y)
                    lineTo(center.x - radius * 0.5f, center.y + radius * 0.8f)
                    lineTo(center.x + radius * 0.6f, center.y + radius * 0.8f)
                }
            drawPath(logo, ink, style = Stroke(width = stroke * 1.4f))
            drawLine(
                ink,
                Offset(center.x + radius * 0.2f, center.y),
                Offset(center.x + radius, center.y),
                strokeWidth = stroke,
            )
        }
        CartdeckSurfaceDesign.STAMP_SMILEY -> {
            drawCircle(ink, radius = radius, center = center, style = Stroke(width = stroke))
            drawCircle(ink, radius = stroke, center = Offset(center.x - radius * 0.35f, center.y - radius * 0.2f))
            drawCircle(ink, radius = stroke, center = Offset(center.x + radius * 0.35f, center.y - radius * 0.2f))
            drawLine(
                ink,
                Offset(center.x - radius * 0.35f, center.y + radius * 0.3f),
                Offset(center.x + radius * 0.35f, center.y + radius * 0.3f),
                strokeWidth = stroke,
            )
        }
        CartdeckSurfaceDesign.STAMP_ARCANA -> {
            val card =
                Path().apply {
                    moveTo(center.x - radius * 0.65f, center.y - radius)
                    lineTo(center.x + radius * 0.65f, center.y - radius)
                    lineTo(center.x + radius * 0.65f, center.y + radius)
                    lineTo(center.x - radius * 0.65f, center.y + radius)
                    close()
                    moveTo(center.x, center.y - radius * 0.65f)
                    lineTo(center.x + radius * 0.4f, center.y)
                    lineTo(center.x, center.y + radius * 0.65f)
                    lineTo(center.x - radius * 0.4f, center.y)
                    close()
                }
            drawPath(card, ink, style = Stroke(stroke))
        }
        CartdeckSurfaceDesign.STAMP_SUMMIT -> {
            val crest =
                Path().apply {
                    moveTo(center.x, center.y - radius)
                    lineTo(center.x + radius, center.y - radius * 0.55f)
                    lineTo(center.x + radius * 0.8f, center.y + radius * 0.4f)
                    lineTo(center.x, center.y + radius)
                    lineTo(center.x - radius * 0.8f, center.y + radius * 0.4f)
                    lineTo(center.x - radius, center.y - radius * 0.55f)
                    close()
                    moveTo(center.x - radius * 0.65f, center.y + radius * 0.3f)
                    lineTo(center.x, center.y - radius * 0.48f)
                    lineTo(center.x + radius * 0.65f, center.y + radius * 0.3f)
                }
            drawPath(crest, ink, style = Stroke(stroke))
        }
        CartdeckSurfaceDesign.STAMP_SIGNAL -> {
            for (index in 0..2) {
                val x = center.x + (index - 1) * radius * 0.65f
                drawLine(
                    ink,
                    Offset(x, center.y + radius * 0.6f),
                    Offset(x, center.y + radius * (0.25f - index * 0.45f)),
                    strokeWidth = stroke * 1.8f,
                )
            }
        }
    }
}
