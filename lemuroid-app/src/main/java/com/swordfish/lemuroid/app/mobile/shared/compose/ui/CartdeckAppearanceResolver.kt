package com.swordfish.lemuroid.app.mobile.shared.compose.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.swordfish.lemuroid.app.mobile.feature.shelf.Adjustment
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckCuratedDesigns
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckLighting
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckPersonalDecal
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckSurfaceDesign
import com.swordfish.lemuroid.app.mobile.feature.shelf.OverlayRecipe
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import com.swordfish.lemuroid.app.mobile.feature.shelf.detailInk
import com.swordfish.lemuroid.app.mobile.feature.shelf.detailLabels
import com.swordfish.lemuroid.app.mobile.feature.shelf.forHandheld
import com.swordfish.lemuroid.app.mobile.feature.shelf.readableColor
import com.swordfish.touchinput.radial.CartdeckPadPalette

internal fun cartdeckEditionPreset(id: String): CartdeckEditionPreset =
    when (id.lowercase()) {
        "pink" -> CartdeckEditionPreset.PINK
        "green" -> CartdeckEditionPreset.GREEN
        else -> CartdeckEditionPreset.ORIGINAL
    }

internal fun ShelfAppearance.appearanceColour(
    role: String,
    fallback: Color,
): Color = custom[role]?.let { Color(it.toInt()) } ?: fallback

/** One read-only appearance snapshot; engines provide geometry and input, not cosmetics. */
internal data class ResolvedCartdeckAppearance(
    val source: ShelfAppearance,
    val edition: CartdeckEditionPreset,
    val tokens: CartdeckEditionTokens,
    val controllerPalette: CartdeckPadPalette,
) {
    val patternId: String
        get() = if (source.highContrast) CartdeckSurfaceDesign.PATTERN_NONE else source.patternId
    val stampId: String
        get() = if (source.highContrast) CartdeckSurfaceDesign.STAMP_NONE else source.stampId
    val finishId: String
        get() = if (source.highContrast) CartdeckSurfaceDesign.FINISH_NONE else source.finishId
    val decal: CartdeckPersonalDecal?
        get() = if (source.highContrast) null else source.decal
    val lighting: CartdeckLighting
        get() = source.lighting
    val customColours: Boolean
        get() = source.custom.isNotEmpty()
}

/** Resolve explicit hardware roles identically for both gameplay paths and the preview. */
internal fun resolveCartdeckAppearance(
    appearance: ShelfAppearance,
    base: CartdeckEditionTokens,
    handheld: Boolean = true,
): ResolvedCartdeckAppearance {
    val source = if (handheld)appearance.forHandheld() else appearance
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
            source
        }
    val tokens =
        base.copy(
            housingPattern = effective.patternId,
            housingSeal = effective.stampId,
            details =
                (detailLabels.keys - "cartDetailInk").mapNotNull { key ->
                    effective.detailInk(key)?.let { key to it }
                }.toMap(),
            chassis = effective.appearanceColour("chassis", base.chassis),
            secondary = effective.appearanceColour("secondary", base.secondary),
            bezel = effective.appearanceColour("bezel", base.bezel),
            glass = effective.appearanceColour("glass", base.glass),
            button = effective.appearanceColour("button", base.button),
            accent = effective.appearanceColour("accent", base.accent),
            onChassis = effective.appearanceColour("onChassis", base.onChassis),
            onButton = effective.appearanceColour("onButton", base.onButton),
            focus = effective.appearanceColour("focus", base.focus),
        )
    return ResolvedCartdeckAppearance(
        source = source,
        edition = cartdeckEditionPreset(effective.edition),
        tokens = tokens,
        controllerPalette =
            CartdeckPadPalette(
                chassis = tokens.chassis,
                trim = tokens.secondary, controlOutline = tokens.details["controlOutline"],
                bezel = tokens.bezel,
                button =
                    if (appearance.highContrast) {
                        tokens.button
                    } else {
                        tokens.button.copy(
                            alpha = tokens.button.alpha * Adjustment.Pad.factor(source),
                        )
                    },
                accent = tokens.accent,
                onButton = readableColor(tokens.onButton, listOf(tokens.button, tokens.bezel), 4.5f),
                focus = tokens.focus,
                highContrast = appearance.highContrast,
            ),
    )
}

/** Load once per gameplay composition. ShelfStore owns IO and atomic persistence. */
@Composable
internal fun rememberGameplayAppearance(appearanceOverride: ShelfAppearance? = null): ResolvedCartdeckAppearance {
    val context = LocalContext.current
    val appearance = appearanceOverride ?: remember(context) { ShelfStore.readSavedAppearance(context) }
    val edition = cartdeckEditionPreset(appearance.edition)
    val base = remember(context, edition) { context.resolveCartdeckEdition(edition) }
    return remember(base, appearance) { resolveCartdeckAppearance(appearance, base) }
}
