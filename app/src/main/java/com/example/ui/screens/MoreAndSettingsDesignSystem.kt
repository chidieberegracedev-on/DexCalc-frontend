package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.theme.LocalDexColors
import kotlinx.coroutines.delay

/**
 * Bundled Inter font family matching `<link href="https://fonts.googleapis.com/css2?family=Inter:wght@400;500;600;700&display=swap" rel="stylesheet">`
 */
val MoreSettingsInterFont = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold)
)

/**
 * Exact CSS cubic-bezier(.3, .8, .3, 1) from DexCalc · More and Settings.html
 */
val HtmlSpringEasing = CubicBezierEasing(0.3f, 0.8f, 0.3f, 1.0f)

@Immutable
data class MoreSettingsPalette(
    val bg: Color,
    val s1: Color,
    val s2: Color,
    val s3: Color,
    val tx: Color,
    val mu: Color,
    val green: Color,
    val amber: Color,
    val red: Color,
    val dangerIconBg: Color,
    val chevron: Color,
    val footerText: Color,
    val sheetSurface: Color,
    val sheetBorder: Color,
    val proCardBg: Color,
    val proCardText: Color,
    val proCardSubtext: Color,
    val proPillBg: Color,
    val proPillText: Color,
    val proCheckCircleBg: Color,
    val proBtnBg: Color,
    val proBtnText: Color,
    val invActionBg: Color,
    val invDivider: Color,
    val inputPlaceholder: Color,
    val isDark: Boolean
)

val DarkMoreSettingsPalette = MoreSettingsPalette(
    bg = Color(0xFF0E0E0F),
    s1 = Color(0xFF1B1B1D),
    s2 = Color(0xFF262628),
    s3 = Color(0xFF2E2E31),
    tx = Color(0xFFF5F5F5),
    mu = Color(0xFF8E8E93),
    green = Color(0xFF22E07A),
    amber = Color(0xFFF5B94A),
    red = Color(0xFFFF6B6B),
    dangerIconBg = Color(0xFF2A1618),
    chevron = Color(0xFF5A5A5F),
    footerText = Color(0xFF5A5A5F),
    sheetSurface = Color(0xEE202023),
    sheetBorder = Color(0x12FFFFFF),
    proCardBg = Color(0xFFF5F5F5),
    proCardText = Color(0xFF0E0E0F),
    proCardSubtext = Color(0xFF55555A),
    proPillBg = Color(0xFFE4E4E6),
    proPillText = Color(0xFF55555A),
    proCheckCircleBg = Color(0xFF0E0E0F),
    proBtnBg = Color(0xFF0E0E0F),
    proBtnText = Color(0xFFF5F5F5),
    invActionBg = Color(0xFFECECEE),
    invDivider = Color(0xFFE4E4E6),
    inputPlaceholder = Color(0xFF4A4A4F),
    isDark = true
)

val LightMoreSettingsPalette = MoreSettingsPalette(
    bg = Color(0xFFF6F5FA),
    s1 = Color(0xFFFFFFFF),
    s2 = Color(0xFFECEBEF),
    s3 = Color(0xFFE0DFE5),
    tx = Color(0xFF141417),
    mu = Color(0xFF6E6E75),
    green = Color(0xFF15B862),
    amber = Color(0xFFD9941A),
    red = Color(0xFFE04848),
    dangerIconBg = Color(0xFFFDECEC),
    chevron = Color(0xFF8E8E93),
    footerText = Color(0xFF8E8E93),
    sheetSurface = Color(0xFAFFFFFF),
    sheetBorder = Color(0x14000000),
    proCardBg = Color(0xFF141417),
    proCardText = Color(0xFFF5F5F5),
    proCardSubtext = Color(0xFFA5A5AE),
    proPillBg = Color(0xFF2A2A2E),
    proPillText = Color(0xFFD8D8DF),
    proCheckCircleBg = Color(0xFFF5F5F5),
    proBtnBg = Color(0xFFF5F5F5),
    proBtnText = Color(0xFF141417),
    invActionBg = Color(0xFF242429),
    invDivider = Color(0xFF2A2A2E),
    inputPlaceholder = Color(0xFFA5A5AE),
    isDark = false
)

@Composable
fun rememberMoreSettingsPalette(): MoreSettingsPalette {
    val isDark = LocalDexColors.current.isDark
    return if (isDark) DarkMoreSettingsPalette else LightMoreSettingsPalette
}

/**
 * Exact SVG icons from `const P = {...}` in `DexCalc · More and Settings.html`.
 */
enum class HtmlIconName {
    CHEV,
    BACK,
    CHECK,
    BOOKMARK,
    HISTORY,
    BOOK,
    SLIDERS,
    HELP,
    MSG,
    PLUS,
    HOME,
    CALC,
    CLIP,
    CAL,
    MORE,
    SPARK,
    WALLET,
    GLOBE,
    TYPE,
    HASH,
    PAD,
    LIST,
    BULB,
    UNDO,
    EYE,
    BELL,
    CLOCK,
    WIDGETS,
    SHIELD,
    ACT,
    BUG,
    SYNC,
    UP,
    TRASH,
    STAR,
    MAIL,
    EXT,
    INFO,
    FILE,
    SWAP,
    CHEV_DOWN,
    COPY,
    SHARE,
    SEARCH,
    DEL,
    KEYBOARD,
    USER,
    CAM,
    LOCK,
    OUT,
    BOX,
    DB,
    EDIT
}

@Composable
fun HtmlIcon(
    name: HtmlIconName,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    strokeWidthFactor: Float = 1.9f,
    filled: Boolean = false,
    contentDescription: String? = null
) {
    val semMod = if (contentDescription != null) {
        modifier.semantics { this.contentDescription = contentDescription }
    } else {
        modifier
    }

    Canvas(modifier = semMod.size(size)) {
        val scaleX = this.size.width / 24f
        val scaleY = this.size.height / 24f
        val effectiveStroke = (if (name == HtmlIconName.PAD || name == HtmlIconName.MORE) 3.0f else strokeWidthFactor) * scaleX
        val stroke = Stroke(
            width = effectiveStroke,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )

        when (name) {
            HtmlIconName.CHEV -> {
                drawSvgPath("m9 18 6-6-6-6", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.BACK -> {
                drawSvgPath("m12 19-7-7 7-7M19 12H5", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.CHECK -> {
                drawSvgPath("M20 6 9 17l-5-5", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.BOOKMARK -> {
                drawSvgPath("m19 21-7-4-7 4V5a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2v16z", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.HISTORY -> {
                drawSvgPath("M3 12a9 9 0 1 0 3-6.7L3 8", tint, stroke, scaleX, scaleY)
                drawSvgPath("M3 3v5h5M12 7v5l4 2", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.BOOK -> {
                drawSvgPath(
                    "M2 4h6a4 4 0 0 1 4 4v13a3 3 0 0 0-3-3H2zM22 4h-6a4 4 0 0 0-4 4v13a3 3 0 0 1 3-3h7z",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
            HtmlIconName.SLIDERS -> {
                drawSvgPath(
                    "M4 21v-7M4 10V3M12 21v-9M12 8V3M20 21v-5M20 12V3M1 14h6M9 8h6M17 16h6",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
            HtmlIconName.HELP -> {
                drawSvgCircle(12f, 12f, 10f, tint, stroke, scaleX)
                drawSvgPath("M9.1 9a3 3 0 0 1 5.8 1c0 2-3 3-3 3M12 17h.01", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.MSG -> {
                drawSvgPath(
                    "M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
            HtmlIconName.PLUS -> {
                drawSvgCircle(12f, 12f, 10f, tint, stroke, scaleX)
                drawSvgPath("M12 8v8M8 12h8", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.HOME -> {
                drawSvgPath("m3 10 9-7 9 7v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.CALC -> {
                drawSvgRoundRect(4f, 2f, 16f, 20f, 2f, tint, stroke, scaleX, scaleY)
                drawSvgPath(
                    "M8 6h8M8 11h.01M12 11h.01M16 11h.01M8 15h.01M12 15h.01M16 15h.01M8 19h.01M12 19h4",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
            HtmlIconName.CLIP -> {
                drawSvgRoundRect(8f, 2f, 8f, 4f, 1f, tint, stroke, scaleX, scaleY)
                drawSvgPath(
                    "M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2M9 12h6M9 16h4",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
            HtmlIconName.CAL -> {
                drawSvgRoundRect(3f, 4f, 18f, 18f, 2f, tint, stroke, scaleX, scaleY)
                drawSvgPath("M16 2v4M8 2v4M3 10h18", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.MORE -> {
                drawSvgPath("M5 12h.01M12 12h.01M19 12h.01", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.SPARK -> {
                drawSvgPath(
                    "M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8zM19 16l.7 2 2 .7-2 .7-.7 2-.7-2-2-.7 2-.7z",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
            HtmlIconName.WALLET -> {
                drawSvgPath(
                    "M20 7H5a2 2 0 0 1 0-4h13v4zM3 5v14a2 2 0 0 0 2 2h15V7",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
                drawSvgPath("M16 14h.01", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.GLOBE -> {
                drawSvgCircle(12f, 12f, 10f, tint, stroke, scaleX)
                drawSvgPath(
                    "M2 12h20M12 2a15 15 0 0 1 0 20 15 15 0 0 1 0-20",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
            HtmlIconName.TYPE -> {
                drawSvgPath("M4 7V4h16v3M9 20h6M12 4v16", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.HASH -> {
                drawSvgPath("M4 9h16M4 15h16M10 3 8 21M16 3l-2 18", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.PAD -> {
                drawSvgPath(
                    "M5 5h.01M12 5h.01M19 5h.01M5 12h.01M12 12h.01M19 12h.01M5 19h.01M12 19h.01M19 19h.01",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
            HtmlIconName.LIST -> {
                drawSvgPath(
                    "M8 6h13M8 12h13M8 18h13M3 6h.01M3 12h.01M3 18h.01",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
            HtmlIconName.BULB -> {
                drawSvgPath(
                    "M9 18h6M10 22h4M12 2a7 7 0 0 0-4 12.7c.6.5 1 1.2 1 2.3h6c0-1.1.4-1.8 1-2.3A7 7 0 0 0 12 2z",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
            HtmlIconName.UNDO -> {
                drawSvgPath("M3 12a9 9 0 1 0 3-6.7L3 8M3 3v5h5", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.EYE -> {
                drawSvgPath(
                    "M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12z",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
                drawSvgCircle(12f, 12f, 3f, tint, stroke, scaleX)
            }
            HtmlIconName.BELL -> {
                drawSvgPath(
                    "M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9M10 21a2 2 0 0 0 4 0",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
            HtmlIconName.CLOCK -> {
                drawSvgCircle(12f, 12f, 10f, tint, stroke, scaleX)
                drawSvgPath("M12 6v6l4 2", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.WIDGETS -> {
                drawSvgRoundRect(3f, 3f, 7f, 7f, 2f, tint, stroke, scaleX, scaleY)
                drawSvgRoundRect(14f, 3f, 7f, 7f, 2f, tint, stroke, scaleX, scaleY)
                drawSvgRoundRect(3f, 14f, 7f, 7f, 2f, tint, stroke, scaleX, scaleY)
                drawSvgRoundRect(14f, 14f, 7f, 7f, 2f, tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.SHIELD -> {
                drawSvgPath("M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.ACT -> {
                drawSvgPath("M22 12h-4l-3 9L9 3l-3 9H2", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.BUG -> {
                drawSvgPath(
                    "M8 2l1.9 1.9M16 2l-1.9 1.9M9 7.1V6a3 3 0 0 1 6 0v1.1M12 20a6 6 0 0 1-6-6v-3a4 4 0 0 1 4-4h4a4 4 0 0 1 4 4v3a6 6 0 0 1-6 6zM12 20v-9M6.5 13H2M17.5 13H22",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
            HtmlIconName.SYNC -> {
                drawSvgPath(
                    "M21 12a9 9 0 0 0-15-6.7L3 8M3 3v5h5M3 12a9 9 0 0 0 15 6.7L21 16M21 21v-5h-5",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
            HtmlIconName.UP -> {
                drawSvgPath("M12 3v12M7 10l5 5 5-5M5 21h14", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.TRASH -> {
                drawSvgPath("M3 6h18M8 6V4h8v2M6 6l1 15h10l1-15", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.STAR -> {
                drawSvgPath(
                    "m12 2 3.1 6.3 6.9 1-5 4.9 1.2 6.8-6.2-3.3-6.2 3.3L8 14.2 3 9.3l6.9-1z",
                    tint,
                    stroke,
                    scaleX,
                    scaleY,
                    filled = filled
                )
            }
            HtmlIconName.MAIL -> {
                drawSvgRoundRect(3f, 5f, 18f, 14f, 2f, tint, stroke, scaleX, scaleY)
                drawSvgPath("m3 7 9 6 9-6", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.EXT -> {
                drawSvgPath(
                    "M15 3h6v6M10 14 21 3M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
            HtmlIconName.INFO -> {
                drawSvgCircle(12f, 12f, 10f, tint, stroke, scaleX)
                drawSvgPath("M12 16v-4M12 8h.01", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.FILE -> {
                drawSvgPath(
                    "M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8zM14 2v6h6M9 13h6M9 17h6",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
            HtmlIconName.SWAP -> {
                drawSvgPath(
                    "M7 4v16M3 16l4 4 4-4M17 20V4M13 8l4-4 4 4",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
            HtmlIconName.CHEV_DOWN -> {
                drawSvgPath("m6 9 6 6 6-6", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.COPY -> {
                drawSvgRoundRect(9f, 9f, 12f, 12f, 2f, tint, stroke, scaleX, scaleY)
                drawSvgPath("M5 15V5a2 2 0 0 1 2-2h8", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.SHARE -> {
                drawSvgPath(
                    "M12 3v12M8 7l4-4 4 4M5 13v6a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-6",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
            HtmlIconName.SEARCH -> {
                drawSvgCircle(11f, 11f, 7f, tint, stroke, scaleX)
                drawSvgPath("m21 21-4.3-4.3", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.DEL -> {
                drawSvgPath("M21 5H9l-6 7 6 7h12zM17 9l-5 6M12 9l5 6", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.KEYBOARD -> {
                drawSvgRoundRect(2f, 6f, 20f, 12f, 3f, tint, stroke, scaleX, scaleY)
                drawSvgPath(
                    "M6 10h.01M10 10h.01M14 10h.01M18 10h.01M7 14h10",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
            HtmlIconName.USER -> {
                drawSvgPath("M20 21a8 8 0 0 0-16 0", tint, stroke, scaleX, scaleY)
                drawSvgCircle(12f, 8f, 4f, tint, stroke, scaleX)
            }
            HtmlIconName.CAM -> {
                drawSvgPath(
                    "M14.5 4h-5L8 6H5a2 2 0 0 0-2 2v10a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-3z",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
                drawSvgCircle(12f, 13f, 3.5f, tint, stroke, scaleX)
            }
            HtmlIconName.LOCK -> {
                drawSvgRoundRect(4f, 11f, 16f, 10f, 2f, tint, stroke, scaleX, scaleY)
                drawSvgPath("M8 11V7a4 4 0 0 1 8 0v4", tint, stroke, scaleX, scaleY)
            }
            HtmlIconName.OUT -> {
                drawSvgPath(
                    "M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4M16 17l5-5-5-5M21 12H9",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
            HtmlIconName.BOX -> {
                drawSvgPath(
                    "m21 8-9-5-9 5v8l9 5 9-5zM3 8l9 5 9-5M12 13v8",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
            HtmlIconName.DB -> {
                drawOval(
                    color = tint,
                    topLeft = Offset(4f * scaleX, 2f * scaleY),
                    size = Size(16f * scaleX, 6f * scaleY),
                    style = stroke
                )
                drawSvgPath(
                    "M4 5v14c0 1.7 3.6 3 8 3s8-1.3 8-3V5M4 12c0 1.7 3.6 3 8 3s8-1.3 8-3",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
            HtmlIconName.EDIT -> {
                drawSvgPath(
                    "M12 20h9M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4Z",
                    tint,
                    stroke,
                    scaleX,
                    scaleY
                )
            }
        }
    }
}

private fun DrawScope.drawSvgPath(
    pathData: String,
    tint: Color,
    stroke: Stroke,
    scaleX: Float,
    scaleY: Float,
    filled: Boolean = false
) {
    val parsed = PathParser().parsePathString(pathData).toPath()
    val matrix = androidx.compose.ui.graphics.Matrix().apply {
        scale(scaleX, scaleY)
    }
    parsed.transform(matrix)
    if (filled) {
        drawPath(
            path = parsed,
            color = tint
        )
    }
    drawPath(
        path = parsed,
        color = tint,
        style = stroke
    )
}

private fun DrawScope.drawSvgCircle(
    cx: Float,
    cy: Float,
    r: Float,
    tint: Color,
    stroke: Stroke,
    scale: Float
) {
    drawCircle(
        color = tint,
        radius = r * scale,
        center = Offset(cx * scale, cy * scale),
        style = stroke
    )
}

private fun DrawScope.drawSvgRoundRect(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    rx: Float,
    tint: Color,
    stroke: Stroke,
    scaleX: Float,
    scaleY: Float
) {
    drawRoundRect(
        color = tint,
        topLeft = Offset(x * scaleX, y * scaleY),
        size = Size(width * scaleX, height * scaleY),
        cornerRadius = CornerRadius(rx * scaleX, rx * scaleY),
        style = stroke
    )
}

/**
 * Staggered entrance animation matching `.blk { animation: in .5s both }`
 */
@Composable
fun HtmlStaggeredBlock(
    delayMillis: Int = 0,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (delayMillis > 0) {
            delay(delayMillis.toLong())
        }
        visible = true
    }
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 380, easing = HtmlSpringEasing),
        label = "blkAlpha"
    )
    val offsetY by animateFloatAsState(
        targetValue = if (visible) 0f else 10f,
        animationSpec = tween(durationMillis = 380, easing = HtmlSpringEasing),
        label = "blkOffsetY"
    )
    Box(
        modifier = modifier.graphicsLayer {
            this.alpha = alpha
            this.translationY = offsetY * density
        }
    ) {
        content()
    }
}

/**
 * Heading & subtitle matching:
 * `h1 { font-size: 32px; line-height: 1.1; font-weight: 700; letter-spacing: -.03em; margin: 0 }`
 * `.sub { font-size: 16px; line-height: 1.5; color: var(--mu); margin: 6px 0 0 }`
 */
@Composable
fun HtmlPageHeading(
    title: String,
    subtitle: String,
    palette: MoreSettingsPalette,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 32.sp,
                lineHeight = 35.2.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.96).sp,
                color = palette.tx
            )
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Normal,
                color = palette.mu
            )
        )
    }
}

/**
 * Section label matching:
 * `.lbl { font-size: 13px; font-weight: 500; color: var(--mu); margin: 26px 6px 10px }`
 */
@Composable
fun HtmlSectionLabel(
    text: String,
    palette: MoreSettingsPalette,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        modifier = modifier.padding(start = 6.dp, end = 6.dp, top = 26.dp, bottom = 10.dp),
        style = TextStyle(
            fontFamily = MoreSettingsInterFont,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = palette.mu
        )
    )
}

/**
 * Grouped card matching:
 * `.card { background: var(--s1); border-radius: 28px; overflow: hidden }`
 */
@Composable
fun HtmlGroupedCard(
    palette: MoreSettingsPalette,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1),
        content = content
    )
}

/**
 * Switch matching:
 * `.sw { width: 52px; height: 32px; border-radius: 16px; background: var(--s3); position: relative }`
 * `.sw:after { top: 4px; left: 4px; width: 24px; height: 24px; border-radius: 12px; background: var(--mu) }`
 * `.sw.on { background: var(--tx) }`
 * `.sw.on:after { transform: translateX(20px); background: var(--bg) }`
 */
@Composable
fun HtmlSwitch(
    checked: Boolean,
    palette: MoreSettingsPalette,
    modifier: Modifier = Modifier
) {
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 24.dp else 4.dp,
        animationSpec = tween(durationMillis = 220, easing = HtmlSpringEasing),
        label = "swThumbOffset"
    )
    val trackColor = if (checked) palette.tx else palette.s3
    val thumbColor = if (checked) palette.bg else palette.mu

    Box(
        modifier = modifier
            .size(width = 52.dp, height = 32.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(trackColor),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(24.dp)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}

/**
 * Standard interactive or static row inside `.card`:
 * `.row { width: 100%; display: flex; align-items: center; gap: 14px; padding: 13px 16px; min-height: 64px }`
 * `.row + .row { border-top: 1px solid var(--s2) }`
 * `.row:active { background: var(--s2) }`
 * `.ico { width: 40px; height: 40px; border-radius: 20px; background: var(--s2); color: var(--mu) }`
 * `.tx b { font-size: 16px; font-weight: 600; letter-spacing: -.01em }`
 * `.tx small { font-size: 13px; color: var(--mu); margin-top: 2px; line-height: 1.4 }`
 * `.row em { font-size: 15px; color: var(--mu) }`
 * `.row > .i:last-child { color: #5a5a5f; width: 18px; height: 18px }`
 */
@Composable
fun HtmlCardRow(
    title: String,
    palette: MoreSettingsPalette,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: HtmlIconName? = null,
    iconTint: Color? = null,
    iconBackground: Color? = null,
    titleColor: Color? = null,
    titleFontWeight: FontWeight = FontWeight.SemiBold,
    trailingValue: String? = null,
    trailingValueColor: Color? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    switchState: Boolean? = null,
    showChevron: Boolean = false,
    showExternalIcon: Boolean = false,
    isDanger: Boolean = false,
    showTopDivider: Boolean = false,
    testTag: String? = null,
    onClick: (() -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val rowBg = if (isPressed && onClick != null) palette.s2 else Color.Transparent

    val resolvedTitleColor = titleColor ?: if (isDanger) palette.red else palette.tx
    val resolvedIconTint = iconTint ?: if (isDanger) palette.red else palette.mu
    val resolvedIconBg = iconBackground ?: if (isDanger) palette.dangerIconBg else palette.s2

    Column(modifier = Modifier.fillMaxWidth()) {
        if (showTopDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.s2)
            )
        }
        val clickableModifier = if (onClick != null) {
            Modifier.clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
        } else {
            Modifier
        }
        val switchSemanticsModifier = if (switchState != null) {
            Modifier.semantics {
                role = Role.Switch
                toggleableState = if (switchState) ToggleableState.On else ToggleableState.Off
            }
        } else {
            Modifier
        }
        val tagMod = if (testTag != null) Modifier.testTag(testTag) else Modifier

        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .background(rowBg)
                .then(switchSemanticsModifier)
                .then(clickableModifier)
                .then(tagMod)
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (icon != null) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(resolvedIconBg),
                    contentAlignment = Alignment.Center
                ) {
                    HtmlIcon(
                        name = icon,
                        tint = resolvedIconTint,
                        size = 20.dp
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = title,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 16.sp,
                        fontWeight = titleFontWeight,
                        letterSpacing = (-0.16).sp,
                        color = resolvedTitleColor
                    )
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 13.sp,
                            lineHeight = 18.2.sp,
                            fontWeight = FontWeight.Normal,
                            color = palette.mu
                        )
                    )
                }
            }

            if (switchState != null) {
                HtmlSwitch(
                    checked = switchState,
                    palette = palette
                )
            } else {
                if (trailingContent != null) {
                    trailingContent()
                } else if (!trailingValue.isNullOrBlank()) {
                    Text(
                        text = trailingValue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Normal,
                            color = trailingValueColor ?: palette.mu
                        )
                    )
                }

                if (showExternalIcon) {
                    HtmlIcon(
                        name = HtmlIconName.EXT,
                        tint = palette.chevron,
                        size = 18.dp
                    )
                } else if (showChevron) {
                    HtmlIcon(
                        name = HtmlIconName.CHEV,
                        tint = palette.chevron,
                        size = 18.dp
                    )
                }
            }
        }
    }
}

/**
 * Quick-access tile matching:
 * `.tile { background: var(--s1); border-radius: 22px; padding: 14px; height: 106px; display: flex; flex-direction: column; justify-content: space-between; font-size: 14px; font-weight: 600; line-height: 1.25; letter-spacing: -.01em }`
 * `.tile .i { color: var(--tx) }`
 * `.tile:active { transform: scale(.96) }`
 */
@Composable
fun HtmlQuickTile(
    icon: HtmlIconName,
    title: String,
    palette: MoreSettingsPalette,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "tileScale"
    )

    Column(
        modifier = modifier
            .height(106.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(22.dp))
            .background(palette.s1)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .testTag(testTag)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.Start
    ) {
        HtmlIcon(
            name = icon,
            tint = palette.tx,
            size = 20.dp
        )
        Text(
            text = title,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 14.sp,
                lineHeight = 17.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.14).sp,
                color = palette.tx
            )
        )
    }
}

/**
 * Circular 44dp icon button matching:
 * `.ib { width: 44px; height: 44px; border-radius: 22px; background: var(--s1); display: flex; align-items: center; justify-content: center }`
 * `.ib:active { transform: scale(.96) }`
 */
@Composable
fun HtmlCircleIconButton(
    icon: HtmlIconName,
    palette: MoreSettingsPalette,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "ibScale"
    )

    Box(
        modifier = modifier
            .size(44.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(palette.s1)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .semantics { this.contentDescription = contentDescription }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        HtmlIcon(
            name = icon,
            tint = palette.tx,
            size = 20.dp
        )
    }
}

enum class HtmlButtonVariant {
    SECONDARY, // .btn (background: var(--s3); color: var(--tx))
    PRIMARY,   // .btn.p (background: var(--tx); color: var(--bg))
    DARK,      // .btn.d (background: var(--bg); color: var(--tx)) - used inside Pro card
    DANGER     // .btn.e (background: var(--rd); color: var(--bg))
}

/**
 * Action button matching:
 * `.btn { height: 52px; width: 100%; border-radius: 26px; font-size: 16px; font-weight: 600; display: flex; align-items: center; justify-content: center; background: var(--s3); text-align: center }`
 */
@Composable
fun HtmlActionButton(
    text: String,
    variant: HtmlButtonVariant,
    palette: MoreSettingsPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "btnScale"
    )

    val (bgColor, textColor) = when (variant) {
        HtmlButtonVariant.SECONDARY -> palette.s3 to palette.tx
        HtmlButtonVariant.PRIMARY -> palette.tx to palette.bg
        HtmlButtonVariant.DARK -> palette.proBtnBg to palette.proBtnText
        HtmlButtonVariant.DANGER -> palette.red to palette.bg
    }

    val tagMod = if (testTag != null) Modifier.testTag(testTag) else Modifier

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(26.dp))
            .background(bgColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .then(tagMod),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            textAlign = TextAlign.Center,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = textColor
            )
        )
    }
}

/**
 * Pill badge matching:
 * `.pill { font-size: 12px; font-weight: 600; background: #e4e4e6; color: #55555a; border-radius: 20px; padding: 5px 10px; white-space: nowrap }`
 */
@Composable
fun HtmlPillBadge(
    text: String,
    backgroundColor: Color = Color(0xFFE4E4E6),
    textColor: Color = Color(0xFF55555A),
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(backgroundColor)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            maxLines = 1,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = textColor
            )
        )
    }
}

/**
 * Active status dot & text matching:
 * `.act { display: flex; align-items: center; gap: 7px; font-size: 13px; font-weight: 500; color: var(--g) }`
 * `.act:before { content: ""; width: 7px; height: 7px; border-radius: 4px; background: var(--g) }`
 */
@Composable
fun HtmlActiveIndicator(
    text: String,
    dotColor: Color,
    textColor: Color = dotColor,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(dotColor)
        )
        Text(
            text = text,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = textColor
            )
        )
    }
}

/**
 * Floating bottom sheet + scrim matching:
 * `.scrim { position: absolute; inset: 0; background: rgba(0,0,0,.55); transition: opacity .3s; z-index: 20 }`
 * `.sheet { position: absolute; left: 10px; right: 10px; bottom: calc(env(safe-area-inset-bottom,0px) + 10px); z-index: 21; background: rgba(32,32,35,.86); border: 1px solid rgba(255,255,255,.07); border-radius: 32px; box-shadow: 0 12px 40px rgba(0,0,0,.55); padding: 20px 12px 12px; max-height: 80% }`
 */
@Composable
fun BoxScope.HtmlFloatingBottomSheet(
    visible: Boolean,
    palette: MoreSettingsPalette,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    if (visible) {
        BackHandler { onDismiss() }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(260)),
        exit = fadeOut(animationSpec = tween(240)),
        modifier = Modifier
            .fillMaxSize()
            .zIndex(20f)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onDismiss() })
                }
                .testTag("html_sheet_scrim")
        )
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            initialOffsetY = { fullHeight -> (fullHeight * 1.2f).toInt() },
            animationSpec = tween(durationMillis = 360, easing = HtmlSpringEasing)
        ) + fadeIn(animationSpec = tween(220)),
        exit = slideOutVertically(
            targetOffsetY = { fullHeight -> (fullHeight * 1.2f).toInt() },
            animationSpec = tween(durationMillis = 280, easing = HtmlSpringEasing)
        ) + fadeOut(animationSpec = tween(200)),
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .zIndex(21f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
                .navigationBarsPadding()
                .padding(bottom = 10.dp)
                .fillMaxHeight(0.8f),
            verticalArrangement = Arrangement.Bottom
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(
                        elevation = 24.dp,
                        shape = RoundedCornerShape(32.dp),
                        ambientColor = Color.Black.copy(alpha = 0.55f),
                        spotColor = Color.Black.copy(alpha = 0.55f)
                    )
                    .clip(RoundedCornerShape(32.dp))
                    .background(palette.sheetSurface)
                    .border(
                        width = 1.dp,
                        color = palette.sheetBorder,
                        shape = RoundedCornerShape(32.dp)
                    )
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { /* consume tap inside sheet */ })
                    }
                    .padding(top = 20.dp, start = 12.dp, end = 12.dp, bottom = 12.dp)
                    .verticalScroll(rememberScrollState()),
                content = content
            )
        }
    }
}

/**
 * Sheet title and description matching:
 * `.sheet h3 { margin: 0 8px 4px; font-size: 20px; font-weight: 700; letter-spacing: -.02em }`
 * `.sheet p { margin: 0 8px 14px; font-size: 15px; line-height: 1.5; color: var(--mu) }`
 */
@Composable
fun HtmlSheetHeader(
    title: String,
    subtitle: String,
    palette: MoreSettingsPalette
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
    ) {
        Text(
            text = title,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                color = palette.tx
            )
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 15.sp,
                lineHeight = 22.5.sp,
                fontWeight = FontWeight.Normal,
                color = palette.mu
            )
        )
        Spacer(modifier = Modifier.height(14.dp))
    }
}

/**
 * Sheet option row matching:
 * `.opt { width: 100%; display: flex; align-items: center; gap: 12px; min-height: 54px; padding: 8px 12px; border-radius: 20px; font-size: 16px; font-weight: 500 }`
 * `.opt:active { background: var(--s2) }`
 * `.opt small { color: var(--mu); font-size: 14px; font-weight: 400; flex: 1 }`
 * `.opt b { font-weight: 600; min-width: 0 }`
 * `.opt .i { margin-left: auto; color: var(--g) }`
 */
@Composable
fun HtmlSheetOptionRow(
    title: String,
    palette: MoreSettingsPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    selected: Boolean = false,
    pillText: String? = null,
    testTag: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val bg = if (isPressed) palette.s2 else Color.Transparent
    val tagMod = if (testTag != null) Modifier.testTag(testTag) else Modifier

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .then(tagMod)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = title,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.tx
            )
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Normal,
                    color = palette.mu
                )
            )
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }

        if (!pillText.isNullOrBlank()) {
            HtmlPillBadge(
                text = pillText,
                backgroundColor = palette.proPillBg,
                textColor = palette.proPillText
            )
        }

        if (selected) {
            HtmlIcon(
                name = HtmlIconName.CHECK,
                tint = palette.green,
                size = 20.dp
            )
        }
    }
}

/**
 * Top toast notification matching:
 * `.toast { position: absolute; top: calc(env(safe-area-inset-top,0px) + 14px); left: 50%; transform: translate(-50%,-90px); background: var(--tx); color: var(--bg); font-size: 14px; font-weight: 600; padding: 12px 18px; border-radius: 24px; z-index: 30; white-space: nowrap; max-width: 92%; overflow: hidden; text-overflow: ellipsis }`
 */
@Composable
fun BoxScope.HtmlTopToastOverlay(
    message: String?,
    palette: MoreSettingsPalette,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val visible = !message.isNullOrBlank()
    var lastNonEmptyMessage by remember { mutableStateOf("") }
    if (!message.isNullOrBlank()) {
        lastNonEmptyMessage = message
    }
    var lastActionLabel by remember { mutableStateOf<String?>(null) }
    if (!message.isNullOrBlank()) {
        lastActionLabel = actionLabel
    }
    val hasAction = !lastActionLabel.isNullOrBlank() && onAction != null

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            initialOffsetY = { -160 },
            animationSpec = tween(durationMillis = 350, easing = HtmlSpringEasing)
        ) + fadeIn(animationSpec = tween(200)),
        exit = slideOutVertically(
            targetOffsetY = { -160 },
            animationSpec = tween(durationMillis = 280, easing = HtmlSpringEasing)
        ) + fadeOut(animationSpec = tween(180)),
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = statusTop + 14.dp, start = 16.dp, end = 16.dp)
            .zIndex(30f)
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 44.dp)
                .shadow(
                    elevation = 10.dp,
                    shape = RoundedCornerShape(24.dp),
                    ambientColor = Color.Black.copy(alpha = 0.35f),
                    spotColor = Color.Black.copy(alpha = 0.35f)
                )
                .clip(RoundedCornerShape(24.dp))
                .background(palette.tx)
                .padding(
                    start = 18.dp,
                    end = if (hasAction) 8.dp else 18.dp,
                    top = if (hasAction) 6.dp else 12.dp,
                    bottom = if (hasAction) 6.dp else 12.dp
                )
                .testTag("html_top_toast"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = lastNonEmptyMessage,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.bg
                )
            )
            if (hasAction) {
                Box(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.bg)
                        .clickable { onAction?.invoke() }
                        .padding(horizontal = 14.dp)
                        .testTag("html_top_toast_action"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = lastActionLabel ?: "",
                        maxLines = 1,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.tx
                        )
                    )
                }
            }
        }
    }
}

/**
 * Profile avatar circle matching:
 * `.av { width: 44px; height: 44px; border-radius: 22px; overflow: hidden; background: var(--s2); display: flex; align-items: center; justify-content: center; color: var(--mu) }`
 * `.av img { width: 100%; height: 100%; object-fit: cover; display: block }`
 * `.av.lg { width: 104px; height: 104px; border-radius: 52px } .av.lg .i { width: 46px; height: 46px }`
 */
@Composable
fun HtmlProfileAvatar(
    avatarUrl: String?,
    palette: MoreSettingsPalette,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 20.dp,
    contentDescription: String = "Profile avatar",
    testTag: String = "profile_avatar"
) {
    val cleanUrl = avatarUrl?.trim()?.takeIf { it.isNotEmpty() }
    var imageLoadFailed by remember(cleanUrl) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(palette.s2)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        if (cleanUrl == null || imageLoadFailed) {
            HtmlIcon(
                name = HtmlIconName.USER,
                tint = palette.mu,
                size = iconSize,
                contentDescription = contentDescription,
                modifier = Modifier.testTag("${testTag}_generic")
            )
        } else {
            HtmlIcon(
                name = HtmlIconName.USER,
                tint = palette.mu,
                size = iconSize
            )
            AsyncImage(
                model = cleanUrl,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                onError = { imageLoadFailed = true },
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .testTag("${testTag}_image")
            )
        }
    }
}

