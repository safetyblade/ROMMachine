package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.game.ColourTreatment
import kotlin.math.pow

/** Deferred work is informational, not a competing set of unavailable controls. */
@Composable
internal fun SmartVisualFutureCatalogue() {
    Text("Renderer compatibility", style = MaterialTheme.typography.titleMedium)
    Text(
        "Texture packs and advanced display geometry are not available in this release.",
        style = MaterialTheme.typography.bodySmall,
    )
}

/** Illustrative palette guide using the same bounded colour operations as the shader. */
@Composable
internal fun ColourLookGuide(treatment: ColourTreatment) {
    Canvas(Modifier.size(width = 84.dp, height = 56.dp)) {
        fun transformed(colour: Color): Color {
            val r = colour.red
            val g = colour.green
            val b = colour.blue
            val y = 0.299f * r + 0.587f * g + 0.114f * b
            val values =
                when (treatment) {
                    ColourTreatment.OFF -> listOf(r, g, b)
                    ColourTreatment.BRIGHTER -> listOf(r + 0.10f, g + 0.10f, b + 0.10f)
                    ColourTreatment.DIMMER -> listOf(r * 0.82f, g * 0.82f, b * 0.82f)
                    ColourTreatment.HIGH_CONTRAST -> listOf(r, g, b).map { (it - 0.5f) * 1.4f + 0.5f }
                    ColourTreatment.SOFT_CONTRAST -> listOf(r, g, b).map { (it - 0.5f) * 0.78f + 0.5f }
                    ColourTreatment.RICH_COLOUR -> listOf(r, g, b).map { y + (it - y) * 1.3f }
                    ColourTreatment.LOW_SATURATION -> listOf(r, g, b).map { it + (y - it) * 0.45f }
                    ColourTreatment.LIFT_SHADOWS -> listOf(r, g, b).map { it.pow(1f / 1.4f) }
                    ColourTreatment.DARKEN_SHADOWS -> listOf(r, g, b).map { it.pow(1.4f) }
                    ColourTreatment.RED_GREEN -> listOf(r, g, b + 0.35f * (r - g))
                    ColourTreatment.BLUE_YELLOW -> {
                        val d = b - 0.5f * (r + g)
                        listOf(r + 0.28f * d, g - 0.28f * d, b)
                    }
                    ColourTreatment.GREYSCALE -> listOf(r, g, b).map { it + (y - it) * (2f / 3f) }
                }
            return Color(values[0].coerceIn(0f, 1f), values[1].coerceIn(0f, 1f), values[2].coerceIn(0f, 1f))
        }
        val palette = listOf(Color(0xFF9DBDCE), Color(0xFF527B45), Color(0xFFD5A344), Color(0xFFB64C49))
        drawRect(transformed(palette[0]))
        drawRect(
            transformed(palette[1]),
            Offset(0f, size.height * 0.66f),
            Size(size.width, size.height * 0.34f),
        )
        drawCircle(transformed(palette[2]), size.height * 0.15f, Offset(size.width * 0.78f, size.height * 0.24f))
        drawRect(
            transformed(palette[3]),
            Offset(size.width * 0.40f, size.height * 0.38f),
            Size(size.width * 0.20f, size.height * 0.42f),
        )
    }
}

@Composable
internal fun SurroundLookGuide(arcade: Boolean) {
    Canvas(Modifier.size(width = 84.dp, height = 56.dp)) {
        drawRect(if (arcade) Color(0xFF243C76) else Color(0xFF41464C))
        val trim = size.height * 0.15f
        if (arcade) {
            drawRect(Color(0xFFBF3838), size = Size(size.width, trim))
            drawRect(Color(0xFFBF3838), Offset(0f, size.height - trim), Size(size.width, trim))
        }
        drawRect(
            Color(0xFF12181E),
            Offset(trim, trim),
            Size(size.width - trim * 2f, size.height - trim * 2f),
        )
    }
}
