package cn.antares.helldiver_trainer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.toRoute
import cn.antares.helldiver_trainer.MR
import cn.antares.helldiver_trainer.NavRoute
import cn.antares.helldiver_trainer.ic_launcher
import cn.antares.helldiver_trainer.util.WindowInfoManager
import dev.icerock.moko.resources.compose.painterResource
import org.koin.compose.koinInject

private data class MainFragmentDestination(
    val name: String,
    val route: NavRoute.RouteList,
    val icon: ImageVector,
)

private val navList = listOf(
    MainFragmentDestination(
        "主页",
        NavRoute.RouteList.Main.MainFragment,
        Icons.Rounded.Home,
    ),
    MainFragmentDestination(
        "设置",
        NavRoute.RouteList.Main.SettingsFragment(),
        Icons.Rounded.Settings,
    ),
)

@Composable
fun MainContainer(windowInfoManager: WindowInfoManager = koinInject()) {
    val windowInfo by windowInfoManager.windowInfoFlow.collectAsState()
    val navController = LocalNavController.current
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val destinationItems by remember { mutableStateOf(navList) }

    val currentDestination = navBackStackEntry?.destination
    val isMainRoute =
        currentDestination?.hasRoute(NavRoute.RouteList.Main.MainFragment::class) == true
    val isSettingsTabRoute =
        currentDestination?.hasRoute(NavRoute.RouteList.Main.SettingsFragment::class) == true &&
                navBackStackEntry?.toRoute<NavRoute.RouteList.Main.SettingsFragment>()?.showBackBar == false
    val showMainNavigation = isMainRoute || isSettingsTabRoute

    fun navSelected(destination: MainFragmentDestination): Boolean = when (destination.route) {
        is NavRoute.RouteList.Main.MainFragment -> isMainRoute
        is NavRoute.RouteList.Main.SettingsFragment -> isSettingsTabRoute
        else -> false
    }

    fun bottomNav(destination: MainFragmentDestination) {
        if (navSelected(destination)) return
        when (destination.route) {
            is NavRoute.RouteList.Main.MainFragment -> {
                val popped = navController.popBackStack(
                    route = NavRoute.RouteList.Main.MainFragment,
                    inclusive = false,
                )
                if (!popped) {
                    navController.navigate(NavRoute.RouteList.Main.MainFragment) {
                        launchSingleTop = true
                    }
                }
            }

            is NavRoute.RouteList.Main.SettingsFragment -> {
                navController.navigate(NavRoute.RouteList.Main.SettingsFragment(showBackBar = false)) {
                    launchSingleTop = true
                }
            }

            else -> {
                navController.navigate(destination.route) {
                    launchSingleTop = true
                }
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (showMainNavigation && windowInfo.isTwoPaneCandidate().not()) {
                NavigationBar {
                    destinationItems.forEach { destination ->
                        NavigationBarItem(
                            icon = { Icon(destination.icon, contentDescription = null) },
                            label = { Text(destination.name) },
                            selected = navSelected(destination),
                            onClick = { bottomNav(destination) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                unselectedIconColor = Color.White,
                                selectedTextColor = Color.White,
                                unselectedTextColor = Color.White,
                                indicatorColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Row(modifier = Modifier.fillMaxSize()) {
            if (showMainNavigation && windowInfo.isTwoPaneCandidate()) {
                NavigationRail(
                    header = {
                        Box(modifier = Modifier.padding(top = 10.dp)) {
                            Icon(
                                painterResource(MR.images.ic_launcher),
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(45.dp).clip(RoundedCornerShape(15))
                                    .background(MaterialTheme.colorScheme.primary)
                                    .padding(5.dp),
                            )
                        }
                    },
                ) {
                    destinationItems.forEach { destination ->
                        NavigationRailItem(
                            icon = { Icon(destination.icon, contentDescription = null) },
                            label = { Text(destination.name) },
                            selected = navSelected(destination),
                            onClick = { bottomNav(destination) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                unselectedIconColor = Color.White,
                                selectedTextColor = Color.White,
                                unselectedTextColor = Color.White,
                                indicatorColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                }
            }
            NavRoute.AppNavHost(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding()),
            )
        }
    }
}