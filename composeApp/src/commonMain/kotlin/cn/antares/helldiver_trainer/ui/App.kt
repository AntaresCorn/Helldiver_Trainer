package cn.antares.helldiver_trainer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import cn.antares.helldiver_trainer.NavRoute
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
        Scaffold(modifier = Modifier.systemBarsPadding()) { innerPadding ->
            MaterialTheme(colorScheme = AppColorScheme) {
                Box(
                    Modifier.background(MaterialTheme.colorScheme.background).padding(innerPadding),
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