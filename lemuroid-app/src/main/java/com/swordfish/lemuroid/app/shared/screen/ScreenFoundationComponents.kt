package com.swordfish.lemuroid.app.shared.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.input.AlertDialog

/** Shared touch/focus constants: every interactive target is at least 48dp. */
object TouchTargets {
    val MIN: Dp = 48.dp
}

enum class StatusKind(
    val labelPrefix: String,
) {
    INFO("Info:"),
    SUCCESS("Done:"),
    WARNING("Warning:"),
    ERROR("Error:"),
}

/**
 * Non-colour-only status line: every kind pairs its colour with a text prefix,
 * and the prefix is exposed as the screen-reader description, so status never
 * relies on colour alone.
 */
@Composable
fun StatusLine(
    text: String,
    kind: StatusKind,
    modifier: Modifier = Modifier,
) {
    val color: Color =
        when (kind) {
            StatusKind.INFO -> MaterialTheme.colorScheme.onSurface
            StatusKind.SUCCESS -> MaterialTheme.colorScheme.primary
            StatusKind.WARNING -> MaterialTheme.colorScheme.tertiary
            StatusKind.ERROR -> MaterialTheme.colorScheme.error
        }
    Text(
        text = "${kind.labelPrefix} $text",
        color = color,
        style = MaterialTheme.typography.bodyMedium,
        modifier = modifier.semantics { contentDescription = "${kind.labelPrefix} $text" },
    )
}

/**
 * The one primary action of a screen: full-width, at least the minimum touch
 * target high. Pass the same [focusRequester] given to [ScreenScaffold] so the
 * scaffold's first-composition focus request lands on this button.
 */
@Composable
fun PrimaryActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
) {
    val focusModifier = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.then(focusModifier).fillMaxWidth().heightIn(min = TouchTargets.MIN),
    ) {
        Text(label)
    }
}

/**
 * Confirmation dialog. Destructive requests use the error colour for the
 * confirm action and cannot be dismissed by an outside tap: dismissal routes
 * explicitly to [onCancel], so a destructive operation is never confirmed or
 * silently dropped by accident.
 */
@Composable
fun ConfirmationDialog(
    request: ConfirmationRequest,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(request.title) },
        text = { Text(request.body) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier.heightIn(min = TouchTargets.MIN),
                colors =
                    if (request.destructive) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        )
                    } else {
                        ButtonDefaults.buttonColors()
                    },
            ) {
                Text(request.confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = TouchTargets.MIN)) {
                Text(request.cancelLabel)
            }
        },
    )
}

/**
 * The wave-wide screen scaffold.
 *
 * Controller/focus pattern (wave-wide): the caller passes a [focusRequester]
 * for the primary action, attaches the same requester to its
 * [PrimaryActionButton], and the scaffold requests focus for it on first
 * composition, so physical-controller users land on the primary action.
 *
 * Every non-content state offers a way back — Empty returns to Shelf, Error
 * offers Support (when available) and Back, Unavailable offers Back — so no
 * screen is a dead end. Exactly ONE primary action exists per screen, supplied
 * through [primaryAction]; state-level actions are text buttons.
 */
@Composable
fun <T> ScreenScaffold(
    title: String,
    state: ScreenState<T>,
    onBack: () -> Unit,
    onReturnToShelf: () -> Unit,
    onOpenSupport: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester = remember { FocusRequester() },
    primaryAction: (@Composable () -> Unit)? = null,
    content: @Composable (T) -> Unit,
) {
    LaunchedEffect(Unit) {
        if (primaryAction != null) {
            runCatching { focusRequester.requestFocus() }
        }
    }
    Box(modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.TopCenter) {
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                when (state) {
                    is ScreenState.Loading -> {
                        CircularProgressIndicator()
                        Text("Loading", style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = onBack, modifier = Modifier.heightIn(min = TouchTargets.MIN)) {
                            Text("Back")
                        }
                    }
                    is ScreenState.Empty -> {
                        Text(state.reason, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = onReturnToShelf, modifier = Modifier.heightIn(min = TouchTargets.MIN)) {
                            Text("Return to Shelf")
                        }
                    }
                    is ScreenState.Error -> {
                        StatusLine(text = state.message, kind = StatusKind.ERROR)
                        if (state.supportAvailable) {
                            TextButton(onClick = onOpenSupport, modifier = Modifier.heightIn(min = TouchTargets.MIN)) {
                                Text("Open Support")
                            }
                        }
                        TextButton(onClick = onBack, modifier = Modifier.heightIn(min = TouchTargets.MIN)) {
                            Text("Back")
                        }
                    }
                    is ScreenState.Unavailable -> {
                        Text(state.reason, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = onBack, modifier = Modifier.heightIn(min = TouchTargets.MIN)) {
                            Text("Back")
                        }
                    }
                    is ScreenState.Content<*> -> {
                        @Suppress("UNCHECKED_CAST")
                        content(state.value as T)
                    }
                }
                if (primaryAction != null) {
                    primaryAction()
                }
            }
        }
    }
}
