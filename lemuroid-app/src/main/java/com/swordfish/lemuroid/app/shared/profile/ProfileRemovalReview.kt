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
import androidx.compose.runtime.setValue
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
    onConfirm: (deleteIdentity: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val owner = profile.profileId == com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.LEGACY_OWNER_ID
    var deleting by androidx.compose.runtime.remember(profile) { androidx.compose.runtime.mutableStateOf(false) }
    var details by androidx.compose.runtime.remember(profile) { androidx.compose.runtime.mutableStateOf(false) }
    val eligible =
        !owner && !active && runCatching {
            java.util.UUID.fromString(profile.profileId).toString()
        }.getOrNull() == profile.profileId
    BackHandler {
        if (!busy) {
            if (deleting) deleting = false else onExit()
        }
    }
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            if (deleting) {
                "Delete player identity?"
            } else if (profile.archived) {
                "Restore player?"
            } else {
                "Archive player?"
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
        TextButton(onClick = { details = !details }) { Text(if (details) "Hide details" else "Details") }
        if (details) Text("Player ID · ${profile.profileId} · ${profile.dataRefs.size} data references")
        if (deleting && eligible) {
            Text(
                "Permanently remove ${profile.displayName} from this device’s player list, " +
                    "including their CARTY and registry references. Restore player will no longer work.",
            )
            Text(
                "Saves, approvals, settings, history, backups and games remain on disk. " +
                    "A new player with this name cannot access the old progress. " +
                    "Archive instead to keep a way back.",
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                enabled = !busy,
                onClick = {
                    onConfirm(true)
                },
                colors =
                    androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
            ) {
                Text("Permanently delete identity")
            }
            TextButton(enabled = !busy, onClick = { deleting = false }) { Text("Cancel") }
            return@Column
        }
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
        if (!eligible && !active && !owner) Text("Legacy identity protected. Archive or restore only.")
        if (active && !owner) Text("Switch to another player first.")
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = { onConfirm(false) },
            enabled = !busy && !owner && !active,
            modifier = Modifier.fillMaxWidth(),
        ) {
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
        if (eligible) TextButton(enabled = !busy, onClick = { deleting = true }) { Text("Delete player · keep files") }
        TextButton(enabled = !busy, onClick = onExit) { Text("Cancel") }
    }
}
