package com.swordfish.lemuroid.app.shared.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * B3-05e: thin Compose renderer for the Profile Manager screen, in the B2
 * panel pattern. Rows carry switch / rename / archive / unarchive actions and
 * the Junior toggle; every result text comes from the lifecycle manager
 * through [ProfileManagerScreenCore] and refusals are shown verbatim.
 *
 * The Junior toggle on a locked row still reports the tap — the lifecycle
 * manager is the authority and refuses the clear with its own reason — but
 * the row is labelled locked so the state is visible before the tap.
 *
 * // NAV HOOK — WIRED on integration/wave3-consolidated (Phase B): MainRoute
 * .PROFILES ("settings/profiles", parent SETTINGS) renders this screen via
 * Wave3Hosts.ProfileManagerDestination; Settings → System & advanced carries
 * the "Profiles" entry. The credential gate binds to MainActivity's
 * DeviceParentCredentialVerifier (ParentCredentialVerifier device-credential
 * path); a fresh process starts unverified.
 */
@Composable
fun ProfileManagerScreen(
    model: ProfileManagerScreenModel,
    onCreateProfile: (String) -> Unit,
    onSwitchProfile: (String) -> Unit,
    onRenameProfile: (String, String) -> Unit,
    onArchiveProfile: (String) -> Unit,
    onUnarchiveProfile: (String) -> Unit,
    onSetJunior: (String, Boolean) -> Unit,
) {
    var nameText by remember { mutableStateOf("") }
    val typed = nameText.trim()
    val nameFree = typed.isNotEmpty() && model.rows.none { it.displayName.trim().equals(typed, true) }
    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Profiles",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                model.lockedNote?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it },
                    label = { Text("Profile name") },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (typed.isNotEmpty() && !nameFree) Text("That name is taken. Choose another.")
                Button(enabled = nameFree, onClick = { onCreateProfile(typed) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Create profile")
                }
                model.rows.forEach { row ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                buildString {
                                    append(row.displayName)
                                    append(" · ")
                                    append(row.kindLabel)
                                    if (row.isActive) append(" · active")
                                    if (row.isArchived) append(" · archived")
                                },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(
                                    enabled = !row.isArchived,
                                    onClick = { onSwitchProfile(row.profileId) },
                                ) { Text("Use") }
                                TextButton(enabled = nameFree, onClick = { onRenameProfile(row.profileId, typed) }) {
                                    Text("Rename")
                                }
                                if (row.isArchived) {
                                    TextButton(onClick = { onUnarchiveProfile(row.profileId) }) {
                                        Text("Unarchive")
                                    }
                                } else {
                                    TextButton(onClick = { onArchiveProfile(row.profileId) }) { Text("Archive") }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = row.isJunior,
                                onClick = { onSetJunior(row.profileId, !row.isJunior) },
                                label = {
                                    Text(
                                        if (row.juniorLocked) {
                                            "Junior · locked"
                                        } else {
                                            "Junior"
                                        },
                                    )
                                },
                            )
                            if (row.juniorLocked) {
                                Text(
                                    "Verify a manager credential to change this.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
                model.lastResultText?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
