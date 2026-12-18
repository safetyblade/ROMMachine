package com.swordfish.lemuroid.app.shared.game.vita

/** Pixel allocation shared by Vita's native guest and the CARTDECK touch surfaces. */
internal object VitaViewportGeometry {
    data class Pixels(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width: Int get() = right - left
        val height: Int get() = bottom - top

        fun contains(other: Pixels): Boolean =
            other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom

        fun translate(
            x: Int,
            y: Int,
        ) = Pixels(left + x, top + y, right + x, bottom + y)
    }

    data class Allocation(val aperture: Pixels, val guest: Pixels, val rear: Pixels) {
        // The front contact surface must occupy exactly the native SDL view.
        val front: Pixels get() = guest
    }

    const val REAR_WIDTH_DP = 180f

    fun rearHeightDp(landscape: Boolean) = if (landscape) 40f else 44f

    // Clear the grip nameplate in portrait and the glass trim on every layout.
    fun rearGapDp(
        landscape: Boolean,
        grip: Boolean,
    ) = if (!landscape && grip) 48f else 12f

    data class Contact(val x: Float, val y: Float)

    /**
     * Compose reports its local root; Android margins are relative to the parent's
     * content origin. Convert once, reject stale/outside measurements, then fit
     * the raster without charging the rear controller against the glass. No native overlay coordinates participate.
     */
    fun allocate(
        rootAperture: Pixels,
        rootWindowX: Int,
        rootWindowY: Int,
        parentContentWindowX: Int,
        parentContentWindowY: Int,
        parentContentWidth: Int,
        parentContentHeight: Int,
        density: Float,
        grip: Boolean = false,
    ): Allocation? {
        if (!density.isFinite() || density <= 0f || rootAperture.width <= 0 || rootAperture.height <= 0 ||
            parentContentWidth <= 0 || parentContentHeight <= 0
        ) {
            return null
        }
        val aperture =
            rootAperture.translate(
                rootWindowX - parentContentWindowX,
                rootWindowY - parentContentWindowY,
            )
        if (!Pixels(0, 0, parentContentWidth, parentContentHeight).contains(aperture)) return null
        val landscape = parentContentWidth > parentContentHeight
        val rearHeight = (rearHeightDp(landscape) * density).toInt()
        val rearWidth = minOf((REAR_WIDTH_DP * density).toInt(), aperture.width)
        val rearTop = aperture.bottom + (rearGapDp(landscape, grip) * density).toInt().coerceAtLeast(1)
        if (rearHeight <= 0 || rearWidth <= 0 || rearTop + rearHeight > parentContentHeight) return null
        val available = aperture.height

        // The approved 16:9 deck glass is unchanged. The actual Vita raster is 960x544.
        // Round inward to physical pixels so the renderer retains its native aspect.
        val width = minOf(aperture.width, (available.toLong() * 960 / 544).toInt())
        val height = (width.toLong() * 544 / 960).toInt()
        if (width <= 0 || height <= 0) return null
        val left = aperture.left + (aperture.width - width) / 2
        val top = aperture.top + (available - height) / 2
        val rearLeft = aperture.left + (aperture.width - rearWidth) / 2
        return Allocation(
            aperture,
            Pixels(left, top, left + width, top + height),
            Pixels(rearLeft, rearTop, rearLeft + rearWidth, rearTop + rearHeight),
        )
    }

    /** Local view coordinates only. Drag/release may clamp at the edge; new contacts may not. */
    fun contact(
        x: Float,
        y: Float,
        width: Int,
        height: Int,
        requireInside: Boolean,
    ): Contact? {
        if (!x.isFinite() || !y.isFinite() || width <= 0 || height <= 0) return null
        if (requireInside && (x < 0f || y < 0f || x >= width || y >= height)) return null
        return Contact((x / width).coerceIn(0f, 1f), (y / height).coerceIn(0f, 1f))
    }
}
