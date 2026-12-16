package com.swordfish.lemuroid.app.mobile.feature.settings.bios

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun GuidedSetup(
    included: String,
    required: String,
    receipt: String,
    next: String,
    ready: Boolean,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(included, style = MaterialTheme.typography.titleMedium)
        Text(required, style = MaterialTheme.typography.bodyMedium)
        Text(receipt, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(if (ready) "System files verified. $next" else next)
    }
}
