package com.jkhx.player.shared.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

enum class SharedThemeMode(val id: String) {
    DARK("dark"),
    LIGHT("light"),
    NIGHT_BLUE("night_blue"),
    CINEMA_WARM("cinema_warm");

    companion object {
        fun fromId(id: String?): SharedThemeMode =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: DARK
    }
}

object SharedAppTheme {
    val colors: AppSemanticColors
        @Composable
        get() = LocalAppSemanticColors.current

    val dimens: AppDimens
        @Composable
        get() = LocalAppDimens.current

    val typography: Typography
        @Composable
        get() = MaterialTheme.typography

    val shapes: Shapes
        @Composable
        get() = MaterialTheme.shapes
}

@Composable
fun JkhxSharedTheme(
    themeMode: SharedThemeMode = SharedThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val colorScheme = when (themeMode) {
        SharedThemeMode.LIGHT -> LightColorScheme
        SharedThemeMode.DARK -> DarkColorScheme
        SharedThemeMode.NIGHT_BLUE -> NightBlueColorScheme
        SharedThemeMode.CINEMA_WARM -> CinemaWarmColorScheme
    }

    val semanticColors = when (themeMode) {
        SharedThemeMode.LIGHT -> LightSemanticColors
        SharedThemeMode.DARK -> DarkSemanticColors
        SharedThemeMode.NIGHT_BLUE -> NightBlueSemanticColors
        SharedThemeMode.CINEMA_WARM -> CinemaWarmSemanticColors
    }

    CompositionLocalProvider(
        LocalAppSemanticColors provides semanticColors,
        LocalAppDimens provides DefaultAppDimens
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
