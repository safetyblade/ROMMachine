package com.swordfish.lemuroid.app.shared.profile

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** All actions are supplied by the existing authorised host; no session or storage mutation here. */
@Composable
private fun CartIdentityTile(
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectionControl: Boolean = true,
    content: @Composable () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    val colours = MaterialTheme.colorScheme
    Surface(
        modifier =
            modifier
                .heightIn(min = 48.dp)
                .onFocusChanged { focused = it.isFocused }
                .onKeyEvent { event ->
                    if (
                        enabled &&
                        event.type == KeyEventType.KeyUp &&
                        event.key in setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter)
                    ) {
                        onClick()
                        true
                    } else {
                        false
                    }
                }
                .focusable(enabled)
                .border(
                    if (focused) 3.dp else 1.dp,
                    when {
                        focused -> colours.onSurface
                        selected -> colours.primary
                        else -> colours.outline
                    },
                    shape,
                ).then(
                    if (selectionControl) {
                        Modifier.selectable(
                            selected = selected,
                            enabled = enabled,
                            role = Role.RadioButton,
                            onClick = onClick,
                        )
                    } else {
                        Modifier.clickable(
                            enabled = enabled,
                            role = Role.Button,
                            onClick = onClick,
                        )
                    },
                ),
        shape = shape,
        color = if (selected) colours.secondaryContainer else colours.surface,
    ) {
        content()
    }
}

@Composable
internal fun ProfileRoleMarker(
    kind: ProfileKind,
    owner: Boolean,
) {
    val label =
        when (kind) {
            ProfileKind.MANAGER -> if (owner) "Owner · Manager" else "Manager"
            ProfileKind.STANDARD -> "Standard player"
            ProfileKind.JUNIOR -> "JUNIOR"
        }
    Text(label, style = MaterialTheme.typography.labelMedium)
}

@Composable
internal fun ProfileIdentityCard(
    name: String,
    kind: ProfileKind,
    owner: Boolean,
    identity: MiniatureCartIdentity,
    active: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    CartIdentityTile(active, enabled, onSelect, modifier) {
        Row(
            Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiniatureCartAvatar(identity, "CART for $name", Modifier.size(72.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                ProfileRoleMarker(kind, owner)
                if (active) Text("Active player", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
internal fun ActivePlayerIdentityPill(
    name: String,
    identity: MiniatureCartIdentity,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CartIdentityTile(false, true, onOpen, modifier, selectionControl = false) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MiniatureCartAvatar(identity, "Active player CART", Modifier.size(40.dp))
            Text(name, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
internal fun CartBuilderPreview(
    identity: MiniatureCartIdentity,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MiniatureCartAvatar(identity, "Live CART preview", Modifier.size(176.dp))
        Text("Provisional CART illustration", style = MaterialTheme.typography.labelSmall)
    }
}

internal enum class CartBuilderCategory(val title: String) {
    BODY("Body"),
    EXPRESSION("Expression"),
    COLOURS("Colours"),
    ACCESSORIES("Accessories"),
    DECALS("Decals"),
    BACKGROUND("Background"),
}

internal data class CartIdentityOption(val label: String, val identity: MiniatureCartIdentity)

internal fun cartOptions(
    category: CartBuilderCategory,
    current: MiniatureCartIdentity,
): List<CartIdentityOption> {
    fun label(value: Enum<*>): String =
        value.name.lowercase().split("_").joinToString(" ") { word ->
            word.replaceFirstChar { it.uppercase() }
        }

    return when (category) {
        CartBuilderCategory.BODY -> CartBody.values().map { CartIdentityOption(label(it), current.copy(body = it)) }
        CartBuilderCategory.EXPRESSION ->
            CartExpression.values().map { CartIdentityOption(label(it), current.copy(expression = it)) }
        CartBuilderCategory.COLOURS ->
            CartColourway.values().map { CartIdentityOption(label(it), current.copy(colours = it)) }
        CartBuilderCategory.ACCESSORIES ->
            CartAccessory.values().map { CartIdentityOption(label(it), current.copy(accessory = it)) }
        CartBuilderCategory.DECALS -> CartDecal.values().map { CartIdentityOption(label(it), current.copy(decal = it)) }
        CartBuilderCategory.BACKGROUND ->
            CartBackground.values().map { CartIdentityOption(label(it), current.copy(background = it)) }
    }
}

@Composable
internal fun CartOptionPicker(
    category: CartBuilderCategory,
    current: MiniatureCartIdentity,
    onSelect: (MiniatureCartIdentity) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(category.title, style = MaterialTheme.typography.titleMedium)
        cartOptions(category, current).chunked(2).forEach { options ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { option ->
                    CartIdentityTile(
                        option.identity == current,
                        true,
                        { onSelect(option.identity) },
                        Modifier.weight(1f),
                    ) {
                        Column(
                            Modifier.padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            MiniatureCartAvatar(option.identity, option.label + " preview", Modifier.size(64.dp))
                            Text(option.label)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ColourwayPicker(
    current: MiniatureCartIdentity,
    onSelect: (MiniatureCartIdentity) -> Unit,
    modifier: Modifier = Modifier,
) {
    CartOptionPicker(CartBuilderCategory.COLOURS, current, onSelect, modifier)
}

@Composable
internal fun JuniorIllustratedIcon(
    preset: JuniorCartPreset,
    modifier: Modifier = Modifier,
) {
    MiniatureCartAvatar(preset.identity, preset.title + " illustration", modifier)
}

@Composable
internal fun QuickPickPresetCard(
    preset: JuniorCartPreset,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CartIdentityTile(selected, true, onSelect, modifier) {
        Column(
            Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            JuniorIllustratedIcon(preset, Modifier.size(80.dp))
            Text(preset.title, style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
internal fun ProfileDataReviewPanel(
    rows: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Profile data review", style = MaterialTheme.typography.titleMedium)
        rows.forEach { (label, detail) ->
            Column(Modifier.fillMaxWidth()) {
                Text(label, style = MaterialTheme.typography.labelLarge)
                Text(detail, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
internal fun CartIconPicker(
    selected: CartIllustratedIcon?,
    onSelect: (CartIllustratedIcon) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CartIllustratedIcon.values().toList().chunked(3).forEach { icons ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                icons.forEach { icon ->
                    CartIdentityTile(icon == selected, true, { onSelect(icon) }, Modifier.weight(1f)) {
                        Column(
                            Modifier.padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            StandaloneCartIcon(icon, Modifier.size(56.dp))
                            Text(icon.name.lowercase().replaceFirstChar { it.uppercase() })
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun StandardQuickPickPresetCard(
    preset: StandardCartPreset,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CartIdentityTile(selected, true, onSelect, modifier) {
        Column(
            Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            MiniatureCartAvatar(preset.identity, preset.title, Modifier.size(80.dp))
            Text(preset.title)
        }
    }
}
