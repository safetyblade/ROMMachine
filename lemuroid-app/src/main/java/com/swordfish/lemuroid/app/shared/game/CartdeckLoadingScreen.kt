package com.swordfish.lemuroid.app.shared.game

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartdeckEdition
import com.swordfish.lemuroid.app.shared.input.ControllerMenuEdge
import com.swordfish.lemuroid.app.shared.input.handle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Branded pre-game cartridge loader. No invented progress percentage and no
 * delay before gameplay: this composable disappears as soon as the game loads.
 * Read appearance off the UI thread; never mutate the shelf or game files.
 */
@Composable
internal fun CartdeckLoadingScreen(
    message: String?,
    onCancel: (() -> Unit)? = null,
    cancelling: Boolean = false,
    title: String? = null,
    operationKind: String? = null,
    stageLabel: String? = null,
    progress: Float? = null,
) {
    if (onCancel != null) BackHandler { if (!cancelling) onCancel() }
    val context = LocalContext.current.applicationContext
    val initial = remember(context) { ShelfStore.cachedAppearance(context) }
    val appearance =
        produceState<ShelfAppearance?>(initial, context) {
            if (initial == null) value = withContext(Dispatchers.IO) { ShelfStore.readSavedAppearance(context) }
        }.value ?: return
    val cancelFocus = remember { FocusRequester() }
    val cancelEdge = remember { ControllerMenuEdge() }
    val localView = LocalView.current
    LaunchedEffect(onCancel != null, cancelling) {
        if (onCancel != null && !cancelling) cancelFocus.requestFocus()
    }
    val edition = com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartdeckEditionPreset(appearance.edition)
    val base = remember(context, edition) { context.resolveCartdeckEdition(edition) }
    val resolved =
        remember(appearance, base) {
            com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartdeckAppearance(appearance, base)
        }
    val chassis = resolved.tokens.chassis
    val panel = resolved.tokens.secondary
    val bezel = resolved.tokens.bezel
    val accent = resolved.tokens.accent
    val ink = resolved.tokens.onChassis
    val button = resolved.tokens.button
    val slot = RoundedCornerShape(18.dp)

    Box(
        modifier =
            Modifier.fillMaxSize().background(chassis).safeDrawingPadding()
                .onPreviewKeyEvent { event ->
                    val key = event.nativeKeyEvent
                    if (onCancel != null && key.keyCode in
                        listOf(
                            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_B,
                            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BUTTON_MODE,
                        )
                    ) {
                        if (cancelEdge.handle(key) && !cancelling) onCancel()
                        true
                    } else if (onCancel != null && key.keyCode == KeyEvent.KEYCODE_BUTTON_A) {
                        localView.dispatchKeyEvent(
                            KeyEvent(
                                key.downTime,
                                key.eventTime,
                                key.action,
                                KeyEvent.KEYCODE_DPAD_CENTER,
                                key.repeatCount,
                            ),
                        )
                        true
                    } else {
                        false
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val gap = 18.dp.toPx()
            val width = size.width
            // Subtle manufacturing rails share the current CARTDECK palette.
            drawLine(
                bezel,
                Offset(gap, gap),
                Offset(gap, size.height - gap),
                strokeWidth = 3.dp.toPx(),
            )
            drawLine(
                bezel,
                Offset(width - gap, gap),
                Offset(width - gap, size.height - gap),
                strokeWidth = 3.dp.toPx(),
            )
            drawLine(
                accent.copy(alpha = 0.62f),
                Offset(gap, gap),
                Offset(gap + 35.dp.toPx(), gap),
                strokeWidth = 2.dp.toPx(),
            )
            drawLine(
                accent.copy(alpha = 0.62f),
                Offset(width - gap - 35.dp.toPx(), gap),
                Offset(width - gap, gap),
                strokeWidth = 2.dp.toPx(),
            )
        }
        Box(
            Modifier.fillMaxSize().padding(bottom = if (onCancel != null) 72.dp else 0.dp),
            contentAlignment = Alignment.Center,
        ) {
            val compact = com.swordfish.lemuroid.app.shared.input.AdaptiveControllers.clipped
            Column(
                modifier =
                    Modifier.fillMaxWidth(0.84f).widthIn(max = 420.dp)
                        .clip(slot).background(panel).border(2.dp, bezel, slot)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp, vertical = if (compact) 12.dp else 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 15.dp),
            ) {
                Text(
                    text = "CARTDECK",
                    color = ink,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                )
                Canvas(if (compact) Modifier.size(72.dp, 88.dp) else Modifier.size(width = 105.dp, height = 128.dp)) {
                    // Stylised cartridge physically entering the C-slot.
                    val w = size.width
                    val h = size.height
                    val inset = 5.dp.toPx()
                    drawRoundRect(
                        bezel,
                        topLeft = Offset(inset, 0f),
                        size = Size(w - 2 * inset, h),
                        cornerRadius = CornerRadius(12.dp.toPx()),
                    )
                    drawRoundRect(
                        panel,
                        topLeft = Offset(2 * inset, inset),
                        size = Size(w - 4 * inset, h - 2 * inset),
                        cornerRadius = CornerRadius(9.dp.toPx()),
                    )
                    drawRoundRect(
                        button,
                        topLeft = Offset(w * 0.20f, h * 0.30f),
                        size = Size(w * 0.60f, h * 0.46f),
                        cornerRadius = CornerRadius(6.dp.toPx()),
                    )
                    drawRoundRect(
                        accent,
                        topLeft = Offset(w * 0.27f, h * 0.40f),
                        size = Size(w * 0.46f, 3.dp.toPx()),
                        cornerRadius = CornerRadius(2.dp.toPx()),
                    )
                    drawLine(
                        accent,
                        Offset(w * 0.16f, h - 8.dp.toPx()),
                        Offset(w * 0.84f, h - 8.dp.toPx()),
                        strokeWidth = 3.dp.toPx(),
                    )
                    drawRoundRect(
                        ink.copy(alpha = 0.30f),
                        topLeft = Offset(2 * inset, inset),
                        size = Size(w - 4 * inset, h - 2 * inset),
                        cornerRadius = CornerRadius(9.dp.toPx()),
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
                if (!operationKind.isNullOrBlank()) {
                    Text(
                        text = operationKind.uppercase(java.util.Locale.ROOT),
                        color = accent,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                    )
                }
                Text(
                    title?.takeIf { it.isNotBlank() } ?: "Preparing cartridge",
                    color = ink,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                if (!stageLabel.isNullOrBlank()) {
                    Text(
                        text = "Stage: $stageLabel",
                        color = ink.copy(alpha = 0.88f),
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center,
                    )
                }
                if (progress != null) {
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = accent,
                        trackColor = bezel,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (appearance.reducedMotion) {
                        Canvas(Modifier.size(22.dp)) {
                            drawCircle(accent, radius = size.minDimension / 3f)
                        }
                    } else {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = accent,
                            strokeWidth = 2.dp,
                        )
                    }
                    Text(
                        text = message?.takeIf { it.isNotBlank() } ?: "Initialising game",
                        color = ink,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Start,
                        maxLines = 3,
                    )
                }
                Text(
                    if (progress != null) {
                        "${(progress.coerceIn(0f, 1f) * 100).toInt()}% complete · Keep CARTDECK open until finished."
                    } else {
                        "Loading time depends on the game, firmware setup and emulator."
                    },
                    color = ink.copy(alpha = 0.80f),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (onCancel != null) {
            OutlinedButton(
                onClick = onCancel,
                enabled = !cancelling,
                modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp).focusRequester(cancelFocus),
            ) {
                Text(if (cancelling) "Cancelling — finishing safely" else "Cancel and return to Shelf")
            }
        }
    }
}
