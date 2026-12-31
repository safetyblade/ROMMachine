package com.swordfish.lemuroid.app.shared.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.input.AlertDialog

private enum class IdentityPage {
    ADD,
    CHOOSE,
    QUICK,
    BUILD,
    MOTION,
    ICON,
    COLOUR,
    JUNIOR_SETUP,
}

@Composable
internal fun ProfileIdentityArtwork(
    identity: CartProfileIdentity,
    description: String,
    modifier: Modifier = Modifier,
) {
    val icon = identity.icon
    if (icon == null) {
        MiniatureCartAvatar(identity.cart, description, modifier, identity.motion)
    } else {
        StandaloneCartIcon(icon, modifier, identity.cart.colours)
    }
}

@Composable
internal fun CartyBanner(
    identity: CartProfileIdentity,
    description: String,
    modifier: Modifier = Modifier,
) {
    val colours = identity.cart.colours
    Box(
        modifier.fillMaxWidth().background(
            Brush.horizontalGradient(
                listOf(Color(colours.accent).copy(alpha = 0.42f), Color(colours.shell).copy(alpha = 0.16f)),
            ),
            MaterialTheme.shapes.extraLarge,
        ),
        contentAlignment = Alignment.Center,
    ) {
        ProfileIdentityArtwork(identity, description, Modifier.size(144.dp))
    }
}

/** Presentation-only draft. The existing profile host owns authority and commits. */
@Composable
internal fun CartIdentityJourney(
    adding: Boolean,
    profile: ManagedProfile?,
    existingNames: List<String>,
    busy: Boolean,
    notice: String?,
    onSave: (String, ProfileKind, CartProfileIdentity) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    startAtColour: Boolean = false,
) {
    val initial =
        if (adding) CartProfileIdentity(JuniorCartPreset.DINO.identity) else CartProfileIdentity.forProfile(profile)
    var pageName by rememberSaveable {
        mutableStateOf(
            when {
                adding -> IdentityPage.ADD.name
                startAtColour -> IdentityPage.COLOUR.name
                else -> IdentityPage.CHOOSE.name
            },
        )
    }
    val page = IdentityPage.valueOf(pageName)
    var name by rememberSaveable { mutableStateOf(if (adding) "" else profile?.displayName ?: "Owner") }
    var kindName by rememberSaveable {
        mutableStateOf(if (adding) ProfileKind.JUNIOR.name else (profile?.kind ?: ProfileKind.MANAGER).name)
    }
    val kind = ProfileKind.valueOf(kindName)
    var encoded by rememberSaveable { mutableStateOf(initial.encode()) }
    val identity = CartProfileIdentity.decode(encoded) ?: initial
    var categoryName by rememberSaveable { mutableStateOf(CartBuilderCategory.BODY.name) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val baseline =
        if (adding && kind == ProfileKind.STANDARD) CartProfileIdentity() else initial
    val cueClock = com.swordfish.lemuroid.app.mobile.feature.shelf.LocalStudioClock.current
    val lastCart = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(identity.cart) }
    androidx.compose.runtime.LaunchedEffect(identity.cart) {
        if (lastCart.value != identity.cart) {
            cueClock?.signal(
                com.swordfish.lemuroid.app.mobile.feature.shelf.CartEvent.OUTFIT,
            )
        }
        lastCart.value = identity.cart
    }
    val dirty = identity != baseline || (adding && name.isNotBlank())
    val scroll = rememberScrollState()

    fun navigate(next: IdentityPage) {
        if (!busy) {
            if (next == IdentityPage.BUILD) encoded = identity.copy(icon = null).encode()
            pageName = next.name
        }
    }

    fun back() {
        if (busy) return
        when (page) {
            IdentityPage.MOTION,
            IdentityPage.QUICK, IdentityPage.BUILD, IdentityPage.ICON, IdentityPage.COLOUR, IdentityPage.JUNIOR_SETUP,
            ->
                navigate(IdentityPage.CHOOSE)
            IdentityPage.CHOOSE -> {
                when {
                    adding -> navigate(IdentityPage.ADD)
                    dirty -> confirmDiscard = true
                    else -> onExit()
                }
            }
            IdentityPage.ADD -> {
                if (dirty) confirmDiscard = true else onExit()
            }
        }
    }

    fun commit() {
        if (busy) return
        if (adding && kind == ProfileKind.JUNIOR && page != IdentityPage.JUNIOR_SETUP) {
            navigate(IdentityPage.JUNIOR_SETUP)
        } else {
            onSave(name.trim(), kind, identity)
        }
    }

    val builderControls: @Composable (Int) -> Unit = { categoryColumns ->
        CartBuilderCategory.values().toList().chunked(categoryColumns).forEach { categories ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                categories.forEach { category ->
                    FilterChip(
                        selected = categoryName == category.name,
                        enabled = !busy,
                        onClick = { categoryName = category.name },
                        label = { Text(category.title) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        CartOptionPicker(
            CartBuilderCategory.valueOf(categoryName),
            identity.cart,
            { if (!busy) encoded = identity.copy(cart = it, icon = null).encode() },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                enabled = !busy,
                onClick = { encoded = identity.copy(cart = MiniatureCartIdentity.randomise(), icon = null).encode() },
            ) { Text("Randomise") }
            TextButton(
                enabled = !busy,
                onClick = { encoded = baseline.copy(icon = null).encode() },
            ) { Text("Reset") }
        }
    }

    val saveCart: () -> Unit = {
        encoded = identity.copy(icon = null).encode()
        if (adding && kind == ProfileKind.JUNIOR) {
            navigate(IdentityPage.JUNIOR_SETUP)
        } else {
            onSave(name.trim(), kind, identity.copy(icon = null))
        }
    }

    BackHandler { back() }
    LaunchedEffect(pageName) { scroll.scrollTo(0) }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard changes?") },
            text = { Text("Your saved identity will remain unchanged.") },
            confirmButton = {
                TextButton(onClick = onExit) { Text("Discard draft") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") }
            },
        )
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val fontScale = LocalDensity.current.fontScale
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { back() }, enabled = !busy) { Text("Back") }
                Text(
                    when (page) {
                        IdentityPage.ADD -> "Add a player"
                        IdentityPage.CHOOSE -> "Choose your identity"
                        IdentityPage.QUICK -> "Quick Pick"
                        IdentityPage.MOTION -> "Motion"
                        IdentityPage.BUILD -> "Build Your CARTY"
                        IdentityPage.ICON -> if (kind == ProfileKind.JUNIOR) "Pick a fun icon" else "Choose an icon"
                        IdentityPage.COLOUR -> "Profile colour"
                        IdentityPage.JUNIOR_SETUP -> "JUNIOR game access"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                )
                TextButton(enabled = !busy, onClick = { if (dirty) confirmDiscard = true else onExit() }) {
                    Text("Cancel")
                }
            }
            IdentityWorkspace(
                if (page == IdentityPage.MOTION) {
                    identity.copy(
                        icon = null,
                    )
                } else {
                    identity.takeUnless { page == IdentityPage.ADD }
                },
                "Live profile identity preview",
                Modifier.weight(1f),
            ) {
                Column(
                    Modifier.weight(1f).verticalScroll(scroll).padding(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (page == IdentityPage.CHOOSE || page == IdentityPage.JUNIOR_SETUP) {
                        Text(name, style = MaterialTheme.typography.titleLarge)
                    }
                    notice?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    when (page) {
                        IdentityPage.ADD -> {
                            Text("Create a separate identity and game progress.")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(ProfileKind.STANDARD, ProfileKind.JUNIOR).forEach { option ->
                                    FilterChip(
                                        selected = kind == option,
                                        enabled = !busy,
                                        onClick = {
                                            kindName = option.name
                                            encoded =
                                                if (option == ProfileKind.JUNIOR) {
                                                    CartProfileIdentity(JuniorCartPreset.DINO.identity).encode()
                                                } else {
                                                    CartProfileIdentity().encode()
                                                }
                                        },
                                        label = { Text(if (option == ProfileKind.JUNIOR) "JUNIOR" else "Player") },
                                    )
                                }
                            }
                            val valid =
                                name.isNotBlank() && existingNames.none { it.equals(name.trim(), ignoreCase = true) }
                            OutlinedTextField(
                                value = name,
                                onValueChange = { name = it.take(32) },
                                label = { Text("New player name") },
                                enabled = !busy,
                                singleLine = true,
                                isError = name.isNotBlank() && !valid,
                                supportingText = {
                                    if (name.isNotBlank() && !valid) {
                                        Text(
                                            "That name is taken. Choose another.",
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                if (kind == ProfileKind.JUNIOR) {
                                    "Only Manager-approved games. New profiles start with no approved games."
                                } else {
                                    "Separate progress; existing library and save support rules apply."
                                },
                            )
                            Button(
                                onClick = { navigate(IdentityPage.CHOOSE) },
                                enabled = valid && !busy,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Choose identity") }
                        }
                        IdentityPage.CHOOSE -> {
                            Text("Make your own CARTY or choose a ready-made favourite.")
                            JourneyAction("Quick Pick", busy) { navigate(IdentityPage.QUICK) }
                            SecondaryJourneyAction("Build Your CARTY", busy) { navigate(IdentityPage.BUILD) }
                            SecondaryJourneyAction("Motion", busy) { navigate(IdentityPage.MOTION) }
                            SecondaryJourneyAction("Choose an icon", busy) { navigate(IdentityPage.ICON) }
                            SecondaryJourneyAction("Profile colour", busy) { navigate(IdentityPage.COLOUR) }
                        }
                        IdentityPage.QUICK -> {
                            val quickColumns =
                                if (this@BoxWithConstraints.maxWidth >= 720.dp && fontScale <= 1.2f) 3 else 2
                            if (kind != ProfileKind.JUNIOR) {
                                Text(
                                    "Standard presets (${StandardCartPreset.values().size})",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                StandardCartPreset.values().toList().chunked(quickColumns).forEach { presets ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        presets.forEach { preset ->
                                            StandardQuickPickPresetCard(
                                                preset,
                                                identity.icon == null && identity.cart == preset.identity,
                                                {
                                                    if (!busy) {
                                                        encoded =
                                                            identity.copy(
                                                                cart = preset.identity,
                                                                icon = null,
                                                            ).encode()
                                                    }
                                                },
                                                Modifier.weight(1f),
                                            )
                                        }
                                        repeat(quickColumns - presets.size) {
                                            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                                Text(
                                    "JUNIOR favourites (${JuniorCartPreset.values().size})",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                            JuniorCartPreset.values().toList().chunked(quickColumns).forEach { presets ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    presets.forEach { preset ->
                                        QuickPickPresetCard(
                                            preset,
                                            identity.icon == null && identity.cart == preset.identity,
                                            {
                                                if (!busy) {
                                                    encoded =
                                                        identity.copy(
                                                            cart = preset.identity,
                                                            icon = null,
                                                        ).encode()
                                                }
                                            },
                                            Modifier.weight(1f),
                                        )
                                    }
                                    repeat(quickColumns - presets.size) {
                                        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                                    }
                                }
                            }

                            JourneyAction("Customise this CARTY", busy) { navigate(IdentityPage.BUILD) }
                        }
                        IdentityPage.MOTION -> CartyMotionEditor(identity, !busy) { encoded = it.encode() }
                        IdentityPage.BUILD -> {
                            builderControls(if (fontScale > 1.2f) 1 else 2)
                        }
                        IdentityPage.ICON -> {
                            CartIconPicker(
                                selected = identity.icon,
                                onSelect = { if (!busy) encoded = identity.copy(icon = it).encode() },
                                colourway = identity.cart.colours,
                            )
                        }
                        IdentityPage.COLOUR -> {
                            Text("Choose your identity accent, not the whole app theme.")
                            ColourwayPicker(identity.cart, { if (!busy) encoded = identity.copy(cart = it).encode() })
                        }
                        IdentityPage.JUNIOR_SETUP -> {
                            Text("No games approved yet. The existing Manager allowlist controls access.")
                            JourneyAction("Create with no games", busy) { commit() }
                            SecondaryJourneyAction("Back to identity", busy) { navigate(IdentityPage.CHOOSE) }
                        }
                    }
                }
            }
            when (page) {
                IdentityPage.MOTION -> JourneyAction("Save identity", busy) { commit() }
                IdentityPage.BUILD -> JourneyAction("Save CARTY", busy, saveCart)
                IdentityPage.QUICK -> JourneyAction("Use this identity", busy) { commit() }
                IdentityPage.COLOUR -> JourneyAction("Save colour", busy) { commit() }
                IdentityPage.ICON -> JourneyAction("Save icon", busy || identity.icon == null) { commit() }
                else -> Unit
            }
        }
    }
}

@Composable
internal fun IdentityWorkspace(
    identity: CartProfileIdentity?,
    description: String,
    modifier: Modifier,
    controls: @Composable RowScope.() -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val beside = maxWidth >= 600.dp || maxWidth > maxHeight && maxWidth >= 360.dp
        val size =
            if (beside) {
                minOf(maxWidth * 0.29f, maxHeight, 224.dp)
            } else {
                minOf(maxHeight * 0.32f, maxWidth, 176.dp)
            }
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!beside && identity != null) ProfileIdentityArtwork(identity, description, Modifier.size(size))
            Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.Top) {
                if (beside && identity != null) ProfileIdentityArtwork(identity, description, Modifier.size(size))
                controls()
            }
        }
    }
}

@Composable
private fun JourneyAction(
    label: String,
    busy: Boolean,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = !busy,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) { Text(label) }
}

@Composable
private fun SecondaryJourneyAction(
    label: String,
    busy: Boolean,
    onClick: () -> Unit,
) {
    androidx.compose.material3.OutlinedButton(
        onClick = onClick,
        enabled = !busy,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) { Text(label) }
}
