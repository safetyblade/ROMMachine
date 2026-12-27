package com.swordfish.lemuroid.app.mobile.feature.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfMaterials
import com.swordfish.lemuroid.app.mobile.feature.shelf.readableColor
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.ProductType
import com.swordfish.lemuroid.app.shared.profile.ActivePlayerIdentityPill
import com.swordfish.lemuroid.app.shared.profile.CartProfileIdentity
import com.swordfish.lemuroid.app.shared.savesync.SaveSyncWork

@Composable
fun MainTopBar(
    currentRoute: MainRoute,
    navController: NavHostController,
    onUpdateQueryString: (String) -> Unit,
    mainUIState: MainViewModel.UiState,
    activeProfile: com.swordfish.lemuroid.app.shared.profile.ManagedProfile? = null,
    onOpenProfiles: (() -> Unit)? = null,
) {
    Column {
        LemuroidTopAppBar(
            route = currentRoute,
            navController = navController,
            mainUIState = mainUIState,
            onUpdateQueryString = onUpdateQueryString,
            activeProfile = activeProfile,
            onOpenProfiles = onOpenProfiles,
        )

        AnimatedVisibility(mainUIState.operationInProgress) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LemuroidTopAppBar(
    route: MainRoute,
    navController: NavController,
    mainUIState: MainViewModel.UiState,
    onUpdateQueryString: (String) -> Unit,
    activeProfile: com.swordfish.lemuroid.app.shared.profile.ManagedProfile? = null,
    onOpenProfiles: (() -> Unit)? = null,
) {
    val materials = LocalShelfMaterials.current
    val safeSavePalette =
        if (route == MainRoute.SAFESAVE || route == MainRoute.SAFESAVE_LIBRARY) {
            com.swordfish.lemuroid.app.mobile.feature.product.resolveSafeSavePalette(
                com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfAppearance.current,
                materials,
            )
        } else {
            null
        }
    val topBarColor = safeSavePalette?.backdrop ?: materials.roomBackdrop
    val topBarInk = safeSavePalette?.creamInk ?: materials.sectionText
    val topBarAccent = safeSavePalette?.goldAccent ?: materials.interactionAccent

    val isJuniorSession =
        activeProfile?.kind == com.swordfish.lemuroid.app.shared.profile.ProfileKind.JUNIOR
    if (route == MainRoute.JUNIOR_PLAYROOM) {
        // Dedicated themed Playroom provides its own single authenticated Parent / Manager header.
        return
    }

    val compact = compactProductHeight()
    val heading: @Composable () -> Unit = {
        when (route) {
            MainRoute.SEARCH ->
                LemuroidSearchView(
                    mainUIState = mainUIState,
                    onUpdateQueryString = onUpdateQueryString,
                )
            MainRoute.HOME -> BrandHeader("CARTDECK", R.drawable.cartdeck_brand_shelf)
            MainRoute.GEM -> BrandHeader("GEM", R.drawable.cartdeck_brand_gem)
            MainRoute.SAFESAVE ->
                BrandHeader(
                    "SafeSave",
                    R.drawable.cartdeck_brand_safesave_mark,
                    backdropOverride = topBarColor,
                    accentOverride = topBarAccent,
                    inkOverride = topBarInk,
                )
            MainRoute.CARTVAULT -> BrandHeader("CARTVAULT", R.drawable.cartdeck_brand_cartvault)
            MainRoute.CARTLINK -> BrandHeader("CARTLINK", R.drawable.cartdeck_brand_cartlink)
            MainRoute.SETTINGS -> BrandHeader("Settings", R.drawable.cartdeck_brand_settings)
            else ->
                Text(
                    text = stringResource(route.titleId),
                    style = ProductType.product(MaterialTheme.typography, compact),
                    maxLines = 1,
                )
        }
    }
    val navigation: @Composable () -> Unit = {
        AnimatedVisibility(
            visible = route.parent != null && !isJuniorSession,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            IconButton(onClick = { navController.popBackStack() }) {
                Icon(
                    painterResource(R.drawable.cartdeck_action_back),
                    stringResource(id = R.string.back),
                )
            }
        }
    }
    val tools: @Composable () -> Unit = {
        val helpArticle = remember(route) { contextualHelpArticleFor(route) }
        if (helpArticle != null && !isJuniorSession) {
            TextButton(
                onClick = { navController.navigate(MainRoute.helpCentreRoute(articleId = helpArticle)) },
            ) {
                Text(
                    text = "Help",
                    style = MaterialTheme.typography.labelLarge,
                    color = topBarInk,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        if (onOpenProfiles != null && route != MainRoute.SEARCH) {
            val badgeLabel =
                when {
                    activeProfile == null -> "Owner"
                    isJuniorSession -> "JUNIOR · ${activeProfile.displayName}"
                    else -> activeProfile.displayName
                }
            ActivePlayerIdentityPill(
                name = badgeLabel,
                identity = CartProfileIdentity.forProfile(activeProfile),
                onOpen = onOpenProfiles,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
    }
    if (compact) {
        // Insets belong outside the control row. A fixed outer app bar height clips both.
        Surface(color = topBarColor, contentColor = topBarInk) {
            Row(
                Modifier.fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                    )
                    .heightIn(min = 52.dp).padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                navigation()
                Box(Modifier.weight(1f)) { heading() }
                tools()
            }
        }
        return
    }
    TopAppBar(
        title = heading,
        colors =
            TopAppBarDefaults.topAppBarColors(
                scrolledContainerColor = topBarColor,
                containerColor = topBarColor,
                titleContentColor = topBarInk,
                navigationIconContentColor = topBarInk,
                actionIconContentColor = topBarInk,
            ),
        navigationIcon = navigation,
        actions = { tools() },
    )
}

internal fun contextualHelpArticleFor(route: MainRoute): String? =
    when (route) {
        MainRoute.HOME -> "shelf_organisation"
        MainRoute.GEM -> "gem_discover"
        MainRoute.CARTVAULT -> "supported_consoles"
        MainRoute.CONSOLE_VITA -> "vita_setup"
        MainRoute.CONSOLE_PS3 -> "ps3_setup"
        MainRoute.SETTINGS_BIOS -> "bios_management_overview"
        MainRoute.DEVICE_FIT -> "devicefit_overview"
        MainRoute.DEVICE_SETUP -> "device_setup_overview"
        MainRoute.SYSTEM_MANAGEMENT -> "system_management_overview"
        MainRoute.CARTVAULT_CONSOLES -> "console_manager_overview"
        MainRoute.FILE_MANAGER -> "storage_requirements"
        MainRoute.SAFESAVE, MainRoute.SAFESAVE_LIBRARY -> "safesave_backups"
        MainRoute.CARTLINK -> "cartlink_discovery"
        MainRoute.PROFILES -> "profiles_creation"
        MainRoute.SETTINGS_INPUT_DEVICES, MainRoute.SETTINGS_LAYOUT -> "controller_mapping"
        MainRoute.SETTINGS_SMARTVISUAL -> "smartvisual_guide"
        MainRoute.SETTINGS_DISPLAY -> "display_settings_guide"
        MainRoute.SETTINGS -> "what_cartdeck_includes"
        else -> null
    }

@Composable
private fun BrandHeader(
    title: String,
    icon: Int,
    backdropOverride: Color? = null,
    accentOverride: Color? = null,
    inkOverride: Color? = null,
) {
    val materials = LocalShelfMaterials.current
    val backdrop = backdropOverride ?: materials.roomBackdrop
    val accent = accentOverride ?: materials.interactionAccent
    val sectionInk = inkOverride ?: materials.sectionText
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compactProductHeight()) 6.dp else 8.dp),
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = readableColor(accent, listOf(backdrop), 3f),
            modifier = Modifier.size(if (compactProductHeight()) 24.dp else 26.dp),
        )
        val ink = readableColor(sectionInk, listOf(backdrop), 4.5f)
        val wordmark =
            when (title) {
                "CARTDECK" -> R.drawable.cartdeck_wordmark_native
                "GEM" -> R.drawable.cartdeck_brand_gem_wordmark
                "SafeSave" -> R.drawable.cartdeck_brand_safesave_wordmark
                "CARTVAULT" -> R.drawable.cartdeck_brand_cartvault_wordmark
                else -> null
            }
        if (wordmark != null) {
            val logo = painterResource(wordmark)
            val height = if (compactProductHeight()) 19.dp else 26.dp
            Icon(
                logo,
                contentDescription = title,
                tint = ink,
                modifier = Modifier.height(height).width(height * logo.intrinsicSize.let { it.width / it.height }),
            )
        } else {
            Text(
                text = title,
                style = ProductType.product(MaterialTheme.typography, compactProductHeight()),
                color = ink,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun ShelfActions(
    saveSyncEnabled: Boolean,
    operationsInProgress: Boolean,
    arrangingShelf: Boolean,
    shelfAvailable: Boolean,
    onToggleArrangeShelf: () -> Unit,
    onShelfAppearance: () -> Unit,
    onRefreshLibrary: () -> Unit,
    onAddCartridges: () -> Unit = {},
) {
    val context = LocalContext.current
    var libraryOptionsExpanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { libraryOptionsExpanded = true }) {
            Icon(painterResource(R.drawable.cartdeck_action_more), contentDescription = null)
            Text("Manage Shelf", maxLines = 1)
        }
        DropdownMenu(
            expanded = libraryOptionsExpanded,
            onDismissRequest = { libraryOptionsExpanded = false },
        ) {
            DropdownMenuItem(
                text = {
                    val titleRes =
                        if (arrangingShelf) {
                            R.string.cartdeck_done_arranging
                        } else {
                            R.string.cartdeck_arrange_shelf
                        }
                    Text(stringResource(titleRes))
                },
                enabled = shelfAvailable,
                onClick = {
                    libraryOptionsExpanded = false
                    onToggleArrangeShelf()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.cartdeck_refresh_library)) },
                enabled = !operationsInProgress,
                onClick = {
                    libraryOptionsExpanded = false
                    onRefreshLibrary()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.cartdeck_shelf_appearance)) },
                enabled = shelfAvailable,
                onClick = {
                    libraryOptionsExpanded = false
                    onShelfAppearance()
                },
            )
            if (saveSyncEnabled) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.save_sync)) },
                    enabled = !operationsInProgress,
                    onClick = {
                        libraryOptionsExpanded = false
                        SaveSyncWork.enqueueManualWork(context.applicationContext)
                    },
                )
            }
        }
    }
}

@Composable
private fun LemuroidSearchView(
    mainUIState: MainViewModel.UiState,
    onUpdateQueryString: (String) -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(56.dp),
    ) {
        Surface(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(top = 8.dp, bottom = 8.dp, end = 8.dp),
            shape = RoundedCornerShape(100),
            tonalElevation = 16.dp,
        ) { }

        TextField(
            value = mainUIState.searchQuery,
            modifier =
                Modifier
                    .fillMaxSize()
                    .focusRequester(focusRequester),
            textStyle = MaterialTheme.typography.bodyMedium,
            leadingIcon = { Icon(painterResource(R.drawable.cartdeck_action_search), contentDescription = null) },
            onValueChange = { onUpdateQueryString(it) },
            singleLine = true,
            keyboardActions =
                KeyboardActions(
                    onDone = { focusManager.clearFocus(true) },
                ),
            colors =
                TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
        )
    }
}

@Composable
internal fun compactProductHeight(): Boolean {
    if (com.swordfish.lemuroid.app.shared.input.AdaptiveControllers.clipped) return true
    val display = androidx.compose.ui.platform.LocalConfiguration.current
    return display.smallestScreenWidthDp < 600 && display.screenWidthDp > display.screenHeightDp &&
        display.screenHeightDp <= 500
}
