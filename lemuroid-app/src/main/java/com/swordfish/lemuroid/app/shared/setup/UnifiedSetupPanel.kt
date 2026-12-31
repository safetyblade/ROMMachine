package com.swordfish.lemuroid.app.shared.setup

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
    BoxWithConstraints(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).safeDrawingPadding(),
        contentAlignment = Alignment.Center,
    ) {
        val compact = maxHeight < 480.dp && maxWidth >= 480.dp
        val scroll = remember(welcome, guided, draft.currentStep) { ScrollState(0) }
        Surface(
            modifier = Modifier.widthIn(max = if (compact) 960.dp else 560.dp).fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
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
                    Modifier.weight(1f).verticalScroll(scroll),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (welcome || guided) {
                        Text("After setup, open Vault → Game Library to add games. Play from Shelf.")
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
                if (compact) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = if (welcome) onRecommended else onContinue,
                            enabled = !busy && (!welcome || recommendedAvailable),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                when {
                                    welcome -> "Recommended setup"
                                    guided || draft.currentStep == SetupStep.REVIEW -> "Finish setup"
                                    else -> "Continue"
                                },
                            )
                        }
                        if (welcome || guided) {
                            TextButton(onClick = onCustom, enabled = !busy) { Text("Custom setup") }
                        } else {
                            TextButton(onClick = onRestart, enabled = !busy) { Text("Restart") }
                        }
                        TextButton(onClick = onCancel, enabled = !busy) { Text("Skip to Shelf") }
                    }
                } else {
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
}

private fun titleFor(step: SetupStep): String =
    when (step) {
        SetupStep.CONSOLES -> "Your consoles"
        SetupStep.STORAGE -> "Console storage"
        SetupStep.DEVICE_FIT -> "Device fit"
        SetupStep.SYSTEMS -> "Systems"
        SetupStep.REVIEW -> "Review"
    }
