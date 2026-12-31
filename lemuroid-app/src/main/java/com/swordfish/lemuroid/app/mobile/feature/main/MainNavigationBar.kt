package com.swordfish.lemuroid.app.mobile.feature.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfAppearance
import com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfMaterials
import com.swordfish.lemuroid.app.mobile.feature.shelf.navigationLift
import com.swordfish.lemuroid.app.mobile.feature.shelf.panelColour
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.ProductType
import com.swordfish.lemuroid.app.shared.input.AdaptiveControllers
import com.swordfish.lemuroid.app.shared.input.controllerFocusRing

/** Editing replaces the library's navigation dock; non-Home routes never inherit it. */
internal fun showShelfEditDock(
    currentRoute: MainRoute?,
    arrangingShelf: Boolean,
): Boolean = currentRoute == MainRoute.HOME && arrangingShelf

@Composable
fun MainNavigationBar(
    currentRoute: MainRoute?,
    navController: NavHostController,
    arrangingShelf: Boolean = false,
    canUndoShelf: Boolean = false,
    onDoneArrange: () -> Unit = {},
    onEditTools: () -> Unit = {},
    onUndoShelf: () -> Unit = {},
    juniorMode: Boolean = false,
    onSwitchPlayer: (() -> Unit)? = null,
) {
    val showJuniorDock =
        juniorMode && currentRoute != MainRoute.JUNIOR_PLAYROOM && ProductDestination.isMountedRoot(currentRoute)
    AnimatedVisibility(
        visible = if (juniorMode) showJuniorDock else ProductDestination.isMountedRoot(currentRoute),
        enter = expandVertically(),
        exit = shrinkVertically(),
    ) {
        val materials = LocalShelfMaterials.current
        val dock =
            if (currentRoute == MainRoute.CARTLINK) {
                materials.shelfBackboard
            } else {
                LocalShelfAppearance.current.panelColour("appDock", materials.shelfBackboard, materials.sectionText)
            }
        Column(
            modifier = Modifier.fillMaxWidth().background(dock),
        ) {
            // A continuous manufactured lip, shared by browsing and arranging.
            Box(
                modifier = Modifier.fillMaxWidth().height(2.dp).background(materials.shelfLip),
            )
            Box(
                modifier = Modifier.fillMaxWidth().height(1.dp).background(materials.edgeHighlight),
            )
            when {
                juniorMode -> {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .heightIn(
                                    min =
                                        if (LocalConfiguration.current.screenHeightDp < 480 ||
                                            AdaptiveControllers.clipped
                                        ) {
                                            48.dp
                                        } else {
                                            64.dp
                                        },
                                ),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).controllerFocusRing(),
                            onClick = { navController.navigateToRoute(MainRoute.JUNIOR_PLAYROOM) },
                        ) {
                            Text("Playroom", color = materials.interactionAccent)
                        }
                        if (onSwitchPlayer != null) {
                            TextButton(
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).controllerFocusRing(),
                                onClick = onSwitchPlayer,
                            ) {
                                Text("Switch player", color = materials.sectionText)
                            }
                        }
                    }
                }
                showShelfEditDock(currentRoute, arrangingShelf) -> {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .heightIn(
                                    min =
                                        if (LocalConfiguration.current.screenHeightDp < 480 ||
                                            AdaptiveControllers.clipped
                                        ) {
                                            48.dp
                                        } else {
                                            72.dp
                                        },
                                ),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).controllerFocusRing(),
                            onClick = onDoneArrange,
                        ) {
                            Text(stringResource(R.string.cartdeck_done))
                        }
                        TextButton(
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).controllerFocusRing(),
                            onClick = onEditTools,
                        ) {
                            Text("Tools", maxLines = 1)
                        }
                        TextButton(
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).controllerFocusRing(),
                            enabled = canUndoShelf,
                            onClick = onUndoShelf,
                        ) {
                            Text(stringResource(R.string.cartdeck_undo))
                        }
                    }
                }
                else -> ProductDock(currentRoute, navController)
            }
        }
    }
}

/** Only products with mounted destinations enter the dock. */
@Composable
private fun ProductDock(
    currentRoute: MainRoute?,
    navController: NavHostController,
) {
    val materials = LocalShelfMaterials.current
    val dock =
        if (currentRoute == MainRoute.CARTLINK) {
            materials.shelfBackboard
        } else {
            LocalShelfAppearance.current.panelColour("appDock", materials.shelfBackboard, materials.sectionText)
        }
    val destinations = ProductDestination.mountedDock()

    val compact = compactProductHeight()
    val clipped = AdaptiveControllers.clipped
    if (LocalConfiguration.current.screenHeightDp < 480 || compact) {
        val labelOnly =
            compact && LocalConfiguration.current.screenWidthDp /
                androidx.compose.ui.platform.LocalDensity.current.fontScale < 720
        Row(
            Modifier.fillMaxWidth().then(
                if (clipped) {
                    Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                } else if (compactProductHeight()) {
                    Modifier.windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                    )
                } else {
                    Modifier.navigationBarsPadding()
                },
            ).heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            destinations.forEach { (route, title, mark) ->
                TextButton(
                    onClick = { navController.navigateToProduct(route) },
                    modifier =
                        Modifier.weight(1f).heightIn(min = 48.dp).controllerFocusRing()
                            .navigationLift(currentRoute == route && route != MainRoute.CARTLINK),
                ) {
                    val color = if (currentRoute == route) materials.interactionAccent else materials.sectionText
                    if (clipped || !labelOnly) {
                        Icon(
                            painterResource(mark),
                            contentDescription = if (clipped) title else null,
                            tint = color,
                            modifier = Modifier.size(20.dp).testTag("product-dock-mark-${route.route}"),
                        )
                    }
                    if (!clipped) {
                        Text(
                            title,
                            Modifier.padding(start = if (labelOnly) 0.dp else 8.dp),
                            style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                            color = color,
                        )
                    }
                }
            }
        }
        return
    }
    NavigationBar(containerColor = dock, tonalElevation = 0.dp) {
        destinations.forEach { (route, title, mark) ->
            NavigationBarItem(
                modifier = Modifier.controllerFocusRing(),
                selected = currentRoute == route,
                onClick = { navController.navigateToProduct(route) },
                icon = {
                    Icon(
                        painterResource(mark),
                        contentDescription = null,
                        tint = LocalContentColor.current,
                        modifier = Modifier.size(24.dp).testTag("product-dock-mark-${route.route}"),
                    )
                },
                label = {
                    Text(
                        title,
                        style = ProductType.navigation(androidx.compose.material3.MaterialTheme.typography),
                        maxLines = 1,
                        softWrap = false,
                    )
                },
                colors =
                    NavigationBarItemDefaults.colors(
                        selectedIconColor = materials.interactionAccent,
                        selectedTextColor = materials.sectionText,
                        unselectedIconColor = materials.sectionText,
                        unselectedTextColor = materials.sectionText,
                        indicatorColor = materials.roomBackdrop,
                    ),
            )
        }
    }
}
