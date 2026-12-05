package com.jotadev.pintdown.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.jotadev.pintdown.R
import com.jotadev.pintdown.feature.history.HistoryScreen
import com.jotadev.pintdown.feature.home.HomeScreen
import com.jotadev.pintdown.feature.settings.SettingsScreen
import com.jotadev.pintdown.ui.components.PtIcon
import com.jotadev.pintdown.ui.icons.AppIcons
import com.jotadev.pintdown.ui.theme.Pt
import kotlinx.serialization.Serializable
import kotlin.reflect.KClass

@Serializable data object HomeRoute
@Serializable data object HistoryRoute
@Serializable data object SettingsRoute

private data class Tab(val route: Any, val type: KClass<*>, @param:DrawableRes val icon: Int, @param:StringRes val label: Int)

private val TABS = listOf(
    Tab(HomeRoute, HomeRoute::class, AppIcons.Home, R.string.nav_home),
    Tab(HistoryRoute, HistoryRoute::class, AppIcons.History, R.string.nav_history),
    Tab(SettingsRoute, SettingsRoute::class, AppIcons.Settings, R.string.nav_settings),
)

/**
 * Bottom bar on phones in portrait, navigation rail when the window is wide (tablets, phones in
 * landscape, unfolded foldables) so the content keeps its height.
 */
@Composable
fun PintDownNavigation(navController: NavHostController = rememberNavController()) {
    val entry by navController.currentBackStackEntryAsState()
    val current = TABS.firstOrNull { tab -> entry?.destination?.hasRoute(tab.type) == true } ?: TABS.first()
    val go = { tab: Tab ->
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val rail = maxWidth >= 600.dp || maxWidth > maxHeight
        if (rail) {
            Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                NavigationRail(
                    Modifier.fillMaxHeight(),
                    containerColor = Pt.colors.paper,
                    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical),
                ) {
                    TABS.forEach { tab ->
                        NavigationRailItem(
                            selected = tab == current,
                            onClick = { go(tab) },
                            icon = { PtIcon(tab.icon) },
                            label = { Text(stringResource(tab.label), style = MaterialTheme.typography.labelSmall) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = Pt.colors.ink, selectedTextColor = Pt.colors.ink, indicatorColor = Pt.colors.surface,
                                unselectedIconColor = Pt.colors.muted, unselectedTextColor = Pt.colors.muted,
                            ),
                        )
                    }
                }
                VerticalDivider(color = Pt.colors.line)
                Box(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))) {
                    Host(navController, onOpenHistory = { go(TABS[1]) })
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .weight(1f)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
                ) { Host(navController, onOpenHistory = { go(TABS[1]) }) }
                HorizontalDivider(color = Pt.colors.line)
                NavigationBar(containerColor = Pt.colors.paper, tonalElevation = 0.dp) {
                    TABS.forEach { tab ->
                        NavigationBarItem(
                            selected = tab == current,
                            onClick = { go(tab) },
                            icon = { PtIcon(tab.icon) },
                            label = { Text(stringResource(tab.label), style = MaterialTheme.typography.labelSmall) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Pt.colors.ink, selectedTextColor = Pt.colors.ink, indicatorColor = Pt.colors.surface,
                                unselectedIconColor = Pt.colors.muted, unselectedTextColor = Pt.colors.muted,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Host(navController: NavHostController, onOpenHistory: () -> Unit) {
    NavHost(
        navController = navController,
        startDestination = HomeRoute,
        modifier = Modifier.fillMaxSize().consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
        enterTransition = { fadeIn(tween(180)) },
        exitTransition = { fadeOut(tween(120)) },
        popEnterTransition = { fadeIn(tween(180)) },
        popExitTransition = { fadeOut(tween(120)) },
    ) {
        composable<HomeRoute> { HomeScreen(onOpenHistory = onOpenHistory) }
        composable<HistoryRoute> { HistoryScreen() }
        composable<SettingsRoute> { SettingsScreen() }
    }
}
