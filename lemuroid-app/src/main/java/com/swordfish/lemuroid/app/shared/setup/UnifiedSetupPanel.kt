package com.swordfish.lemuroid.app.shared.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Screen for the B2-01 unified setup flow. It renders whichever step the
 * [UnifiedSetupSession] is on; the step body itself is supplied by the owning layer
 * (consoles/storage here, DeviceFit in B2-02, systems in B2-03) through [stepContent],
 * so this panel stays the single navigation shell for the whole first-launch flow.
 * Cancelling calls [onCancel] and persists nothing: the session is staged.
 */
@Composable
fun UnifiedSetupPanel(
    draft: SetupDraft,
    error: String?,
    onContinue: () -> Unit,
    onCancel: () -> Unit,
    onRestart: () -> Unit = {},
    busy: Boolean = false,
    welcome: Boolean = false,
    guided: Boolean = false,
    onRecommended: () -> Unit = {},
    onCustom: () -> Unit = {},
    recommendedAvailable: Boolean = false,
    welcomeContent: @Composable () -> Unit = {},
    stepContent: @Composable (SetupStep) -> Unit,
) {
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxSize(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
        ) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    when {
                        welcome -> "Your CARTDECK"
                        guided -> "Get ready to play"
                        else -> titleFor(draft.currentStep)
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (welcome || guided) {
                        welcomeContent()
                    } else {
                        Text(
                            "Step ${draft.currentStep.ordinal + 1} of ${SetupStep.entries.size}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        stepContent(draft.currentStep)
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
                if (welcome) {
                    Button(
                        onClick = onRecommended,
                        enabled = !busy && recommendedAvailable,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Recommended setup") }
                    TextButton(onClick = onCustom, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text("Custom setup")
                    }
                } else {
                    Button(onClick = onContinue, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text(if (guided || draft.currentStep == SetupStep.REVIEW) "Finish setup" else "Continue")
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onCancel, enabled = !busy) { Text("Skip to Shelf") }
                    if (guided) {
                        TextButton(onClick = onCustom, enabled = !busy) { Text("Custom setup") }
                    } else if (!welcome) {
                        TextButton(onClick = onRestart, enabled = !busy) { Text("Restart") }
                    }
                }
            }
        }
    }
}

private fun titleFor(step: SetupStep): String =
    when (step) {
        SetupStep.CONSOLES -> "Your consoles"
        SetupStep.STORAGE -> "Console storage"
        SetupStep.DEVICE_FIT -> "Device fit"
        SetupStep.SYSTEMS -> "Systems"
        SetupStep.REVIEW -> "Review"
    }
