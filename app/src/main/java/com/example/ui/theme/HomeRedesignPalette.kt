package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Screen-scoped neutral palette for the redesigned Home, Calculators, and BottomNavBar.
 * Matches the approved dark visual reference (#0E0E0F / #1B1B1D / #262628 / #171718 / #00E676)
 * and provides a matching clean neutral light theme without altering unrelated app screens.
 */
@Immutable
data class HomeRedesignPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val secondarySurface: Color,
    val tertiarySurface: Color,
    val bottomNavBackground: Color,
    val bottomNavActivePill: Color,
    val bottomNavBorder: Color,
    val primaryText: Color,
    val secondaryText: Color,
    val divider: Color,
    val rowDivider: Color,
    val ringTrack: Color,
    val positiveAccent: Color,
    val primaryAction: Color,
    val onPrimaryAction: Color
)

val DarkHomeRedesignPalette = HomeRedesignPalette(
    isDark = true,
    background = Color(0xFF0E0E0F),
    surface = Color(0xFF1B1B1D),
    secondarySurface = Color(0xFF262628),
    tertiarySurface = Color(0xFF2E2E31),
    bottomNavBackground = Color(0xFF171718),
    bottomNavActivePill = Color(0xFF2A2A2D),
    bottomNavBorder = Color(0xFF222225),
    primaryText = Color(0xFFF5F5F5),
    secondaryText = Color(0xFF8E8E93),
    divider = Color(0xFF303033),
    rowDivider = Color(0xFF262628),
    ringTrack = Color(0xFF3A3A3D),
    positiveAccent = Color(0xFF00E676),
    primaryAction = Color(0xFFF5F5F5),
    onPrimaryAction = Color(0xFF0E0E0F)
)

val LightHomeRedesignPalette = HomeRedesignPalette(
    isDark = false,
    background = Color(0xFFF5F5F7),
    surface = Color(0xFFFFFFFF),
    secondarySurface = Color(0xFFECECEF),
    tertiarySurface = Color(0xFFE3E3E8),
    bottomNavBackground = Color(0xFFFFFFFF),
    bottomNavActivePill = Color(0xFFECECEF),
    bottomNavBorder = Color(0xFFE5E5EA),
    primaryText = Color(0xFF111113),
    secondaryText = Color(0xFF6E6E73),
    divider = Color(0xFFDCDCE0),
    rowDivider = Color(0xFFEAEAEF),
    ringTrack = Color(0xFFDADADE),
    positiveAccent = Color(0xFF00A854),
    primaryAction = Color(0xFF111113),
    onPrimaryAction = Color(0xFFF5F5F5)
)

fun homeRedesignPalette(isDark: Boolean): HomeRedesignPalette {
    return if (isDark) DarkHomeRedesignPalette else LightHomeRedesignPalette
}
