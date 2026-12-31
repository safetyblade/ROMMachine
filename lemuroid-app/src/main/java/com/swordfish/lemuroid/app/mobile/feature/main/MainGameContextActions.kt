package com.swordfish.lemuroid.app.mobile.feature.main

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.shelf.shelfGameKey
import com.swordfish.lemuroid.lib.library.db.entity.Game

internal fun Game.installedForRemoval(): Boolean =
    fileUri.startsWith("cartdeck-rii:") || "/cartvault-installed/" in fileUri ||
        (fileUri.startsWith("file:") && "/cartpatch/" in fileUri) ||
        com.swordfish.lemuroid.app.shared.game.vita.VitaLaunchContract.titleId(systemId, fileUri) != null

@Composable
fun MainGameContextActions(
    selectedGame: Game,
    group: String?,
    navigate: (String) -> Unit,
    dismiss: () -> Unit,
    sections: List<com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfSection>,
    onMove: (Game, String) -> Unit,
    shortcutSupported: Boolean,
    onGameRestart: (Game) -> Unit,
    onFavoriteToggle: (Game, Boolean) -> Unit,
    onCreateShortcut: (Game) -> Unit,
    onSetCustomName: (Game, String) -> Unit,
    onClearCustomName: (Game) -> Unit,
    onOpenCartridgeManagement: ((Game) -> Unit)? = null,
    onCreateModified: ((Game) -> Unit)? = null,
    onOpenVault: (() -> Unit)? = null,
    onHideFromShelf: ((Game) -> Unit)? = null,
    onRemoveRegistration: ((Game) -> Unit)? = null,
    onDeleteGame: ((Game) -> Unit)? = null,
    onStorageManager: ((Game) -> Unit)? = null,
    onShelfFlip: ((Game) -> Unit)? = null,
    onGameContent: ((Game) -> Unit)? = null,
) {
    var showCustomNameDialog by remember { mutableStateOf(false) }
    if (group == null) {
        val key = shelfGameKey(selectedGame.systemId, selectedGame.fileUri)
        val origin = sections.firstOrNull { section -> section.cells.any { it.gameKey == key } }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
        ) {
            SetupShortcut(
                "Move to section",
                R.drawable.cartdeck_action_folder,
                origin != null && sections.size > 1,
                Modifier.weight(1f),
            ) {
                navigate("Move to section")
            }
            SetupShortcut(
                "Flip cartridge",
                R.drawable.cartdeck_action_refresh,
                origin != null && onShelfFlip != null,
                Modifier.weight(1f),
            ) {
                onShelfFlip?.invoke(selectedGame)
                navigate("notice:Cartridge flipped")
            }
            SetupShortcut(
                if (selectedGame.isFavorite)"Unfavourite" else "Favourite",
                if (selectedGame.isFavorite) {
                    R.drawable.cartdeck_action_favourite_selected
                } else {
                    R.drawable.cartdeck_action_favourite
                },
                true,
                Modifier.weight(1f),
            ) {
                onFavoriteToggle(selectedGame, !selectedGame.isFavorite)
                navigate("notice:" + if (selectedGame.isFavorite)"Removed from favourites" else "Added to favourites")
            }
        }
    } else {
        when (group) {
            "Move to section" -> {
                val key = shelfGameKey(selectedGame.systemId, selectedGame.fileUri)
                val origin = sections.firstOrNull { section -> section.cells.any { it.gameKey == key } }
                sections.forEach { section ->
                    TextButton(enabled = origin != null && origin.id != section.id, onClick = {
                        onMove(selectedGame, section.id)
                        navigate("notice:Moved to " + section.title)
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            section.title + if (section.id == origin?.id) " · Current" else "",
                        )
                    }
                }
            }
            "Cartridge management" -> {
                Text(selectedGame.title, style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
                com.swordfish.lemuroid.app.mobile.feature.help.TopicHelp("guide_14", "Save and restore help")
                val contentGuide =
                    when (selectedGame.systemId) {
                        "psp" -> "guide_8"
                        "wii" -> "guide_10"
                        "vita", "wiiu", "xbox360", "3ds" -> "guide_6"
                        else -> null
                    }
                if (contentGuide != null) {
                    val managedPsp = selectedGame.fileName.startsWith("edition-")
                    if (onGameContent != null && (selectedGame.systemId != "psp" || managedPsp)) {
                        ContextActionEntry(
                            label = "Manage extra content",
                            icon = R.drawable.cartdeck_action_folder,
                            onClick = {
                                dismiss()
                                onGameContent(selectedGame)
                            },
                        )
                    }
                    com.swordfish.lemuroid.app.mobile.feature.help.TopicHelp(
                        contentGuide,
                        "Game content help",
                    )
                }

                onStorageManager?.let { open ->
                    ContextActionEntry(label = "Storage Manager", icon = R.drawable.cartdeck_action_folder, onClick = {
                        dismiss()
                        open(selectedGame)
                    })
                }
                if (onCreateModified != null &&
                    com.swordfish.lemuroid.app.mobile.feature.cartvault.patchable(selectedGame)
                ) {
                    ContextActionEntry(
                        label = "Create modified cartridge",
                        icon = R.drawable.cartdeck_brand_cartvault,
                        onClick = {
                            dismiss()
                            onCreateModified(selectedGame)
                        },
                    )
                }
                if (onOpenVault != null) {
                    ContextActionEntry(
                        label = "Manage in CARTVAULT",
                        icon = R.drawable.cartdeck_brand_cartvault,
                        onClick = {
                            dismiss()
                            onOpenVault()
                        },
                    )
                }

                if (onOpenCartridgeManagement != null) {
                    ContextActionEntry(
                        label = "Storage and files",
                        icon = R.drawable.cartdeck_action_edit,
                        onClick = {
                            dismiss()
                            onOpenCartridgeManagement(selectedGame)
                        },
                    )
                }
            }
            "More actions" -> {
                ContextActionEntry(
                    label = stringResource(id = R.string.game_context_menu_restart),
                    icon = R.drawable.cartdeck_action_refresh,
                    onClick = {
                        onGameRestart(selectedGame)
                        dismiss()
                    },
                )
                if (shortcutSupported) {
                    ContextActionEntry(
                        label = stringResource(id = R.string.game_context_menu_create_shortcut),
                        icon = R.drawable.cartdeck_action_controller,
                        onClick = {
                            onCreateShortcut(selectedGame)
                            dismiss()
                        },
                    )
                }

                if (onHideFromShelf != null) {
                    ContextActionEntry(
                        label = "Hide from Shelf",
                        icon = R.drawable.cartdeck_action_close,
                        onClick = {
                            dismiss()
                            onHideFromShelf(selectedGame)
                        },
                    )
                }
                if (onRemoveRegistration != null) {
                    ContextActionEntry(
                        label = "Remove from library",
                        icon = R.drawable.cartdeck_action_folder,
                        onClick = {
                            dismiss()
                            onRemoveRegistration(selectedGame)
                        },
                    )
                }
                if (onDeleteGame != null) {
                    androidx.compose.material3.HorizontalDivider()
                    ContextActionEntry(
                        label = if (selectedGame.installedForRemoval()) "Uninstall" else "Delete game files",
                        destructive = true,
                        icon = R.drawable.cartdeck_action_close,
                        onClick = {
                            dismiss()
                            onDeleteGame(selectedGame)
                        },
                    )
                }
            }
            "Cartridge artwork" -> {
                if (selectedGame.customName != null) {
                    ContextActionEntry(
                        label = stringResource(id = R.string.game_context_menu_remove_custom_name),
                        icon = R.drawable.cartdeck_action_close,
                        onClick = {
                            onClearCustomName(selectedGame)
                            dismiss()
                        },
                    )
                }
                run {
                    ContextActionEntry(
                        label =
                            if (selectedGame.customName != null) {
                                "Edit custom name"
                            } else {
                                stringResource(
                                    id = R.string.game_context_menu_add_custom_name,
                                )
                            },
                        icon = R.drawable.cartdeck_action_edit,
                        onClick = {
                            showCustomNameDialog = true
                        },
                    )
                }
            }
        }
    }
    if (showCustomNameDialog) {
        CustomNameDialog(
            initialName = selectedGame.customName ?: selectedGame.fileName,
            onDismiss = { showCustomNameDialog = false },
            onConfirm = { newName ->
                showCustomNameDialog = false
                onSetCustomName(selectedGame, newName)
                dismiss()
            },
        )
    }
}

@Composable
private fun ContextActionEntry(
    modifier: Modifier = Modifier,
    label: String,
    icon: Int,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            modifier = Modifier.padding(start = 16.dp),
            painter = painterResource(icon),
            contentDescription = null,
        )
        Text(
            modifier = Modifier.padding(start = 16.dp),
            color =
                if (destructive) {
                    androidx.compose.material3.MaterialTheme.colorScheme.error
                } else {
                    androidx.compose.material3.LocalContentColor.current
                },
            text = label,
        )
    }
}
