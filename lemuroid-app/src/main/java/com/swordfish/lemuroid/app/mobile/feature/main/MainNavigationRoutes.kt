package com.swordfish.lemuroid.app.mobile.feature.main

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VideogameAsset
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VideogameAsset
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.swordfish.lemuroid.R

fun NavGraphBuilder.composable(
    route: MainRoute,
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) {
    this.composable(route = route.route, arguments = route.arguments, content = content)
}

fun NavController.navigateToRoute(route: MainRoute) {
    if (ProductDestination.isMountedRoot(route)) {
        navigateToProduct(route)
    } else {
        navigate(route.route)
    }
}

/**
 * Shelf is an explicit destination, not a saved tab restoration. Direct-entry launches
 * can start at GEM or SafeSave, so Home is not guaranteed to exist on the stack.
 */
internal fun NavController.returnToShelf() {
    if (currentDestination?.route == MainRoute.HOME.route) return
    if (popBackStack(MainRoute.HOME.route, inclusive = false)) return

    navigate(MainRoute.HOME.route) {
        popUpTo(graph.id) { inclusive = false }
        launchSingleTop = true
        restoreState = false
    }
}

internal fun NavController.navigateToProduct(route: MainRoute) {
    require(ProductDestination.isMountedRoot(route))
    if (route == MainRoute.HOME) {
        returnToShelf()
        return
    }
    if (currentDestination?.route == route.route) return
    navigate(route.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

internal const val OPEN_SAFESAVE_EXTRA = "cartdeck.open_safesave"

internal fun initialProductRoute(
    openSafeSave: Boolean,
    openGem: Boolean,
): MainRoute =
    when {
        openSafeSave -> MainRoute.SAFESAVE
        openGem -> MainRoute.GEM
        else -> MainRoute.HOME
    }

enum class MainRoute(
    val route: String,
    @StringRes val titleId: Int,
    val parent: MainRoute? = null,
    val arguments: List<NamedNavArgument> = emptyList(),
    val showBottomNavigation: Boolean = true,
) {
    HOME(
        route = "home",
        titleId = R.string.title_home,
    ),
    GEM(
        route = "gem",
        titleId = R.string.cartdeck_gem_title,
    ),
    SAFESAVE(
        route = "safesave",
        titleId = R.string.cartdeck_safesave_title,
    ),
    CARTVAULT(
        route = "cartvault",
        titleId = R.string.cartdeck_cartvault_title,
    ),
    CARTLINK(
        route = "cartlink",
        titleId = R.string.cartdeck_cartlink_title,
    ),
    FAVORITES(
        route = "favorites",
        titleId = R.string.favorites,
    ),
    SEARCH(
        route = "search",
        titleId = R.string.title_search,
    ),
    SYSTEMS(
        route = "systems/home",
        titleId = R.string.title_systems,
    ),
    SYSTEM_GAMES(
        route = "systems/{metaSystemId}",
        titleId = R.string.title_games,
        parent = SYSTEMS,
        listOf(navArgument("metaSystemId") { type = NavType.StringType }),
    ),
    SETTINGS(
        route = "settings/home",
        titleId = R.string.title_settings,
    ),
    SETTINGS_SUPPORTED_GAMES(
        route = "settings/supported-games",
        titleId = R.string.cartdeck_formats_title,
        parent = SETTINGS,
        showBottomNavigation = false,
    ),
    SETTINGS_DISPLAY("settings/display", R.string.title_settings, SETTINGS, showBottomNavigation = false),
    SETTINGS_LAYOUT(
        route = "settings/layout",
        titleId = R.string.title_settings,
        parent = SETTINGS,
        showBottomNavigation = false,
    ),
    SETTINGS_ADVANCED(
        route = "settings/advanced",
        titleId = R.string.settings_title_advanced_settings,
        parent = SETTINGS,
        showBottomNavigation = false,
    ),
    SETTINGS_BIOS(
        route = "settings/bios",
        titleId = R.string.settings_title_display_bios_info,
        parent = SETTINGS,
        showBottomNavigation = false,
    ),
    SETTINGS_CORES_SELECTION(
        route = "settings/cores",
        titleId = R.string.settings_title_open_cores_selection,
        parent = SETTINGS,
        showBottomNavigation = false,
    ),
    SETTINGS_INPUT_DEVICES(
        route = "settings/inputdevices",
        titleId = R.string.settings_title_gamepad_settings,
        parent = SETTINGS,
        showBottomNavigation = false,
    ),
    SETTINGS_SAVE_SYNC(
        route = "settings/savesync",
        titleId = R.string.settings_title_save_sync,
        parent = SETTINGS,
        showBottomNavigation = false,
    ),

    // Wave 3 Phase B mounted destinations (see tranche2/INTEGRATION-REGISTER.md
    // NAV HOOK register). Each is a child of its existing host surface; none of
    // them is a dock root and none replaces a working baseline destination.
    DEVICE_FIT(
        route = "cartvault/devicefit",
        titleId = R.string.cartdeck_device_fit_title,
        parent = CARTVAULT,
        showBottomNavigation = false,
    ),
    DEVICE_SETUP(
        route = "cartvault/setup",
        titleId = R.string.cartdeck_device_setup_title,
        parent = CARTVAULT,
        showBottomNavigation = false,
    ),
    SYSTEM_MANAGEMENT(
        route = "cartvault/systems",
        titleId = R.string.cartdeck_system_management_title,
        parent = CARTVAULT,
        showBottomNavigation = false,
    ),
    PLAYER_ACTIVITY(
        route = "gem/activity",
        titleId = R.string.cartdeck_player_activity_title,
        parent = GEM,
        showBottomNavigation = false,
    ),
    CARTVAULT_CONSOLES(
        route = "cartvault/consoles",
        titleId = R.string.cartdeck_cartvault_consoles_title,
        parent = CARTVAULT,
        showBottomNavigation = false,
    ),
    CARTRIDGE_MANAGEMENT(
        route = "library/cartridge/{cartridgeId}",
        titleId = R.string.cartdeck_cartridge_management_title,
        parent = HOME,
        arguments = listOf(navArgument("cartridgeId") { type = NavType.StringType }),
        showBottomNavigation = false,
    ),
    PROFILES(
        route = "settings/profiles",
        titleId = R.string.cartdeck_profiles_title,
        parent = SETTINGS,
        showBottomNavigation = false,
    ),
    SETTINGS_SMARTVISUAL(
        route = "settings/smartvisual",
        titleId = R.string.cartdeck_smartvisual_title,
        parent = SETTINGS,
        showBottomNavigation = false,
    ),
    FILE_MANAGER(
        route = "files/{entry}",
        titleId = R.string.cartdeck_file_manager_title,
        parent = SETTINGS,
        arguments = listOf(navArgument("entry") { type = NavType.StringType }),
        showBottomNavigation = false,
    ),
    JUNIOR_PLAYROOM(
        route = "junior/playroom",
        titleId = R.string.cartdeck_junior_playroom_title,
        parent = HOME,
        showBottomNavigation = false,
    ),
    SAFESAVE_LIBRARY(
        route = "safesave/library",
        titleId = R.string.cartdeck_safesave_title,
        parent = SAFESAVE,
        showBottomNavigation = false,
    ),
    CONSOLE_VITA(
        route = "cartvault/console/vita",
        titleId = R.string.cartdeck_console_vita_title,
        parent = CARTVAULT,
        showBottomNavigation = false,
    ),
    CONSOLE_PS3(
        route = "cartvault/console/ps3",
        titleId = R.string.cartdeck_console_ps3_title,
        parent = CARTVAULT,
        showBottomNavigation = false,
    ),
    HELP_CENTRE(
        route = "settings/help?category={category}&article={article}",
        titleId = R.string.cartdeck_help_centre_title,
        parent = SETTINGS,
        arguments =
            listOf(
                navArgument("category") {
                    type = NavType.StringType
                    defaultValue = ""
                },
                navArgument("article") {
                    type = NavType.StringType
                    defaultValue = ""
                },
            ),
        showBottomNavigation = false,
    ),
    ;

    val root = root()

    private fun root(): MainRoute {
        return parent?.root() ?: this
    }

    companion object {
        fun findByRoute(route: String): MainRoute {
            return values().firstOrNull { it.route == route }
                ?: values().firstOrNull { route.startsWith(it.route.substringBefore('?')) }
                ?: HOME
        }

        fun helpCentreRoute(
            category: String? = null,
            articleId: String? = null,
        ): String {
            val cat = android.net.Uri.encode(category.orEmpty())
            val art = android.net.Uri.encode(articleId.orEmpty())
            return "settings/help?category=$cat&article=$art"
        }
    }
}

enum class MainNavigationRoutes(
    val route: MainRoute,
    @StringRes val titleId: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    HOME(MainRoute.HOME, R.string.title_home, Icons.Filled.Home, Icons.Outlined.Home),
    FAVORITES(MainRoute.FAVORITES, R.string.favorites, Icons.Filled.Favorite, Icons.Filled.FavoriteBorder),
    SYSTEMS(MainRoute.SYSTEMS, R.string.title_systems, Icons.Filled.VideogameAsset, Icons.Outlined.VideogameAsset),
    SEARCH(MainRoute.SEARCH, R.string.title_search, Icons.Filled.Search, Icons.Outlined.Search),
}
