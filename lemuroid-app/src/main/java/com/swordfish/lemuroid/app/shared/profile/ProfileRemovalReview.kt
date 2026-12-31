package com.swordfish.lemuroid.app.shared.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** This review has no mutation callback. Removal and export require a separate approved contract. */
@Composable
internal fun ProfileRemovalReview(
    profile: ManagedProfile,
    active: Boolean,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var page by remember(profile.profileId) { mutableIntStateOf(0) }
    val owner = profile.profileId == com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.LEGACY_OWNER_ID

    fun back() {
        if (page == 0) onExit() else page--
    }

    BackHandler { back() }
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(onClick = { back() }) { Text("Back") }
        Text(
            when (page) {
                0 -> "Review player removal"
                1 -> "Check what would change"
                else -> "Removal review complete"
            },
            style = MaterialTheme.typography.headlineSmall,
        )
        ProfileIdentityArtwork(
            CartProfileIdentity.forProfile(profile),
            "Profile under review",
            Modifier.size(120.dp),
        )
        Text(profile.displayName, style = MaterialTheme.typography.titleLarge)
        ProfileRoleMarker(profile.kind, owner)
        if (owner || active) {
            Text(
                if (owner) "The Owner profile is protected." else "The active profile cannot be removed.",
                color = MaterialTheme.colorScheme.error,
            )
        }
        when (page) {
            0 -> {
                Text("This review cannot remove a player or delete any data. Continue to see the proposal or cancel.")
                Text("Data details · inventory has not been verified", style = MaterialTheme.typography.labelMedium)
                ProfileDataReviewPanel(
                    listOf(
                        "Game saves and save states" to "Retained; inventory not verified",
                        "Backups" to "Retained; inventory not verified",
                        "Activity and achievements" to "Retained; inventory not verified",
                        "Personal preferences" to "Retained; inventory not verified",
                    ),
                )
                Text("Retention rules are awaiting approval.", style = MaterialTheme.typography.bodySmall)
                Text("SafeSave export and personal data deletion are not available through this review.")
                Button(
                    enabled = !owner && !active,
                    onClick = { page = 1 },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Continue to review") }
            }
            1 -> {
                Text("Proposed removal from player selection, with progress and backups retained.")
                Text("Removal is blocked pending retention, inventory, session and authentication approval.")
                Button(
                    onClick = { page = 2 },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Complete review only") }
            }
            else -> {
                Text("Player and progress unchanged", style = MaterialTheme.typography.titleMedium)
                Text("No profile or data was removed. No removal operation was attempted.")
                Button(onClick = onExit, modifier = Modifier.fillMaxWidth()) { Text("Return to profiles") }
            }
        }
        TextButton(onClick = onExit) { Text("Cancel") }
    }
}
