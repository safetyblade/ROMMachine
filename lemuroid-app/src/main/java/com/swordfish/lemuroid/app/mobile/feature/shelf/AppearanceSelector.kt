package com.swordfish.lemuroid.app.mobile.feature.shelf

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartdeckEditionPreset
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartdeckAppearance
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartdeckEdition
import com.swordfish.lemuroid.app.shared.profile.CartProfileIdentity
import com.swordfish.lemuroid.app.shared.profile.ProfileKind

/** Runtime swatches are resolved from the same generated resources used by the cartridges. */
@Composable
internal fun studioPresetRoles(id: String): Map<String, Color> {
    val ctx = LocalContext.current
    val t = ctx.resolveCartdeckEdition(cartdeckEditionPreset(id))
    val s = canonicalShelfMaterials(id)
    return mapOf(
        "chassis" to t.chassis,
        "secondary" to t.secondary,
        "bezel" to t.bezel,
        "glass" to t.glass,
        "button" to t.button,
        "accent" to t.accent,
        "onChassis" to t.onChassis,
        "onButton" to t.onButton,
        "focus" to t.focus,
        "roomBackdrop" to s.roomBackdrop,
        "shelfBackboard" to s.shelfBackboard,
        "shelfDeck" to s.shelfDeck,
        "shelfLip" to s.shelfLip,
        "shelfGroove" to s.shelfGroove,
        "edgeHighlight" to s.edgeHighlight,
        "shelfShadow" to s.shelfShadow,
        "sectionDivider" to s.sectionDivider,
        "vacantCell" to s.vacantCell,
        "sectionText" to s.sectionText,
        "focusOutline" to s.focusOutline,
        "interactionAccent" to s.interactionAccent,
        "appBackground" to s.roomBackdrop,
        "appSurface" to s.shelfBackboard,
        "appSurfaceVariant" to s.shelfDeck,
        "appOnBackground" to s.sectionText,
        "appOnSurface" to s.sectionText,
        "appPrimary" to s.interactionAccent,
        "appOnPrimary" to s.roomBackdrop,
        "appOutline" to s.sectionDivider,
    )
}

internal fun studioColourHex(color: Color): String = "#%06X".format(color.toArgb() and 0xFFFFFF)

internal fun studioLongColour(color: Color): Long = color.toArgb().toLong() and 0xFFFFFFFFL

internal data class StudioNamedColour(val name: String, val colour: Color)

private val studioNamedColours =
    listOf(
        StudioNamedColour("Black", Color(0xFF111318)),
        StudioNamedColour("Graphite", Color(0xFF303B49)),
        StudioNamedColour("Slate", Color(0xFF65758A)),
        StudioNamedColour("Silver", Color(0xFFBFC6D0)),
        StudioNamedColour("Ivory", Color(0xFFF0E4D1)),
        StudioNamedColour("White", Color(0xFFFFFFFF)),
        StudioNamedColour("Burgundy", Color(0xFF641F38)),
        StudioNamedColour("Crimson", Color(0xFFA62E43)),
        StudioNamedColour("Coral", Color(0xFFEC7567)),
        StudioNamedColour("Rose", Color(0xFFF2A9C9)),
        StudioNamedColour("Plum", Color(0xFF492E5C)),
        StudioNamedColour("Amethyst", Color(0xFF7855A3)),
        StudioNamedColour("Lavender", Color(0xFFB4A0E0)),
        StudioNamedColour("Midnight navy", Color(0xFF18233A)),
        StudioNamedColour("Indigo", Color(0xFF354A77)),
        StudioNamedColour("Cobalt", Color(0xFF315FBE)),
        StudioNamedColour("Sky blue", Color(0xFF86BCF1)),
        StudioNamedColour("Deep teal", Color(0xFF194B53)),
        StudioNamedColour("Aqua", Color(0xFF4ED8C4)),
        StudioNamedColour("Forest", Color(0xFF254537)),
        StudioNamedColour("Sage", Color(0xFF9BC7A8)),
        StudioNamedColour("Lime", Color(0xFFD4F47D)),
        StudioNamedColour("Chocolate", Color(0xFF51443E)),
        StudioNamedColour("Copper", Color(0xFFD18C60)),
        StudioNamedColour("Terracotta", Color(0xFFB65D38)),
        StudioNamedColour("Amber", Color(0xFFE5A13A)),
        StudioNamedColour("Antique gold", Color(0xFFD9B477)),
        StudioNamedColour("Sand", Color(0xFFD9D1C8)),
        StudioNamedColour("Thunder yellow", Color(0xFFFFDA24)),
        StudioNamedColour("Yellow", Color(0xFFF9DC68)),
    )

internal fun studioColourName(colour: Color): String =
    studioNamedColours.firstOrNull { it.colour.toArgb() == colour.toArgb() }?.name ?: "Custom colour"

@Composable
internal fun StudioColourPickerDialog(
    role: String,
    current: Color,
    defaults: List<StudioNamedColour>,
    onChoose: (Color) -> Unit,
    onDismiss: () -> Unit,
    warning: String? = null,
) {
    var advanced by remember(role) { mutableStateOf(false) }
    var blend by remember(role) { mutableStateOf(false) }
    var typed by remember(role) { mutableStateOf(studioColourHex(current)) }
    val initial =
        remember(role, current) {
            FloatArray(3).also { android.graphics.Color.colorToHSV(current.toArgb(), it) }
        }
    var hue by remember(role, current) { mutableStateOf(initial[0]) }
    var saturation by remember(role, current) { mutableStateOf(initial[1]) }
    var brightness by remember(role, current) { mutableStateOf(initial[2]) }
    val mixed = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, brightness)))
    val valid = typed.matches(Regex("#[0-9a-fA-F]{6}"))
    val recommended = (listOf(StudioNamedColour("Current", current)) + defaults).distinctBy { it.colour.toArgb() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose " + role.replace(Regex("([a-z])([A-Z])"), "$1 $2").lowercase()) },
        text = {
            Column(
                Modifier.heightIn(max = 450.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Recommended colours", style = MaterialTheme.typography.titleSmall)
                StudioColourSwatchRows(recommended.take(12), current, onChoose)
                HorizontalDivider()
                Text("Colour palette", style = MaterialTheme.typography.titleSmall)
                StudioColourSwatchRows(studioNamedColours, current, onChoose)
                TextButton(onClick = { blend = !blend }) {
                    Text(if (blend) "Hide HSV mixer" else "HSV colour mixer")
                }
                if (blend) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(64.dp)
                                .background(mixed, RoundedCornerShape(8.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)),
                        )
                        Text("Your colour · ${studioColourHex(mixed)}", Modifier.padding(start = 12.dp))
                    }
                    Text("Hue")
                    Slider(value = hue, onValueChange = { hue = it }, valueRange = 0f..359f)
                    Text("Saturation")
                    Slider(value = saturation, onValueChange = { saturation = it })
                    Text("Brightness")
                    Slider(value = brightness, onValueChange = { brightness = it })
                    TextButton(onClick = { onChoose(mixed) }) { Text("Use mixed colour") }
                }
                TextButton(onClick = { advanced = !advanced }) {
                    Text(if (advanced) "Hide HEX code" else "Advanced · HEX code")
                }
                if (advanced) {
                    OutlinedTextField(
                        value = typed,
                        onValueChange = { typed = it.take(7) },
                        label = { Text("Hex") },
                        isError = !valid,
                        singleLine = true,
                    )
                    TextButton(
                        enabled = valid,
                        onClick = { onChoose(Color(android.graphics.Color.parseColor(typed))) },
                    ) { Text("Use colour") }
                }
                warning?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun StudioColourSwatchRows(
    choices: List<StudioNamedColour>,
    current: Color,
    onChoose: (Color) -> Unit,
) {
    choices.chunked(3).forEach { chunk ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            chunk.forEach { choice ->
                val active = choice.colour.toArgb() == current.toArgb()
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(min = 72.dp)
                            .clickable { onChoose(choice.colour) }
                            .semantics {
                                selected = active
                                contentDescription = choice.name
                            },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .background(choice.colour, CircleShape)
                            .border(
                                if (active) 3.dp else 1.dp,
                                if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                CircleShape,
                            ),
                    )
                    Text(choice.name, style = MaterialTheme.typography.labelSmall, maxLines = 2)
                }
            }
            repeat(3 - chunk.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** Live console preview using the SAME saved chassis, button, bezel, accent and finish roles as gameplay. */
@Composable
internal fun CartdeckConsoleHardwarePreview(
    appearance: ShelfAppearance,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resolved =
        remember(context, appearance) {
            resolveCartdeckAppearance(
                appearance,
                context.resolveCartdeckEdition(cartdeckEditionPreset(appearance.edition)),
            )
        }
    val chassis = resolved.tokens.chassis
    val secondary = resolved.tokens.secondary
    val bezel = resolved.tokens.bezel
    val button = resolved.tokens.button
    val accent = resolved.tokens.accent
    val ink = resolved.tokens.onChassis
    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxWidth()
                .height(height)
                .background(chassis, RoundedCornerShape(10.dp))
                .border(2.dp, bezel, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().padding(9.dp)) {
            val w = size.width
            val h = size.height
            drawCartdeckSurfaceDesign(
                patternId = resolved.patternId,
                stampId = resolved.stampId,
                frame = Rect(0f, 0f, w, h),
                exclusions =
                    listOf(
                        Rect(w * 0.12f, h * 0.07f, w * 0.88f, h * 0.49f),
                        Rect(w * 0.15f, h * 0.57f, w * 0.47f, h),
                        Rect(w * 0.51f, h * 0.52f, w * 0.93f, h),
                    ),
                lineColour = accent,
                stampColour = ink,
                cellSize = maxOf(11.dp.toPx(), minOf(w, h) / 5f),
                clearance = 2.dp.toPx(),
                finishId = resolved.finishId,
            )
            drawRoundRect(
                secondary,
                topLeft = Offset(w * 0.12f, h * 0.07f),
                size = Size(w * 0.76f, h * 0.40f),
                cornerRadius = CornerRadius(7.dp.toPx()),
            )
            drawRoundRect(
                bezel,
                topLeft = Offset(w * 0.17f, h * 0.11f),
                size = Size(w * 0.66f, h * 0.31f),
                cornerRadius = CornerRadius(5.dp.toPx()),
                style = Stroke(width = 2.dp.toPx()),
            )
            val d = h * 0.13f
            val dx = w * 0.31f
            val dy = h * 0.73f
            drawRoundRect(
                accent,
                topLeft = Offset(dx - d * 1.25f, dy - d * 0.35f),
                size = Size(d * 2.5f, d * 0.7f),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
            drawRoundRect(
                accent,
                topLeft = Offset(dx - d * 0.35f, dy - d * 1.25f),
                size = Size(d * 0.7f, d * 2.5f),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
            for ((cx, cy) in listOf(
                0.67f to 0.62f,
                0.78f to 0.75f,
                0.56f to 0.75f,
                0.67f to 0.88f,
            )) {
                drawCircle(bezel, radius = d * 0.68f, center = Offset(w * cx, h * cy))
                drawCircle(button, radius = d * 0.52f, center = Offset(w * cx, h * cy))
                drawCircle(
                    ink.copy(alpha = 0.20f),
                    radius = d * 0.48f,
                    center = Offset(w * cx, h * cy),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            drawCartdeckLighting(
                lighting = appearance.lighting,
                accent = accent,
                video = Rect(w * 0.12f, h * 0.07f, w * 0.88f, h * 0.49f),
                controls =
                    listOf(
                        Rect(w * 0.17f, h * 0.58f, w * 0.48f, h * 0.96f),
                        Rect(w * 0.54f, h * 0.51f, w * 0.92f, h * 0.99f),
                    ),
                brand = emptyList(),
                highContrast = appearance.highContrast,
                thickness = 1.5.dp.toPx(),
                clearance = 2.5.dp.toPx(),
            )
        }
        if (appearance.decal != null && !appearance.highContrast) {
            val density = LocalDensity.current
            val w = with(density) { maxWidth.toPx() }
            val h = with(density) { maxHeight.toPx() }
            CartdeckDecalLayer(
                decal = appearance.decal,
                exclusions =
                    listOf(
                        Rect(w * 0.12f, h * 0.07f, w * 0.88f, h * 0.49f),
                        Rect(w * 0.15f, h * 0.57f, w * 0.47f, h),
                        Rect(w * 0.51f, h * 0.52f, w * 0.93f, h),
                    ),
            )
        }
    }
}

/** Unified Studio entry point replacing the legacy appearance sheet without duplicating persistence. */
@Composable
internal fun ShelfAppearanceEditor(
    appearance: ShelfAppearance,
    onDismiss: () -> Unit,
    onSave: (ShelfAppearance) -> Unit,
    initialDestination: StudioDestination = StudioDestination.HOME,
    initialCreatorDomain: CreatorDomain = CreatorDomain.HARDWARE,
    playerName: String = "Owner",
    playerKind: ProfileKind = ProfileKind.MANAGER,
    playerIdentity: CartProfileIdentity = CartProfileIdentity(),
    canEditIdentity: Boolean = true,
    onSaveIdentity: ((CartProfileIdentity) -> Unit)? = null,
    onSwitchPlayer: (() -> Unit)? = null,
) {
    CustomisationStudioDialog(
        appearance = appearance,
        onDismiss = onDismiss,
        onSave = onSave,
        initialDestination = initialDestination,
        initialCreatorDomain = initialCreatorDomain,
        playerName = playerName,
        playerKind = playerKind,
        playerIdentity = playerIdentity,
        canEditIdentity = canEditIdentity,
        onSaveIdentity = onSaveIdentity,
        onSwitchPlayer = onSwitchPlayer,
    )
}
