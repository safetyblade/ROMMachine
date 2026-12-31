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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The host only commits an authenticated registry change. No player files are deleted. */
@Composable
internal fun ProfileRemovalReview(
    profile: ManagedProfile,
    active: Boolean,
    onExit: () -> Unit,
    busy: Boolean,
    error: String?,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val owner = profile.profileId == com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.LEGACY_OWNER_ID
    BackHandler { if (!busy) onExit() }
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            if (profile.archived) "Restore player?" else "Archive player?",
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
        Text("Player ID · ${profile.profileId}")
        Text(
            if (profile.archived) {
                "Restore this player with their existing identity and permissions."
            } else {
                "Hide this player from player selection. Restore them later in Manage profiles."
            },
        )
        Text(
            "Saves, backups, activity, permissions and preferences stay in place. Other players and games are safe.",
        )
        Text("Permanent deletion is unavailable because ownership of all player files cannot be verified.")
        if (active && !owner) Text("Switch to another player first.")
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(onClick = onConfirm, enabled = !busy && !owner && !active, modifier = Modifier.fillMaxWidth()) {
            Text(
                if (busy) {
                    "Saving…"
                } else if (profile.archived) {
                    "Restore player"
                } else {
                    "Archive player"
                },
            )
        }
        TextButton(onClick = onExit) { Text("Cancel") }
    }
}
