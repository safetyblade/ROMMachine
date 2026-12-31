package com.swordfish.lemuroid.app.mobile.shared.compose.ui

import android.content.SharedPreferences
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.swordfish.lemuroid.lib.library.db.entity.Game

internal enum class CoverMode(val label: String) {
    SMART("Automatic"),
    ARTWORK("Artwork Backdrop"),
    COLOUR("Colour Backdrop"),
    FILL("Cover Fill"),
    ORIGINAL("Original"),
    CUSTOM("Custom Position"),
}

internal data class CoverPlacement(
    val mode: CoverMode = CoverMode.SMART,
    val zoom: Float = 1f,
    val x: Float = 0f,
    val y: Float = 0f,
    val signature: Boolean = false,
) {
    fun encode() = listOf(mode.name, zoom, x, y).joinToString("|") + if (signature) "|SIGNATURE" else ""

    companion object {
        fun read(encoded: String?): CoverPlacement {
            val parts = encoded?.split('|') ?: return CoverPlacement()
            if (parts.size !in 4..5) return CoverPlacement()
            val mode = CoverMode.entries.firstOrNull { it.name == parts[0] } ?: return CoverPlacement()

            fun number(
                i: Int,
                range: ClosedFloatingPointRange<Float>,
                fallback: Float,
            ) = parts[i].toFloatOrNull()?.takeIf { it in range } ?: fallback
            return CoverPlacement(
                mode,
                number(1, 1f..3f, 1f),
                number(2, -1f..1f, 0f),
                number(3, -1f..1f, 0f),
                parts.getOrNull(4) == "SIGNATURE",
            )
        }
    }
}

internal val LocalCoverPreview = staticCompositionLocalOf<CoverPlacement?> { null }

@Composable
private fun preferences() = LocalContext.current.getSharedPreferences("cartridge-cover-placement", 0)

@Composable
internal fun coverPlacement(id: String): CoverPlacement {
    LocalCoverPreview.current?.let { return it }
    val prefs = preferences()
    var value by remember(prefs, id) { mutableStateOf(CoverPlacement.read(prefs.getString(id, null))) }
    DisposableEffect(prefs, id) {
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == id) value = CoverPlacement.read(prefs.getString(id, null))
            }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return value
}

private val handheldSystems =
    setOf(
        "gb",
        "gbc",
        "gba",
        "nds",
        "ds",
        "3ds",
        "n3ds",
    )

internal fun handheldCover(systemId: String) = systemId in handheldSystems

// Average small grids away from spine logos. Never project the cover text into the margins.
internal fun coverTones(image: android.graphics.Bitmap): List<Color> =
    listOf(1, 5).map { start ->
        var r = 0
        var g = 0
        var b = 0
        var count = 0
        for (y in start..start + 3) for (x in 3..8) {
            val pixel = image.getPixel(x * image.width / 10, y * image.height / 10)
            if (pixel ushr 24 < 128) continue
            r += pixel ushr 16 and 255
            g += pixel ushr 8 and 255
            b += pixel and 255
            count++
        }
        if (count == 0) Color.Transparent else Color(r / count, g / count, b / count)
    }

@Composable
internal fun CoverPicture(
    artwork: ImageRequest?,
    placement: CoverPlacement,
    systemId: String,
    onLoaded: (Boolean) -> Unit,
) {
    var painter by remember(artwork) { mutableStateOf<Painter?>(null) }
    var tones by remember(artwork) { mutableStateOf<List<Color>?>(null) }
    val custom = placement.mode == CoverMode.CUSTOM
    val fill = placement.mode == CoverMode.FILL || custom
    // Reuse the decoded foreground. No second request, bitmap copy or blur pass.
    val proportion =
        painter?.intrinsicSize?.let {
            if (it == androidx.compose.ui.geometry.Size.Unspecified) null else it.width / it.height
        }
    val colour =
        placement.mode == CoverMode.COLOUR ||
            (placement.mode == CoverMode.SMART && handheldCover(systemId) && (proportion ?: 1f) <= 1.25f)
    if (!fill && placement.mode != CoverMode.ORIGINAL) {
        painter?.let {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primaryContainer)) {
                if (colour) {
                    val colors =
                        tones ?: listOf(
                            MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.secondaryContainer,
                        )
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(colors)))
                } else {
                    Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.47f)
                }
            }
        }
    }
    AsyncImage(
        model =
            remember(artwork, placement.mode == CoverMode.COLOUR) {
                if (placement.mode == CoverMode.COLOUR) {
                    artwork?.newBuilder()?.allowHardware(
                        false,
                    )?.build()
                } else {
                    artwork
                }
            },
        contentDescription = null,
        contentScale = if (fill) ContentScale.Crop else ContentScale.Fit,
        alignment = if (custom) BiasAlignment(placement.x, placement.y) else Alignment.Center,
        onSuccess = {
            painter = it.painter
            val image = (it.result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
            if (image != null && !image.isRecycled &&
                (android.os.Build.VERSION.SDK_INT < 26 || image.config != android.graphics.Bitmap.Config.HARDWARE)
            ) {
                tones = coverTones(image)
            }
            onLoaded(true)
        },
        onError = {
            painter = null
            onLoaded(false)
        },
        modifier =
            Modifier.fillMaxSize().then(
                if (custom) {
                    Modifier.graphicsLayer {
                        scaleX = placement.zoom
                        scaleY = placement.zoom
                        translationX = -placement.x * (scaleX - 1) * size.width / 2
                        translationY = -placement.y * (scaleY - 1) * size.height / 2
                    }
                } else {
                    Modifier
                },
            ),
    )
    if (placement.signature) CoverSignature()
}

@Composable
internal fun CoverEditor(
    game: Game,
    onPreview: (CoverPlacement) -> Unit = {},
) {
    val prefs = preferences()
    val id = game.cartridgeId
    val saved = coverPlacement(id)
    var encoded by rememberSaveable(id) { mutableStateOf(saved.encode()) }
    val draft = remember(encoded) { CoverPlacement.read(encoded) }
    androidx.compose.runtime.SideEffect { onPreview(draft) }
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 580
    val preview: @Composable () -> Unit = {
        CompositionLocalProvider(LocalCoverPreview provides draft) {
            CartridgeFront(game, Modifier.width(148.dp))
        }
    }
    Text("Artwork framing", style = MaterialTheme.typography.titleMedium)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (wide)preview()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!wide)Box(Modifier.align(Alignment.CenterHorizontally)) { preview() }
            Text("Artwork treatment", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (signature in listOf(false, true)) {
                    val label = if (signature) "CARTDECK Signature" else "Original"
                    FilterChip(
                        selected = draft.signature == signature,
                        onClick = { encoded = draft.copy(signature = signature).encode() },
                        label = { Text(label) },
                        modifier =
                            Modifier.weight(1f).heightIn(min = 48.dp).semantics {
                                contentDescription = "Artwork treatment $label"
                            },
                    )
                }
            }
            Text("Image fit", style = MaterialTheme.typography.titleSmall)
            CoverMode.entries.chunked(2).forEach { modes ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    modes.forEach { mode ->
                        FilterChip(
                            selected = draft.mode == mode,
                            onClick = { encoded = draft.copy(mode = mode).encode() },
                            label = { Text(mode.label) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        )
                    }
                }
            }
            if (draft.mode == CoverMode.CUSTOM) {
                fun label(i: Int) = listOf("Zoom", "Horizontal", "Vertical")[i]
                listOf(draft.zoom, draft.x, draft.y).forEachIndexed { i, v ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("${label(i)}  ${(v * 100).toInt()}%", modifier = Modifier.width(116.dp))
                        Slider(
                            value = v,
                            onValueChange = { n ->
                                encoded =
                                    when (i) {
                                        0 -> draft.copy(zoom = n)
                                        1 -> draft.copy(x = n)
                                        else -> draft.copy(y = n)
                                    }.encode()
                            },
                            valueRange = if (i == 0) 1f..3f else -1f..1f,
                            modifier = Modifier.weight(1f).semantics { contentDescription = label(i) },
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = draft != saved,
                    onClick = { prefs.edit().putString(id, encoded).apply() },
                ) { Text("Save framing") }
                TextButton(onClick = { encoded = CoverPlacement(signature = draft.signature).encode() }) {
                    Text("Reset framing")
                }
            }
            Text(
                if (saved == draft)"Saved framing" else "Preview · Save to keep changes",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    ArtworkTools(game, draft)
}
