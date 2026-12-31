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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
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
import com.swordfish.lemuroid.app.shared.input.AlertDialog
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
    landscape: Boolean = false,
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
    val glass = resolved.tokens.glass
    val button = resolved.tokens.button
    val accent = resolved.tokens.accent
    val ink = resolved.tokens.onChassis
    val materials = shelfMaterials(appearance)
    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(12.dp))
                .background(materials.roomBackdrop)
                .border(1.dp, materials.sectionDivider.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                .padding(10.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (!appearance.highContrast && resolved.patternId != CartdeckSurfaceDesign.PATTERN_NONE) {
            Canvas(Modifier.fillMaxSize()) {
                drawCartdeckSurfaceDesign(
                    resolved.patternId,
                    CartdeckSurfaceDesign.STAMP_NONE,
                    Rect(Offset.Zero, size),
                    emptyList(),
                    accent,
                    ink,
                    32.dp.toPx(),
                    0f,
                )
            }
        }
        val targetAspect = if (landscape) 1.92f else 0.58f
        val availW = maxWidth
        val availH = maxHeight
        val frameW =
            if (availW / availH > targetAspect) {
                availH * targetAspect
            } else {
                availW
            }
        val frameH = frameW / targetAspect
        val frameCorner = if (landscape) 20.dp else 16.dp
        val borderColor =
            if (appearance.highContrast) {
                Color.White
            } else {
                readableColor(bezel, listOf(materials.roomBackdrop), 1.8f)
            }
        Box(
            modifier =
                Modifier
                    .size(frameW, frameH)
                    .clip(RoundedCornerShape(frameCorner))
                    .background(chassis)
                    .border(2.dp, borderColor, RoundedCornerShape(frameCorner)),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val screenOuter =
                    if (landscape) {
                        Rect(w * 0.24f, h * 0.11f, w * 0.76f, h * 0.89f)
                    } else {
                        Rect(w * 0.08f, h * 0.06f, w * 0.92f, h * 0.47f)
                    }
                val screenInner =
                    Rect(
                        screenOuter.left + w * (if (landscape) 0.025f else 0.045f),
                        screenOuter.top + h * (if (landscape) 0.06f else 0.032f),
                        screenOuter.right - w * (if (landscape) 0.025f else 0.045f),
                        screenOuter.bottom - h * (if (landscape) 0.06f else 0.032f),
                    )
                val leftControls =
                    if (landscape) {
                        Rect(w * 0.03f, h * 0.16f, w * 0.22f, h * 0.86f)
                    } else {
                        Rect(w * 0.08f, h * 0.54f, w * 0.46f, h * 0.86f)
                    }
                val rightControls =
                    if (landscape) {
                        Rect(w * 0.78f, h * 0.16f, w * 0.97f, h * 0.86f)
                    } else {
                        Rect(w * 0.54f, h * 0.54f, w * 0.92f, h * 0.86f)
                    }
                val exclusions = listOf(screenOuter, leftControls, rightControls)

                drawCartdeckSurfaceDesign(
                    patternId = resolved.patternId,
                    stampId = resolved.stampId,
                    patternTint = resolved.tokens.details["patternInk"],
                    sealTint = resolved.tokens.details["engravingInk"],
                    frame = Rect(0f, 0f, w, h),
                    exclusions = exclusions,
                    lineColour = accent,
                    stampColour = ink,
                    cellSize = maxOf(10.dp.toPx(), minOf(w, h) / 6f),
                    clearance = 2.dp.toPx(),
                    finishId = resolved.finishId,
                )

                // L / R machined shoulder bumpers
                val shoulderW = if (landscape) w * 0.15f else w * 0.24f
                val shoulderH = maxOf(3.dp.toPx(), h * 0.024f)
                drawRoundRect(
                    color = secondary,
                    topLeft = Offset(w * 0.06f, 1.5.dp.toPx()),
                    size = Size(shoulderW, shoulderH),
                    cornerRadius = CornerRadius(shoulderH),
                )
                drawRoundRect(
                    color = secondary,
                    topLeft = Offset(w * 0.94f - shoulderW, 1.5.dp.toPx()),
                    size = Size(shoulderW, shoulderH),
                    cornerRadius = CornerRadius(shoulderH),
                )

                // Production recessed gameplay bezel + glass viewport
                drawRoundRect(
                    color = bezel,
                    topLeft = screenOuter.topLeft,
                    size = screenOuter.size,
                    cornerRadius = CornerRadius(8.dp.toPx()),
                )
                drawRoundRect(
                    color = glass,
                    topLeft = screenInner.topLeft,
                    size = screenInner.size,
                    cornerRadius = CornerRadius(5.dp.toPx()),
                )
                // Representative in-game viewport framing (subtle horizon & active scanlines, never garish)
                val accentOnGlass = readableColor(accent, listOf(glass), 3.0f)
                val sw = screenInner.width
                val sh = screenInner.height
                drawRoundRect(
                    color = accentOnGlass.copy(alpha = 0.14f),
                    topLeft = Offset(screenInner.left + sw * 0.06f, screenInner.top + sh * 0.56f),
                    size = Size(sw * 0.88f, sh * 0.34f),
                    cornerRadius = CornerRadius(3.dp.toPx()),
                )
                drawCircle(
                    color = accentOnGlass.copy(alpha = 0.65f),
                    radius = minOf(sw, sh) * 0.11f,
                    center = Offset(screenInner.left + sw * 0.24f, screenInner.top + sh * 0.34f),
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.14f),
                    topLeft = Offset(screenInner.left + sw * 0.44f, screenInner.top + sh * 0.28f),
                    size = Size(sw * 0.44f, sh * 0.10f),
                    cornerRadius = CornerRadius(2.dp.toPx()),
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.10f),
                    topLeft = Offset(screenInner.left + sw * 0.44f, screenInner.top + sh * 0.43f),
                    size = Size(sw * 0.30f, sh * 0.08f),
                    cornerRadius = CornerRadius(2.dp.toPx()),
                )
                // Power indicator LED on bezel
                drawCircle(
                    color = accent,
                    radius = maxOf(1.8.dp.toPx(), minOf(w, h) * 0.012f),
                    center =
                        Offset(
                            screenOuter.left + (screenInner.left - screenOuter.left) * 0.5f,
                            screenOuter.top + screenOuter.height * 0.22f,
                        ),
                )

                // Directional D-pad
                val dpadCenter =
                    if (landscape) {
                        Offset(w * 0.125f, h * 0.43f)
                    } else {
                        Offset(w * 0.26f, h * 0.68f)
                    }
                val dUnit = if (landscape) minOf(w * 0.048f, h * 0.125f) else minOf(w * 0.095f, h * 0.062f)
                val dpadFill = if (appearance.highContrast) Color.White else bezel
                val dpadAccent = readableColor(accent, listOf(dpadFill), 2.5f)
                drawRoundRect(
                    color = dpadFill,
                    topLeft = Offset(dpadCenter.x - dUnit * 1.45f, dpadCenter.y - dUnit * 0.46f),
                    size = Size(dUnit * 2.9f, dUnit * 0.92f),
                    cornerRadius = CornerRadius(dUnit * 0.28f),
                )
                drawRoundRect(
                    color = dpadFill,
                    topLeft = Offset(dpadCenter.x - dUnit * 0.46f, dpadCenter.y - dUnit * 1.45f),
                    size = Size(dUnit * 0.92f, dUnit * 2.9f),
                    cornerRadius = CornerRadius(dUnit * 0.28f),
                )
                drawCircle(
                    color = dpadAccent.copy(alpha = 0.65f),
                    radius = dUnit * 0.26f,
                    center = dpadCenter,
                )

                // ABXY diamond face buttons
                val faceCenter =
                    if (landscape) {
                        Offset(w * 0.875f, h * 0.43f)
                    } else {
                        Offset(w * 0.74f, h * 0.68f)
                    }
                val faceSpread = dUnit * 1.12f
                val btnR = dUnit * 0.54f
                for ((ox, oy) in listOf(0f to -1f, 1f to 0f, -1f to 0f, 0f to 1f)) {
                    val c = Offset(faceCenter.x + ox * faceSpread, faceCenter.y + oy * faceSpread)
                    drawCircle(bezel, radius = btnR * 1.18f, center = c)
                    drawCircle(button, radius = btnR, center = c)
                    drawCircle(
                        ink.copy(alpha = 0.28f),
                        radius = btnR * 0.92f,
                        center = c,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }

                // Landscape dual thumbsticks OR Portrait center Select/Start/Menu system pills
                if (landscape) {
                    val stickR = dUnit * 0.82f
                    listOf(Offset(w * 0.145f, h * 0.72f), Offset(w * 0.855f, h * 0.72f)).forEach { c ->
                        drawCircle(bezel, radius = stickR * 1.18f, center = c)
                        drawCircle(secondary, radius = stickR, center = c)
                        drawCircle(
                            accent.copy(alpha = 0.65f),
                            radius = stickR * 0.74f,
                            center = c,
                            style = Stroke(width = 1.2.dp.toPx()),
                        )
                    }
                    // System pills (Menu left, CARTLINK right)
                    drawRoundRect(
                        color = bezel,
                        topLeft = Offset(w * 0.055f, h * 0.84f),
                        size = Size(w * 0.09f, h * 0.05f),
                        cornerRadius = CornerRadius(h * 0.025f),
                    )
                    drawRoundRect(
                        color = accent,
                        topLeft = Offset(w * 0.855f, h * 0.84f),
                        size = Size(w * 0.09f, h * 0.05f),
                        cornerRadius = CornerRadius(h * 0.025f),
                    )
                } else {
                    // Select / Menu / Start center pill row + speaker dots
                    val pillW = w * 0.16f
                    val pillH = maxOf(4.dp.toPx(), h * 0.024f)
                    val pillY = h * 0.885f
                    drawRoundRect(
                        color = bezel,
                        topLeft = Offset(w * 0.27f, pillY),
                        size = Size(pillW, pillH),
                        cornerRadius = CornerRadius(pillH),
                    )
                    drawRoundRect(
                        color = accent,
                        topLeft = Offset(w * 0.455f, pillY - pillH * 0.12f),
                        size = Size(w * 0.09f, pillH * 1.24f),
                        cornerRadius = CornerRadius(pillH),
                    )
                    drawRoundRect(
                        color = bezel,
                        topLeft = Offset(w * 0.57f, pillY),
                        size = Size(pillW, pillH),
                        cornerRadius = CornerRadius(pillH),
                    )
                    // Subtle speaker grille pips at bottom-right
                    val grilleColor = readableColor(ink, listOf(chassis), 3.0f).copy(alpha = 0.35f)
                    repeat(3) { idx ->
                        drawLine(
                            color = grilleColor,
                            start = Offset(w * (0.76f + idx * 0.045f), h * 0.945f),
                            end = Offset(w * (0.80f + idx * 0.045f), h * 0.925f),
                            strokeWidth = 1.6.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }

                drawCartdeckLighting(
                    lighting = appearance.lighting,
                    accent = accent,
                    video = screenOuter,
                    controls = listOf(leftControls, rightControls),
                    brand = emptyList(),
                    highContrast = appearance.highContrast,
                    thickness = 2.75.dp.toPx(),
                    clearance = 2.dp.toPx(),
                )
            }
            if (appearance.decal != null && !appearance.highContrast) {
                val density = LocalDensity.current
                val w = with(density) { frameW.toPx() }
                val h = with(density) { frameH.toPx() }
                CartdeckDecalLayer(
                    decal = appearance.decal,
                    exclusions =
                        if (landscape) {
                            listOf(
                                Rect(w * 0.24f, h * 0.11f, w * 0.76f, h * 0.89f),
                                Rect(w * 0.03f, h * 0.16f, w * 0.22f, h * 0.86f),
                                Rect(w * 0.78f, h * 0.16f, w * 0.97f, h * 0.86f),
                            )
                        } else {
                            listOf(
                                Rect(w * 0.08f, h * 0.06f, w * 0.92f, h * 0.47f),
                                Rect(w * 0.08f, h * 0.54f, w * 0.46f, h * 0.86f),
                                Rect(w * 0.54f, h * 0.54f, w * 0.92f, h * 0.86f),
                            )
                        },
                )
            }
        }
    }
}

/** Unified Studio entry point replacing the legacy appearance sheet without duplicating persistence. */
@Composable
internal fun ShelfAppearanceEditor(
    sections: List<ShelfSection> = emptyList(),
    appearance: ShelfAppearance,
    onDismiss: () -> Unit,
    onSave: (ShelfAppearance, Map<String, ShelfBanner?>) -> Unit,
    initialDestination: StudioDestination = StudioDestination.HOME,
    exchange: DesignExchange? = null,
    initialCreatorDomain: CreatorDomain = CreatorDomain.HARDWARE,
    playerName: String = "Owner",
    playerKind: ProfileKind = ProfileKind.MANAGER,
    playerIdentity: CartProfileIdentity = CartProfileIdentity(),
    canEditIdentity: Boolean = true,
    onSaveIdentity: ((CartProfileIdentity) -> Unit)? = null,
    onSwitchPlayer: (() -> Unit)? = null,
) {
    CustomisationStudioDialog(
        sections = sections,
        appearance = appearance,
        onDismiss = onDismiss,
        onSave = { onSave(it, emptyMap()) },
        onPublish = onSave,
        initialDestination = initialDestination,
        initialCreatorDomain = initialCreatorDomain, exchange = exchange,
        playerName = playerName,
        playerKind = playerKind,
        playerIdentity = playerIdentity,
        canEditIdentity = canEditIdentity,
        onSaveIdentity = onSaveIdentity,
        onSwitchPlayer = onSwitchPlayer,
    )
}
