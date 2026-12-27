package cn.antares.helldiver_trainer

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import cn.antares.helldiver_trainer.ui.ButtonCustomPage
import cn.antares.helldiver_trainer.ui.LocalNavController
import cn.antares.helldiver_trainer.ui.MainFragment
import cn.antares.helldiver_trainer.ui.PipeGameContainer
import cn.antares.helldiver_trainer.ui.SettingsFragment
import cn.antares.helldiver_trainer.ui.Splash
import cn.antares.helldiver_trainer.ui.StratagemSelectorPage
import cn.antares.helldiver_trainer.ui.Trainer
import cn.antares.helldiver_trainer.ui.wiki.WikiAssistantPage
import cn.antares.helldiver_trainer.ui.wiki.WikiPage
import kotlinx.serialization.Serializable

object NavRoute {
    sealed class RouteList {
        @Serializable
        object Splash : RouteList()

        object Main {
            @Serializable
            object MainFragment : RouteList()

            @Serializable
            data class SettingsFragment(
                val showBackBar: Boolean = false,
            ) : RouteList()
        }

        @Serializable
        object Trainer : RouteList()

        @Serializable
        object StratagemSelectorPage : RouteList()

        @Serializable
        object ButtonCustomPage : RouteList()

        @Serializable
        object PipeGame : RouteList()

        @Serializable
        data class Wiki(
            val initialEntryId: String? = null,
            val initialPartId: String? = null,
        ) : RouteList()

        @Serializable
        object WikiAssistant : RouteList()
    }

    /**
     * 从子页面压栈前往设置页（用于引导用户前往设置页挂载本地模型），
     * 保留原页面导航栈并在设置页顶部显示返回栏，返回后直接回到触发跳转的页面。
     */
    fun navigateToSettings(navController: NavHostController) {
        navController.navigate(RouteList.Main.SettingsFragment(showBackBar = true)) {
            launchSingleTop = true
        }
    }

    @Composable
    fun AppNavHost(modifier: Modifier = Modifier) {
        val navController = LocalNavController.current
        NavHost(
            navController = navController,
            startDestination = RouteList.Splash,
            modifier = modifier,
        ) {
            composable<RouteList.Splash> {
                Splash()
            }
            composable<RouteList.Main.MainFragment> {
                MainFragment()
            }
            composable<RouteList.Main.SettingsFragment> { backStackEntry ->
                val route = backStackEntry.toRoute<RouteList.Main.SettingsFragment>()
                SettingsFragment(showBackBar = route.showBackBar)
            }
            composable<RouteList.Trainer> {
                Trainer()
            }
            composable<RouteList.StratagemSelectorPage> {
                StratagemSelectorPage()
            }
            composable<RouteList.ButtonCustomPage> {
                ButtonCustomPage()
            }
            composable<RouteList.PipeGame> {
                PipeGameContainer()
            }
            composable<RouteList.Wiki> { backStackEntry ->
                val route = backStackEntry.toRoute<RouteList.Wiki>()
                WikiPage(
                    initialEntryId = route.initialEntryId,
                    initialPartId = route.initialPartId,
                )
            }
            composable<RouteList.WikiAssistant> {
                WikiAssistantPage(
                    onNavigateToSettings = {
                        navigateToSettings(navController)
                    },
                )
            }
        }
    }
}