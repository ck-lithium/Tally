package io.github.cklithium.tally.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.github.cklithium.tally.AppContainer
import io.github.cklithium.tally.ui.foods.FoodEditorScreen
import io.github.cklithium.tally.ui.foods.FoodsScreen
import io.github.cklithium.tally.ui.foods.RecipeEditorScreen
import io.github.cklithium.tally.ui.foods.RecipeScreen
import io.github.cklithium.tally.ui.progress.ProgressScreen
import io.github.cklithium.tally.ui.settings.SettingsScreen
import io.github.cklithium.tally.ui.shopping.ShoppingScreen
import io.github.cklithium.tally.ui.today.TodayScreen
import kotlin.reflect.KClass

private data class Tab(val route: Any, val routeClass: KClass<*>, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val tabs = listOf(
    Tab(TodayRoute, TodayRoute::class, "Today", Icons.Outlined.Today, Icons.Filled.Today),
    Tab(ProgressRoute, ProgressRoute::class, "Progress", Icons.Outlined.ShowChart, Icons.Filled.ShowChart),
    Tab(FoodsRoute, FoodsRoute::class, "Foods", Icons.Outlined.MenuBook, Icons.Filled.MenuBook),
    Tab(ShoppingRoute, ShoppingRoute::class, "Shopping", Icons.Outlined.ShoppingCart, Icons.Filled.ShoppingCart),
    Tab(SettingsRoute, SettingsRoute::class, "Settings", Icons.Outlined.Settings, Icons.Filled.Settings),
)

@Composable
fun TallyApp(@Suppress("UNUSED_PARAMETER") container: AppContainer) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    val onTopLevel = destination == null || tabs.any { t -> destination.hierarchy.any { it.hasRoute(t.routeClass) } }

    Scaffold(
        bottomBar = {
            if (onTopLevel) NavigationBar {
                tabs.forEach { tab ->
                    val selected = destination?.hierarchy?.any { it.hasRoute(tab.routeClass) } == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            nav.navigate(tab.route) {
                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(if (selected) tab.selectedIcon else tab.icon, contentDescription = null) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { padding ->
        val bottom = PaddingValues(bottom = padding.calculateBottomPadding())
        // Only the bottom bar's inset is used here; each screen's own top bar handles the status bar.
        Box(Modifier.fillMaxSize().padding(bottom).consumeWindowInsets(bottom)) {
            NavHost(
                navController = nav,
                startDestination = TodayRoute,
                enterTransition = { fadeIn() },
                exitTransition = { fadeOut() },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = { ExitTransition.None },
            ) {
                composable<TodayRoute> { TodayScreen(openRecipe = { nav.navigate(RecipeRoute(it)) }) }
                composable<ProgressRoute> { ProgressScreen() }
                composable<FoodsRoute> {
                    FoodsScreen(
                        openFood = { nav.navigate(FoodEditRoute(it)) },
                        openRecipe = { nav.navigate(RecipeRoute(it)) },
                        newRecipe = { nav.navigate(RecipeEditRoute(null)) },
                    )
                }
                composable<ShoppingRoute> { ShoppingScreen() }
                composable<SettingsRoute> { SettingsScreen() }
                composable<FoodEditRoute> { FoodEditorScreen(id = it.toRoute<FoodEditRoute>().id, onDone = { nav.popBackStack() }) }
                composable<RecipeRoute> {
                    val id = it.toRoute<RecipeRoute>().id
                    RecipeScreen(
                        id = id,
                        onBack = { nav.popBackStack() },
                        onEdit = { nav.navigate(RecipeEditRoute(id)) },
                        onOpenRecipe = { newId -> nav.navigate(RecipeRoute(newId)) { popUpTo<RecipeRoute> { inclusive = true } } },
                    )
                }
                composable<RecipeEditRoute> {
                    RecipeEditorScreen(
                        id = it.toRoute<RecipeEditRoute>().id,
                        onDone = { nav.popBackStack() },
                        onSavedNew = { newId -> nav.navigate(RecipeRoute(newId)) { popUpTo<RecipeEditRoute> { inclusive = true } } },
                    )
                }
            }
        }
    }
}
