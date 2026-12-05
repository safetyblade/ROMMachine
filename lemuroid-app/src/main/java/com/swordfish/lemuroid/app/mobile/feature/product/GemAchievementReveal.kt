package com.swordfish.lemuroid.app.mobile.feature.product

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
    category: String = "Library",
) {
    val colour = if (earned) tierColour(tier) else MaterialTheme.colorScheme.outline
    Canvas(modifier.size(52.dp)) {
        val w = size.width
        val h = size.height

        fun point(
            x: Float,
            y: Float,
        ) = Offset(w * x, h * y)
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
        val ink = colour.copy(alpha = if (earned) 1f else .65f)
        val line = 1.6.dp.toPx()
        when (category) {
            "Playtime" -> {
                drawCircle(ink, w * .13f, point(.5f, .47f), style = Stroke(line))
                drawLine(ink, point(.5f, .47f), point(.5f, .38f), line)
                drawLine(ink, point(.5f, .47f), point(.58f, .50f), line)
            }
            "Game completion" -> {
                drawLine(ink, point(.4f, .37f), point(.4f, .62f), line)
                drawLine(ink, point(.4f, .37f), point(.63f, .37f), line)
                drawLine(ink, point(.63f, .37f), point(.60f, .48f), line)
                drawLine(ink, point(.60f, .48f), point(.4f, .48f), line)
            }
            "Collection" -> {
                for (x in listOf(.40f, .50f, .60f)) {
                    drawLine(ink, point(x, .37f), point(x, .60f), 2.8.dp.toPx())
                }
            }
            "GEM discovery" -> {
                drawLine(ink, point(.50f, .34f), point(.50f, .62f), line)
                drawLine(ink, point(.36f, .48f), point(.64f, .48f), line)
            }
            else -> {
                drawLine(ink, point(.36f, .44f), point(.64f, .44f), line)
                drawLine(ink, point(.36f, .54f), point(.64f, .54f), line)
                drawCircle(ink, w * .035f, point(.44f, .49f))
                drawCircle(ink, w * .035f, point(.56f, .49f))
            }
        }
        if (earned) {
            drawLine(ink, point(.40f, .66f), point(.47f, .73f), 2.dp.toPx())
            drawLine(ink, point(.47f, .73f), point(.60f, .62f), 2.dp.toPx())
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
    val retained = remember { mutableStateOf(emptyList<GemMilestones.Progress>()) }
    SideEffect { if (pending.isNotEmpty()) retained.value = pending }
    val batch = pending.ifEmpty { retained.value }
    val first = batch.firstOrNull()
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible = pending.isNotEmpty(),
            enter =
                if (reducedMotion) {
                    fadeIn(
                        tween(120),
                    )
                } else {
                    fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 3 }
                },
            exit =
                if (reducedMotion) {
                    fadeOut(
                        tween(120),
                    )
                } else {
                    fadeOut(tween(160)) + slideOutVertically(tween(160)) { it / 3 }
                },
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
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    tonalElevation = 3.dp,
                ) {
                    Row(
                        Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GemAchievementBadge(first.tier, true, category = first.category)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("ACHIEVEMENT EARNED", style = MaterialTheme.typography.labelSmall)
                            Text(first.title, style = MaterialTheme.typography.titleMedium)
                            val console = first.system?.let { cartridgeSystemLabel(it) }
                            val extra = if (batch.size > 1) "+${batch.size - 1} more" else null
                            Text(
                                listOfNotNull(console, first.tier.label(), extra).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(first.description, style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = onView, modifier = Modifier.gemFocusTarget()) { Text("View") }
                    }
                }
            }
        }
    }
}
