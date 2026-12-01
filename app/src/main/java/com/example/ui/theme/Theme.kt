package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

private val DexDarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkPrimaryText,
    primaryContainer = DarkPrimaryDeep,
    onPrimaryContainer = DarkPrimaryText,
    secondary = DarkPrimaryBright,
    onSecondary = DarkPrimaryText,
    background = DarkBackground,
    onBackground = DarkPrimaryText,
    surface = DarkSurface,
    onSurface = DarkPrimaryText,
    surfaceVariant = DarkRaisedSurface,
    onSurfaceVariant = DarkSecondaryText,
    outline = DarkDivider,
    outlineVariant = DarkDivider,
    error = ErrorRed,
    onError = DarkPrimaryText
)

private val DexLightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightSurface,
    primaryContainer = LightSoftSurface,
    onPrimaryContainer = LightPrimaryText,
    secondary = LightPrimaryStrong,
    onSecondary = LightSurface,
    background = LightBackground,
    onBackground = LightPrimaryText,
    surface = LightSurface,
    onSurface = LightPrimaryText,
    surfaceVariant = LightSoftSurface,
    onSurfaceVariant = LightSecondaryText,
    outline = LightDivider,
    outlineVariant = LightDivider,
    error = ErrorRed,
    onError = LightSurface
)

@Composable
fun DexCalcTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val dexColors = if (darkTheme) DarkDexColors else LightDexColors
    val colorScheme = if (darkTheme) DexDarkColorScheme else DexLightColorScheme

    CompositionLocalProvider(
        LocalDexColors provides dexColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}

// Backwards compatibility alias
@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    DexCalcTheme(darkTheme = darkTheme, content = content)
}
