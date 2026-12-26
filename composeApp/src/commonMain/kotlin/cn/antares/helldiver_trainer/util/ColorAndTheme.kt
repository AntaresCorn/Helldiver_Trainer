package cn.antares.helldiver_trainer.util

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

object HellColors {
    val PrimaryColor = Color(0xFFFDE701)
}

val AppColorScheme = lightColorScheme(
    primary = HellColors.PrimaryColor,
    onPrimary = Color.Black,
    background = Color.DarkGray,
    surface = Color.DarkGray,
    surfaceContainer = Color.DarkGray,
    surfaceContainerLow = Color.DarkGray,
    surfaceContainerLowest = Color.DarkGray,
    surfaceContainerHigh = Color.DarkGray,
    surfaceContainerHighest = Color.DarkGray,
    onBackground = Color.White,
)