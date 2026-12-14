package com.swordfish.lemuroid.app.mobile.feature.product

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckCuratedDesigns
import com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfAppearance
import com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfMaterials
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfMaterials
import com.swordfish.lemuroid.app.mobile.feature.shelf.readableColor
import com.swordfish.lemuroid.app.mobile.feature.shelf.shelfMaterials

/**
 * Canonical CARTDECK brand palette for SafeSave and nested Save Centre screens.
 *
 * Inherit the active shelf appearance, including Original and custom palettes.
 */
internal data class SafeSavePalette(
    val backdrop: Color,
    val surface: Color,
    val cardSurface: Color,
    val elevatedSurface: Color,
    val goldAccent: Color,
    val onGoldAccent: Color,
    val creamInk: Color,
    val mutedInk: Color,
    val border: Color,
    val successAccent: Color,
    val warningAccent: Color,
    val errorAccent: Color,
    val isLight: Boolean,
)

internal val LocalSafeSavePalette = staticCompositionLocalOf { canonicalPurpleGoldCreamPalette() }

internal fun canonicalPurpleGoldCreamPalette(): SafeSavePalette {
    val arcana = requireNotNull(CartdeckCuratedDesigns.byId(CartdeckCuratedDesigns.ARCANA_GILDED_ID)).colours
    val backdrop = Color(arcana.getValue("roomBackdrop")) // #17101F deep amethyst night
    val surface = Color(arcana.getValue("shelfBackboard")) // #2B1C38 amethyst enamel
    val cardSurface = Color(arcana.getValue("chassis")) // #362347 royal purple card
    val elevatedSurface = Color(arcana.getValue("shelfDeck")) // #4B345E raised purple deck
    val goldAccent = Color(arcana.getValue("interactionAccent")) // #E7C67F antique gold
    val creamInk = Color(arcana.getValue("sectionText")) // #F3E8D5 warm cream
    val mutedInk = Color(arcana.getValue("onChassis")).copy(alpha = 0.84f) // #F0E4D1 soft cream
    val border = Color(arcana.getValue("edgeHighlight")).copy(alpha = 0.55f) // #BDA16F gilded trim
    val onGold = readableColor(backdrop, listOf(goldAccent), 4.5f)
    return SafeSavePalette(
        backdrop = backdrop,
        surface = surface,
        cardSurface = cardSurface,
        elevatedSurface = elevatedSurface,
        goldAccent = goldAccent,
        onGoldAccent = onGold,
        creamInk = readableColor(creamInk, listOf(backdrop, surface, cardSurface), 4.5f),
        mutedInk = readableColor(mutedInk, listOf(backdrop, surface, cardSurface), 4.5f),
        border = border,
        successAccent = Color(0xFFA8D88A),
        warningAccent = Color(0xFFF3D28A),
        errorAccent = Color(0xFFF29B9B),
        isLight = false,
    )
}

internal fun resolveSafeSavePalette(
    appearance: ShelfAppearance,
    materials: ShelfMaterials,
): SafeSavePalette {
    val effectiveAppearance =
        if (appearance.custom.isEmpty()) {
            val curated = CartdeckCuratedDesigns.byId(appearance.curatedDesignId)
            if (curated != null) {
                appearance.copy(
                    edition = curated.baseEdition,
                    custom = curated.colours,
                    patternId = curated.patternId,
                    stampId = curated.stampId,
                    finishId = curated.finishId,
                )
            } else {
                appearance
            }
        } else {
            appearance
        }
    val resolvedMaterials = if (effectiveAppearance == appearance) materials else shelfMaterials(effectiveAppearance)
    val highContrast = effectiveAppearance.highContrast
    val backdrop =
        if (highContrast) {
            Color.Black
        } else {
            effectiveAppearance.custom["appBackground"]?.let { Color(it.toInt()) } ?: resolvedMaterials.roomBackdrop
        }
    val surface =
        if (highContrast) {
            Color.Black
        } else {
            effectiveAppearance.custom["appSurface"]?.let { Color(it.toInt()) } ?: resolvedMaterials.shelfBackboard
        }
    val cardSurface =
        if (highContrast) {
            Color(0xFF141414)
        } else {
            effectiveAppearance.custom["appSurfaceVariant"]?.let { Color(it.toInt()) } ?: resolvedMaterials.vacantCell
        }
    val elevatedSurface =
        if (highContrast) {
            Color(0xFF1C1C1C)
        } else {
            effectiveAppearance.custom["appSurface"]?.let { Color(it.toInt()) } ?: resolvedMaterials.shelfDeck
        }
    val rawAccent =
        if (highContrast) {
            Color.White
        } else {
            effectiveAppearance.custom["appPrimary"]?.let { Color(it.toInt()) } ?: resolvedMaterials.interactionAccent
        }
    val rawOnPrimary =
        if (highContrast) {
            Color.Black
        } else {
            effectiveAppearance.custom["appOnPrimary"]?.let { Color(it.toInt()) } ?: backdrop
        }
    val rawInk =
        if (highContrast) {
            Color.White
        } else {
            effectiveAppearance.custom["appOnBackground"]?.let { Color(it.toInt()) } ?: resolvedMaterials.sectionText
        }
    val rawOutline =
        if (highContrast) {
            Color.White
        } else {
            effectiveAppearance.custom["appOutline"]?.let { Color(it.toInt()) }
                ?: resolvedMaterials.edgeHighlight.copy(alpha = 0.52f)
        }
    val isLight = backdrop.luminance() > 0.5f
    val accent = readableColor(rawAccent, listOf(backdrop, surface), 4.5f)
    val onAccent = readableColor(rawOnPrimary, listOf(accent), 4.5f)
    val ink = readableColor(rawInk, listOf(backdrop, surface, cardSurface, elevatedSurface), 4.5f)
    val muted = readableColor(ink.copy(alpha = 0.82f), listOf(backdrop, surface, cardSurface), 4.5f)
    return SafeSavePalette(
        backdrop = backdrop,
        surface = surface,
        cardSurface = cardSurface,
        elevatedSurface = elevatedSurface,
        goldAccent = accent,
        onGoldAccent = onAccent,
        creamInk = ink,
        mutedInk = muted,
        border = rawOutline,
        successAccent = if (isLight) Color(0xFF1E6B3A) else Color(0xFFA8D88A),
        warningAccent = if (isLight) Color(0xFF8A5A00) else Color(0xFFF3D28A),
        errorAccent = if (isLight) Color(0xFFB3261E) else Color(0xFFF29B9B),
        isLight = isLight,
    )
}

@Composable
internal fun CartdeckSafeSaveTheme(content: @Composable () -> Unit) {
    val appearance = LocalShelfAppearance.current
    val materials = LocalShelfMaterials.current
    val palette = resolveSafeSavePalette(appearance, materials)
    val baseScheme = if (palette.isLight) lightColorScheme() else darkColorScheme()
    val scheme =
        baseScheme.copy(
            primary = palette.goldAccent,
            onPrimary = palette.onGoldAccent,
            primaryContainer = palette.elevatedSurface,
            onPrimaryContainer = palette.creamInk,
            secondary = palette.goldAccent,
            onSecondary = palette.onGoldAccent,
            secondaryContainer = palette.cardSurface,
            onSecondaryContainer = palette.creamInk,
            tertiary = palette.goldAccent,
            onTertiary = palette.onGoldAccent,
            tertiaryContainer = palette.cardSurface,
            onTertiaryContainer = palette.creamInk,
            background = palette.backdrop,
            onBackground = palette.creamInk,
            surface = palette.surface,
            onSurface = palette.creamInk,
            surfaceVariant = palette.cardSurface,
            onSurfaceVariant = palette.mutedInk,
            surfaceContainerLowest = palette.backdrop,
            surfaceContainerLow = palette.surface,
            surfaceContainer = palette.cardSurface,
            surfaceContainerHigh = palette.elevatedSurface,
            surfaceContainerHighest = palette.elevatedSurface,
            outline = palette.border,
            outlineVariant = palette.border.copy(alpha = 0.45f),
            error = palette.errorAccent,
        )
    CompositionLocalProvider(LocalSafeSavePalette provides palette) {
        MaterialTheme(colorScheme = scheme) {
            content()
        }
    }
}

@Composable
internal fun SafeSaveBrandCard(
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalSafeSavePalette.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = if (elevated) palette.elevatedSurface else palette.cardSurface,
        contentColor = palette.creamInk,
        border = BorderStroke(1.dp, palette.border),
        tonalElevation = if (elevated) 2.dp else 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
    }
}

@Composable
internal fun SafeSavePrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalSafeSavePalette.current
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(14.dp),
        colors =
            ButtonDefaults.buttonColors(
                containerColor = palette.goldAccent,
                contentColor = palette.onGoldAccent,
                disabledContainerColor = palette.elevatedSurface.copy(alpha = 0.5f),
                disabledContentColor = palette.mutedInk.copy(alpha = 0.55f),
            ),
    ) {
        Text(label, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun SafeSaveSecondaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalSafeSavePalette.current
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, palette.goldAccent.copy(alpha = if (enabled) 0.75f else 0.3f)),
        colors =
            ButtonDefaults.outlinedButtonColors(
                containerColor = palette.surface.copy(alpha = 0.65f),
                contentColor = palette.goldAccent,
                disabledContentColor = palette.mutedInk.copy(alpha = 0.5f),
            ),
    ) {
        Text(label, fontWeight = FontWeight.Medium)
    }
}

/**
 * Unambiguous, player-facing save import / restore completion receipt (Stage 3B.04).
 *
 * Explicitly separates verified file storage from confirmed in-game recognition
 * and always reports Game, Console, Profile, Save type, Outcome, Existing-progress
 * disposition, and Next action.
 */
internal enum class SaveImportOutcome(val headline: String) {
    IMPORTED_SUCCESSFULLY("Save imported successfully"),
    AWAITING_GAME_ASSOCIATION("Save awaiting game association"),
    FORMAT_INCOMPATIBLE("Save format incompatible"),
    EXISTING_SAVE_PRESERVED("Existing save preserved"),
    COULD_NOT_BE_COMPLETED("Import could not be completed"),
}

internal data class SaveImportReceipt(
    val outcome: SaveImportOutcome,
    val gameTitle: String,
    val consoleLabel: String,
    val profileLabel: String,
    val saveType: String,
    val existingProgressStatus: String,
    val verificationDetail: String,
    val readyToLoadNote: String,
    val nextActionNote: String? = null,
    val importedGame: com.swordfish.lemuroid.lib.library.db.entity.Game? = null,
    val hasAutosaveConflict: Boolean = false,
)

@Composable
internal fun SafeSaveReceiptCard(
    receipt: SaveImportReceipt,
    onDismiss: () -> Unit,
    onOpenLibrary: (() -> Unit)? = null,
    onLaunchFresh: ((com.swordfish.lemuroid.lib.library.db.entity.Game) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSafeSavePalette.current
    val isSuccess = receipt.outcome == SaveImportOutcome.IMPORTED_SUCCESSFULLY
    var showTechnicalDetails by androidx.compose.runtime.remember(receipt) {
        androidx.compose.runtime.mutableStateOf(!isSuccess)
    }
    val accent =
        when (receipt.outcome) {
            SaveImportOutcome.IMPORTED_SUCCESSFULLY -> palette.successAccent
            SaveImportOutcome.AWAITING_GAME_ASSOCIATION,
            SaveImportOutcome.EXISTING_SAVE_PRESERVED,
            -> palette.warningAccent
            SaveImportOutcome.FORMAT_INCOMPATIBLE,
            SaveImportOutcome.COULD_NOT_BE_COMPLETED,
            -> palette.errorAccent
        }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = palette.elevatedSurface,
        contentColor = palette.creamInk,
        border = BorderStroke(1.5.dp, accent.copy(alpha = 0.85f)),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                receipt.outcome.headline,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = accent,
            )
            ReceiptLine("Game", receipt.gameTitle)
            ReceiptLine("Console", receipt.consoleLabel)
            ReceiptLine("Player", receipt.profileLabel)
            ReceiptLine("Save type", receipt.saveType)
            ReceiptLine("Previous progress", receipt.existingProgressStatus)
            Text(
                receipt.readyToLoadNote,
                style = MaterialTheme.typography.bodySmall,
                color = palette.creamInk,
            )
            if (receipt.hasAutosaveConflict && isSuccess) {
                Text(
                    "Automatic resume state kept safely: tap Launch Fresh below so the game boots directly " +
                        "from your imported battery save.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.warningAccent,
                )
            }
            val launchTarget = receipt.importedGame
            if (isSuccess && launchTarget != null && onLaunchFresh != null) {
                SafeSavePrimaryButton(
                    label = "Launch Fresh (Load Imported Save)",
                    onClick = { onLaunchFresh(launchTarget) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // Technical details (filename, bytes, SHA-256, rollback) cleanly tucked behind expandable disclosure (B4)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = palette.cardSurface.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, palette.border.copy(alpha = 0.5f)),
            ) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    TextButton(
                        onClick = { showTechnicalDetails = !showTechnicalDetails },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (showTechnicalDetails) {
                                "Hide technical details & rollback ▲"
                            } else {
                                "Technical details & rollback ▼"
                            },
                            color = palette.goldAccent,
                        )
                    }
                    if (showTechnicalDetails) {
                        Column(
                            modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            ReceiptLine("Verification", receipt.verificationDetail)
                            receipt.nextActionNote?.let { next ->
                                Text(
                                    next,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.mutedInk,
                                )
                            }
                            if (onOpenLibrary != null) {
                                TextButton(onClick = onOpenLibrary) {
                                    Text("Backup library & rollback", color = palette.goldAccent)
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Dismiss", color = palette.creamInk)
                }
            }
        }
    }
}

@Composable
private fun ReceiptLine(
    label: String,
    value: String,
) {
    val palette = LocalSafeSavePalette.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "$label:",
            style = MaterialTheme.typography.labelMedium,
            color = palette.goldAccent,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = palette.creamInk,
        )
    }
}

@Composable
internal fun SafeSaveStatusBanner(
    text: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
) {
    val palette = LocalSafeSavePalette.current
    val borderColor = if (isError) palette.errorAccent else palette.goldAccent
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = palette.cardSurface,
        border = BorderStroke(1.dp, borderColor.copy(alpha = 0.65f)),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) palette.errorAccent else palette.creamInk,
        )
    }
}

internal fun safeSaveBackdropModifier(palette: SafeSavePalette): Modifier = Modifier.background(palette.backdrop)
