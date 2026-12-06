package dev.ficreader.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dev.ficreader.Graph
import dev.ficreader.data.Settings
import dev.ficreader.ui.components.LocalNav
import dev.ficreader.ui.components.LocalSettings
import dev.ficreader.ui.components.Nav
import dev.ficreader.ui.components.WebMode
import dev.ficreader.ui.screens.CatalogScreen
import dev.ficreader.ui.screens.FandomsScreen
import dev.ficreader.ui.screens.FavoritesScreen
import dev.ficreader.ui.screens.FicListScreen
import dev.ficreader.ui.screens.FicScreen
import dev.ficreader.ui.screens.HistoryScreen
import dev.ficreader.ui.screens.ListingScreen
import dev.ficreader.ui.screens.ReaderScreen
import dev.ficreader.ui.screens.SearchScreen
import dev.ficreader.ui.screens.SettingsScreen
import dev.ficreader.ui.screens.UniverseScreen
import dev.ficreader.ui.screens.WebScreen
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.serialization.Serializable
import kotlin.reflect.KClass

// ------------------------------------------------------------------ routes

@Serializable object CatalogRoute
@Serializable object SearchRoute
@Serializable object FavoritesRoute
@Serializable object HistoryRoute
@Serializable object SettingsRoute
@Serializable data class FicRoute(val url: String)
@Serializable data class ReaderRoute(val ficUrl: String, val chapterUrl: String, val paragraph: Int = 0, val offset: Int = 0)
@Serializable data class FicListRoute(val title: String, val url: String)
@Serializable data class ListingRoute(val title: String, val url: String)
@Serializable data class FandomsRoute(val slug: String)
@Serializable data class UniverseRoute(val title: String, val url: String)
@Serializable data class WebRoute(val url: String, val mode: String)

private data class Tab(val route: Any, val cls: KClass<*>, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val tabs = listOf(
    Tab(CatalogRoute, CatalogRoute::class, "Каталог", Icons.AutoMirrored.Outlined.MenuBook, Icons.AutoMirrored.Filled.MenuBook),
    Tab(SearchRoute, SearchRoute::class, "Поиск", Icons.Outlined.Search, Icons.Filled.Search),
    Tab(FavoritesRoute, FavoritesRoute::class, "Избранное", Icons.Outlined.FavoriteBorder, Icons.Filled.Favorite),
    Tab(HistoryRoute, HistoryRoute::class, "История", Icons.Outlined.History, Icons.Filled.History),
    Tab(SettingsRoute, SettingsRoute::class, "Настройки", Icons.Outlined.Settings, Icons.Filled.Settings),
)

private class NavImpl(private val nc: NavHostController) : Nav {
    override fun back() { nc.popBackStack() }
    override fun fic(url: String) = nc.navigate(FicRoute(url))
    override fun reader(ficUrl: String, chapterUrl: String, paragraph: Int, offset: Int) =
        nc.navigate(ReaderRoute(ficUrl, chapterUrl, paragraph, offset))
    override fun ficList(title: String, url: String) =
        nc.navigate(if ("/fandom_universe/" in url) UniverseRoute(title, url) else FicListRoute(title, url))
    override fun listing(title: String, url: String) = nc.navigate(ListingRoute(title, url))
    override fun fandoms(categorySlug: String) = nc.navigate(FandomsRoute(categorySlug))
    override fun web(url: String, mode: WebMode) = nc.navigate(WebRoute(url, mode.name))
}

@Composable
fun AppRoot(settings: Settings) {
    val nc = rememberNavController()
    val nav = remember(nc) { NavImpl(nc) }
    val backStack by nc.currentBackStackEntryAsState()
    val dest = backStack?.destination
    val showBar = tabs.any { t -> dest?.hierarchy?.any { it.hasRoute(t.cls) } == true }

    LaunchedEffect(Unit) {
        Graph.deepLink.filterNotNull().collect { url ->
            Graph.deepLink.value = null
            nav.fic(url)
        }
    }

    CompositionLocalProvider(LocalNav provides nav, LocalSettings provides settings) {
        Column(Modifier.fillMaxSize()) {
            NavHost(
                navController = nc,
                startDestination = CatalogRoute,
                modifier = Modifier.weight(1f),
                enterTransition = { fadeIn() + slideInHorizontally { it / 12 } },
                exitTransition = { fadeOut() },
                popEnterTransition = { fadeIn() },
                popExitTransition = { fadeOut() + slideOutHorizontally { it / 12 } },
            ) {
                composable<CatalogRoute> { CatalogScreen() }
                composable<SearchRoute> { SearchScreen() }
                composable<FavoritesRoute> { FavoritesScreen() }
                composable<HistoryRoute> { HistoryScreen() }
                composable<SettingsRoute> { SettingsScreen() }
                composable<FicRoute> { FicScreen(it.toRoute<FicRoute>().url) }
                composable<ReaderRoute> {
                    val r = it.toRoute<ReaderRoute>()
                    ReaderScreen(r.ficUrl, r.chapterUrl, r.paragraph, r.offset)
                }
                composable<FicListRoute> { val r = it.toRoute<FicListRoute>(); FicListScreen(r.title, r.url) }
                composable<ListingRoute> { val r = it.toRoute<ListingRoute>(); ListingScreen(r.title, r.url) }
                composable<FandomsRoute> { FandomsScreen(it.toRoute<FandomsRoute>().slug) }
                composable<UniverseRoute> { val r = it.toRoute<UniverseRoute>(); UniverseScreen(r.title, r.url) }
                composable<WebRoute> { val r = it.toRoute<WebRoute>(); WebScreen(r.url, WebMode.valueOf(r.mode)) }
            }
            AnimatedVisibility(showBar, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                NavigationBar {
                    tabs.forEach { t ->
                        val selected = dest?.hierarchy?.any { it.hasRoute(t.cls) } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                nc.navigate(t.route) {
                                    popUpTo(nc.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(if (selected) t.selectedIcon else t.icon, null) },
                            label = { Text(t.label) },
                        )
                    }
                }
            }
        }
    }
}
