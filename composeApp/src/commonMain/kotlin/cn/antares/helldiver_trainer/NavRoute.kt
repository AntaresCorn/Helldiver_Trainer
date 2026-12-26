package cn.antares.helldiver_trainer

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import cn.antares.helldiver_trainer.ui.ButtonCustomPage
import cn.antares.helldiver_trainer.ui.LlamatikTestPage
import cn.antares.helldiver_trainer.ui.LocalFragmentNavController
import cn.antares.helldiver_trainer.ui.LocalNavController
import cn.antares.helldiver_trainer.ui.MainContainer
import cn.antares.helldiver_trainer.ui.MainFragment
import cn.antares.helldiver_trainer.ui.PipeGameContainer
import cn.antares.helldiver_trainer.ui.SettingsFragment
import cn.antares.helldiver_trainer.ui.Splash
import cn.antares.helldiver_trainer.ui.StratagemSelectorPage
import cn.antares.helldiver_trainer.ui.Trainer
import cn.antares.helldiver_trainer.ui.wiki.WikiPage
import kotlinx.serialization.Serializable

object NavRoute {
    sealed class RouteList {
        @Serializable
        object Splash : RouteList()

        object Main {
            @Serializable
            object MainContainer : RouteList()

            @Serializable
            object MainFragment : RouteList()

            @Serializable
            object SettingsFragment : RouteList()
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
        data class LlamatikTestPage(
            val entryId: String? = null,
            val partId: String? = null,
            val partState: String? = null,
            val goal: String? = null,
        ) : RouteList()

        @Serializable
        data class Wiki(
            val initialEntryId: String? = null,
            val initialPartId: String? = null,
        ) : RouteList()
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
            composable<RouteList.Main.MainContainer> {
                MainContainer()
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
            composable<RouteList.LlamatikTestPage> { backStackEntry ->
                val route = backStackEntry.toRoute<RouteList.LlamatikTestPage>()
                LlamatikTestPage(
                    initialEntryId = route.entryId,
                    initialPartId = route.partId,
                    initialPartState = route.partState,
                    initialGoal = route.goal,
                )
            }
            composable<RouteList.Wiki> { backStackEntry ->
                val route = backStackEntry.toRoute<RouteList.Wiki>()
                WikiPage(
                    initialEntryId = route.initialEntryId,
                    initialPartId = route.initialPartId,
                )
            }
        }
    }

    @Composable
    fun MainNavHost(modifier: Modifier = Modifier) {
        val fragmentNavController = LocalFragmentNavController.current
        NavHost(
            navController = fragmentNavController,
            startDestination = RouteList.Main.MainFragment,
            modifier = modifier,
        ) {
            composable<RouteList.Main.MainFragment> {
                MainFragment()
            }
            composable<RouteList.Main.SettingsFragment> {
                SettingsFragment()
            }
        }
    }
}