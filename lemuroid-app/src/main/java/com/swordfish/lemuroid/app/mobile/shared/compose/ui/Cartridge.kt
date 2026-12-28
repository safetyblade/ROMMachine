package com.swordfish.lemuroid.app.mobile.shared.compose.ui

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import coil.request.ImageRequest
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.shelf.Adjustment
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckCuratedDesigns
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckDecalLayer
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckLighting
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckSurfaceDesign
import com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfAppearance
import com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfMaterials
import com.swordfish.lemuroid.app.mobile.feature.shelf.MotionStyle
import com.swordfish.lemuroid.app.mobile.feature.shelf.OverlayRecipe
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance
import com.swordfish.lemuroid.app.mobile.feature.shelf.ambientTint
import com.swordfish.lemuroid.app.mobile.feature.shelf.colorContrast
import com.swordfish.lemuroid.app.mobile.feature.shelf.detailInk
import com.swordfish.lemuroid.app.mobile.feature.shelf.drawCartdeckSurfaceDesign
import com.swordfish.lemuroid.app.mobile.feature.shelf.drawNeonRail
import com.swordfish.lemuroid.app.mobile.feature.shelf.livingFinish
import com.swordfish.lemuroid.app.mobile.feature.shelf.railCadence
import com.swordfish.lemuroid.app.mobile.feature.shelf.railMotion
import com.swordfish.lemuroid.app.mobile.feature.shelf.railShine
import com.swordfish.lemuroid.app.mobile.feature.shelf.readableColor
import com.swordfish.lemuroid.app.mobile.feature.shelf.shelfMaterials
import com.swordfish.lemuroid.app.mobile.feature.shelf.studioClock
import com.swordfish.lemuroid.app.mobile.feature.shelf.zone
import com.swordfish.lemuroid.lib.library.db.entity.Game
import java.util.Locale

@Composable
fun CartridgeLibraryTheme(
    appearance: ShelfAppearance = CartdeckCuratedDesigns.defaultAppearance(),
    content: @Composable () -> Unit,
) {
    val effective =
        if (appearance.custom.isEmpty() && appearance.curatedDesignId != null) {
            CartdeckCuratedDesigns.byId(appearance.curatedDesignId)?.let { design ->
                appearance.copy(
                    edition = design.baseEdition,
                    custom = design.colours,
                    patternId = OverlayRecipe.collections[design.id]?.pattern ?: design.patternId,
                    stampId = OverlayRecipe.collections[design.id]?.seal ?: design.stampId,
                    finishId = OverlayRecipe.collections[design.id]?.finish ?: design.finishId,
                )
            } ?: appearance
        } else {
            appearance
        }
    val materials = shelfMaterials(effective)
    val geometry = remember { CartridgeGeometry() }
    androidx.compose.runtime.CompositionLocalProvider(
        LocalShelfAppearance provides effective,
        LocalCartridgeGeometry provides geometry,
        LocalShelfMaterials provides materials,
    ) {
        val highContrast = effective.highContrast
        val appBackground =
            if (highContrast) {
                Color.Black
            } else {
                effective.appearanceColour("appBackground", materials.roomBackdrop)
            }
        val appSurface =
            if (highContrast) {
                Color.Black
            } else {
                effective.appearanceColour("appSurface", materials.shelfBackboard)
            }
        val appSurfaceVariant =
            if (highContrast) {
                Color(0xFF141414)
            } else {
                effective.appearanceColour("appSurfaceVariant", materials.shelfDeck)
            }
        val appOnBackground =
            readableColor(
                if (highContrast) Color.White else effective.appearanceColour("appOnBackground", materials.sectionText),
                listOf(appBackground),
                4.5f,
            )
        val appOnSurface =
            readableColor(
                if (highContrast) Color.White else effective.appearanceColour("appOnSurface", materials.sectionText),
                listOf(appSurface),
                4.5f,
            )
        val appOnSurfaceVariant =
            readableColor(
                appOnSurface,
                listOf(appSurfaceVariant),
                4.5f,
            )
        val appPrimary =
            readableColor(
                if (highContrast) {
                    Color.White
                } else {
                    effective.appearanceColour(
                        "appPrimary",
                        materials.interactionAccent,
                    )
                },
                listOf(appSurface, appBackground),
                4.5f,
            )
        val appOnPrimary =
            readableColor(
                if (highContrast) Color.Black else effective.appearanceColour("appOnPrimary", appBackground),
                listOf(appPrimary),
                4.5f,
            )
        val appOutline =
            if (highContrast) {
                Color.White
            } else {
                effective.appearanceColour("appOutline", materials.sectionDivider)
            }
        val base = if (appBackground.luminance() > 0.5f) lightColorScheme() else darkColorScheme()
        MaterialTheme(
            colorScheme =
                base.copy(
                    primary = appPrimary,
                    onPrimary = appOnPrimary,
                    primaryContainer = appSurfaceVariant,
                    onPrimaryContainer = appOnSurfaceVariant,
                    secondary = appPrimary,
                    onSecondary = appOnPrimary,
                    secondaryContainer = appSurfaceVariant,
                    onSecondaryContainer = appOnSurfaceVariant,
                    tertiary = appPrimary,
                    onTertiary = appOnPrimary,
                    tertiaryContainer = appSurfaceVariant,
                    onTertiaryContainer = appOnSurfaceVariant,
                    background = appBackground,
                    onBackground = appOnBackground,
                    surface = appSurface,
                    onSurface = appOnSurface,
                    surfaceVariant = appSurfaceVariant,
                    onSurfaceVariant = appOnSurfaceVariant,
                    surfaceContainerLowest = appBackground,
                    surfaceContainerLow = appSurface,
                    surfaceContainer = appSurface,
                    surfaceContainerHigh = appSurfaceVariant,
                    surfaceContainerHighest = appSurfaceVariant,
                    surfaceTint = appPrimary,
                    outline = appOutline,
                    outlineVariant = appOutline.copy(alpha = 0.65f),
                ),
            typography = remember(effective.lettering) { ProductType(effective.lettering).theme },
            content = content,
        )
    }
}

fun cartridgeSystemLabel(systemId: String): String =
    when (systemId.lowercase()) {
        "gb" -> "GB"
        "gbc" -> "GBC"
        "gba" -> "GBA"
        "psx" -> "PS1"
        "xbox" -> "Xbox"
        "xbox360" -> "X360"
        "wii" -> "Wii"
        else -> systemId.uppercase()
    }

/** Presentation only: never write a shortened title to the library record. */
fun shelfPresentationTitle(title: String): String =
    title
        .replace(
            Regex("""\s*\((?:USA|Europe|Japan|World|En(?:,[A-Za-z]+)*|Rev[ .][^)]*)\)\s*$""", RegexOption.IGNORE_CASE),
            "",
        )
        .replace(Regex("""\s*\[(?:!|v[0-9.]+)\]\s*$""", RegexOption.IGNORE_CASE), "")
        .trim()
        .ifEmpty { title }

/**
 * Single coordinate authority for canonical front-facing CART geometry (320 × 390 logical units).
 * Every shell chamfer, header brand element, artwork bezel, aperture, and nameplate derives from here.
 */
internal object CartridgeFrontSpec {
    const val WIDTH = 320f
    const val HEIGHT = 390f
    val shellBounds = Rect(6f, 6f, 314f, 384f)
    val topBevel = Rect(48f, 14f, 272f, 32f)
    val headerBar = Rect(26f, 40f, 294f, 78f)
    val markBounds = Rect(36f, 45f, 64f, 73f)
    val wordmarkBounds = Rect(72f, 45f, 244f, 73f)
    val hardwarePip = Rect(254f, 56f, 284f, 62f)
    const val HEADER_DIVIDER_Y = 83f
    val bezelFrame = Rect(26f, 92f, 294f, 298f)
    val artworkAperture = Rect(36f, 102f, 284f, 288f)
    val infoPlate = Rect(26f, 308f, 294f, 370f)
    const val BEZEL_CORNER = 14f
    const val APERTURE_CORNER = 8f
    const val PLATE_CORNER = 10f
}

/**
 * Single coordinate authority for canonical spine-facing CART geometry (94 × 340 logical units).
 */
internal object CartridgeSpineSpec {
    const val WIDTH = 94f
    const val HEIGHT = 340f
    val shellBounds = Rect(4f, 4f, 90f, 336f)
    val innerPanel = Rect(14f, 14f, 80f, 326f)
    val markBounds = Rect(35f, 30f, 59f, 54f)
    const val HEADER_DIVIDER_Y = 65f
    val titleWindow = Rect(20f, 74f, 74f, 256f)
    val consoleBadge = Rect(18f, 266f, 76f, 302f)
    val gripPips = Rect(24f, 312f, 70f, 318f)
    const val WINDOW_CORNER = 7f
    const val BADGE_CORNER = 6f
}

/** Surface-specific contrast-verified palette for universal cartridge rendering across all editions. */
internal data class CartridgeVisualPalette(
    val shellFill: Color,
    val shellBorder: Color,
    val headerBevelFill: Color,
    val detailTrim: Color,
    val brandAccent: Color,
    val hardwareAccentPill: Color,
    val wordmarkInk: Color,
    val bezelFill: Color,
    val bezelBorder: Color,
    val apertureGlass: Color,
    val infoPlateBg: Color,
    val infoPlateBorder: Color,
    val infoPlateTitleInk: Color,
    val consoleBadgeBg: Color,
    val consoleBadgeBorder: Color,
    val consoleBadgeInk: Color,
    val spineInnerPanel: Color,
    val spineMarkTint: Color,
    val spineTitleInk: Color,
    val spineTrimPip: Color,
    val finishSheenAlpha: Float,
    val highContrast: Boolean,
)

internal fun resolveCartridgeVisualPalette(
    appearance: ShelfAppearance,
    editionTokens: CartdeckEditionTokens,
): CartridgeVisualPalette {
    val resolved = resolveCartdeckAppearance(appearance, editionTokens, handheld = false)
    val tokens = resolved.tokens
    val hc = appearance.highContrast
    val shellFill = if (hc) Color.Black else appearance.appearanceColour("cartShell", tokens.chassis)
    val bezelFill = if (hc) Color.Black else appearance.appearanceColour("cartLabelField", tokens.bezel)
    val apertureGlass = if (hc) Color.Black else tokens.glass
    val buttonColor = if (hc) Color.Black else tokens.button
    val accentRaw = if (hc) Color.White else appearance.appearanceColour("cartAccent", tokens.accent)
    val rawDetail =
        if (hc) {
            Color.White
        } else {
            appearance.appearanceColour("cartSpine", appearance.appearanceColour("edgeHighlight", tokens.secondary))
        }
    val shellBorder =
        if (hc) {
            Color.White
        } else if (shellFill.luminance() > 0.48f) {
            lerp(shellFill, Color.Black, 0.34f)
        } else {
            lerp(shellFill, rawDetail, 0.36f)
        }
    val headerBevelFill =
        if (hc) {
            Color(0xFF141414)
        } else if (shellFill.luminance() > 0.55f) {
            lerp(shellFill, Color.Black, 0.14f)
        } else {
            lerp(shellFill, bezelFill, 0.42f)
        }
    val detailTrim =
        if (hc) {
            Color.White
        } else if (colorContrast(rawDetail, shellFill) >= 1.5f) {
            rawDetail
        } else {
            lerp(shellFill, if (shellFill.luminance() > 0.5f) Color.Black else Color.White, 0.45f)
        }
    // Account for subtle material finish sheen on the shell when verifying ink and mark readability.
    val finish =
        com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckApprovedCatalogue.materialFinishes[appearance.finishId]
    val sheenAlpha =
        if (hc || finish == null) {
            0f
        } else {
            finish.stops.firstOrNull()?.alpha?.coerceIn(0f, 0.22f) ?: 0f
        }
    val shellWithSheen =
        if (sheenAlpha > 0f) lerp(shellFill, Color.White, sheenAlpha * 0.5f) else shellFill
    val shellWithShade =
        if (sheenAlpha > 0f) lerp(shellFill, Color.Black, sheenAlpha * 0.35f) else shellFill
    val shellSamples = listOf(shellFill, shellWithSheen, shellWithShade)

    val wordmarkInk =
        readableColor(
            if (hc) Color.White else appearance.appearanceColour("cartTitleText", tokens.onChassis),
            shellSamples,
            4.5f,
        )
    val brandAccent = readableColor(accentRaw, shellSamples, 3.0f)

    // Hardware accent pill surfaces distinct hardware colours (e.g. Velocity/Cobalt red) cleanly on the shell.
    val buttonDistinct = !hc && colorContrast(buttonColor, shellFill) >= 1.75f
    val hardwareAccentPill =
        when {
            hc -> Color.White
            buttonDistinct -> buttonColor
            else -> brandAccent
        }

    val bezelBorder =
        if (hc) {
            Color.White
        } else {
            lerp(bezelFill, detailTrim, 0.30f)
        }

    // Dedicated information plate harmonises with the recessed bezel and guarantees high-contrast lettering.
    val infoPlateBg =
        if (hc) {
            Color.Black
        } else {
            lerp(bezelFill, shellFill, 0.14f)
        }
    val infoPlateBorder =
        if (hc) {
            Color.White
        } else {
            lerp(infoPlateBg, detailTrim, 0.38f)
        }
    val infoPlateTitleInk =
        readableColor(
            if (hc) Color.White else appearance.appearanceColour("cartTitleText", tokens.onChassis),
            listOf(infoPlateBg),
            7.0f,
        )

    // Console badge uses the hardware accent (e.g. red on Velocity/Cobalt) when clearly distinct from the plate.
    val badgeUsesHardwareButton = !hc && colorContrast(buttonColor, infoPlateBg) >= 2.2f
    val consoleBadgeBg =
        when {
            hc -> Color.White
            badgeUsesHardwareButton -> buttonColor
            else -> lerp(infoPlateBg, shellFill, 0.34f)
        }
    val consoleBadgeBorder =
        when {
            hc -> Color.White
            badgeUsesHardwareButton -> lerp(buttonColor, Color.White, 0.24f)
            else -> readableColor(accentRaw, listOf(infoPlateBg), 3.0f).copy(alpha = 0.65f)
        }
    val consoleBadgeInk =
        readableColor(
            if (hc) {
                Color.Black
            } else if (badgeUsesHardwareButton) {
                tokens.onButton
            } else {
                tokens.onChassis
            },
            listOf(consoleBadgeBg),
            4.5f,
        )

    // Spine inner panel stays anchored to shell + bezel (never floods bright white on dark-bezel themes).
    val spineInnerPanel =
        if (hc) {
            Color.Black
        } else {
            appearance.appearanceColour("cartSpine", lerp(shellFill, bezelFill, 0.26f))
        }
    val spineMarkTint = readableColor(accentRaw, listOf(spineInnerPanel), 3.2f)
    val spineTitleInk =
        readableColor(
            if (hc) Color.White else appearance.appearanceColour("cartTitleText", tokens.onChassis),
            listOf(apertureGlass),
            7.0f,
        )
    val spineTrimPip =
        if (hc) {
            Color.White
        } else if (badgeUsesHardwareButton && colorContrast(buttonColor, spineInnerPanel) >= 2.0f) {
            buttonColor
        } else {
            spineMarkTint
        }

    return CartridgeVisualPalette(
        shellFill = shellFill,
        shellBorder = shellBorder,
        headerBevelFill = headerBevelFill,
        detailTrim = appearance.detailInk("cartDetailInk") ?: detailTrim,
        brandAccent = brandAccent,
        hardwareAccentPill = hardwareAccentPill,
        wordmarkInk = wordmarkInk,
        bezelFill = bezelFill,
        bezelBorder = bezelBorder,
        apertureGlass = apertureGlass,
        infoPlateBg = infoPlateBg,
        infoPlateBorder = infoPlateBorder,
        infoPlateTitleInk = infoPlateTitleInk,
        consoleBadgeBg = consoleBadgeBg,
        consoleBadgeBorder = consoleBadgeBorder,
        consoleBadgeInk = consoleBadgeInk,
        spineInnerPanel = spineInnerPanel,
        spineMarkTint = spineMarkTint,
        spineTitleInk = spineTitleInk,
        spineTrimPip = spineTrimPip,
        finishSheenAlpha = sheenAlpha,
        highContrast = hc,
    )
}

@Composable
private fun rememberCartridgePalette(
    appearance: ShelfAppearance,
    edition: String,
): CartridgeVisualPalette {
    val context = LocalContext.current
    val tokens =
        remember(context, edition) {
            context.resolveCartdeckEdition(cartdeckEditionPreset(edition))
        }
    return remember(appearance, tokens) {
        resolveCartridgeVisualPalette(appearance, tokens)
    }
}

/** Actual canonical cartridge graphics shown against shelf materials, with no game artwork. */
@Composable
fun CartdeckAppearancePreview(
    appearance: ShelfAppearance,
    modifier: Modifier = Modifier,
    height: Dp = 152.dp,
    landscape: Boolean = false,
) {
    val materials = shelfMaterials(appearance)
    val motion = railMotion(appearance)
    val style = remember(appearance) { MotionStyle(appearance) }
    val lower = Adjustment.Lower.read(appearance).takeIf { it != 0 } ?: style.rail
    val pulse =
        if (appearance.lighting.active(CartdeckLighting.SHELF_RAIL, appearance.highContrast) &&
            (style.rail != 1 || lower != 1)
        ) {
            studioClock(appearance)
        } else {
            null
        }
    val railHeight = (4 + Adjustment.Rail.read(appearance)).dp
    val palette = rememberCartridgePalette(appearance, appearance.edition)
    val scale = (height.value / 152f).coerceIn(0.45f, 1.55f)
    androidx.compose.runtime.CompositionLocalProvider(LocalShelfAppearance provides appearance) {
        Box(
            modifier =
                modifier.fillMaxWidth().height(height)
                    .clip(RoundedCornerShape(10.dp))
                    .background(materials.shelfBackboard),
        ) {
            if (appearance.lighting.active("ambient", appearance.highContrast)) {
                Canvas(Modifier.fillMaxSize()) {
                    drawRect(
                        Brush.radialGradient(
                            listOf(
                                appearance.lighting.ambientTint(materials.interactionAccent),
                                Color.Transparent,
                            ),
                            radius = size.maxDimension.coerceAtLeast(1f),
                        ),
                    )
                }
            }
            // The miniature shelf is the same original design, not a colour-
            // only placeholder. Patterns stay behind the real cartridge art.
            if (!appearance.highContrast &&
                (
                    appearance.patternId != CartdeckSurfaceDesign.PATTERN_NONE ||
                        appearance.finishId != CartdeckSurfaceDesign.FINISH_NONE
                )
            ) {
                Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = Adjustment.Backdrop.factor(appearance) }) {
                    drawCartdeckSurfaceDesign(
                        patternId = appearance.patternId,
                        stampId = CartdeckSurfaceDesign.STAMP_NONE,
                        frame = Rect(0f, 0f, size.width, size.height),
                        exclusions = emptyList(),
                        lineColour = materials.interactionAccent.copy(alpha = 0.42f),
                        stampColour = materials.edgeHighlight,
                        cellSize = 26.dp.toPx(),
                        clearance = 2.dp.toPx(),
                        finishId = appearance.finishId,
                    )
                }
            }
            if (!appearance.highContrast && appearance.decal != null) {
                CartdeckDecalLayer(
                    decal = appearance.decal,
                    exclusions = emptyList(),
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(Modifier.matchParentSize().livingFinish(appearance, false, 0, 1))
            val showFrontShowcase =
                height >= 180.dp ||
                    appearance.lighting.active("cartridge-edge", appearance.highContrast)
            val spineSystems =
                when {
                    showFrontShowcase && landscape -> listOf("GB", "GBA", "SNES")
                    showFrontShowcase -> listOf("GB", "GBA")
                    landscape -> listOf("GB", "GBA", "SNES", "MD", "PS1")
                    else -> listOf("GB", "GBA", "SNES")
                }
            val spineWidth =
                (
                    if (showFrontShowcase) {
                        28.dp
                    } else if (landscape) {
                        30.dp
                    } else {
                        35.dp
                    }
                ) * scale
            Row(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = railHeight * scale),
                horizontalArrangement = Arrangement.spacedBy((if (landscape) 10.dp else 12.dp) * scale),
                verticalAlignment = Alignment.Bottom,
            ) {
                if (showFrontShowcase) {
                    val frontH = (CartridgeSpineSpec.HEIGHT * (spineWidth.value / CartridgeSpineSpec.WIDTH)).dp
                    val frontW = frontH * (CartridgeFrontSpec.WIDTH / CartridgeFrontSpec.HEIGHT)
                    CartridgeFrontArtwork(
                        title = "Atlas Edition",
                        systemId = "md",
                        artwork = null,
                        modifier = Modifier.size(frontW, frontH).livingFinish(appearance, false, 0),
                        pink = appearance.edition == "pink",
                        cataloguePreview = false,
                        showWordmark = true,
                    )
                }
                spineSystems.forEach { sys ->
                    Box(Modifier.livingFinish(appearance, false, sys.hashCode())) {
                        CartridgeSpineVisual(
                            palette = palette,
                            title = if (showFrontShowcase) "$sys Classic" else null,
                            systemLabel = sys,
                            width = spineWidth,
                        )
                    }
                }
            }
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(railHeight * scale)
                    .background(materials.shelfDeck),
            )
            Canvas(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(9.dp * scale)) {
                val rail = Rect(0f, size.height * 4 / 9, size.width, size.height)
                drawRect(materials.shelfLip, rail.topLeft, rail.size)
                val light = appearance.lighting
                if (light.active(CartdeckLighting.SHELF_RAIL, appearance.highContrast)) {
                    drawNeonRail(rail, Rect(Offset.Zero, size), light, materials.interactionAccent)
                    railShine(rail, motion?.value, light)
                    railCadence(style, lower, pulse, rail, light, materials.interactionAccent, 0)
                }
            }
        }
    }
}

@Composable
private fun CartridgeSpineVisual(
    palette: CartridgeVisualPalette,
    title: String?,
    systemLabel: String,
    width: Dp,
    modifier: Modifier = Modifier,
) {
    val scale = width.value / CartridgeSpineSpec.WIDTH
    val labelSizes = LocalShelfAppearance.current.lettering.sizes
    val labelScale = labelSizes[com.swordfish.lemuroid.app.mobile.feature.shelf.TypeArea.Labels] ?: 100
    val textScale = LocalDensity.current.fontScale.coerceAtLeast(1f) * 100f / labelScale
    Box(
        modifier = modifier.size(width, (CartridgeSpineSpec.HEIGHT * scale).dp),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val u = size.width / CartridgeSpineSpec.WIDTH
            val shellPath =
                Path().apply {
                    moveTo(20f * u, 4f * u)
                    lineTo(74f * u, 4f * u)
                    lineTo(90f * u, 20f * u)
                    lineTo(90f * u, 320f * u)
                    lineTo(74f * u, 336f * u)
                    lineTo(20f * u, 336f * u)
                    lineTo(4f * u, 320f * u)
                    lineTo(4f * u, 20f * u)
                    close()
                }
            drawPath(shellPath, color = palette.shellFill)
            if (palette.finishSheenAlpha > 0f) {
                drawPath(
                    shellPath,
                    brush =
                        Brush.verticalGradient(
                            0f to Color.White.copy(alpha = palette.finishSheenAlpha * 0.7f),
                            0.45f to Color.Transparent,
                            1f to Color.Black.copy(alpha = palette.finishSheenAlpha * 0.6f),
                        ),
                )
            }
            drawPath(
                shellPath,
                color = palette.shellBorder,
                style = Stroke(width = 3.2f * u, join = StrokeJoin.Round),
            )

            // Recessed inner machined body panel
            val innerPath =
                Path().apply {
                    moveTo(22f * u, 14f * u)
                    lineTo(72f * u, 14f * u)
                    lineTo(80f * u, 22f * u)
                    lineTo(80f * u, 318f * u)
                    lineTo(72f * u, 326f * u)
                    lineTo(22f * u, 326f * u)
                    lineTo(14f * u, 318f * u)
                    lineTo(14f * u, 22f * u)
                    close()
                }
            drawPath(innerPath, color = palette.spineInnerPanel)

            // Subtle top highlight edge and machined side notches
            drawLine(
                color = palette.detailTrim.copy(alpha = if (palette.highContrast) 1f else 0.55f),
                start = Offset(26f * u, 19f * u),
                end = Offset(68f * u, 19f * u),
                strokeWidth = 2f * u,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = palette.spineMarkTint.copy(alpha = 0.85f),
                start = Offset(18f * u, 30f * u),
                end = Offset(18f * u, 54f * u),
                strokeWidth = 2.6f * u,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = palette.spineMarkTint.copy(alpha = 0.85f),
                start = Offset(76f * u, 30f * u),
                end = Offset(76f * u, 54f * u),
                strokeWidth = 2.6f * u,
                cap = StrokeCap.Round,
            )
            // Divider below C-slot mark
            drawLine(
                color = palette.detailTrim.copy(alpha = if (palette.highContrast) 0.9f else 0.42f),
                start = Offset(22f * u, CartridgeSpineSpec.HEADER_DIVIDER_Y * u),
                end = Offset(72f * u, CartridgeSpineSpec.HEADER_DIVIDER_Y * u),
                strokeWidth = 1.6f * u,
                cap = StrokeCap.Round,
            )

            // Recessed dark title window
            val tw = CartridgeSpineSpec.titleWindow
            drawRoundRect(
                color = palette.apertureGlass,
                topLeft = Offset(tw.left * u, tw.top * u),
                size = Size(tw.width * u, tw.height * u),
                cornerRadius = CornerRadius(CartridgeSpineSpec.WINDOW_CORNER * u),
            )
            drawRoundRect(
                color = palette.bezelBorder,
                topLeft = Offset(tw.left * u, tw.top * u),
                size = Size(tw.width * u, tw.height * u),
                cornerRadius = CornerRadius(CartridgeSpineSpec.WINDOW_CORNER * u),
                style = Stroke(width = 1.6f * u),
            )

            // Dedicated console identification plate
            val cb = CartridgeSpineSpec.consoleBadge
            drawRoundRect(
                color = palette.consoleBadgeBg,
                topLeft = Offset(cb.left * u, cb.top * u),
                size = Size(cb.width * u, cb.height * u),
                cornerRadius = CornerRadius(CartridgeSpineSpec.BADGE_CORNER * u),
            )
            drawRoundRect(
                color = palette.consoleBadgeBorder,
                topLeft = Offset(cb.left * u, cb.top * u),
                size = Size(cb.width * u, cb.height * u),
                cornerRadius = CornerRadius(CartridgeSpineSpec.BADGE_CORNER * u),
                style = Stroke(width = 1.4f * u),
            )

            // Three aligned bottom grip pips
            val pipY = CartridgeSpineSpec.gripPips.top * u
            val pipH = CartridgeSpineSpec.gripPips.height * u
            listOf(24f, 42f, 60f).forEach { pipX ->
                drawRoundRect(
                    color = palette.spineTrimPip,
                    topLeft = Offset(pipX * u, pipY),
                    size = Size(10f * u, pipH),
                    cornerRadius = CornerRadius(2f * u),
                )
            }
        }

        // C-slot mark strictly inside top brand zone
        Icon(
            painter = painterResource(R.drawable.cartdeck_original_cslot_master),
            contentDescription = null,
            tint = palette.spineMarkTint,
            modifier =
                Modifier
                    .offset(
                        x = (CartridgeSpineSpec.markBounds.left * scale).dp,
                        y = (CartridgeSpineSpec.markBounds.top * scale).dp,
                    )
                    .size(
                        width = (CartridgeSpineSpec.markBounds.width * scale).dp,
                        height = (CartridgeSpineSpec.markBounds.height * scale).dp,
                    ),
        )

        // Rotated title centered cleanly inside the title window
        if (!title.isNullOrBlank()) {
            val tw = CartridgeSpineSpec.titleWindow
            val windowW = (tw.width * scale).dp
            val windowH = (tw.height * scale).dp
            Box(
                modifier =
                    Modifier
                        .offset(x = (tw.left * scale).dp, y = (tw.top * scale).dp)
                        .size(windowW, windowH)
                        .clipToBounds(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier =
                        Modifier
                            .requiredSize(windowH - (8f * scale).dp, windowW - (6f * scale).dp)
                            .rotate(-90f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = shelfPresentationTitle(title),
                        color = palette.spineTitleInk,
                        textAlign = TextAlign.Center,
                        style =
                            ProductType(LocalShelfAppearance.current.lettering).spine.copy(
                                fontSize = (13.5f * scale / textScale).coerceIn(7f, 16f).sp,
                                lineHeight = (16f * scale / textScale).coerceIn(8.5f, 19f).sp,
                            ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Console identification label centered inside its dedicated plate
        val cb = CartridgeSpineSpec.consoleBadge
        Box(
            modifier =
                Modifier
                    .offset(x = (cb.left * scale).dp, y = (cb.top * scale).dp)
                    .size(width = (cb.width * scale).dp, height = (cb.height * scale).dp)
                    .padding(horizontal = (3f * scale).dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = systemLabel,
                color = palette.consoleBadgeInk,
                textAlign = TextAlign.Center,
                style =
                    ProductType(LocalShelfAppearance.current.lettering).badge.copy(
                        fontSize = (12f * scale / textScale).coerceIn(5.5f, 14f).sp,
                        lineHeight = (14f * scale / textScale).coerceIn(6.5f, 16f).sp,
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CartridgeSpine(
    game: Game,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: () -> Unit = {},
    pink: Boolean = LocalShelfAppearance.current.edition == "pink",
    width: Dp = 72.dp,
    registerGeometry: Boolean = true,
) {
    val appearance = LocalShelfAppearance.current
    val effectiveAppearance =
        if (pink && appearance.edition != "pink") {
            appearance.copy(
                edition = "pink",
            )
        } else {
            appearance
        }
    val edition = effectiveAppearance.edition
    val palette = rememberCartridgePalette(effectiveAppearance, edition)
    val geometry = LocalCartridgeGeometry.current
    val owner = remember(game.id) { Any() }
    DisposableEffect(game.id, registerGeometry) {
        onDispose { if (registerGeometry) geometry.remove(game.id, owner) }
    }
    var focused by remember { mutableStateOf(false) }
    val scale = width.value / CartridgeSpineSpec.WIDTH
    Box(
        modifier =
            modifier
                .size((CartridgeSpineSpec.WIDTH * scale).dp, (CartridgeSpineSpec.HEIGHT * scale).dp)
                .livingFinish(effectiveAppearance, focused, game.id)
                .onGloballyPositioned {
                    if (registerGeometry) geometry.update(game.id, owner, Rect(it.positionInRoot(), it.size.toSize()))
                }
                .graphicsLayer { alpha = if (registerGeometry && geometry.selectedId == game.id) 0f else 1f }
                .onFocusChanged { focused = it.isFocused }
                .border(
                    if (focused) 3.dp else 0.dp,
                    if (focused) MaterialTheme.colorScheme.primary else Color.Transparent,
                    RoundedCornerShape(12.dp),
                )
                .semantics(mergeDescendants = true) {
                    contentDescription = "${game.displayName()}, ${cartridgeSystemLabel(game.systemId)}, spine facing"
                }
                .combinedClickable(role = Role.Button, onClick = onClick, onLongClick = onLongClick),
    ) {
        CartridgeSpineVisual(
            palette = palette,
            title = game.displayName(),
            systemLabel = cartridgeSystemLabel(game.systemId),
            width = width,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

fun cartridgeArtworkRequest(
    context: Context,
    game: Game,
    revision: Int,
    offline: Boolean = false,
): ImageRequest =
    ImageRequest.Builder(context)
        .data(game.displayCoverUrl())
        .apply { if (handheldCover(game.systemId)) allowHardware(false) }
        .networkCachePolicy(if (offline) coil.request.CachePolicy.DISABLED else coil.request.CachePolicy.ENABLED)
        .memoryCacheKey("${game.id}:${game.displayCoverUrl()}:$revision")
        .memoryCachePolicy(
            if (game.customCoverUri != null) coil.request.CachePolicy.DISABLED else coil.request.CachePolicy.ENABLED,
        )
        .diskCachePolicy(
            if (game.customCoverUri != null) coil.request.CachePolicy.DISABLED else coil.request.CachePolicy.ENABLED,
        )
        .build()

@Composable
fun CartridgeFront(
    game: Game,
    modifier: Modifier = Modifier,
    pink: Boolean = LocalShelfAppearance.current.edition == "pink",
    artworkRevision: Int = 0,
    offline: Boolean = false,
    showWordmark: Boolean = true,
) {
    val context = LocalContext.current
    val request =
        remember(context, game.id, game.customCoverUri, game.coverFrontUrl, artworkRevision, offline) {
            cartridgeArtworkRequest(context, game, artworkRevision, offline)
        }
    CartridgeFrontArtwork(
        title = game.displayName(),
        systemId = game.systemId,
        artwork = request,
        placement = coverPlacement(game.cartridgeId),
        modifier = modifier,
        pink = pink,
        showWordmark = showWordmark,
    )
}

/** A catalogue preview is presentation-only, never a fabricated Game or an install record. */
@Composable
internal fun CatalogueCartridgeFront(
    title: String,
    systemId: String,
    modifier: Modifier = Modifier,
) {
    CartridgeFrontArtwork(
        title,
        systemId,
        null,
        CoverPlacement(),
        modifier,
        LocalShelfAppearance.current.edition == "pink",
        cataloguePreview = true,
        showWordmark = false,
    )
}

@Composable
private fun CartridgeFrontArtwork(
    title: String,
    systemId: String,
    artwork: ImageRequest?,
    placement: CoverPlacement = CoverPlacement(),
    modifier: Modifier,
    pink: Boolean,
    cataloguePreview: Boolean = false,
    showWordmark: Boolean = true,
) {
    val appearance = LocalShelfAppearance.current
    val effectiveAppearance =
        if (pink && appearance.edition != "pink") {
            appearance.copy(
                edition = "pink",
            )
        } else {
            appearance
        }
    val edition = effectiveAppearance.edition
    val palette = rememberCartridgePalette(effectiveAppearance, edition)
    val labelSizes = LocalShelfAppearance.current.lettering.sizes
    val labelScale = labelSizes[com.swordfish.lemuroid.app.mobile.feature.shelf.TypeArea.Labels] ?: 100
    val textScale = LocalDensity.current.fontScale.coerceAtLeast(1f) * 100f / labelScale
    BoxWithConstraints(
        modifier
            .widthIn(max = 320.dp)
            .fillMaxWidth()
            .aspectRatio(CartridgeFrontSpec.WIDTH / CartridgeFrontSpec.HEIGHT),
    ) {
        val unit = maxWidth / CartridgeFrontSpec.WIDTH
        Canvas(Modifier.fillMaxSize()) {
            val u = size.width / CartridgeFrontSpec.WIDTH
            // Canonical Arc-Rail chamfered outer housing
            val shellPath =
                Path().apply {
                    moveTo(46f * u, 6f * u)
                    lineTo(274f * u, 6f * u)
                    lineTo(314f * u, 46f * u)
                    lineTo(314f * u, 354f * u)
                    quadraticTo(314f * u, 384f * u, 284f * u, 384f * u)
                    lineTo(36f * u, 384f * u)
                    quadraticTo(6f * u, 384f * u, 6f * u, 354f * u)
                    lineTo(6f * u, 46f * u)
                    close()
                }
            drawPath(shellPath, color = palette.shellFill)
            if (palette.finishSheenAlpha > 0f) {
                drawPath(
                    shellPath,
                    brush =
                        Brush.verticalGradient(
                            0f to Color.White.copy(alpha = palette.finishSheenAlpha * 0.75f),
                            0.38f to Color.Transparent,
                            1f to Color.Black.copy(alpha = palette.finishSheenAlpha * 0.55f),
                        ),
                )
            }
            drawPath(
                shellPath,
                color = palette.shellBorder,
                style = Stroke(width = 3.5f * u, join = StrokeJoin.Round),
            )

            if (!effectiveAppearance.highContrast) {
                effectiveAppearance.cartridgeStyle?.removeSuffix("-cartridge")?.let { prefix ->
                    val coordinated =
                        OverlayRecipe.patterns[effectiveAppearance.patternId]?.takeIf {
                            it.collection == prefix
                        }
                    clipPath(shellPath) {
                        drawCartdeckSurfaceDesign(
                            coordinated?.pattern ?: "$prefix-pattern", coordinated?.seal ?: "$prefix-stamp",
                            Rect(
                                0f,
                                0f,
                                size.width,
                                size.height,
                            ),
                            emptyList(), palette.detailTrim, palette.detailTrim, 40f * u, 0f,
                            Rect(
                                280f * u,
                                35f * u,
                                302f * u,
                                57f * u,
                            ),
                            "$prefix-finish",
                        )
                    }
                }
                if (effectiveAppearance.lighting.active(
                        "cartridge-edge",
                        effectiveAppearance.highContrast,
                    )
                ) {
                    val light = effectiveAppearance.lighting.zone("cartridge-edge")
                    val edge = light.tint(palette.detailTrim)
                    drawPath(shellPath, edge, style = Stroke(9f * u))
                    if ("cartridge-edge" in effectiveAppearance.lighting.zoneOverrides && light.finish != "solid") {
                        val core =
                            lerp(
                                edge,
                                Color.White.copy(alpha = edge.alpha),
                                if (light.finish == "neon").85f else .34f,
                            )
                        drawPath(shellPath, core, style = Stroke(3f * u))
                    }
                }
            }
            // Top machined grip chamfer strip (strictly above header zone)
            val bevelPath =
                Path().apply {
                    moveTo(52f * u, 13f * u)
                    lineTo(268f * u, 13f * u)
                    lineTo(286f * u, 31f * u)
                    lineTo(34f * u, 31f * u)
                    close()
                }
            drawPath(bevelPath, color = palette.headerBevelFill)
            // Subtle machined top grip ribs
            listOf(18f, 22f, 26f).forEach { ribY ->
                drawLine(
                    color = palette.detailTrim.copy(alpha = if (palette.highContrast) 0.85f else 0.32f),
                    start = Offset(98f * u, ribY * u),
                    end = Offset(222f * u, ribY * u),
                    strokeWidth = 1.3f * u,
                    cap = StrokeCap.Round,
                )
            }
            // Corner chamfer accent ticks
            drawLine(
                color = palette.brandAccent,
                start = Offset(34f * u, 23f * u),
                end = Offset(46f * u, 11f * u),
                strokeWidth = 3f * u,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = palette.brandAccent,
                start = Offset(274f * u, 11f * u),
                end = Offset(286f * u, 23f * u),
                strokeWidth = 3f * u,
                cap = StrokeCap.Round,
            )

            // Side vertical rail grooves flanking the header bar
            drawLine(
                color = palette.brandAccent,
                start = Offset(20f * u, 46f * u),
                end = Offset(20f * u, 74f * u),
                strokeWidth = 4f * u,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = palette.brandAccent,
                start = Offset(300f * u, 46f * u),
                end = Offset(300f * u, 74f * u),
                strokeWidth = 4f * u,
                cap = StrokeCap.Round,
            )

            // Right header hardware accent pill (surfaces red hardware detail on Velocity / Cobalt cleanly)
            val pip = CartridgeFrontSpec.hardwarePip
            drawRoundRect(
                color = palette.hardwareAccentPill,
                topLeft = Offset(pip.left * u, pip.top * u),
                size = Size(pip.width * u, pip.height * u),
                cornerRadius = CornerRadius(3f * u),
            )

            // Crisp header separator hairline
            drawLine(
                color = palette.detailTrim.copy(alpha = if (palette.highContrast) 0.9f else 0.38f),
                start = Offset(32f * u, CartridgeFrontSpec.HEADER_DIVIDER_Y * u),
                end = Offset(288f * u, CartridgeFrontSpec.HEADER_DIVIDER_Y * u),
                strokeWidth = 1.4f * u,
                cap = StrokeCap.Round,
            )

            // Outer recessed artwork bezel frame (clean matte rim, no competing double neon border)
            val bf = CartridgeFrontSpec.bezelFrame
            drawRoundRect(
                color = palette.bezelFill,
                topLeft = Offset(bf.left * u, bf.top * u),
                size = Size(bf.width * u, bf.height * u),
                cornerRadius = CornerRadius(CartridgeFrontSpec.BEZEL_CORNER * u),
            )
            drawRoundRect(
                color = palette.bezelBorder,
                topLeft = Offset(bf.left * u, bf.top * u),
                size = Size(bf.width * u, bf.height * u),
                cornerRadius = CornerRadius(CartridgeFrontSpec.BEZEL_CORNER * u),
                style = Stroke(width = 1.8f * u * Adjustment.Frame.factor(appearance)),
            )

            // Inner artwork glass aperture backing
            val ap = CartridgeFrontSpec.artworkAperture
            drawRoundRect(
                color = palette.apertureGlass,
                topLeft = Offset(ap.left * u, ap.top * u),
                size = Size(ap.width * u, ap.height * u),
                cornerRadius = CornerRadius(CartridgeFrontSpec.APERTURE_CORNER * u),
            )

            // Dedicated manufactured information plate (strictly below bezel, clear of bottom shell)
            val pl = CartridgeFrontSpec.infoPlate
            drawRoundRect(
                color = palette.infoPlateBg,
                topLeft = Offset(pl.left * u, pl.top * u),
                size = Size(pl.width * u, pl.height * u),
                cornerRadius = CornerRadius(CartridgeFrontSpec.PLATE_CORNER * u),
            )
            drawRoundRect(
                color = palette.infoPlateBorder,
                topLeft = Offset(pl.left * u, pl.top * u),
                size = Size(pl.width * u, pl.height * u),
                cornerRadius = CornerRadius(CartridgeFrontSpec.PLATE_CORNER * u),
                style = Stroke(width = 1.6f * u),
            )
        }

        // C-slot mark strictly aligned inside header bar
        val mb = CartridgeFrontSpec.markBounds
        Icon(
            painter = painterResource(R.drawable.cartdeck_original_cslot_master),
            contentDescription = null,
            tint = palette.brandAccent,
            modifier =
                Modifier
                    .offset(x = unit * mb.left, y = unit * mb.top)
                    .size(width = unit * mb.width, height = unit * mb.height),
        )

        // Scaled CARTDECK wordmark vertically aligned with the C-slot mark
        if (showWordmark) {
            val wb = CartridgeFrontSpec.wordmarkBounds
            Box(
                modifier =
                    Modifier
                        .offset(x = unit * wb.left, y = unit * wb.top)
                        .size(width = unit * wb.width, height = unit * wb.height),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = "CARTDECK",
                    color = palette.wordmarkInk,
                    style =
                        MaterialTheme.typography.labelLarge.copy(
                            fontSize = (unit.value * 16f / textScale).coerceAtLeast(6f).sp,
                            lineHeight = (unit.value * 18f / textScale).coerceAtLeast(7f).sp,
                            letterSpacing = (unit.value * 1.1f / textScale).sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        // Artwork aperture preserving original cover aspect ratio without recolouring or competing borders
        val ap = CartridgeFrontSpec.artworkAperture
        val coverShape = RoundedCornerShape(unit * CartridgeFrontSpec.APERTURE_CORNER)
        val coverBounds =
            Modifier
                .offset(x = unit * ap.left, y = unit * ap.top)
                .size(width = unit * ap.width, height = unit * ap.height)
                .clip(coverShape)
                .graphicsLayer {
                    scaleX = Adjustment.Cover.factor(appearance)
                    scaleY = scaleX
                }
        if (cataloguePreview) {
            CatalogueCoverArtwork(title, systemId, unit, coverBounds)
        } else {
            var coverLoaded by remember(artwork) { mutableStateOf(false) }
            Box(
                modifier =
                    coverBounds
                        .background(palette.apertureGlass)
                        .border(
                            width = (unit * 1f).coerceAtLeast(0.5.dp),
                            color = Color.White.copy(alpha = if (palette.highContrast) 0.55f else 0.10f),
                            shape = coverShape,
                        ),
                contentAlignment = Alignment.Center,
            ) {
                if (!coverLoaded) {
                    CartridgeFallbackApertureArt(palette = palette, modifier = Modifier.fillMaxSize())
                }
                // Installed cartridges retain custom > indexed > fallback artwork without distortion.
                CoverPicture(artwork, placement, systemId) { coverLoaded = it }
            }
        }

        // Dedicated, cleanly aligned Title + Console Information Plate
        val pl = CartridgeFrontSpec.infoPlate
        val plateTitleStyle =
            ProductType(effectiveAppearance.lettering).face.copy(
                fontSize = (unit.value * 13.5f / textScale).coerceAtLeast(6.5f).sp,
                lineHeight = (unit.value * 16.5f / textScale).coerceAtLeast(7.5f).sp,
            )
        val badgeStyle =
            ProductType(effectiveAppearance.lettering).badge.copy(
                fontSize = (unit.value * 11.5f / textScale).coerceAtLeast(6f).sp,
                lineHeight = (unit.value * 14f / textScale).coerceAtLeast(7f).sp,
            )
        Row(
            modifier =
                Modifier
                    .offset(x = unit * pl.left, y = unit * pl.top)
                    .size(width = unit * pl.width, height = unit * pl.height)
                    .padding(horizontal = unit * 12, vertical = unit * 7),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(unit * 10),
        ) {
            Text(
                text = shelfPresentationTitle(title),
                modifier = Modifier.weight(1f),
                color = palette.infoPlateTitleInk,
                style = plateTitleStyle,
                textAlign =
                    when (Adjustment.Title.read(appearance)) {
                        1 -> TextAlign.Center
                        2 -> TextAlign.End
                        else -> TextAlign.Start
                    },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                modifier =
                    Modifier
                        .background(palette.consoleBadgeBg, RoundedCornerShape(unit * 6))
                        .border(
                            width = (unit * 1.2f).coerceAtLeast(0.75.dp),
                            color = palette.consoleBadgeBorder,
                            shape = RoundedCornerShape(unit * 6),
                        )
                        .padding(horizontal = unit * 10, vertical = unit * 5),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = cartridgeSystemLabel(systemId),
                    color = palette.consoleBadgeInk,
                    style = badgeStyle,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun CartridgeFallbackApertureArt(
    palette: CartridgeVisualPalette,
    modifier: Modifier = Modifier,
) {
    val accent = readableColor(palette.brandAccent, listOf(palette.apertureGlass), 3.0f)
    val ridgeBack = lerp(palette.apertureGlass, palette.shellFill, 0.24f)
    val ridgeFront = lerp(palette.apertureGlass, palette.shellFill, 0.42f)
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        // Subtle atmospheric horizon lines
        drawLine(
            color = accent.copy(alpha = 0.28f),
            start = Offset(w * 0.10f, h * 0.22f),
            end = Offset(w * 0.40f, h * 0.22f),
            strokeWidth = (w / 95f).coerceAtLeast(1f),
            cap = StrokeCap.Round,
        )
        drawLine(
            color = accent.copy(alpha = 0.18f),
            start = Offset(w * 0.10f, h * 0.30f),
            end = Offset(w * 0.30f, h * 0.30f),
            strokeWidth = (w / 110f).coerceAtLeast(1f),
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = accent.copy(alpha = if (palette.highContrast) 0.9f else 0.72f),
            radius = w * 0.068f,
            center = Offset(w * 0.78f, h * 0.26f),
        )
        val backPath =
            Path().apply {
                moveTo(0f, h)
                lineTo(0f, h * 0.74f)
                lineTo(w * 0.26f, h * 0.56f)
                lineTo(w * 0.52f, h * 0.72f)
                lineTo(w * 0.74f, h * 0.46f)
                lineTo(w, h * 0.62f)
                lineTo(w, h)
                close()
            }
        drawPath(backPath, color = ridgeBack)
        val frontPath =
            Path().apply {
                moveTo(0f, h)
                lineTo(0f, h * 0.84f)
                lineTo(w * 0.22f, h * 0.68f)
                lineTo(w * 0.44f, h * 0.84f)
                lineTo(w * 0.66f, h * 0.62f)
                lineTo(w, h * 0.82f)
                lineTo(w, h)
                close()
            }
        drawPath(frontPath, color = ridgeFront)
        val crestPath =
            Path().apply {
                moveTo(0f, h * 0.74f)
                lineTo(w * 0.26f, h * 0.56f)
                lineTo(w * 0.52f, h * 0.72f)
                lineTo(w * 0.74f, h * 0.46f)
                lineTo(w, h * 0.62f)
            }
        drawPath(
            crestPath,
            color = accent.copy(alpha = 0.78f),
            style = Stroke(width = (w / 72f).coerceAtLeast(1.2f), join = StrokeJoin.Round, cap = StrokeCap.Round),
        )
    }
}

/** Original title-specific CARTDECK artwork: catalogue preview only, never an installed cover. */
internal fun catalogueCoverMotif(
    title: String,
    systemId: String,
): Int =
    ("${title.trim().lowercase(Locale.ROOT)}|${systemId.trim().lowercase(Locale.ROOT)}").hashCode() and
        Int.MAX_VALUE

@Composable
private fun CatalogueCoverArtwork(
    title: String,
    systemId: String,
    unit: Dp,
    modifier: Modifier,
) {
    val seed = catalogueCoverMotif(title, systemId)
    val palette =
        listOf(
            Color(0xFFE7C67F),
            Color(0xFFA688FA),
            Color(0xFFB69BFF),
            Color(0xFFFFC56A),
            Color(0xFF76BDFF),
            Color(0xFFB2E876),
        )
    val accent = palette[seed % palette.size]
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    Box(modifier.background(Color(0xFF101424))) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val count = 4 + seed % 3
            repeat(count) { index ->
                val offset = (seed ushr (index * 4)) and 7
                val y = h * (0.14f + index * 0.12f)
                drawLine(
                    color = accent.copy(alpha = 0.27f),
                    start = Offset(w * (0.06f + offset * 0.018f), y),
                    end = Offset(w * 0.95f, y - h * (0.04f + offset * 0.012f)),
                    strokeWidth = (w / 110f).coerceAtLeast(1f),
                )
            }
            drawCircle(
                color = accent.copy(alpha = 0.18f),
                radius = w * (0.20f + (seed % 4) * 0.025f),
                center = Offset(w * (0.47f + (seed % 3) * 0.10f), h * 0.54f),
            )
        }
        Column(
            Modifier.fillMaxSize().padding(horizontal = unit * 12, vertical = unit * 10),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "CATALOGUE · ${cartridgeSystemLabel(systemId)}",
                style =
                    MaterialTheme.typography.labelSmall.copy(
                        fontSize = (unit.value * 11f / scale).sp,
                        lineHeight = (unit.value * 14f / scale).sp,
                    ),
                color = accent,
                maxLines = 1,
            )
            Text(
                shelfPresentationTitle(title),
                style =
                    MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = (unit.value * 23f / scale).sp,
                        lineHeight = (unit.value * 27f / scale).sp,
                    ),
                color = Color(0xFFF4F5FA),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Preview(name = "Original Arc-Rail")
@Preview(name = "Large text", fontScale = 1.8f)
@Composable
private fun OriginalCartridgePreview() {
    CartridgeLibraryTheme { CartridgeFront(previewCartridge()) }
}

@Preview(name = "Pink Arc-Rail")
@Composable
private fun PinkCartridgePreview() {
    CartridgeLibraryTheme { CartridgeFront(previewCartridge(), pink = true) }
}

private fun previewCartridge() =
    Game(
        id = 1,
        title = "Atlas — an original cartridge",
        fileName = "atlas.gb",
        fileUri = "",
        systemId = "gb",
        developer = null,
        coverFrontUrl = null,
        lastIndexedAt = 0,
    )
