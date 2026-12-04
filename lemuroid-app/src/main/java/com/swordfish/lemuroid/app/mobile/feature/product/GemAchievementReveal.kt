package com.swordfish.lemuroid.app.mobile.feature.product

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.gemrating.GemMilestones
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartridgeSystemLabel

internal fun GemMilestones.Tier.label(): String = name.lowercase().replaceFirstChar { it.uppercase() }

private fun tierColour(tier: GemMilestones.Tier): Color =
    when (tier) {
        GemMilestones.Tier.BRONZE -> Color(0xFFB98A60)
        GemMilestones.Tier.SILVER -> Color(0xFFB6C2D3)
        GemMilestones.Tier.GOLD -> Color(0xFFD1AA66)
        GemMilestones.Tier.AMETHYST -> Color(0xFFB78AD8)
    }

@Composable
internal fun GemAchievementBadge(
    tier: GemMilestones.Tier,
    earned: Boolean,
    modifier: Modifier = Modifier,
) {
    val colour = if (earned) tierColour(tier) else MaterialTheme.colorScheme.outline
    Canvas(modifier.size(52.dp)) {
        val w = size.width
        val h = size.height
        fun point(x: Float, y: Float) = Offset(w * x, h * y)
        val a = point(.24f, .09f)
        val b = point(.76f, .09f)
        val c = point(.95f, .34f)
        val d = point(.5f, .94f)
        val e = point(.05f, .34f)
        val left = point(.36f, .34f)
        val right = point(.64f, .34f)
        val outline =
            Path().apply {
                moveTo(a.x, a.y)
                lineTo(b.x, b.y)
                lineTo(c.x, c.y)
                lineTo(d.x, d.y)
                lineTo(e.x, e.y)
                close()
            }
        if (earned) drawPath(outline, colour.copy(alpha = .22f))
        drawPath(outline, colour, style = Stroke(1.6.dp.toPx()))
        listOf(a to left, b to right, e to c, left to d, right to d).forEach { (from, to) ->
            drawLine(colour.copy(alpha = .8f), from, to, 1.dp.toPx())
        }
        if (earned) {
            drawLine(colour, point(.35f, .48f), point(.46f, .60f), 2.8.dp.toPx())
            drawLine(colour, point(.46f, .60f), point(.67f, .40f), 2.8.dp.toPx())
        }
    }
}

@Composable
internal fun GemAchievementReveal(
    pending: List<GemMilestones.Progress>,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    onView: () -> Unit,
) {
    val first = pending.firstOrNull()
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible = first != null,
            enter = if (reducedMotion) fadeIn(tween(120)) else fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 3 },
            exit = if (reducedMotion) fadeOut(tween(120)) else fadeOut(tween(160)) + slideOutVertically(tween(160)) { it / 3 },
        ) {
            if (first != null) {
                val accent = tierColour(first.tier)
                Surface(
                    modifier =
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            .widthIn(max = 360.dp).fillMaxWidth()
                            .border(1.dp, accent, RoundedCornerShape(12.dp))
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 3.dp,
                ) {
                    Row(
                        Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GemAchievementBadge(first.tier, true)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("ACHIEVEMENT EARNED", style = MaterialTheme.typography.labelSmall)
                            Text(first.title, style = MaterialTheme.typography.titleMedium)
                            val console = first.system?.let { cartridgeSystemLabel(it) }
                            Text(
                                listOfNotNull(console, first.tier.label(), if (pending.size > 1) "+${pending.size - 1} more" else null)
                                    .joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        TextButton(onClick = onView, modifier = Modifier.gemFocusTarget()) { Text("View") }
                    }
                }
            }
        }
    }
}
