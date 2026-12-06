package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Read-only research catalogue. An entry becomes selectable only after real renderer integration. */
@Composable
internal fun SmartVisualFutureCatalogue() {
    val groups =
        listOf(
            "Precision scaling" to listOf(
                "Pixel Perfect" to "Integer scaling and original pixel proportions.",
                "Pixel Refined" to "Crisp interiors with controlled interpolation at pixel boundaries.",
            ),
            "More authentic displays" to listOf(
                "Analogue Composite" to "Composite colour blending and dithering.",
                "Arcade Monitor" to "Arcade phosphor masks and display characteristics.",
                "CRT and LCD controls" to "Scanline strength, curvature, tint and pixel grids.",
            ),
            "Artistic treatments" to listOf(
                "Monochrome" to "Green, amber, greyscale and custom palettes.",
                "Illustrated" to "A deliberately painted, edge-aware finish.",
                "Cel Shaded" to "Stylised outlines and simplified shading.",
                "Cinematic" to "Colour grading and tonal contrast.",
            ),
            "Modern graphics" to listOf(
                "HD 3D" to "Internal rendering resolution.",
                "HD Textures" to "Texture enhancement and replacement packs.",
                "Edge Quality" to "Supported anti-aliasing.",
                "Texture Clarity" to "Supported anisotropic filtering.",
            ),
            "More screen presentation" to listOf(
                "Aspect ratio and scaling" to "Original, widescreen, proportional and custom fit.",
                "Position and dual-screen layout" to "Alignment, relative size, gap and arrangement.",
                "Arcade and custom surrounds" to "Cabinet framing and validated player artwork.",
                "Overscan" to "Supported cropping and restoration.",
                "Colour correction" to "Brightness, contrast, saturation and gamma.",
                "Accessibility treatments" to "High contrast and colour-vision options.",
            ),
        )
    Text("Explore visual treatments", style = MaterialTheme.typography.titleMedium)
    Text("Illustrative concepts. Not available until renderer support is verified.")
    for ((group, items) in groups) {
        Text(group, style = MaterialTheme.typography.titleMedium)
        for ((index, item) in items.withIndex()) {
            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CatalogueArtwork(group, index)
                    Column(Modifier.weight(1f)) {
                        Text(item.first, style = MaterialTheme.typography.titleSmall)
                        Text(item.second, style = MaterialTheme.typography.bodySmall)
                        Text("IN DEVELOPMENT", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogueArtwork(
    group: String,
    index: Int,
) {
    Canvas(Modifier.size(width = 84.dp, height = 56.dp)) {
        val palette =
            when (group) {
                "Artistic treatments" -> listOf(0xFFBDAA73, 0xFFBD795A, 0xFF769DAD, 0xFFB6899D)
                "Modern graphics" -> listOf(0xFF799EB8, 0xFF9BAC82, 0xFF829AB8, 0xFFBB9E75)
                "More authentic displays" -> listOf(0xFF9D9A76, 0xFF779E89, 0xFF97AF77)
                else -> listOf(0xFF91B7AA, 0xFF9BA9C1)
            }
        val color = Color(palette[index % palette.size])
        drawRect(color)
        drawRect(
            Color(0xFF364E49),
            Offset(0f, size.height * 0.72f),
            Size(size.width, size.height * 0.28f),
        )
        val unit = size.width / 12f
        if (group == "Artistic treatments" && index > 0) {
            drawCircle(Color(0xFFE5B66C), unit * 2.5f, Offset(size.width / 2, size.height / 2))
        } else {
            drawRect(Color(0xFFE5B66C), Offset(unit * 4, unit), Size(unit * 4, unit * 5))
        }
        drawRect(Color(0xFF34443D), Offset(unit * 5, unit * 2), Size(unit, unit))
        if (group == "More authentic displays") {
            for (line in 0..8) {
                drawRect(Color.Black.copy(alpha = 0.16f), Offset(0f, line * unit), Size(size.width, unit / 3))
            }
        }
    }
}
