package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R

val OnboardingInterFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold)
)

// =====================================================================
// DEXCALC TYPOGRAPHY SCALE (DexCalc_UI_Design_System.md)
// H1: 24sp / 30sp / 700
// H2: 20sp / 26sp / 700
// Title: 17sp / 22sp / 600
// Body: 15sp / 22sp / 400
// Label: 14sp / 20sp / 500
// Meta: 12sp / 16sp / 400
// =====================================================================
@Immutable
object DexTypography {
    val h1 = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.2).sp
    )

    val h2 = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.1).sp
    )

    val title = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    )

    val body = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    )

    val label = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    )

    val meta = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp
    )
}

// =====================================================================
// DEXCALC SPACING SYSTEM (DexCalc_UI_Design_System.md)
// =====================================================================
@Immutable
object DexSpacing {
    val cardGap: Dp = 12.dp
    val standardPadding: Dp = 16.dp
    val featuredPadding: Dp = 20.dp
    val sectionGap: Dp = 24.dp
    val majorSectionGap: Dp = 32.dp
}

// =====================================================================
// DEXCALC RADII (DexCalc_UI_Design_System.md)
// Large radius: 20dp
// Small radius: 16dp
// =====================================================================
@Immutable
object DexRadii {
    val small: Dp = 16.dp
    val large: Dp = 20.dp
    val pill: Dp = 1000.dp
}

// =====================================================================
// DEXCALC ELEVATION
// =====================================================================
@Immutable
object DexElevation {
    val none: Dp = 0.dp
    val normal: Dp = 0.dp
}

// =====================================================================
// DEXCALC ANIMATION
// =====================================================================
@Immutable
object DexAnimation {
    const val fastMs: Int = 150
    const val normalMs: Int = 250
    const val slowMs: Int = 350
}
