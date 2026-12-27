package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.runtime.Composable
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.swordfish.lemuroid.R

fun NavGraphBuilder.composable(
    route: GameMenuRoute,
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) {
    this.composable(route = route.route, content = content)
}

fun NavController.navigateToRoute(route: GameMenuRoute) {
    this.navigate(route.route)
}

enum class GameMenuRoute(
    val route: String,
    val titleId: Int,
    val parent: GameMenuRoute?,
) {
    HOME(
        route = "home",
        titleId = R.string.game_menu_title,
        parent = null,
    ),
    GRAPHICS("graphics", R.string.title_settings, HOME),
    APPEARANCE("appearance", R.string.title_settings, HOME),
    DISPLAY("display", R.string.title_settings, HOME),
    AUDIO("audio", R.string.title_settings, HOME),
    STATES("states", R.string.game_menu_title, HOME),
    ADVANCED("advanced", R.string.game_menu_settings, HOME),
    DIAGNOSTICS("diagnostics", R.string.game_menu_settings, ADVANCED),
    ENGINE_REPORT("engine_report", R.string.game_menu_settings, DIAGNOSTICS),
    TROUBLESHOOTING("troubleshooting", R.string.game_menu_settings, ADVANCED),
    SAVE(
        route = "save",
        titleId = R.string.game_menu_save,
        parent = STATES,
    ),
    LOAD(
        route = "load",
        titleId = R.string.game_menu_load,
        parent = STATES,
    ),
    OPTIONS(
        route = "options",
        titleId = R.string.game_menu_settings,
        parent = HOME,
    ),
    CONTROLS(
        route = "controls",
        titleId = R.string.game_menu_edit_touch_controls,
        parent = HOME,
    ),
    PIVOTARC("pivotarc", R.string.game_menu_edit_touch_controls, CONTROLS),
    GRIPARC(
        route = "griparc",
        titleId = R.string.game_menu_edit_touch_controls,
        parent = CONTROLS,
    ),
    ;

    fun canGoBack(): Boolean {
        return parent != null
    }

    companion object {
        fun findByRoute(route: String): GameMenuRoute {
            return values().first { it.route == route }
        }
    }
}
