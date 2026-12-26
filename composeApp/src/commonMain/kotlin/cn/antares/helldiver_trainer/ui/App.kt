package cn.antares.helldiver_trainer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import cn.antares.helldiver_trainer.NavRoute
import cn.antares.helldiver_trainer.bridge.PlatformFullscreenEffect
import cn.antares.helldiver_trainer.di.DataModule
import cn.antares.helldiver_trainer.di.GlobalComponentModule
import cn.antares.helldiver_trainer.di.ViewModelModule
import cn.antares.helldiver_trainer.util.AppColorScheme
import cn.antares.helldiver_trainer.util.SharedKVManager
import cn.antares.helldiver_trainer.util.StratagemStore
import cn.antares.helldiver_trainer.util.WindowInfoManager
import org.koin.compose.KoinApplication
import org.koin.compose.koinInject
import org.koin.dsl.KoinConfiguration

val LocalNavController =
    staticCompositionLocalOf<NavHostController> { error("No NavController provided") }
val LocalFragmentNavController =
    staticCompositionLocalOf<NavHostController> { error("No FragmentNavController provided") }

@Composable
fun App(
    navController: NavHostController = rememberNavController(),
    fragmentNavController: NavHostController = rememberNavController(),
) {
    KoinApplication(
        configuration = KoinConfiguration {
            modules(
                GlobalComponentModule,
                ViewModelModule,
                DataModule,
            )
        },
    ) {
        koinInject<WindowInfoManager>().Init()
        InitLocalData()
        val currentBackStackEntry by navController.currentBackStackEntryAsState()
        val isFullscreen = currentBackStackEntry?.destination?.let { destination ->
            destination.hasRoute(NavRoute.RouteList.Trainer::class) ||
                    destination.hasRoute(NavRoute.RouteList.PipeGame::class)
        } == true
        PlatformFullscreenEffect(enabled = isFullscreen)
        MaterialTheme(colorScheme = AppColorScheme) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.onBackground,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (isFullscreen) {
                                Modifier
                            } else {
                                Modifier.windowInsetsPadding(
                                    WindowInsets.systemBars.union(WindowInsets.displayCutout),
                                )
                            },
                        ),
                ) {
                    CompositionLocalProvider(
                        LocalNavController provides navController,
                        LocalFragmentNavController provides fragmentNavController,
                    ) {
                        NavRoute.AppNavHost()
                    }
                }
            }
        }
    }
}

@Composable
private fun InitLocalData(kvManager: SharedKVManager = koinInject()) {
    LaunchedEffect(Unit) {
        if (kvManager.getSelectedStratagemIDs().isEmpty()) {
            kvManager.setSelectedStratagemIDs(
                StratagemStore.getAllStratagems().map { it.id }.toSet(),
            )
        }
    }
}