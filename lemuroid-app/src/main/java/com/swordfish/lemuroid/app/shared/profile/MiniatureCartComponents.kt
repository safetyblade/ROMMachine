package com.swordfish.lemuroid.app.shared.profile

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.ProductType

/** All actions are supplied by the existing authorised host; no session or storage mutation here. */
@Composable
internal fun CartIdentityTile(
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
            MiniatureCartAvatar(identity, "CARTY for $name", Modifier.size(72.dp))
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
    identity: CartProfileIdentity,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CartIdentityTile(false, true, onOpen, modifier, selectionControl = false) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ProfileIdentityArtwork(identity, "Active player identity", Modifier.size(40.dp))
            Text(
                name,
                style =
                    ProductType(
                        com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfAppearance.current.lettering,
                    ).profileControl,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 112.dp),
            )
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
        MiniatureCartAvatar(identity, "Live CARTY preview", Modifier.size(176.dp))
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
): List<CartIdentityOption> =
    when (category) {
        CartBuilderCategory.BODY -> CartBody.values().map { CartIdentityOption(it.label, current.copy(body = it)) }
        CartBuilderCategory.EXPRESSION ->
            CartExpression.values().map { CartIdentityOption(it.label, current.copy(expression = it)) }
        CartBuilderCategory.COLOURS ->
            CartColourway.values().map { CartIdentityOption(it.label, current.copy(colours = it)) }
        CartBuilderCategory.ACCESSORIES ->
            CartAccessory.values().map { CartIdentityOption(it.label, current.copy(accessory = it)) }
        CartBuilderCategory.DECALS ->
            CartDecal.values().map { CartIdentityOption(it.label, current.copy(decal = it)) }
        CartBuilderCategory.BACKGROUND ->
            CartBackground.values().map { CartIdentityOption(it.label, current.copy(background = it)) }
    }

@Composable
internal fun CartOptionPicker(
    category: CartBuilderCategory,
    current: MiniatureCartIdentity,
    onSelect: (MiniatureCartIdentity) -> Unit,
    modifier: Modifier = Modifier,
    query: String = "",
) {
    val options =
        remember(category, current, query) { cartOptions(category, current).filter { it.label.contains(query, true) } }
    if (options.isEmpty())Text("No matches. Try another name.")
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns =
            when {
                maxWidth >= 680.dp -> 4
                maxWidth >= 460.dp -> 3
                else -> 2
            }
        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${category.title} (${options.size})", style = MaterialTheme.typography.titleMedium)
            options.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { option ->
                        CartIdentityTile(
                            option.identity == current,
                            true,
                            { onSelect(option.identity) },
                            Modifier.weight(1f),
                        ) {
                            Column(
                                Modifier.padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                MiniatureCartAvatar(option.identity, option.label + " preview", Modifier.size(64.dp))
                                Text(
                                    option.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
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
            Text(
                preset.title,
                style = MaterialTheme.typography.titleSmall,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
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
    colourway: CartColourway = CartColourway.GILDED,
    query: String = "",
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns =
            when {
                maxWidth >= 680.dp -> 5
                maxWidth >= 460.dp -> 4
                else -> 3
            }
        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val matches = CartIllustratedIcon.entries.filter { it.label.contains(query, true) }
            if (matches.isEmpty()) Text("No matches. Try another name.")
            matches.chunked(columns).forEach { icons ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    icons.forEach { icon ->
                        CartIdentityTile(icon == selected, true, { onSelect(icon) }, Modifier.weight(1f)) {
                            Column(
                                Modifier.padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                StandaloneCartIcon(icon, Modifier.size(56.dp), colourway = colourway)
                                Text(
                                    icon.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    repeat(columns - icons.size) { Spacer(Modifier.weight(1f)) }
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
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            MiniatureCartAvatar(preset.identity, preset.title, Modifier.size(80.dp))
            Text(
                preset.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                preset.family,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
