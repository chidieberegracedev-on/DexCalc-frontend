package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// =====================================================================
// DEXCALC LOCKED COLOR PALETTE (DexCalc_UI_Design_System.md)
// =====================================================================

// --- LOCKED DARK COLORS ---
val DarkBackground = Color(0xFF121212)
val DarkSurface = Color(0xFF1E1E1E)
val DarkRaisedSurface = Color(0xFF262430)
val DarkPrimary = Color(0xFF855BFC)
val DarkPrimaryBright = Color(0xFF865CFE)
val DarkPrimaryDeep = Color(0xFF342162)
val DarkPositive = Color(0xFF29C08C)
val DarkPositiveDeep = Color(0xFF2E9470)
val DarkPrimaryText = Color(0xFFF4F2F7)
val DarkSecondaryText = Color(0xFFAEAFBB)
val DarkMutedText = Color(0xFF898A8C)
val DarkDivider = Color(0xFF373B3D)
val DarkDisabled = Color(0xFF515250)

// --- LOCKED LIGHT COLORS ---
val LightBackground = Color(0xFFF6F5FA)
val LightSurface = Color(0xFFFFFFFF)
val LightSoftSurface = Color(0xFFE9E8FC)
val LightPrimary = Color(0xFF6A35FD)
val LightPrimaryStrong = Color(0xFF592FAB)
val LightPositive = Color(0xFF2DB988)
val LightPositiveSoft = Color(0xFFBFF5EB)
val LightPrimaryText = Color(0xFF292934)
val LightSecondaryText = Color(0xFF625D68)
val LightMutedText = Color(0xFF93919B)
val LightDivider = Color(0xFFE4E3E9)
val LightDisabled = Color(0xFFC2C4D0)

// --- FEATURED SURFACE GRADIENT (ONLY FOR GENUINELY SPECIAL FEATURED SURFACES) ---
// #6A35FD → #865CFE
val FeaturedGradientStart = Color(0xFF6A35FD)
val FeaturedGradientEnd = Color(0xFF865CFE)
val FeaturedGradient = Brush.horizontalGradient(
    listOf(FeaturedGradientStart, FeaturedGradientEnd)
)

// =====================================================================
// SEMANTIC DEXCALC TOKENS DATA CLASS
// =====================================================================
@Immutable
data class DexColors(
    val background: Color,
    val surface: Color,
    val raisedSurface: Color,
    val primary: Color,
    val primaryBright: Color,
    val primaryDeep: Color,
    val positive: Color,
    val positiveDeep: Color,
    val primaryText: Color,
    val secondaryText: Color,
    val mutedText: Color,
    val divider: Color,
    val disabled: Color,
    val isDark: Boolean
)

val DarkDexColors = DexColors(
    background = DarkBackground,
    surface = DarkSurface,
    raisedSurface = DarkRaisedSurface,
    primary = DarkPrimary,
    primaryBright = DarkPrimaryBright,
    primaryDeep = DarkPrimaryDeep,
    positive = DarkPositive,
    positiveDeep = DarkPositiveDeep,
    primaryText = DarkPrimaryText,
    secondaryText = DarkSecondaryText,
    mutedText = DarkMutedText,
    divider = DarkDivider,
    disabled = DarkDisabled,
    isDark = true
)

val LightDexColors = DexColors(
    background = LightBackground,
    surface = LightSurface,
    raisedSurface = LightSoftSurface,
    primary = LightPrimary,
    primaryBright = LightPrimary,
    primaryDeep = LightPrimaryStrong,
    positive = LightPositive,
    positiveDeep = LightPositive,
    primaryText = LightPrimaryText,
    secondaryText = LightSecondaryText,
    mutedText = LightMutedText,
    divider = LightDivider,
    disabled = LightDisabled,
    isDark = false
)

val LocalDexColors = staticCompositionLocalOf { DarkDexColors }

// =====================================================================
// LEGACY COMPATIBILITY ALIASES (MAPPED TO LOCKED DESIGN SYSTEM)
// =====================================================================
val AppBackground = DarkBackground
val AppSurface = DarkSurface
val CardSurface = DarkSurface
val CardSurfaceVariant = DarkRaisedSurface
val CardSurfaceElevated = DarkRaisedSurface

val PrimaryAccent = DarkPrimary
val PrimaryVioletDark = DarkPrimaryDeep
val SecondaryBlue = DarkPrimaryBright

val SuccessGreen = DarkPositive
val WarningAmber = Color(0xFFFFB300)
val ErrorRed = Color(0xFFEF4444)

val TextPrimary = DarkPrimaryText
val TextSecondary = DarkSecondaryText
val TextMuted = DarkMutedText

// Cards MUST have no visible border / no outline according to Card Rule.
val BorderColor = Color.Transparent
val BorderSubtle = Color.Transparent
val BorderHighlight = Color.Transparent

// Functional Calculator Accents
val TileTax = DarkPrimary
val TileCurrency = Color(0xFF3B82F6)
val TileSalary = DarkPositive
val TileCompound = Color(0xFFEC4899)
val TileLoan = Color(0xFFFFB300)
val TileMargin = Color(0xFF06B6D4)
val TileRoi = DarkPrimaryBright
val TileBreakEven = Color(0xFF14B8A6)
val TileDiscount = Color(0xFFF43F5E)
val TilePercentage = Color(0xFF84CC16)
val TileMortgage = Color(0xFF0284C7)

val PlanPurple = DarkPrimary
val PlanPurpleDark = DarkPrimaryDeep
val ScheduleAmber = Color(0xFFFFB300)
val ScheduleAmberDark = Color(0xFFB45309)
val AttentionTeal = Color(0xFF0D9488)
val InfoCyan = Color(0xFF06B6D4)
