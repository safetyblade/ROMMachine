package com.swordfish.lemuroid.app.mobile.feature.shelf

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.feature.game.CartdeckConsoleShell
import com.swordfish.lemuroid.app.mobile.feature.game.GripArcAccessory
import com.swordfish.lemuroid.app.mobile.feature.game.GripArcCombinedControls
import com.swordfish.lemuroid.app.mobile.feature.game.PivotArcBounds
import com.swordfish.lemuroid.app.mobile.feature.game.StandaloneGripArcHardware
import com.swordfish.lemuroid.app.mobile.feature.game.StandaloneGripArcLayout
import com.swordfish.lemuroid.app.mobile.feature.game.rememberGripArcDirectionSize
import com.swordfish.lemuroid.app.mobile.feature.game.standaloneGripFactory
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartdeckEditionPreset
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartdeckAppearance
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartdeckEdition
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.touchinput.radial.LemuroidPadTheme
import com.swordfish.touchinput.radial.LocalLemuroidPadTheme
import com.swordfish.touchinput.radial.settings.TouchControllerID
import gg.padkit.PadKit
import gg.padkit.config.HapticFeedbackType
import gg.padkit.inputstate.InputState

internal enum class StudioHandheldSystem(
    val title: String,
    val system: SystemID,
    val controller: TouchControllerID,
) {
    DS("Nintendo DS", SystemID.NDS, TouchControllerID.MELONDS),
    THREE_DS("Nintendo 3DS", SystemID.NINTENDO_3DS, TouchControllerID.NINTENDO_3DS),
    PSP("PSP", SystemID.PSP, TouchControllerID.PSP),
    SNES("SNES", SystemID.SNES, TouchControllerID.SNES),
    GAMECUBE("GameCube", SystemID.GAMECUBE, TouchControllerID.GAMECUBE),
}

/** A scaled, input-isolated instance of the real gameplay shell and controller renderer. */
@Composable
internal fun StudioProductionHandheldPreview(
    appearance: ShelfAppearance,
    selection: StudioHandheldSystem,
    landscape: Boolean,
    height: Dp,
) {
    val context = LocalContext.current
    val edition = cartdeckEditionPreset(appearance.edition)
    val resolved = resolveCartdeckAppearance(appearance, context.resolveCartdeckEdition(edition))
    val width = if (landscape) 740f else 393f
    val logicalHeight = if (landscape) 360f else 852f
    val dualScreen = selection.system in setOf(SystemID.NDS, SystemID.NINTENDO_3DS)
    val safe = PivotArcBounds(8f, 8f, width - 8f, logicalHeight - 8f)
    val viewport =
        when {
            landscape -> PivotArcBounds(180f, 20f, 560f, 290f)
            dualScreen -> PivotArcBounds(22f, 84f, 371f, 484f)
            else -> PivotArcBounds(22f, 84f, 371f, 340f)
        }
    val inventory = StandaloneGripArcLayout.inventoryFor(selection.controller, selection.system)
    val directionSize by rememberGripArcDirectionSize(selection.system)
    val fitted =
        inventory?.let {
            StandaloneGripArcLayout.resolveStandalone(it, safe, viewport, landscape, directionSize = directionSize)
        }
    val profile = standaloneGripFactory(selection.system, selection.controller)
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().heightIn(max = height).livingFinish(appearance, false, 0, 2),
        contentAlignment = Alignment.Center,
    ) {
        if (fitted == null || profile == null || inventory == null) {
            Text("No controller fit for this preview.")
        } else {
            val scale = studioPreviewScale(maxWidth.value, maxHeight.value, width, logicalHeight)
            if (scale <= 0f) return@BoxWithConstraints
            val density = Density(LocalDensity.current.density * scale, 1f)

            fun rect(bounds: PivotArcBounds) =
                Rect(
                    bounds.left * density.density,
                    bounds.top * density.density,
                    bounds.right * density.density,
                    bounds.bottom * density.density,
                )

            // Measure the preview frame in the host density before scaling the shared renderer.
            // All shell, aperture and controller layers use one clipped, centered origin.
            Box(
                Modifier
                    .size((width * scale).dp, (logicalHeight * scale).dp)
                    .clipToBounds()
                    .testTag("studio-production-handheld"),
                contentAlignment = Alignment.Center,
            ) {
                CompositionLocalProvider(
                    LocalDensity provides density,
                    LocalLemuroidPadTheme provides LemuroidPadTheme(resolved.controllerPalette),
                ) {
                    Box(Modifier.fillMaxSize().background(resolved.tokens.bezel)) {
                        CartdeckConsoleShell(
                            preview = true,
                            tokens = resolved.tokens,
                            videoBounds = rect(viewport),
                            rootBounds = Rect(0f, 0f, width * density.density, logicalHeight * density.density),
                            isLandscape = landscape,
                            controlBounds = (fitted.controls.values + fitted.dock.targets.values).map(::rect),
                            patternId = resolved.patternId,
                            finishId = resolved.finishId,
                            stampId = resolved.stampId,
                            decal = resolved.decal,
                            lighting = resolved.lighting,
                            highContrast = appearance.highContrast,
                            isDualScreen = dualScreen,
                        )
                        StandaloneGripArcHardware(fitted, resolved.tokens, landscape)
                        PadKit(
                            onInputEvents = {},
                            hapticFeedbackType = HapticFeedbackType.NONE,
                            simulatedState = remember { mutableStateOf(InputState()) },
                            simulatedControlIds = remember { mutableStateOf(emptySet()) },
                        ) {
                            GripArcCombinedControls(fitted, standalone = true)
                        }
                        GripArcAccessory(
                            fitted.dock,
                            profile,
                            resolved.tokens,
                            fullscreenWithGamepad = false,
                            isLoading = false,
                            onPressed = { _, _, _ -> },
                            drawHousing = false,
                            inputLabels = StandaloneGripArcLayout.actionLabels(inventory),
                            typedActions = true,
                        )
                    }
                }
            }
        }
    }
}

internal fun studioPreviewScale(
    availableWidth: Float,
    availableHeight: Float,
    logicalWidth: Float,
    logicalHeight: Float,
): Float = minOf(availableWidth / logicalWidth, availableHeight / logicalHeight).coerceAtLeast(0f)
