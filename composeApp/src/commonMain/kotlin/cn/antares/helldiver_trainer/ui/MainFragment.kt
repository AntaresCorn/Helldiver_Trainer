package cn.antares.helldiver_trainer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.antares.helldiver_trainer.NavRoute
import cn.antares.helldiver_trainer.bridge.openWebPage
import cn.antares.helldiver_trainer.util.LinkStore

@Composable
fun MainFragment() {
    val navController = LocalNavController.current
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(vertical = 24.dp),
        ) {
            Button(
                onClick = {
                    navController.navigate(NavRoute.RouteList.Wiki()) {
                        launchSingleTop = true
                    }
                },
            ) {
                Text("资料库", fontSize = 20.sp)
            }
            Spacer(modifier = Modifier.size(30.dp))
            Button(
                onClick = {
                    navController.navigate(NavRoute.RouteList.Trainer) {
                        launchSingleTop = true
                        restoreState = true
                        popUpTo(NavRoute.RouteList.Main.MainContainer) {
                            saveState = true
                        }
                    }
                },
            ) {
                Text("战备英雄", fontSize = 20.sp)
            }
            Spacer(modifier = Modifier.size(30.dp))
            Button(
                onClick = {
                    navController.navigate(NavRoute.RouteList.PipeGame) {
                        launchSingleTop = true
                        restoreState = true
                        popUpTo(NavRoute.RouteList.Main.MainContainer) {
                            saveState = true
                        }
                    }
                },
            ) {
                Text("接水管", fontSize = 20.sp)
            }
            Spacer(modifier = Modifier.size(30.dp))
            Button(
                onClick = { openWebPage(LinkStore.HELLDIVERS_COMPANION) },
            ) {
                Text("银河战争地图", fontSize = 20.sp)
            }
            Spacer(modifier = Modifier.size(30.dp))
            Button(
                onClick = {
                    navController.navigate(NavRoute.RouteList.LlamatikTestPage()) {
                        launchSingleTop = true
                        restoreState = true
                        popUpTo(NavRoute.RouteList.Main.MainContainer) {
                            saveState = true
                        }
                    }
                },
            ) {
                Text("Llamatik 测试", fontSize = 20.sp)
            }
        }
    }
}