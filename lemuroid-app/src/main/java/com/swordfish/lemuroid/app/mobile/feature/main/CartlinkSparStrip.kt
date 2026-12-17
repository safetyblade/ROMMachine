package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.SharedPreferences
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Native compact SPAR; no timer, network, audio, remote assets or animation engine. */
internal class CartlinkSparController(private val store: SharedPreferences?) {
    private val feedback = CartlinkSparFeedback()
    var enabled by mutableStateOf(store?.getBoolean("spar-native-v1", false) ?: false)
        private set
    var reaction by mutableStateOf(CartlinkSparReaction(CartlinkSparExpression.READY, "Ready for practice."))
        private set

    fun toggle() {
        enabled = !enabled
        store?.edit()?.putBoolean("spar-native-v1", enabled)?.apply()
        feedback.reset()
        reaction = CartlinkSparReaction(CartlinkSparExpression.READY, "Ready for practice.")
    }

    fun emit(
        event: CartlinkSparEvent,
        count: Int = 0,
    ) {
        if (!enabled) return
        feedback.react(event, SystemClock.elapsedRealtime(), count)?.let { reaction = it }
    }
}

@Composable
internal fun rememberCartlinkSpar(
    store: SharedPreferences?,
    stateKey: String,
): CartlinkSparController = remember(store, stateKey) { CartlinkSparController(store) }

@Composable
internal fun CartlinkSparStrip(spar: CartlinkSparController) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (spar.enabled) {
            SparPortrait(spar.reaction.expression)
            Text(
                "SPAR · ${spar.reaction.message}",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(onClick = spar::toggle) { Text(if (spar.enabled) "Hide SPAR" else "Show SPAR") }
    }
}

/** Same Classic head silhouette, visor and gloves as FIGHTDEX's canonical compact portrait. */
@Composable
private fun SparPortrait(expression: CartlinkSparExpression) {
    val stroke = Color(0xff8A94B0)
    val metal = Color(0xff3E4559)
    val glove = Color(0xffFF4B38)
    val visor =
        when (expression) {
            CartlinkSparExpression.TRIUMPH -> Color(0xffFFBE45)
            CartlinkSparExpression.FOCUSED -> Color(0xff9EA3B4)
            else -> Color(0xff27D9BA)
        }
    Canvas(Modifier.size(36.dp)) {
        val factor = size.minDimension / 66f
        scale(factor, factor, pivot = Offset.Zero) {
            translate(-62f, -12f) {
                drawLine(stroke, Offset(95f, 18f), Offset(95f, 26f), 2.5f)
                drawCircle(visor, 2.6f, Offset(95f, 18f))
                val head =
                    Path().apply {
                        moveTo(75f, 27f)
                        lineTo(115f, 27f)
                        lineTo(120f, 39f)
                        lineTo(115f, 55f)
                        lineTo(75f, 55f)
                        lineTo(70f, 39f)
                        close()
                    }
                drawPath(head, metal)
                drawPath(head, stroke, style = Stroke(2f))
                drawRoundRect(
                    Color(0xff0B0D13),
                    Offset(76f, 32f),
                    Size(38f, 18f),
                    CornerRadius(3.5f),
                )
                drawRoundRect(visor, Offset(76f, 32f), Size(38f, 18f), CornerRadius(3.5f), style = Stroke(1.4f))
                when (expression) {
                    CartlinkSparExpression.IMPRESSED -> {
                        drawCircle(visor, 3.5f, Offset(86.5f, 40f))
                        drawCircle(visor, 3.5f, Offset(103.5f, 40f))
                    }
                    CartlinkSparExpression.TRIUMPH -> {
                        drawLine(visor, Offset(81f, 38f), Offset(90f, 42f), 2.7f)
                        drawLine(visor, Offset(90f, 42f), Offset(82f, 44f), 2.7f)
                        drawLine(visor, Offset(109f, 38f), Offset(100f, 42f), 2.7f)
                        drawLine(visor, Offset(100f, 42f), Offset(108f, 44f), 2.7f)
                    }
                    CartlinkSparExpression.FOCUSED -> {
                        drawLine(visor, Offset(81f, 38f), Offset(91f, 42f), 3f)
                        drawLine(visor, Offset(109f, 38f), Offset(99f, 42f), 3f)
                    }
                    CartlinkSparExpression.READY -> {
                        drawRoundRect(visor, Offset(82f, 38f), Size(9f, 4.8f), CornerRadius(1.6f))
                        drawRoundRect(visor, Offset(99f, 38f), Size(9f, 4.8f), CornerRadius(1.6f))
                    }
                }
                for (x in listOf(71f, 119f)) {
                    drawCircle(glove, 7f, Offset(x, 60f))
                    drawCircle(Color(0xff9B1E14), 7f, Offset(x, 60f), style = Stroke(1.5f))
                }
            }
        }
    }
}
