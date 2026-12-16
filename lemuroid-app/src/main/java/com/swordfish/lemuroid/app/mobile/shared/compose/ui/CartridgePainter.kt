package com.swordfish.lemuroid.app.mobile.shared.compose.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.vectorResource
import com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfAppearance
import com.swordfish.lemuroid.app.mobile.feature.shelf.readableColor

private data class CartridgeVectorCacheKey(
    val resource: Int,
    val edition: String,
    val appearance: com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance,
    val tokens: CartdeckEditionTokens,
)

private val cartridgeVectorCache: MutableMap<CartridgeVectorCacheKey, ImageVector> =
    object : LinkedHashMap<CartridgeVectorCacheKey, ImageVector>(32, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<CartridgeVectorCacheKey, ImageVector>?,
        ): Boolean = size > 32
    }

/** Retint hardware paths, never the independently loaded cover image. */
@Composable
internal fun cartridgePainter(
    resource: Int,
    edition: String,
): androidx.compose.ui.graphics.painter.Painter {
    val source = ImageVector.vectorResource(resource)
    val appearance = LocalShelfAppearance.current
    val context = LocalContext.current
    val tokens =
        remember(context, edition) {
            context.resolveCartdeckEdition(cartdeckEditionPreset(edition))
        }
    val vector =
        remember(source, resource, edition, appearance, tokens) {
            val cacheKey = CartridgeVectorCacheKey(resource, edition, appearance, tokens)
            synchronized(cartridgeVectorCache) { cartridgeVectorCache[cacheKey] } ?: run {
                fun role(
                    name: String,
                    base: Color,
                ) = appearance.appearanceColour(name, base)
                val chassis = role("chassis", tokens.chassis)
                val accent = role("accent", tokens.accent)
                val edited =
                    appearance.custom.keys.any {
                        it in
                            setOf(
                                "chassis", "secondary", "bezel", "glass", "button",
                                "accent", "onChassis", "onButton", "focus",
                            )
                    }
                val recolourCanonicalMark =
                    resource == com.swordfish.lemuroid.R.drawable.cartdeck_original_cslot_master &&
                        (edition != "original" || edited)
                val built =
                    if (!edited && !recolourCanonicalMark) {
                        source
                    } else {
                        val bezelColor =
                            role(
                                "bezel",
                                if (appearance.custom.containsKey("chassis")) {
                                    lerp(chassis, Color.Black, 0.6f)
                                } else {
                                    tokens.bezel
                                },
                            )
                        val rawSecondary = role("secondary", lerp(chassis, Color.Black, 0.22f))
                        val secondary =
                            if (rawSecondary.luminance() > 0.72f && chassis.luminance() < 0.45f) {
                                lerp(chassis, bezelColor, 0.32f)
                            } else {
                                rawSecondary
                            }
                        val buttonColor = role("button", tokens.button)
                        val safeAccent = readableColor(accent, listOf(chassis), 3.0f)
                        val colors =
                            mapOf(
                                tokens.chassis to chassis,
                                tokens.secondary to secondary,
                                tokens.bezel to bezelColor,
                                tokens.glass to
                                    role(
                                        "glass",
                                        if (appearance.custom.containsKey("chassis")) {
                                            lerp(chassis, Color.Black, 0.8f)
                                        } else {
                                            tokens.glass
                                        },
                                    ),
                                tokens.button to buttonColor,
                                tokens.accent to safeAccent,
                                tokens.onChassis to
                                    readableColor(role("onChassis", tokens.onChassis), listOf(chassis), 4.5f),
                                tokens.onButton to
                                    readableColor(
                                        role("onButton", tokens.onButton),
                                        listOf(buttonColor),
                                        4.5f,
                                    ),
                                tokens.focus to role("focus", tokens.focus),
                                // The unchanged canonical C-slot master is Original teal;
                                // remap only its semantic accent rather than duplicating geometry.
                                Color(0xFF4ED8C4) to safeAccent,
                            )

                        fun tint(brush: androidx.compose.ui.graphics.Brush?) =
                            if (brush is SolidColor) {
                                SolidColor(
                                    colors[brush.value] ?: brush.value,
                                )
                            } else {
                                brush
                            }
                        val builder =
                            ImageVector.Builder(
                                defaultWidth = source.defaultWidth,
                                defaultHeight = source.defaultHeight,
                                viewportWidth = source.viewportWidth,
                                viewportHeight = source.viewportHeight,
                            )

                        fun append(group: VectorGroup) {
                            for (node in group) when (node) {
                                is VectorGroup -> {
                                    builder.addGroup(
                                        name = node.name,
                                        rotate = node.rotation,
                                        pivotX = node.pivotX,
                                        pivotY = node.pivotY,
                                        scaleX = node.scaleX,
                                        scaleY = node.scaleY,
                                        translationX = node.translationX,
                                        translationY = node.translationY,
                                        clipPathData = node.clipPathData,
                                    )
                                    append(node)
                                    builder.clearGroup()
                                }
                                is VectorPath ->
                                    builder.addPath(
                                        pathData = node.pathData, pathFillType = node.pathFillType, name = node.name,
                                        fill =
                                            tint(
                                                node.fill,
                                            ),
                                        fillAlpha = node.fillAlpha,
                                        stroke =
                                            tint(
                                                node.stroke,
                                            ),
                                        strokeAlpha = node.strokeAlpha,
                                        strokeLineWidth = node.strokeLineWidth,
                                        strokeLineCap = node.strokeLineCap,
                                        strokeLineJoin = node.strokeLineJoin,
                                        strokeLineMiter = node.strokeLineMiter,
                                        trimPathStart = node.trimPathStart,
                                        trimPathEnd = node.trimPathEnd,
                                        trimPathOffset = node.trimPathOffset,
                                    )
                            }
                        }
                        append(source.root)
                        builder.build()
                    }
                synchronized(cartridgeVectorCache) { cartridgeVectorCache[cacheKey] = built }
                built
            }
        }
    return rememberVectorPainter(vector)
}
