package com.swordfish.lemuroid.app.mobile.feature.game

import com.swordfish.lemuroid.lib.library.SystemID
import kotlin.math.roundToInt

/**
 * Standard manufactured 4:3 portrait glass, with the v2101 flexible opening
 * preserved for dual-screen content. The native renderer still contains its
 * actual game pixels within the allocated rectangle.
 */
object CartdeckViewportPolicy {
    const val STANDARD_RATIO = "4:3"

    enum class PortraitMode {
        STANDARD,
        DUAL_SCREEN,
    }

    fun portraitMode(system: SystemID): PortraitMode =
        when (system) {
            SystemID.NDS, SystemID.NINTENDO_3DS -> PortraitMode.DUAL_SCREEN
            else -> PortraitMode.STANDARD
        }

    /**
     * Physical pixel geometry for the manufactured portrait screen aperture.
     * Source game pixels are STILL fitted by the current Libretro renderer;
     * these ratios never instruct that renderer to stretch or crop a frame.
     * Narrow handsets retain 4:3 GB glass when the tall native aperture would
     * compete with the original touch control deck.
     */
    fun portraitApertureRatio(
        system: SystemID,
        availableHeightDp: Float,
        compactSoloPivot: Boolean = false,
    ): String =
        when (system) {
            SystemID.GB, SystemID.GBC ->
                if (!compactSoloPivot && availableHeightDp.isFinite() && availableHeightDp >= 720f) {
                    "10:9"
                } else {
                    STANDARD_RATIO
                }
            SystemID.GBA -> "3:2"
            SystemID.PSP -> "30:17"
            else -> STANDARD_RATIO
        }

    internal fun aspect(ratio: String): Float =
        when (ratio) {
            "30:17" -> 30f / 17f
            "3:2" -> 1.5f
            "10:9" -> 10f / 9f
            "16:9" -> 16f / 9f
            else -> 4f / 3f
        }

    /** Bounds are already inside the controller exclusion and display cutout.
     * Null aspect gives the dual-screen core all the glass for its selected arrangement.
     */
    internal fun portraitPixels(
        width: Int,
        height: Int,
        density: Float,
        aspect: Float?,
        framed: Boolean,
        combined: Boolean = false,
    ): NativeViewportPolicy.SurfacePixels {
        require(width >= 0 && height >= 0 && density.isFinite() && density > 0f)
        require(aspect == null || aspect.isFinite() && aspect > 0f)
        val side =
            when {
                !framed -> 0
                combined || aspect == null -> (3 * density).roundToInt()
                else -> (6 * density).roundToInt()
            }.coerceAtMost(width / 2)
        val top =
            (if (framed && !combined && aspect != null) (8 * density).roundToInt() else side)
                .coerceAtMost(height / 2)
        val availableWidth = width - side * 2
        val availableHeight = height - top * 2
        val w = if (aspect == null) availableWidth else minOf(availableWidth, (availableHeight * aspect).roundToInt())
        val h = if (aspect == null) availableHeight else minOf(availableHeight, (w / aspect).roundToInt())
        val left = (width - w) / 2
        return NativeViewportPolicy.SurfacePixels(left, top, left + w, top + h)
    }

    data class NormalizedRect(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    )

    /**
     * The shell's measured pixel rectangle is the source of truth. A ONE
     * physical-pixel guard fits the whole video into the glass opening rather
     * than clipping a source row; it prevents fractional viewport edges from
     * painting beyond the bezel. Dual-screen input keeps a zero guard.
     */
    fun normalizedAperture(
        parentWidth: Float,
        parentHeight: Float,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        edgeGuardPx: Float = 0f,
    ): NormalizedRect {
        val values = listOf(parentWidth, parentHeight, left, top, right, bottom, edgeGuardPx)
        if (values.any { !it.isFinite() } || parentWidth <= 0f || parentHeight <= 0f ||
            right <= left || bottom <= top
        ) {
            return NormalizedRect(0f, 0f, 1f, 1f)
        }
        val availableGuard = minOf((right - left) / 4f, (bottom - top) / 4f)
        val guard = edgeGuardPx.coerceIn(0f, availableGuard)
        val x1 = ((left + guard) / parentWidth).coerceIn(0f, 1f)
        val y1 = ((top + guard) / parentHeight).coerceIn(0f, 1f)
        val x2 = ((right - guard) / parentWidth).coerceIn(x1, 1f)
        val y2 = ((bottom - guard) / parentHeight).coerceIn(y1, 1f)
        return NormalizedRect(x1, y1, x2, y2)
    }

    /** Fixed square-pixel handheld modes only. Other systems may change geometry at runtime. */
    fun supportsPixelPerfect(system: SystemID): Boolean = system in setOf(SystemID.GB, SystemID.GBC, SystemID.GBA)

    /** Fit whole source pixels inside the measured aperture; otherwise preserve proportional fit. */
    fun integerAperture(
        system: SystemID,
        parentWidth: Float,
        parentHeight: Float,
        bounds: NormalizedRect,
    ): NormalizedRect {
        val source =
            when (system) {
                SystemID.GB, SystemID.GBC -> 160 to 144
                SystemID.GBA -> 240 to 160
                else -> return bounds
            }
        if (!parentWidth.isFinite() || !parentHeight.isFinite() || parentWidth <= 0f || parentHeight <= 0f) {
            return bounds
        }
        val left = kotlin.math.ceil(bounds.left * parentWidth)
        val top = kotlin.math.ceil(bounds.top * parentHeight)
        val right = kotlin.math.floor(bounds.right * parentWidth)
        val bottom = kotlin.math.floor(bounds.bottom * parentHeight)
        val scale = kotlin.math.floor(minOf((right - left) / source.first, (bottom - top) / source.second))
        if (!scale.isFinite() || scale < 1f) return bounds
        val width = source.first * scale
        val height = source.second * scale
        val x = left + kotlin.math.floor((right - left - width) / 2f)
        val y = top + kotlin.math.floor((bottom - top - height) / 2f)
        return NormalizedRect(x / parentWidth, y / parentHeight, (x + width) / parentWidth, (y + height) / parentHeight)
    }

    /** Insets only: preserve source proportions, never crop or enlarge beyond measured glass. */
    fun scaledAperture(
        bounds: NormalizedRect,
        percent: Int?,
        alignment: String?,
    ): NormalizedRect {
        val scale = (percent?.takeIf { it in setOf(75, 90, 100) } ?: 100) / 100f
        if (scale == 1f) return bounds
        val dx = (bounds.right - bounds.left) * (1f - scale)
        val dy = (bounds.bottom - bounds.top) * (1f - scale)
        val topInset =
            when (alignment) {
                "top" -> 0f
                "bottom" -> dy
                else -> dy / 2f
            }
        return NormalizedRect(
            bounds.left + dx / 2f,
            bounds.top + topInset,
            bounds.right - dx / 2f,
            bounds.bottom - (dy - topInset),
        )
    }

    data class FittedSize(val width: Float, val height: Float)

    /** Geometry contract for a standard aperture; never stretches game pixels. */
    fun fitStandard(
        width: Float,
        height: Float,
    ): FittedSize {
        if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) {
            return FittedSize(0f, 0f)
        }
        val fittedWidth = minOf(width, height * (4f / 3f))
        return FittedSize(fittedWidth, fittedWidth * 3f / 4f)
    }
}
